package com.personalcircle.offline.ui

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.personalcircle.offline.R
import com.personalcircle.offline.data.AppDatabase
import com.personalcircle.offline.data.ArchiveManager
import com.personalcircle.offline.data.ImportMode
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.databinding.ActivitySearchSettingsBinding
import com.personalcircle.offline.sync.SyncSettingsStore
import kotlinx.coroutines.launch
import java.util.Calendar

class SearchSettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySearchSettingsBinding
    private lateinit var archive: ArchiveManager
    private var type = "ALL"
    private var dateRange: LongRange? = null
    private var pendingImport: android.net.Uri? = null

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) exportArchive(uri)
    }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) chooseImportMode(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.statusBarColor = Color.WHITE
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = true
        archive = ArchiveManager(this, AppDatabase.get(this), LocalStore(this))

        binding.searchInput.setText(intent.getStringExtra(RESULT_QUERY).orEmpty())
        type = intent.getStringExtra(RESULT_TYPE) ?: "ALL"
        val start = intent.getLongExtra(RESULT_START, -1L)
        val end = intent.getLongExtra(RESULT_END, -1L)
        dateRange = if (start >= 0 && end >= start) start..end else null
        updateDateButton()
        setupFilters()
        binding.backButton.setOnClickListener { finish() }
        binding.applyButton.setOnClickListener { applyAndClose() }
        binding.searchInput.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) applyAndClose()
            action == EditorInfo.IME_ACTION_SEARCH
        }
        binding.dateButton.setOnClickListener { chooseDateRange() }
        binding.clearFiltersButton.setOnClickListener {
            binding.searchInput.setText("")
            type = "ALL"
            dateRange = null
            selectTypeButton()
            updateDateButton()
            applyAndClose()
        }
        binding.syncButton.setOnClickListener { startActivity(Intent(this, SyncSettingsActivity::class.java)) }
        binding.exportButton.setOnClickListener {
            exportLauncher.launch("personal-circle-${System.currentTimeMillis()}.pca")
        }
        binding.importButton.setOnClickListener { importLauncher.launch(arrayOf("*/*")) }
        binding.aboutButton.setOnClickListener { showAbout() }
    }

    override fun onResume() {
        super.onResume()
        refreshSyncStatus()
    }

    private fun setupFilters() {
        val filters = mapOf(
            binding.filterAll to "ALL",
            binding.filterImages to "IMAGE",
            binding.filterVideos to "VIDEO",
            binding.filterAudio to "AUDIO",
            binding.filterFiles to "FILE",
            binding.filterLinks to "LINK"
        )
        filters.forEach { (button, value) -> button.setOnClickListener { type = value; selectTypeButton() } }
        selectTypeButton()
    }

    private fun selectTypeButton() {
        val selected = mapOf(
            "ALL" to binding.filterAll,
            "IMAGE" to binding.filterImages,
            "VIDEO" to binding.filterVideos,
            "AUDIO" to binding.filterAudio,
            "FILE" to binding.filterFiles,
            "LINK" to binding.filterLinks
        )[type] ?: binding.filterAll
        listOf(binding.filterAll, binding.filterImages, binding.filterVideos, binding.filterAudio, binding.filterFiles, binding.filterLinks)
            .forEach { styleFilter(it, it == selected) }
    }

    private fun styleFilter(button: Button, selected: Boolean) {
        button.setTextColor(ContextCompat.getColor(this, if (selected) R.color.teal_dark else R.color.text_secondary))
        button.paint.isFakeBoldText = selected
    }

    private fun resultIntent() = Intent().apply {
        putExtra(RESULT_QUERY, binding.searchInput.text.toString().trim())
        putExtra(RESULT_TYPE, type)
        dateRange?.let {
            putExtra(RESULT_START, it.first)
            putExtra(RESULT_END, it.last)
        }
    }

    private fun applyAndClose() {
        setResult(RESULT_OK, resultIntent())
        finish()
    }

    private fun chooseDateRange() {
        val calendar = Calendar.getInstance()
        DatePickerDialog(this, { _, year, month, day ->
            val from = Calendar.getInstance().apply {
                set(year, month, day, 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
            DatePickerDialog(this, { _, endYear, endMonth, endDay ->
                val to = Calendar.getInstance().apply {
                    set(endYear, endMonth, endDay, 23, 59, 59)
                    set(Calendar.MILLISECOND, 999)
                }
                if (to.timeInMillis < from.timeInMillis) {
                    toast("结束日期不能早于开始日期")
                } else {
                    dateRange = from.timeInMillis..to.timeInMillis
                    updateDateButton()
                }
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).apply {
                setTitle("选择结束日期")
            }.show()
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).apply {
            setTitle("选择开始日期")
        }.show()
    }

    private fun updateDateButton() {
        binding.dateButton.text = dateRange?.let {
            "${android.text.format.DateFormat.format("yyyy-MM-dd", it.first)} 至 ${android.text.format.DateFormat.format("MM-dd", it.last)}"
        } ?: "按日期筛选"
    }

    private fun refreshSyncStatus() {
        runCatching {
            val store = SyncSettingsStore(this)
            val config = store.get()
            buildString {
                append(if (config.isConfigured()) "已配置：${config.username}" else "尚未配置 WebDAV")
                append('\n')
                append(if (config.wifiAutoSync) "Wi-Fi 自动同步已开启" else "Wi-Fi 自动同步已关闭")
                append('\n')
                append(store.lastMessage())
            }
        }.onSuccess { binding.syncStatusText.text = it }
            .onFailure { binding.syncStatusText.text = "本机加密存储暂不可用，请稍后重试或检查系统安全设置" }
    }

    private fun exportArchive(uri: android.net.Uri) {
        lifecycleScope.launch {
            runCatching { archive.export(uri) }
                .onSuccess { toast("存档导出成功，共 $it 条动态") }
                .onFailure { toast(it.message ?: "导出失败") }
        }
    }

    private fun chooseImportMode(uri: android.net.Uri) {
        AlertDialog.Builder(this)
            .setTitle("导入 .pca 存档")
            .setItems(arrayOf("追加导入（推荐）", "清空后完整恢复")) { _, which ->
                pendingImport = uri
                if (which == 0) {
                    runImport(ImportMode.MERGE)
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("确认完整恢复")
                        .setMessage("将永久替换当前本地动态、评论和附件。建议先导出当前存档。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认替换") { _, _ -> runImport(ImportMode.REPLACE) }
                        .show()
                }
            }.show()
    }

    private fun runImport(mode: ImportMode) {
        val uri = pendingImport ?: return
        lifecycleScope.launch {
            runCatching { archive.import(uri, mode) }
                .onSuccess {
                    setResult(RESULT_OK, resultIntent())
                    toast("导入成功，共 $it 条动态")
                }
                .onFailure { toast(it.message ?: "导入失败") }
        }
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("个人圈 1.1")
            .setMessage(
                "本地优先的个人朋友圈：文字、照片、视频、音频、文档、链接、点赞、评论、收藏和检索均保存在本机。\n\n" +
                    "其他 App 可通过系统分享面板发送到个人圈；音乐动态保存原链接，点击后交回原音乐 App 打开。\n\n" +
                    "只有配置坚果云后才会进行 WebDAV 网络请求。Wi-Fi 自动同步由系统调度，移动网络默认先确认。无账号体系、广告、统计或云端数据库。"
            ).setPositiveButton("知道了", null).show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    companion object {
        const val RESULT_QUERY = "query"
        const val RESULT_TYPE = "type"
        const val RESULT_START = "date_start"
        const val RESULT_END = "date_end"
    }
}
