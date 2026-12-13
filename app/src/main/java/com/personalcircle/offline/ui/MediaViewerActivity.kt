package com.personalcircle.offline.ui

import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.MediaController
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.databinding.ActivityViewerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MediaViewerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.backButton.setOnClickListener { finish() }
        val fileName = intent.getStringExtra(EXTRA_FILE_NAME).orEmpty()
        val kind = intent.getStringExtra(EXTRA_KIND).orEmpty()
        binding.titleText.text = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val file = LocalStore(this).mediaFile(fileName)
        if (!file.isFile || fileName.contains('/') || fileName.contains("..")) {
            finish()
            return
        }
        if (kind == "VIDEO") {
            val video = VideoView(this)
            binding.viewerContainer.addView(video, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            ))
            val controller = MediaController(this)
            controller.setAnchorView(video)
            video.setMediaController(controller)
            video.setVideoPath(file.absolutePath)
            video.setOnPreparedListener { video.start() }
        } else {
            val image = ImageView(this).apply {
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            binding.viewerContainer.addView(image, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, options)
                    var sample = 1
                    while (options.outWidth / sample > 2400 || options.outHeight / sample > 2400) sample *= 2
                    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                if (bitmap != null) image.setImageBitmap(bitmap) else finish()
            }
        }
    }

    companion object {
        const val EXTRA_FILE_NAME = "fileName"
        const val EXTRA_KIND = "kind"
        const val EXTRA_TITLE = "title"
    }
}
