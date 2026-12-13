package com.personalcircle.offline.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.util.concurrent.Executors

object ThumbnailLoader {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 12).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val executor = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun load(file: File, video: Boolean, target: ImageView) {
        val key = "${file.absolutePath}:${file.lastModified()}:$video"
        target.tag = key
        cache.get(key)?.let {
            target.setImageBitmap(it)
            return
        }
        target.setImageDrawable(null)
        executor.execute {
            val bitmap = runCatching {
                if (video) videoThumbnail(file) else imageThumbnail(file)
            }.getOrNull()
            if (bitmap != null) cache.put(key, bitmap)
            main.post {
                if (target.tag == key) {
                    if (bitmap != null) target.setImageBitmap(bitmap)
                    else target.setImageResource(android.R.drawable.ic_menu_report_image)
                }
            }
        }
    }

    private fun imageThumbnail(file: File): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        options.inSampleSize = calculateSampleSize(options.outWidth, options.outHeight, 360, 360)
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.RGB_565
        return BitmapFactory.decodeFile(file.absolutePath, options)
    }

    private fun videoThumbnail(file: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?.let { Bitmap.createScaledBitmap(it, 360, (360f * it.height / it.width).toInt().coerceAtLeast(1), true) }
        } finally {
            retriever.release()
        }
    }

    private fun calculateSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= reqWidth && h / 2 >= reqHeight) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample
    }
}
