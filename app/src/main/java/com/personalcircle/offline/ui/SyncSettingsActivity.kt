package com.personalcircle.offline.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.personalcircle.offline.databinding.ActivitySyncSettingsBinding
import com.personalcircle.offline.sync.NetworkStatus
import com.personalcircle.offline.sync.SyncEngine
import com.personalcircle.offline.sync.SyncResult
import com.personalcircle.offline.sync.SyncScheduler
import com.personalcircle.offline.sync.SyncSettingsStore
import com.personalcircle.offline.sync.WebDavClient
import com.personalcircle.offline.sync.WebDavConfig
import kotlinx.coroutines.launch

class SyncSettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySyncSettingsBinding
    private lateinit var settings: SyncSettingsStore
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySyncSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.statusBarColor = Color.WHITE
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = true
        settings = SyncSettingsStore(this)
        loadSettings()

        binding.backButton.setOnClickListener { finish() }
        binding.saveButton.setOnClickListener { saveSettings() }
        binding.testButton.setOnClickListener { testConnection() }
        binding.smartSyncButton.setOnClickListener { withSavedConfig { config -> guardNetwork(config) { runSync("智能同步") { SyncEngine(this).smartSync() } } } }
        binding.uploadButton.setOnClickListener {
            withSavedConfig { config ->
                AlertDialog.Builder(this)
                    .setTitle("上传并覆盖云端？")
                    .setMessage("将用本机当前完整存档替换坚果云中的 personal-circle.pca。若另一台设备有未下载的修改，会随云端旧存档一起被替换。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("继续上传") { _, _ -> guardNetwork(config) { runSync("上传") { SyncEngine(this).uploadNow() } } }
                    .show()
            }
        }
        binding.downloadButton.setOnClickListener {
            withSavedConfig { config ->
                AlertDialog.Builder(this)
                    .setTitle("下载并完整恢复？")
                    .setMessage("将永久替换本机当前动态、评论和附件。建议先导出当前 .pca 存档，或选择上传本地。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("继续恢复") { _, _ -> guardNetwork(config) { runSync("下载恢复") { SyncEngine(this).downloadNow() } } }
                    .show()
            }
        }
        binding.clearButton.setOnClickListener { confirmClear() }
    }

    private fun loadSettings() {
        runCatching {
            val config = settings.get()
            binding.serverInput.setText(config.endpoint)
            binding.accountInput.setText(config.username)
            binding.passwordInput.setText(config.password)
            binding.autoSyncSwitch.isChecked = config.wifiAutoSync
            binding.cellularSwitch.isChecked = config.allowMobileManual
            settings.lastMessage()
        }.onSuccess { binding.statusText.text = it }
            .onFailure { binding.statusText.text = "本机加密存储暂不可用，请检查系统安全设置后重试" }
    }

    private fun formConfig(): WebDavConfig {
        val config = WebDavConfig(
            endpoint = binding.serverInput.text.toString(),
            username = binding.accountInput.text.toString(),
            password = binding.passwordInput.text.toString(),
            wifiAutoSync = binding.autoSyncSwitch.isChecked,
            allowMobileManual = binding.cellularSwitch.isChecked
        )
        require(config.isConfigured()) { "请填写账号和第三方应用密码" }
        return config
    }

    private fun saveSettings() {
        runCatching { formConfig() }
            .onSuccess { config ->
                settings.save(config)
                if (config.wifiAutoSync) {
                    SyncScheduler.ensureScheduled(this)
                    SyncScheduler.requestNow(this)
                } else {
                    SyncScheduler.cancel(this)
                }
                binding.statusText.text = "设置已加密保存。云端目录：PersonalCircle/personal-circle.pca"
                toast("同步设置已保存")
            }
            .onFailure { toast(it.message ?: "设置不完整") }
    }

    private fun testConnection() {
        val config = runCatching { formConfig() }.getOrElse {
            toast(it.message ?: "设置不完整")
            return
        }
        guardNetwork(config) {
            setBusy(true, "正在测试 WebDAV 连接…")
            lifecycleScope.launch {
                runCatching { WebDavClient(config).probe() }
                    .onSuccess { binding.statusText.text = "连接成功：坚果云 WebDAV 根目录可访问。" }
                    .onFailure { binding.statusText.text = it.message ?: "连接失败" }
                setBusy(false)
            }
        }
    }

    private fun withSavedConfig(block: (WebDavConfig) -> Unit) {
        val config = settings.get()
        if (!config.isConfigured()) {
            toast("请先填写并保存同步设置")
        } else {
            block(config)
        }
    }

    private fun guardNetwork(config: WebDavConfig, action: () -> Unit) {
        if (NetworkStatus.isCellular(this) && !config.allowMobileManual) {
            AlertDialog.Builder(this)
                .setTitle("当前使用移动网络")
                .setMessage("同步会消耗移动流量，尤其是照片、视频和完整存档。仅在本次手动继续，不会开启流量自动同步。")
                .setNegativeButton("取消", null)
                .setPositiveButton("本次继续") { _, _ -> action() }
                .show()
        } else {
            action()
        }
    }

    private fun runSync(label: String, operation: suspend () -> SyncResult) {
        setBusy(true, "正在$label，请不要关闭页面…")
        lifecycleScope.launch {
            runCatching { operation() }
                .onSuccess { binding.statusText.text = it.message }
                .onFailure {
                    val message = it.message ?: "${label}失败"
                    settings.markFailure(message)
                    binding.statusText.text = message
                }
            setBusy(false)
        }
    }

    private fun setBusy(value: Boolean, message: String? = null) {
        busy = value
        binding.syncProgress.visibility = if (value) View.VISIBLE else View.GONE
        listOf(binding.saveButton, binding.testButton, binding.smartSyncButton, binding.uploadButton, binding.downloadButton, binding.clearButton)
            .forEach { it.isEnabled = !value }
        message?.let { binding.statusText.text = it }
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle("清除本机同步设置？")
            .setMessage("会删除本机加密保存的账号、应用密码和同步状态，不会删除坚果云文件或本地动态。")
            .setNegativeButton("取消", null)
            .setPositiveButton("清除") { _, _ ->
                settings.clear()
                SyncScheduler.cancel(this)
                binding.accountInput.setText("")
                binding.passwordInput.setText("")
                binding.autoSyncSwitch.isChecked = false
                binding.cellularSwitch.isChecked = false
                binding.statusText.text = "本机凭据与同步状态已清除"
            }.show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
