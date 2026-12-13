package com.personalcircle.offline.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.personalcircle.offline.data.MediaEntity
import com.personalcircle.offline.data.PostWithContent
import com.personalcircle.offline.databinding.ItemPostBinding
import com.personalcircle.offline.util.LinkUtils
import com.personalcircle.offline.util.ThumbnailLoader
import com.personalcircle.offline.util.TimeUtils

class PostAdapter(
    private val onActions: (PostWithContent) -> Unit,
    private val onShowMedia: (PostWithContent) -> Unit,
    private val onOpenAttachment: (MediaEntity) -> Unit,
    private val onOpenLink: (PostWithContent) -> Unit,
    private val onOpenLocation: (String) -> Unit
) : ListAdapter<PostWithContent, PostAdapter.PostViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = PostViewHolder(
        ItemPostBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: PostViewHolder, position: Int) = holder.bind(getItem(position))

    inner class PostViewHolder(private val binding: ItemPostBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(content: PostWithContent) {
            val post = content.post
            val context = binding.root.context
            binding.postText.text = post.text
            binding.postText.visibility = if (post.text.isBlank()) View.GONE else View.VISIBLE
            binding.dateText.text = TimeUtils.format(post.createdAt)
            binding.pinnedText.visibility = if (post.pinned) View.VISIBLE else View.GONE
            binding.sourceText.text = if (post.sourcePackage.isBlank()) "" else "来自 ${post.sourcePackage.substringAfterLast('.')}"
            binding.sourceText.visibility = if (post.sourcePackage.isBlank()) View.GONE else View.VISIBLE
            binding.locationText.text = "⌖ ${post.location}"
            binding.locationText.visibility = if (post.location.isBlank()) View.GONE else View.VISIBLE
            binding.locationText.setOnClickListener { onOpenLocation(post.location) }
            binding.linkChip.visibility = if (post.linkUrl.isBlank()) View.GONE else View.VISIBLE
            binding.linkTitle.text = post.linkTitle.ifBlank { LinkUtils.displayHost(post.linkUrl) }
            binding.linkChip.setOnClickListener { onOpenLink(content) }
            binding.actionsButton.setOnClickListener { onActions(content) }
            binding.interactionPreview.setOnClickListener { onActions(content) }

            binding.mediaGrid.removeAllViews()
            content.media.forEach { media ->
                if (media.kind == "IMAGE" || media.kind == "VIDEO") {
                    val size = dp(if (content.media.size == 1) 172 else 92)
                    binding.mediaGrid.addView(ImageView(context).apply {
                        layoutParams = GridLayout.LayoutParams().apply {
                            width = size
                            height = size
                            rightMargin = dp(5)
                            bottomMargin = dp(5)
                        }
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setBackgroundColor(Color.parseColor("#ECECEC"))
                        ThumbnailLoader.load(java.io.File(context.filesDir, "media/${media.fileName}"), media.kind == "VIDEO", this)
                        contentDescription = media.originalName
                        setOnClickListener { if (media.kind == "IMAGE") onShowMedia(content) else onOpenAttachment(media) }
                    })
                } else {
                    binding.mediaGrid.addView(TextView(context).apply {
                        layoutParams = GridLayout.LayoutParams().apply {
                            width = dp(92)
                            height = dp(92)
                            rightMargin = dp(5)
                            bottomMargin = dp(5)
                        }
                        text = when (media.kind) {
                            "VIDEO" -> "▶\n视频"
                            "AUDIO" -> "♫\n音频"
                            else -> "▤\n文档"
                        }
                        gravity = android.view.Gravity.CENTER
                        textSize = 14f
                        setTextColor(Color.parseColor("#576B95"))
                        setBackgroundColor(Color.parseColor("#F0F0F0"))
                        contentDescription = media.originalName
                        setOnClickListener { onOpenAttachment(media) }
                    })
                }
            }

            val interaction = buildString {
                if (post.liked) append("♥ 我")
                if (content.comments.isNotEmpty()) {
                    if (isNotEmpty()) append('\n')
                    content.comments.forEach { comment ->
                        append("我：").append(comment.text)
                        if (comment != content.comments.last()) append('\n')
                    }
                }
            }
            binding.interactionPreview.text = interaction
            binding.interactionPreview.visibility = if (interaction.isBlank()) View.GONE else View.VISIBLE
        }

        private fun dp(value: Int): Int = (value * binding.root.resources.displayMetrics.density).toInt()
    }

    private object Diff : DiffUtil.ItemCallback<PostWithContent>() {
        override fun areItemsTheSame(oldItem: PostWithContent, newItem: PostWithContent) = oldItem.post.id == newItem.post.id
        override fun areContentsTheSame(oldItem: PostWithContent, newItem: PostWithContent) = oldItem == newItem
    }
}
