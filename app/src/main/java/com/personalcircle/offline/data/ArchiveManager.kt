package com.personalcircle.offline.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.personalcircle.offline.sync.SyncScheduler
import com.personalcircle.offline.util.LinkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ArchiveManager(
    private val context: Context,
    private val db: AppDatabase,
    private val store: LocalStore
) {
    suspend fun export(destination: Uri): Int = withContext(Dispatchers.IO) {
        val posts = store.allPosts()
        val root = JSONObject().apply {
            put("format", ARCHIVE_FORMAT)
            put("version", ARCHIVE_VERSION)
            put("createdAt", System.currentTimeMillis())
            put("appVersion", appVersion())
            put("postCount", posts.size)
            put("posts", JSONArray().apply {
                posts.forEach { content ->
                    val post = content.post
                    put(JSONObject().apply {
                        put("text", post.text)
                        put("createdAt", post.createdAt)
                        put("location", post.location)
                        put("linkUrl", post.linkUrl)
                        put("linkTitle", post.linkTitle)
                        put("sourcePackage", post.sourcePackage)
                        put("liked", post.liked)
                        put("favorite", post.favorite)
                        put("pinned", post.pinned)
                        put("comments", JSONArray().apply {
                            content.comments.sortedBy { it.createdAt }.forEach { comment ->
                                put(JSONObject().apply {
                                    put("text", comment.text)
                                    put("createdAt", comment.createdAt)
                                })
                            }
                        })
                        put("media", JSONArray().apply {
                            content.media.sortedBy { it.sortOrder }.forEach { media ->
                                put(JSONObject().apply {
                                    put("archivePath", "media/${post.id}_${media.id}/${media.fileName}")
                                    put("originalName", media.originalName)
                                    put("mimeType", media.mimeType)
                                    put("kind", media.kind)
                                    put("sortOrder", media.sortOrder)
                                })
                            }
                        })
                    })
                }
            })
        }

        val output = context.contentResolver.openOutputStream(destination, "wt")
            ?: throw ArchiveException("无法创建存档文件")
        output.buffered().use { buffered ->
            ZipOutputStream(buffered).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(root.toString(2).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                posts.forEach { content ->
                    content.media.forEach { media ->
                        val path = "media/${content.post.id}_${media.id}/${media.fileName}"
                        val source = store.mediaFile(media.fileName)
                        if (!source.isFile) throw ArchiveException("缺少媒体文件：${media.originalName}")
                        zip.putNextEntry(ZipEntry(path))
                        source.inputStream().buffered().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
        posts.size
    }

    suspend fun import(source: Uri, mode: ImportMode): Int = withContext(Dispatchers.IO) {
        val tempRoot = File(context.cacheDir, "archive-${UUID.randomUUID()}")
        val newFiles = mutableListOf<File>()
        try {
            tempRoot.mkdirs()
            unzipChecked(source, tempRoot)
            val manifestFile = File(tempRoot, "manifest.json")
            val root = JSONObject(manifestFile.readText(Charsets.UTF_8))
            if (root.optString("format") != ARCHIVE_FORMAT) throw ArchiveException("这不是个人圈存档")
            if (root.optInt("version", -1) != ARCHIVE_VERSION) throw ArchiveException("暂不支持此存档版本")
            val posts = root.optJSONArray("posts") ?: throw ArchiveException("存档缺少动态数据")
            if (posts.length() > 100_000) throw ArchiveException("存档动态数量异常")

            data class PendingMedia(val json: JSONObject, val newFile: File)
            data class PendingPost(val json: JSONObject, val media: List<PendingMedia>)
            val pendingPosts = mutableListOf<PendingPost>()

            for (postIndex in 0 until posts.length()) {
                val post = posts.getJSONObject(postIndex)
                val mediaJson = post.optJSONArray("media") ?: JSONArray()
                val pendingMedia = mutableListOf<PendingMedia>()
                for (mediaIndex in 0 until mediaJson.length()) {
                    val media = mediaJson.getJSONObject(mediaIndex)
                    val archivePath = media.optString("archivePath")
                    if (!LinkUtils.isSafeArchiveEntry(archivePath) || !archivePath.startsWith("media/")) {
                        throw ArchiveException("存档包含不安全的媒体路径")
                    }
                    val originalName = media.optString("originalName", "未命名文件")
                    val target = File(store.mediaRoot, "${UUID.randomUUID()}.${LinkUtils.safeExtension(originalName)}")
                    val archivedFile = File(tempRoot, archivePath)
                    if (!archivedFile.isFile) throw ArchiveException("存档缺少媒体：$originalName")
                    archivedFile.inputStream().buffered().use { input ->
                        target.outputStream().buffered().use { output -> input.copyTo(output) }
                    }
                    newFiles += target
                    pendingMedia += PendingMedia(media, target)
                }
                pendingPosts += PendingPost(post, pendingMedia)
            }

            val oldFileNames = if (mode == ImportMode.REPLACE) db.postDao().getAllMediaFileNames() else emptyList()
            try {
                db.withTransaction {
                    if (mode == ImportMode.REPLACE) db.postDao().clearPosts()
                    pendingPosts.forEach { pending ->
                        val json = pending.json
                        val postId = db.postDao().insertPost(PostEntity(
                            text = json.optString("text"),
                            createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                            location = json.optString("location"),
                            linkUrl = json.optString("linkUrl"),
                            linkTitle = json.optString("linkTitle"),
                            sourcePackage = json.optString("sourcePackage"),
                            liked = json.optBoolean("liked"),
                            favorite = json.optBoolean("favorite"),
                            pinned = json.optBoolean("pinned")
                        ))
                        pending.media.forEach { item ->
                            val media = item.json
                            db.postDao().insertMedia(listOf(MediaEntity(
                                postId = postId,
                                fileName = item.newFile.name,
                                originalName = media.optString("originalName", "未命名文件"),
                                mimeType = media.optString("mimeType", "application/octet-stream"),
                                kind = media.optString("kind", "FILE").takeIf {
                                    it in setOf("IMAGE", "VIDEO", "AUDIO", "FILE")
                                } ?: "FILE",
                                sortOrder = media.optInt("sortOrder"),
                                sizeBytes = item.newFile.length()
                            )))
                        }
                        val comments = json.optJSONArray("comments") ?: JSONArray()
                        for (commentIndex in 0 until comments.length()) {
                            val comment = comments.getJSONObject(commentIndex)
                            db.postDao().insertComment(CommentEntity(
                                postId = postId,
                                text = comment.optString("text"),
                                createdAt = comment.optLong("createdAt", System.currentTimeMillis())
                            ))
                        }
                    }
                }
            } catch (error: Throwable) {
                newFiles.forEach { it.delete() }
                throw error
            }

            if (mode == ImportMode.REPLACE) {
                val importedNames = newFiles.mapTo(mutableSetOf()) { it.name }
                oldFileNames.filterNot { it in importedNames }.forEach { store.mediaFile(it).delete() }
            }
            SyncScheduler.requestNow(context)
            pendingPosts.size
        } catch (error: ArchiveException) {
            newFiles.forEach { it.delete() }
            throw error
        } catch (error: Throwable) {
            newFiles.forEach { it.delete() }
            throw ArchiveException(error.message ?: "导入失败，存档可能已损坏")
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    private fun unzipChecked(source: Uri, tempRoot: File) {
        val input = context.contentResolver.openInputStream(source)
            ?: throw ArchiveException("无法读取所选存档")
        var foundManifest = false
        input.buffered().use { buffered ->
            ZipInputStream(buffered).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (!LinkUtils.isSafeArchiveEntry(name)) throw ArchiveException("存档包含不安全路径")
                    if (entry.isDirectory) {
                        zip.closeEntry()
                        continue
                    }
                    val target = File(tempRoot, name)
                    val canonicalRoot = tempRoot.canonicalPath + File.separator
                    if (!target.canonicalPath.startsWith(canonicalRoot)) throw ArchiveException("存档路径校验失败")
                    target.parentFile?.mkdirs()
                    if (name == "manifest.json") {
                        if (foundManifest || entry.size > MAX_MANIFEST_BYTES) throw ArchiveException("存档索引无效")
                        foundManifest = true
                        val bytes = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_MANIFEST_BYTES) throw ArchiveException("存档索引过大")
                            bytes.write(buffer, 0, count)
                        }
                        target.writeBytes(bytes.toByteArray())
                    } else {
                        target.outputStream().buffered().use { output -> zip.copyTo(output) }
                    }
                    zip.closeEntry()
                }
            }
        }
        if (!foundManifest) throw ArchiveException("存档缺少 manifest.json")
    }

    private fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    }.getOrDefault("1.0.0")

    companion object {
        const val ARCHIVE_FORMAT = "PERSONAL_CIRCLE_ARCHIVE"
        const val ARCHIVE_VERSION = 1
        private const val MAX_MANIFEST_BYTES = 16L * 1024L * 1024L
    }
}

class ArchiveException(message: String) : Exception(message)
