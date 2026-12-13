package com.personalcircle.offline.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.databinding.ActivityComposerBinding
import com.personalcircle.offline.util.LinkUtils
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ComposerActivity : AppCompatActivity() {
    private lateinit var binding: ActivityComposerBinding
    private val store by lazy { LocalStore(this) }
    private val uris = mutableListOf<Uri>()
    private var captureFile: File? = null
    private var captureUri: Uri? = null
    private val preferences by lazy { getSharedPreferences("composer", MODE_PRIVATE) }

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        val selected = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) selected += clip.getItemAt(index).uri
        }
        data.data?.let { selected += it }
        addUris(selected)
    }

    private val capture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) captureUri?.let { addUris(listOf(it)) }
        else captureFile?.delete()
        captureFile = null
        captureUri = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityComposerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.backButton.setOnClickListener { finish() }
        binding.textInput.setText(preferences.getString("draft", ""))
        binding.textInput.doAfterTextChanged { preferences.edit().putString("draft", it?.toString()).apply() }
        binding.pickButton.setOnClickListener { pickMedia() }
        binding.cameraButton.setOnClickListener { launchCapture(video = false) }
        binding.videoButton.setOnClickListener { launchCapture(video = true) }
        binding.linkButton.setOnClickListener { binding.linkFields.isVisible = !binding.linkFields.isVisible }
        binding.saveButton.setOnClickListener { save() }
        renderPreview()
    }

    private fun pickMedia() {
        picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*", "audio/*", "application/*", "text/*"))
        })
    }

    private fun launchCapture(video: Boolean) {
        if (uris.size >= LocalStore.MAX_ATTACHMENTS) {
            Toast.makeText(this, "最多添加 9 个附件", Toast.LENGTH_SHORT).show()
            return
        }
        val directory = File(cacheDir, "captures").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault()).format(Date())
        val file = File(directory, "$stamp.${if (video) "mp4" else "jpg"}")
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val intent = Intent(if (video) android.provider.MediaStore.ACTION_VIDEO_CAPTURE else android.provider.MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri)
            clipData = android.content.ClipData.newUri(contentResolver, "capture", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        if (intent.resolveActivity(packageManager) == null) {
            Toast.makeText(this, "未找到可用的相机应用", Toast.LENGTH_SHORT).show()
            return
        }
        captureFile = file
        captureUri = uri
        capture.launch(intent)
    }

    private fun addUris(selected: List<Uri>) {
        selected.distinct().forEach { uri ->
            if (uris.size >= LocalStore.MAX_ATTACHMENTS) {
                Toast.makeText(this, "仅保留前 9 个附件", Toast.LENGTH_SHORT).show()
                return@forEach
            }
            if (uri !in uris) {
                runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                uris += uri
            }
        }
        renderPreview()
    }

    private fun renderPreview() {
        binding.mediaPreview.removeAllViews()
        binding.attachmentCount.text = "已选择 ${uris.size}/9 个附件 · 长按名称可移除"
        uris.forEachIndexed { index, uri ->
            val view = TextView(this).apply {
                text = "${index + 1}. ${displayName(uri)}"
                gravity = Gravity.CENTER_VERTICAL
                setPadding(14, 18, 14, 18)
                setBackgroundColor(if (index % 2 == 0) 0xFFEAF3F0.toInt() else 0xFFF3F5F4.toInt())
                setOnLongClickListener {
                    uris.removeAt(index)
                    renderPreview()
                    true
                }
            }
            binding.mediaPreview.addView(view, android.widget.GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = android.widget.GridLayout.spec(index % 2, 1, 1f)
            })
        }
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) return cursor.getString(index)
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "附件"
    }

    private fun save() {
        val text = binding.textInput.text.toString()
        val manualUrl = binding.linkInput.text.toString().trim()
        val link = manualUrl.ifBlank { LinkUtils.extractFirstUrl(text).orEmpty() }
        if (text.isBlank() && uris.isEmpty() && link.isBlank()) {
            Toast.makeText(this, "至少填写文字、添加附件或链接", Toast.LENGTH_SHORT).show()
            return
        }
        binding.saveButton.isEnabled = false
        binding.progress.isVisible = true
        lifecycleScope.launch {
            runCatching {
                store.createPost(
                    text = text,
                    uris = uris,
                    linkUrl = link,
                    linkTitle = binding.linkTitleInput.text.toString().ifBlank { LinkUtils.titleFromText(text) },
                    location = binding.locationInput.text.toString()
                )
            }.onSuccess {
                preferences.edit().remove("draft").apply()
                Toast.makeText(this@ComposerActivity, "已保存到个人圈", Toast.LENGTH_SHORT).show()
                finish()
            }.onFailure {
                Toast.makeText(this@ComposerActivity, "保存失败：${it.message}", Toast.LENGTH_LONG).show()
                binding.saveButton.isEnabled = true
                binding.progress.isVisible = false
            }
        }
    }
}
