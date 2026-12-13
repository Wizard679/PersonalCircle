package com.personalcircle.offline.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.databinding.ActivityShareBinding
import com.personalcircle.offline.util.LinkUtils
import kotlinx.coroutines.launch

class ShareReceiverActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityShareBinding.inflate(layoutInflater)
        setContentView(binding.root)
        lifecycleScope.launch {
            runCatching { saveSharedContent() }
                .onSuccess {
                    Toast.makeText(this@ShareReceiverActivity, "已保存到个人圈", Toast.LENGTH_LONG).show()
                    startActivity(Intent(this@ShareReceiverActivity, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    })
                    finish()
                }
                .onFailure {
                    Toast.makeText(this@ShareReceiverActivity, "无法保存：${it.message}", Toast.LENGTH_LONG).show()
                    finish()
                }
        }
    }

    private suspend fun saveSharedContent() {
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString().orEmpty()
        val uris = mutableListOf<Uri>()
        if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris += it }
        } else {
            @Suppress("DEPRECATION")
            (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { uris += it }
        }
        intent.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) uris += clip.getItemAt(index).uri
        }
        val distinctUris = uris.distinct()
        if (text.isBlank() && distinctUris.isEmpty()) throw IllegalArgumentException("分享内容为空")
        val link = LinkUtils.extractFirstUrl(text).orEmpty()
        val sourcePackage = referrer?.host.orEmpty()
        LocalStore(this).createPost(
            text = text,
            uris = distinctUris,
            linkUrl = link,
            linkTitle = LinkUtils.titleFromText(text, "音乐 / 外部链接"),
            sourcePackage = sourcePackage
        )
        if (distinctUris.size > LocalStore.MAX_ATTACHMENTS) {
            Toast.makeText(this, "附件超过 9 个，仅保存前 9 个", Toast.LENGTH_LONG).show()
        }
    }
}
