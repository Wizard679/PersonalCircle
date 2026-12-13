package com.personalcircle.offline.ui

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.personalcircle.offline.R
import com.personalcircle.offline.data.AppDatabase
import com.personalcircle.offline.data.ArchiveManager
import com.personalcircle.offline.data.CommentEntity
import com.personalcircle.offline.data.ImportMode
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.data.PostEntity
import com.personalcircle.offline.data.SearchFilter
import com.personalcircle.offline.databinding.ActivityMainBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: PostAdapter
    private val store by lazy { LocalStore(this) }
    private val archive by lazy { ArchiveManager(this, AppDatabase.get(this), store) }
    private var refreshJob: Job? = null
    private var query = ""
    private var kind = "ALL"
    private var favoritesOnly = false
    private var startAt = 0L
    private var endAt = Long.MAX_VALUE
    private var pendingImportMode = ImportMode.MERGE

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        lifecycleScope.launch {
            binding.progress.isVisible = true
            runCatching { archive.export(uri) }
                .onSuccess { Toast.makeText(this@MainActivity, "已导出 $it 条动态及全部附件", Toast.LENGTH_LONG).show() }
                .onFailure { Toast.makeText(this@MainActivity, "导出失败：${it.message}", Toast.LENGTH_LONG).show() }
            binding.progress.isVisible = false
        }
    }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        lifecycleScope.launch {
            binding.progress.isVisible = true
            runCatching { archive.import(uri, pendingImportMode) }
                .onSuccess {
                    Toast.makeText(this@MainActivity, "已导入 $it 条动态", Toast.LENGTH_LONG).show()
                    refresh()
                }
                .onFailure { Toast.makeText(this@MainActivity, "导入失败：${it.message}", Toast.LENGTH_LONG).show() }
            binding.progress.isVisible = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        adapter = PostAdapter(
            store = store,
            onLike = { post -> updatePost(post) { store.toggleLike(it) } },
            onFavorite = { post -> updatePost(post) { store.toggleFavorite(it) } },
            onComment = { showCommentDialog(it) },
            onDelete = { confirmDelete(it) },
            onPin = { post -> updatePost(post) { store.togglePinned(it) } },
            onDeleteComment = { confirmDeleteComment(it) }
        )
        binding.postList.layoutManager = LinearLayoutManager(this)
        binding.postList.adapter = adapter
        binding.postList.setHasFixedSize(false)

        binding.addButton.setOnClickListener { startActivity(Intent(this, ComposerActivity::class.java)) }
        binding.addButton.setOnLongClickListener {
            startActivity(Intent(this, ComposerActivity::class.java))
            true
        }
        binding.searchButton.setOnClickListener {
            binding.searchInput.requestFocus()
            getSystemService(InputMethodManager::class.java)?.showSoftInput(binding.searchInput, InputMethodManager.SHOW_IMPLICIT)
        }
        binding.searchInput.doAfterTextChanged {
            query = it?.toString().orEmpty()
            refresh()
        }
        binding.menuButton.setOnClickListener { showMainMenu() }
        setupFilterButtons()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized) refresh()
    }

    private fun setupFilterButtons() {
        val mapping = mapOf(
            binding.filterAll to "ALL",
            binding.filterImages to "IMAGE",
            binding.filterVideos to "VIDEO",
            binding.filterAudio to "AUDIO",
            binding.filterFiles to "FILE",
            binding.filterLinks to "LINK"
        )
        mapping.forEach { (button, filter) ->
            button.setOnClickListener {
                kind = filter
                if (filter == "ALL") favoritesOnly = false
                updateFilterButtons()
                refresh()
            }
        }
        binding.filterFavorites.setOnClickListener {
            favoritesOnly = !favoritesOnly
            updateFilterButtons()
            refresh()
        }
        binding.dateFilter.setOnClickListener { showDateFilter() }
        updateFilterButtons()
    }

    private fun updateFilterButtons() {
        val selectedColor = getColor(R.color.white)
        val normalColor = getColor(R.color.teal_dark)
        mapOf(
            binding.filterAll to "ALL", binding.filterImages to "IMAGE", binding.filterVideos to "VIDEO",
            binding.filterAudio to "AUDIO", binding.filterFiles to "FILE", binding.filterLinks to "LINK"
        ).forEach { (button, value) ->
            button.isSelected = kind == value
            button.setTextColor(if (kind == value) selectedColor else normalColor)
        }
        binding.filterFavorites.isSelected = favoritesOnly
        binding.filterFavorites.setTextColor(if (favoritesOnly) selectedColor else normalColor)
        binding.dateFilter.isSelected = startAt != 0L || endAt != Long.MAX_VALUE
        binding.dateFilter.setTextColor(if (binding.dateFilter.isSelected) selectedColor else normalColor)
    }

    private fun refresh() {
        if (!::binding.isInitialized) return
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            val filter = SearchFilter(query, kind, favoritesOnly, startAt, endAt)
            val items = store.search(filter)
            adapter.submitList(items) {
                binding.emptyView.isVisible = items.isEmpty()
                binding.emptyView.text = if (items.isNotEmpty() || (query.isBlank() && kind == "ALL" && !favoritesOnly && startAt == 0L && endAt == Long.MAX_VALUE)) {
                    getString(R.string.empty_timeline)
                } else {
                    "没有匹配的动态\n可尝试更换关键词、分类或时间范围"
                }
            }
            binding.coverHeader.isVisible = query.isBlank() && kind == "ALL" && !favoritesOnly && startAt == 0L && endAt == Long.MAX_VALUE
        }
    }

    private fun updatePost(post: PostEntity, action: suspend (PostEntity) -> Unit) {
        lifecycleScope.launch {
            action(post)
            refresh()
        }
    }

    private fun showCommentDialog(post: PostEntity) {
        val input = EditText(this).apply {
            hint = "写下一条本地评论"
            minLines = 2
            setPadding(36, 24, 36, 12)
        }
        AlertDialog.Builder(this)
            .setTitle("评论")
            .setView(input)
            .setPositiveButton("保存") { _, _ ->
                lifecycleScope.launch {
                    store.addComment(post.id, input.text.toString())
                    refresh()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDelete(post: PostEntity) {
        AlertDialog.Builder(this)
            .setTitle("删除这条动态？")
            .setMessage("正文、评论和本地附件都会被删除，此操作无法撤销。")
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch {
                    store.deletePost(post.id)
                    refresh()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDeleteComment(comment: CommentEntity) {
        AlertDialog.Builder(this)
            .setMessage("删除评论“${comment.text}”？")
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch { store.deleteComment(comment.id); refresh() }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showMainMenu() {
        PopupMenu(this, binding.menuButton).apply {
            menu.add("导出完整存档（.pca）")
            menu.add("合并导入存档")
            menu.add("清空并恢复存档")
            menu.add("功能与隐私说明")
            setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    "导出完整存档（.pca）" -> launchExport()
                    "合并导入存档" -> launchImport(ImportMode.MERGE)
                    "清空并恢复存档" -> confirmReplaceImport()
                    else -> showAbout()
                }
                true
            }
            show()
        }
    }

    private fun launchExport() {
        val date = SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date())
        exportLauncher.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "个人圈存档-$date.pca")
        })
    }

    private fun launchImport(mode: ImportMode) {
        pendingImportMode = mode
        importLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/octet-stream"))
        })
    }

    private fun confirmReplaceImport() {
        AlertDialog.Builder(this)
            .setTitle("清空并恢复存档？")
            .setMessage("当前个人圈会被存档内容替换。建议先导出当前存档。此操作无法撤销。")
            .setPositiveButton("选择存档") { _, _ -> launchImport(ImportMode.REPLACE) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showDateFilter() {
        val options = arrayOf("全部时间", "最近 7 天", "最近 30 天", "今年", "自定义日期范围")
        AlertDialog.Builder(this).setTitle("按发布时间筛选").setItems(options) { _, which ->
            val now = System.currentTimeMillis()
            when (which) {
                0 -> { startAt = 0; endAt = Long.MAX_VALUE }
                1 -> { startAt = now - 7L * 86400000L; endAt = Long.MAX_VALUE }
                2 -> { startAt = now - 30L * 86400000L; endAt = Long.MAX_VALUE }
                3 -> {
                    startAt = Calendar.getInstance().apply { set(Calendar.DAY_OF_YEAR, 1); setStartOfDay() }.timeInMillis
                    endAt = Long.MAX_VALUE
                }
                4 -> { pickCustomStart(); return@setItems }
            }
            updateFilterButtons()
            refresh()
        }.show()
    }

    private fun pickCustomStart() {
        val calendar = Calendar.getInstance()
        DatePickerDialog(this, { _, year, month, day ->
            val start = Calendar.getInstance().apply { set(year, month, day); setStartOfDay() }
            DatePickerDialog(this, { _, endYear, endMonth, endDay ->
                val end = Calendar.getInstance().apply {
                    set(endYear, endMonth, endDay, 23, 59, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                startAt = minOf(start.timeInMillis, end.timeInMillis)
                endAt = maxOf(start.timeInMillis, end.timeInMillis)
                updateFilterButtons()
                refresh()
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).apply {
                setTitle("选择结束日期")
            }.show()
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).apply {
            setTitle("选择开始日期")
        }.show()
    }

    private fun Calendar.setStartOfDay() {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("个人圈 1.0.0")
            .setMessage("单机离线朋友圈式记录工具。\n\n支持文字、照片、视频、音频、文档、链接、点赞、评论、收藏、置顶、联合检索、日期筛选和完整存档。\n\n应用不申请联网权限，不读取通讯录、定位或系统相册。只有通过系统选择器或分享入口主动交给个人圈的内容才会被保存。\n\n好友、可见分组和云同步不适用于单机使用。")
            .setPositiveButton("知道了", null)
            .show()
    }
}
