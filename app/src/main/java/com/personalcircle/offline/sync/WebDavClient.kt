package com.personalcircle.offline.sync

import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Streaming WebDAV client with custom PROPFIND/MKCOL support; credentials are never logged. */
class WebDavClient(private val config: WebDavConfig) {
    private val baseUrl = config.endpoint.trimEnd('/') + "/"
    private val folderUrl = baseUrl + REMOTE_FOLDER + "/"
    private val archiveUrl = folderUrl + ARCHIVE_NAME
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun probe() {
        val body = """<?xml version="1.0" encoding="utf-8"?>
            |<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>
        """.trimMargin().toRequestBody("application/xml; charset=utf-8".toMediaType())
        val request = request(baseUrl)
            .header("Depth", "0")
            .method("PROPFIND", body)
            .build()
        http.newCall(request).execute().use { requireSuccess(it, setOf(200, 207)) }
    }

    fun head(): RemoteFileState? {
        http.newCall(request(archiveUrl).head().build()).execute().use { response ->
            // Jianguoyun returns 409 when the parent collection does not exist yet.
            if (response.code == 404 || response.code == 409) return null
            requireSuccess(response, setOf(200))
            return response.remoteState()
        }
    }

    fun upload(source: File): RemoteFileState {
        require(source.isFile) { "待上传存档不存在" }
        require(source.length() <= MAX_JIANGUOYUN_FILE_BYTES) { "存档超过坚果云 WebDAV 默认 500 MB 上传限制" }
        ensureFolder()
        val body = source.asRequestBody("application/zip".toMediaType())
        val request = request(archiveUrl).put(body).build()
        val responseState = http.newCall(request).execute().use { response ->
            requireSuccess(response, setOf(200, 201, 204))
            response.remoteState()
        }
        return if (responseState.signature.isNotBlank()) responseState else head()
            ?: throw WebDavException("上传后无法确认云端存档状态")
    }

    fun download(destination: File): RemoteFileState {
        destination.parentFile?.mkdirs()
        try {
            val responseState = http.newCall(request(archiveUrl).get().build()).execute().use { response ->
                if (response.code == 404) throw WebDavException("云端还没有个人圈存档", 404)
                requireSuccess(response, setOf(200))
                val state = response.remoteState()
                response.body?.byteStream()?.buffered()?.use { input ->
                    destination.outputStream().buffered().use { output -> input.copyTo(output) }
                } ?: throw WebDavException("云端返回了空存档")
                state
            }
            if (responseState.signature.isNotBlank()) return responseState
            return head() ?: throw WebDavException("下载后无法确认云端存档状态")
        } catch (error: Throwable) {
            destination.delete()
            throw error
        }
    }

    private fun ensureFolder() {
        http.newCall(request(folderUrl).method("MKCOL", null).build()).execute().use {
            // 405 means the collection already exists on common WebDAV servers.
            requireSuccess(it, setOf(200, 201, 204, 405))
        }
    }

    private fun request(url: String): Request.Builder {
        if (!baseUrl.startsWith("https://", true) && !baseUrl.startsWith("http://", true)) {
            throw WebDavException("WebDAV 地址格式无效")
        }
        return Request.Builder()
            .url(url)
            .header("Authorization", Credentials.basic(config.username, config.password, Charsets.UTF_8))
            .header("Accept-Encoding", "identity")
            .header("User-Agent", "PersonalCircle/1.1")
    }

    private fun requireSuccess(response: Response, accepted: Set<Int>) {
        val code = response.code
        if (code in accepted) return
        val message = when (code) {
            401 -> "坚果云账号或应用密码错误"
            403 -> "坚果云拒绝了访问，请检查应用授权"
            404 -> "云端地址或存档不存在"
            409 -> "云端目录冲突，请检查 WebDAV 地址"
            413, 507 -> "云端空间不足或文件超过上传限制"
            423 -> "云端文件正在被其他操作锁定，请稍后重试"
            429 -> "请求过于频繁，请稍后重试"
            else -> "WebDAV 请求失败（HTTP $code）"
        }
        throw WebDavException(message, code)
    }

    private fun Response.remoteState(): RemoteFileState {
        val etag = header("ETag").orEmpty().trim()
        val modified = header("Last-Modified").orEmpty().trim()
        val length = header("Content-Length")?.toLongOrNull() ?: -1L
        val signature = when {
            etag.isNotBlank() -> etag
            modified.isNotBlank() || length >= 0 -> "$modified:$length"
            else -> ""
        }
        return RemoteFileState(etag, modified, length, signature)
    }

    companion object {
        const val REMOTE_FOLDER = "PersonalCircle"
        const val ARCHIVE_NAME = "personal-circle.pca"
        private const val MAX_JIANGUOYUN_FILE_BYTES = 500L * 1024L * 1024L
    }
}

data class RemoteFileState(
    val etag: String,
    val lastModified: String,
    val size: Long,
    val signature: String
)

class WebDavException(message: String, val httpCode: Int = 0) : IOException(message)
