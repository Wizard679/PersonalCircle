package com.personalcircle.offline.util

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.data.MediaEntity
import com.personalcircle.offline.ui.MediaViewerActivity
import java.io.File

object ExternalOpener {
    fun openMedia(activity: Activity, store: LocalStore, media: MediaEntity) {
        val file = store.mediaFile(media.fileName)
        if (!file.isFile) {
            Toast.makeText(activity, "文件不存在，可能已被移除", Toast.LENGTH_SHORT).show()
            return
        }
        if (media.kind == "IMAGE" || media.kind == "VIDEO") {
            activity.startActivity(Intent(activity, MediaViewerActivity::class.java).apply {
                putExtra(MediaViewerActivity.EXTRA_FILE_NAME, media.fileName)
                putExtra(MediaViewerActivity.EXTRA_KIND, media.kind)
                putExtra(MediaViewerActivity.EXTRA_TITLE, media.originalName)
            })
            return
        }
        openFile(activity, file, media.mimeType)
    }

    fun openFile(activity: Activity, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            activity.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(activity, "本机没有可打开此文件的应用", Toast.LENGTH_LONG).show()
        }
    }

    fun openLink(activity: Activity, url: String, sourcePackage: String = "") {
        if (url.isBlank()) return
        val uri = Uri.parse(url)
        val base = Intent(Intent.ACTION_VIEW, uri).apply {
            if (schemeIsWeb(uri)) addCategory(Intent.CATEGORY_BROWSABLE)
        }
        if (sourcePackage.isNotBlank() && sourcePackage != activity.packageName) {
            try {
                activity.startActivity(Intent(base).setPackage(sourcePackage))
                return
            } catch (_: Exception) {
                // The source app may not be installed or may not handle this link anymore.
            }
        }
        try {
            activity.startActivity(base)
        } catch (_: Exception) {
            Toast.makeText(activity, "未找到能打开此链接的应用", Toast.LENGTH_LONG).show()
        }
    }

    private fun schemeIsWeb(uri: Uri): Boolean = uri.scheme.equals("http", true) || uri.scheme.equals("https", true)
}
