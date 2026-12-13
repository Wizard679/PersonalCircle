package com.personalcircle.offline.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.personalcircle.offline.sync.SyncScheduler
import com.personalcircle.offline.util.LinkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class LocalStore(private val context: Context) {
    private val db = AppDatabase.get(context)
    private val dao = db.postDao()
    val mediaRoot = File(context.filesDir, "media").apply { mkdirs() }

    suspend fun search(filter: SearchFilter): List<PostWithContent> = withContext(Dispatchers.IO) {
        val pattern = filter.query.trim().takeIf { it.isNotEmpty() }
            ?.let { "%${LinkUtils.escapeLike(it)}%" }
        dao.searchPosts(
            pattern = pattern,
            kind = filter.kind,
            favoritesOnly = filter.favoritesOnly,
            startAt = filter.startAt,
            endAt = filter.endAt
        ).mapNotNull { dao.getPostWithContent(it.id) }
    }

    suspend fun allPosts(): List<PostWithContent> = withContext(Dispatchers.IO) {
        dao.getAllPosts()
    }

    suspend fun createPost(
        text: String,
        uris: List<Uri> = emptyList(),
        linkUrl: String = "",
        linkTitle: String = "",
        sourcePackage: String = "",
        location: String = "",
        createdAt: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        val copied = mutableListOf<CopiedMedia>()
        try {
            uris.take(MAX_ATTACHMENTS).forEach { copied += copyToPrivateStorage(it) }
            val postId = db.withTransaction {
                val postId = dao.insertPost(PostEntity(
                    text = text.trim(),
                    createdAt = createdAt,
                    location = location.trim(),
                    linkUrl = linkUrl.trim(),
                    linkTitle = linkTitle.trim(),
                    sourcePackage = sourcePackage.trim()
                ))
                if (copied.isNotEmpty()) {
                    dao.insertMedia(copied.mapIndexed { index, item ->
                        MediaEntity(
                            postId = postId,
                            fileName = item.fileName,
                            originalName = item.originalName,
                            mimeType = item.mimeType,
                            kind = item.kind,
                            sortOrder = index,
                            sizeBytes = item.sizeBytes
                        )
                    })
                }
                postId
            }
            SyncScheduler.requestNow(context)
            postId
        } catch (error: Throwable) {
            copied.forEach { mediaFile(it.fileName).delete() }
            throw error
        }
    }

    suspend fun toggleLike(post: PostEntity) = withContext(Dispatchers.IO) {
        dao.updatePost(post.copy(liked = !post.liked))
        SyncScheduler.requestNow(context)
    }

    suspend fun toggleFavorite(post: PostEntity) = withContext(Dispatchers.IO) {
        dao.updatePost(post.copy(favorite = !post.favorite))
        SyncScheduler.requestNow(context)
    }

    suspend fun togglePinned(post: PostEntity) = withContext(Dispatchers.IO) {
        dao.updatePost(post.copy(pinned = !post.pinned))
        SyncScheduler.requestNow(context)
    }

    suspend fun addComment(postId: Long, text: String) = withContext(Dispatchers.IO) {
        if (text.isNotBlank()) {
            dao.insertComment(CommentEntity(postId = postId, text = text.trim()))
            SyncScheduler.requestNow(context)
        }
    }

    suspend fun deleteComment(commentId: Long) = withContext(Dispatchers.IO) {
        dao.deleteComment(commentId)
        SyncScheduler.requestNow(context)
    }

    suspend fun deletePost(postId: Long) = withContext(Dispatchers.IO) {
        val content = dao.getPostWithContent(postId) ?: return@withContext
        dao.deletePost(postId)
        content.media.forEach { mediaFile(it.fileName).delete() }
        SyncScheduler.requestNow(context)
    }

    fun mediaFile(fileName: String): File = File(mediaRoot, fileName)

    private fun copyToPrivateStorage(uri: Uri): CopiedMedia {
        val originalName = queryDisplayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "未命名文件"
        val mimeType = context.contentResolver.getType(uri)
            ?: MimeTypes.fromName(originalName)
        val fileName = "${UUID.randomUUID()}.${LinkUtils.safeExtension(originalName)}"
        val target = File(mediaRoot, fileName)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalArgumentException("无法读取附件：$originalName")
            val size = input.use { stream ->
                target.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        total += count
                    }
                    total
                }
            }
            return CopiedMedia(fileName, originalName, mimeType, kindFromMime(mimeType), size)
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()

    companion object {
        const val MAX_ATTACHMENTS = 9

        fun kindFromMime(mimeType: String): String = when {
            mimeType.startsWith("image/") -> "IMAGE"
            mimeType.startsWith("video/") -> "VIDEO"
            mimeType.startsWith("audio/") -> "AUDIO"
            else -> "FILE"
        }
    }
}

data class CopiedMedia(
    val fileName: String,
    val originalName: String,
    val mimeType: String,
    val kind: String,
    val sizeBytes: Long
)

object MimeTypes {
    fun fromName(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "pdf" -> "application/pdf"
        "txt" -> "text/plain"
        "md" -> "text/markdown"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "zip" -> "application/zip"
        else -> "application/octet-stream"
    }
}
