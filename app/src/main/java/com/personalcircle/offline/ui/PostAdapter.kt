package com.personalcircle.offline.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.personalcircle.offline.R
import com.personalcircle.offline.data.CommentEntity
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.data.PostEntity
import com.personalcircle.offline.data.PostWithContent
import com.personalcircle.offline.databinding.ItemPostBinding
import com.personalcircle.offline.util.ExternalOpener
import com.personalcircle.offline.util.LinkUtils
import com.personalcircle.offline.util.ThumbnailLoader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PostAdapter(
    private val store: LocalStore,
    private val onLike: (PostEntity) -> Unit,
    private val onFavorite: (PostEntity) -> Unit,
    private val onComment: (PostEntity) -> Unit,
    private val onDelete: (PostEntity) -> Unit,
    private val onPin: (PostEntity) -> Unit,
    private val onDeleteComment: (CommentEntity) -> Unit
) : ListAdapter<PostWithContent, PostAdapter.PostViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PostViewHolder {
        return PostViewHolder(ItemPostBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: PostViewHolder, position: Int) = holder.bind(getItem(position))

    inner class PostViewHolder(private val binding: ItemPostBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(content: PostWithContent) {
            val post = content.post
            val context = binding.root.context
            binding.pinnedLabel.isVisible = post.pinned
            binding.postText.isVisible = post.text.isNotBlank()
            binding.postText.text = post.text
            binding.timeText.text = buildString {
                append(formatTime(post.createdAt))
                if (post.location.isNotBlank()) append(" · ${post.location}")
            }
            binding.likeButton.text = if (post.liked) "已赞" else "赞"
            binding.favoriteButton.text = if (post.favorite) "已收藏" else "收藏"

            binding.linkCard.isVisible = post.linkUrl.isNotBlank()
            if (post.linkUrl.isNotBlank()) {
                binding.linkTitle.text = post.linkTitle.ifBlank { LinkUtils.displayHost(post.linkUrl) }
                binding.linkHost.text = LinkUtils.displayHost(post.linkUrl)
                binding.linkCard.setOnClickListener {
                    ExternalOpener.openLink(binding.root.context as MainActivity, post.linkUrl, post.sourcePackage)
                }
                binding.root.setOnClickListener {
                    ExternalOpener.openLink(binding.root.context as MainActivity, post.linkUrl, post.sourcePackage)
                }
            } else {
                binding.root.setOnClickListener(null)
            }

            binding.mediaGrid.removeAllViews()
            content.media.sortedBy { it.sortOrder }.forEach { media ->
                val cell = LayoutInflater.from(context).inflate(R.layout.item_media_cell, binding.mediaGrid, false)
                val image = cell.findViewById<ImageView>(R.id.mediaImage)
                val badge = cell.findViewById<TextView>(R.id.mediaBadge)
                val name = cell.findViewById<TextView>(R.id.mediaName)
                name.text = media.originalName
                name.isVisible = media.kind != "IMAGE"
                when (media.kind) {
                    "IMAGE" -> {
                        badge.text = ""
                        ThumbnailLoader.load(store.mediaFile(media.fileName), false, image)
                    }
                    "VIDEO" -> {
                        badge.text = "▶"
                        ThumbnailLoader.load(store.mediaFile(media.fileName), true, image)
                    }
                    "AUDIO" -> {
                        badge.text = "♪"
                        badge.setTextColor(context.getColor(R.color.teal_primary))
                    }
                    else -> {
                        badge.text = "▤"
                        badge.setTextColor(context.getColor(R.color.teal_primary))
                    }
                }
                cell.setOnClickListener {
                    ExternalOpener.openMedia(binding.root.context as MainActivity, store, media)
                }
                binding.mediaGrid.addView(cell)
            }
            binding.mediaGrid.isVisible = content.media.isNotEmpty()

            binding.likeButton.setOnClickListener { onLike(post) }
            binding.favoriteButton.setOnClickListener { onFavorite(post) }
            binding.commentButton.setOnClickListener { onComment(post) }
            binding.moreButton.setOnClickListener { showPostMenu(post) }
            binding.root.setOnLongClickListener {
                showPostMenu(post)
                true
            }

            binding.commentsLayout.removeAllViews()
            binding.commentsLayout.isVisible = content.comments.isNotEmpty()
            content.comments.sortedBy { it.createdAt }.forEach { comment ->
                val view = TextView(context).apply {
                    text = "我：${comment.text}"
                    setTextColor(context.getColor(R.color.text_primary))
                    textSize = 13f
                    setPadding(2, 3, 2, 3)
                    setOnLongClickListener {
                        onDeleteComment(comment)
                        true
                    }
                }
                binding.commentsLayout.addView(view)
            }
        }

        private fun showPostMenu(post: PostEntity) {
            val popup = PopupMenu(binding.root.context, binding.moreButton)
            popup.menu.add(if (post.pinned) "取消置顶" else "置顶动态")
            popup.menu.add("删除动态")
            popup.setOnMenuItemClickListener { item ->
                if (item.title == "删除动态") onDelete(post) else onPin(post)
                true
            }
            popup.show()
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<PostWithContent>() {
        override fun areItemsTheSame(oldItem: PostWithContent, newItem: PostWithContent) = oldItem.post.id == newItem.post.id
        override fun areContentsTheSame(oldItem: PostWithContent, newItem: PostWithContent) = oldItem == newItem
    }

    companion object {
        fun formatTime(timestamp: Long): String {
            val sameYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) ==
                java.util.Calendar.getInstance().apply { timeInMillis = timestamp }.get(java.util.Calendar.YEAR)
            val pattern = if (sameYear) "MM-dd HH:mm" else "yyyy-MM-dd HH:mm"
            return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))
        }
    }
}
