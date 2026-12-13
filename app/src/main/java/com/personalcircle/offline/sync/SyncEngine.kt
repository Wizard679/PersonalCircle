package com.personalcircle.offline.sync

import android.content.Context
import android.net.Uri
import com.personalcircle.offline.data.AppDatabase
import com.personalcircle.offline.data.ArchiveManager
import com.personalcircle.offline.data.ImportMode
import com.personalcircle.offline.data.LocalStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

class SyncEngine(context: Context) {
    private val appContext = context.applicationContext
    private val settings = SyncSettingsStore(appContext)
    private val store = LocalStore(appContext)
    private val archive = ArchiveManager(appContext, AppDatabase.get(appContext), store)

    suspend fun smartSync(): SyncResult = syncMutex.withLock {
        val config = settings.get()
        require(config.isConfigured()) { "请先填写坚果云 WebDAV 账号" }
        withContext(Dispatchers.IO) {
            val client = WebDavClient(config)
            val localHash = contentFingerprint()
            val postCount = store.allPosts().size
            val remote = client.head()
            val lastLocal = settings.lastLocalHash()
            val lastRemote = settings.lastRemoteSignature()

            val result = when (decideSync(localHash, postCount, remote, lastLocal, lastRemote)) {
                SyncAction.UPLOAD -> uploadLocal(client)
                SyncAction.DOWNLOAD -> downloadRemote(client)
                SyncAction.NO_OP -> SyncResult(localHash, remote?.signature.orEmpty(), "本地与坚果云均已是最新")
                SyncAction.CONFLICT -> throw SyncConflictException(
                    "本地和云端都有新修改。为防止覆盖，已停止自动同步；请手动选择上传或下载恢复。"
                )
            }
            settings.markSuccess(result.localHash, result.remoteSignature, result.message)
            result
        }
    }

    suspend fun uploadNow(): SyncResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val config = settings.get()
            val result = uploadLocal(WebDavClient(config))
            settings.markSuccess(result.localHash, result.remoteSignature, result.message)
            result
        }
    }

    suspend fun downloadNow(): SyncResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val config = settings.get()
            val client = WebDavClient(config)
            client.head() ?: throw WebDavException("云端还没有个人圈存档", 404)
            val result = downloadRemote(client)
            settings.markSuccess(result.localHash, result.remoteSignature, result.message)
            result
        }
    }

    private suspend fun uploadLocal(client: WebDavClient): SyncResult {
        val file = temporaryFile("upload")
        return try {
            val count = archive.export(Uri.fromFile(file))
            val remote = client.upload(file)
            SyncResult(contentFingerprint(), remote.signature, "已上传 $count 条动态（${readableSize(file.length())}）")
        } finally {
            file.delete()
        }
    }

    private suspend fun downloadRemote(client: WebDavClient): SyncResult {
        val file = temporaryFile("download")
        return try {
            val actualRemote = client.download(file)
            val count = archive.import(Uri.fromFile(file), ImportMode.REPLACE)
            SyncResult(contentFingerprint(), actualRemote.signature, "已从坚果云恢复 $count 条动态")
        } finally {
            file.delete()
        }
    }

    /** Stable across archive timestamps and database/file-name regeneration. */
    private suspend fun contentFingerprint(): String {
        val root = JSONArray()
        store.allPosts().forEach { content ->
            val post = content.post
            root.put(JSONObject().apply {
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
                    content.comments.sortedWith(compareBy({ it.createdAt }, { it.text })).forEach {
                        put(JSONObject().apply {
                            put("text", it.text)
                            put("createdAt", it.createdAt)
                        })
                    }
                })
                put("media", JSONArray().apply {
                    content.media.sortedBy { it.sortOrder }.forEach {
                        put(JSONObject().apply {
                            put("name", it.originalName)
                            put("mime", it.mimeType)
                            put("kind", it.kind)
                            put("order", it.sortOrder)
                            put("size", it.sizeBytes)
                        })
                    }
                })
            })
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(root.toString().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private fun temporaryFile(prefix: String) = File(
        appContext.cacheDir,
        "webdav-$prefix-${UUID.randomUUID()}.pca"
    )

    private fun readableSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1024.0 / 1024.0)
        else -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
    }

    companion object {
        private val syncMutex = Mutex()
    }
}

data class SyncResult(
    val localHash: String,
    val remoteSignature: String,
    val message: String
)

class SyncConflictException(message: String) : IllegalStateException(message)

internal enum class SyncAction { UPLOAD, DOWNLOAD, NO_OP, CONFLICT }

internal fun decideSync(
    localHash: String,
    postCount: Int,
    remote: RemoteFileState?,
    lastLocal: String,
    lastRemote: String
): SyncAction = when {
    remote == null -> SyncAction.UPLOAD
    lastLocal == localHash && lastRemote == remote.signature -> SyncAction.NO_OP
    lastLocal.isBlank() && lastRemote.isBlank() && postCount == 0 -> SyncAction.DOWNLOAD
    lastLocal == localHash && lastRemote.isNotBlank() -> SyncAction.DOWNLOAD
    lastRemote == remote.signature && lastLocal.isNotBlank() -> SyncAction.UPLOAD
    else -> SyncAction.CONFLICT
}
