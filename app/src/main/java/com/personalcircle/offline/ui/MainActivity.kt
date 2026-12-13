package com.personalcircle.offline.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.personalcircle.offline.R
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.data.MediaEntity
import com.personalcircle.offline.data.PostWithContent
import com.personalcircle.offline.databinding.ActivityMainBinding
import com.personalcircle.offline.sync.SyncScheduler
import com.personalcircle.offline.util.TimeUtils
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var store: LocalStore
    private lateinit var postAdapter: PostAdapter
    private var query = ""
    private var type = "ALL"
    private var dateRange: LongRange? = null
    private var pullDistance = 0f
    private var lastTouchY = 0f
    private var trackingCoverGesture = false
    private val hideHint = Runnable { binding.gestureHint.visibility = View.GONE }

    private val searchLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) {
            it.data?.let { data ->
                query = data.getStringExtra(SearchSettingsActivity.RESULT_QUERY).orEmpty()
                type = data.getStringExtra(SearchSettingsActivity.RESULT_TYPE) ?: "ALL"
                val start = data.getLongExtra(SearchSettingsActivity.RESULT_START, -1L)
                val end = data.getLongExtra(SearchSettingsActivity.RESULT_END, -1L)
                dateRange = if (start >= 0 && end >= start) start..end else null
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = LocalStore(this)
        setupTimeline()
        binding.addButton.setOnClickListener { startActivity(Intent(this, ComposerActivity::class.java)) }
        binding.searchButton.setOnClickListener { openSearchSettings() }
        binding.backToTimeline.setOnClickListener { binding.postList.smoothScrollToPosition(0) }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.postList.computeVerticalScrollOffset() > dp(70)) {
                    binding.postList.smoothScrollToPosition(0)
                } else {
                    finish()
                }
            }
        })
        loadTimeline()
    }

    override fun onResume() {
        super.onResume()
        window.statusBarColor = Color.rgb(48, 54, 60)
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        if (::store.isInitialized) {
            SyncScheduler.ensureScheduled(this)
            SyncScheduler.requestNow(this)
            loadTimeline()
        }
    }

    private fun setupTimeline() {
        postAdapter = PostAdapter(
            onActions = ::showPostActions,
            onShowMedia = ::showMedia,
            onOpenAttachment = ::openAttachment,
            onOpenLink = { openLink(it.post.linkUrl, it.post.sourcePackage) },
            onOpenLocation = ::openLocation
        )
        val coverAdapter = CoverAdapter(coverTouchListener)
        binding.postList.layoutManager = LinearLayoutManager(this)
        binding.postList.adapter = ConcatAdapter(coverAdapter, postAdapter)
        binding.postList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateTopBar(recyclerView.computeVerticalScrollOffset())
            }
        })
        updateTopBar(0)
    }

    private fun updateTopBar(offset: Int) {
        val fraction = (offset / dp(150).toFloat()).coerceIn(0f, 1f)
        binding.topBar.setBackgroundColor(ColorUtils.setAlphaComponent(Color.WHITE, (fraction * 250).toInt()))
        val contentColor = ColorUtils.blendARGB(Color.WHITE, ContextCompat.getColor(this, R.color.text_primary), fraction)
        binding.titleText.setTextColor(contentColor)
        listOf(binding.searchButton, binding.addButton, binding.backToTimeline).forEach {
            ImageViewCompat.setImageTintList(it, android.content.res.ColorStateList.valueOf(contentColor))
        }
        val deepInTimeline = offset > dp(110)
        binding.backToTimeline.visibility = if (deepInTimeline || hasActiveFilters()) View.VISIBLE else View.GONE
        binding.titleText.text = when {
            hasActiveFilters() -> "搜索结果"
            deepInTimeline -> "朋友圈"
            else -> "个人圈"
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private val coverTouchListener = View.OnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (binding.postList.canScrollVertically(-1)) return@OnTouchListener false
                trackingCoverGesture = true
                pullDistance = 0f
                lastTouchY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!trackingCoverGesture) return@OnTouchListener false
                val delta = lastTouchY - event.y
                lastTouchY = event.y
                pullDistance = (pullDistance + delta).coerceAtLeast(0f)
                if (pullDistance > dp(4)) {
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    binding.timelineContainer.translationY = -(pullDistance * 0.22f).coerceAtMost(dp(72).toFloat())
                    binding.gestureHint.text = "再次上滑进入搜索与设置"
                    binding.gestureHint.visibility = View.VISIBLE
                } else {
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!trackingCoverGesture) return@OnTouchListener false
                trackingCoverGesture = false
                view.parent?.requestDisallowInterceptTouchEvent(false)
                val shouldOpen = event.actionMasked == MotionEvent.ACTION_UP && pullDistance > dp(42)
                resetCoverPull()
                if (shouldOpen) {
                    binding.gestureHint.visibility = View.GONE
                    openSearchSettings()
                } else {
                    showGestureHint("再次上滑进入搜索与设置")
                }
            }
        }
        false
    }

    private fun resetCoverPull() {
        binding.timelineContainer.animate().translationY(0f).setDuration(220).start()
        pullDistance = 0f
    }

    private fun showGestureHint(message: String) {
        binding.gestureHint.removeCallbacks(hideHint)
        binding.gestureHint.text = message
        binding.gestureHint.visibility = View.VISIBLE
        binding.gestureHint.postDelayed(hideHint, 1800)
    }

    private fun openSearchSettings() {
        resetCoverPull()
        searchLauncher.launch(Intent(this, SearchSettingsActivity::class.java).apply {
            putExtra(SearchSettingsActivity.RESULT_QUERY, query)
            putExtra(SearchSettingsActivity.RESULT_TYPE, type)
            dateRange?.let {
                putExtra(SearchSettingsActivity.RESULT_START, it.first)
                putExtra(SearchSettingsActivity.RESULT_END, it.last)
            }
        })
    }

    private fun loadTimeline() {
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            runCatching {
                store.search(com.personalcircle.offline.data.SearchFilter(
                    query = query,
                    kind = type,
                    startAt = dateRange?.first ?: 0L,
                    endAt = dateRange?.last ?: Long.MAX_VALUE
                ))
            }
                .onSuccess { posts ->
                    postAdapter.submitList(posts)
                    binding.emptyView.visibility = if (posts.isEmpty()) View.VISIBLE else View.GONE
                    binding.emptyView.text = if (hasActiveFilters()) "没有符合条件的动态\n可进入搜索与设置清除筛选" else getString(R.string.empty_timeline)
                    updateTopBar(binding.postList.computeVerticalScrollOffset())
                }
                .onFailure { toast(it.message ?: "读取失败") }
            binding.progress.visibility = View.GONE
        }
    }

    private fun hasActiveFilters() = query.isNotBlank() || type != "ALL" || dateRange != null

    private fun showPostActions(content: PostWithContent) {
        val post = content.post
        val labels = mutableListOf(
            if (post.liked) "取消赞" else "赞",
            "评论${if (content.comments.isNotEmpty()) "（${content.comments.size}）" else ""}",
            if (post.favorite) "取消收藏" else "收藏",
            if (post.pinned) "取消置顶" else "置顶",
            "分享",
            "删除"
        )
        val actions = mutableListOf<() -> Unit>(
            { update { store.toggleLike(post) } },
            { showComments(content) },
            { update { store.toggleFavorite(post) } },
            { update { store.togglePinned(post) } },
            { sharePost(content) },
            { confirmDelete(post.id) }
        )
        if (post.linkUrl.isNotBlank()) {
            labels.add(labels.size - 1, "打开原链接")
            actions.add(actions.size - 1) { openLink(post.linkUrl, post.sourcePackage) }
        }
        AlertDialog.Builder(this)
            .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showComments(content: PostWithContent) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        if (content.comments.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "还没有评论"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                setPadding(0, dp(12), 0, dp(12))
            })
        } else {
            content.comments.forEach { comment ->
                container.addView(TextView(this).apply {
                    text = "我：${comment.text}\n${TimeUtils.format(comment.createdAt)}"
                    textSize = 14f
                    setPadding(0, dp(10), 0, dp(10))
                    setOnLongClickListener {
                        AlertDialog.Builder(this@MainActivity)
                            .setMessage("删除这条评论？")
                            .setPositiveButton("删除") { _, _ -> update { store.deleteComment(comment.id) } }
                            .setNegativeButton("取消", null).show()
                        true
                    }
                })
            }
        }
        val input = EditText(this).apply {
            hint = "写评论…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 1
            maxLines = 4
        }
        container.addView(input)
        AlertDialog.Builder(this)
            .setTitle("评论")
            .setView(container)
            .setPositiveButton("发布") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) update { store.addComment(content.post.id, text) }
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun confirmDelete(postId: Long) {
        AlertDialog.Builder(this)
            .setTitle("删除动态")
            .setMessage("将同时删除这条动态的评论与本地附件，此操作不可撤销。坚果云已有存档不会被立即删除。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ -> update { store.deletePost(postId) } }
            .show()
    }

    private fun update(block: suspend () -> Unit) {
        lifecycleScope.launch {
            runCatching { block() }.onFailure { toast(it.message ?: "操作失败") }
            loadTimeline()
        }
    }

    private fun sharePost(content: PostWithContent) {
        val text = buildString {
            append(content.post.text.ifBlank { content.post.linkTitle })
            content.post.linkUrl.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
            if (content.media.isNotEmpty()) append("\n[个人圈附件：${content.media.joinToString { it.originalName }}]")
        }
        runCatching {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }, "分享这条动态"))
        }.onFailure { toast("没有可处理分享的应用") }
    }

    private fun showMedia(content: PostWithContent) {
        val scroll = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        content.media.forEach { media ->
            when (media.kind) {
                "IMAGE" -> container.addView(ImageView(this).apply {
                    layoutParams = ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(310)).apply {
                        bottomMargin = dp(12)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    adjustViewBounds = true
                    com.personalcircle.offline.util.ThumbnailLoader.load(store.mediaFile(media.fileName), false, this)
                    setOnClickListener { openAttachment(media) }
                    contentDescription = media.originalName
                })
                else -> container.addView(TextView(this).apply {
                    text = when (media.kind) {
                        "VIDEO" -> "▶ 播放视频\n${media.originalName}"
                        "AUDIO" -> "♫ 播放音频\n${media.originalName}"
                        else -> "▤ 打开文档\n${media.originalName}"
                    }
                    textSize = 16f
                    setPadding(dp(12), dp(22), dp(12), dp(22))
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.author_blue))
                    setOnClickListener { openAttachment(media) }
                })
            }
        }
        AlertDialog.Builder(this).setTitle("本地附件").setView(scroll).setPositiveButton("关闭", null).show()
    }

    private fun openAttachment(media: MediaEntity) {
        com.personalcircle.offline.util.ExternalOpener.openMedia(this, store, media)
    }

    private fun openLocation(location: String) {
        if (location.isBlank()) return
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(location)}")))
        }.onFailure { toast("没有可用的地图应用") }
    }

    private fun openLink(url: String, sourcePackage: String = "") {
        if (url.isBlank()) return
        com.personalcircle.offline.util.ExternalOpener.openLink(this, url, sourcePackage)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
