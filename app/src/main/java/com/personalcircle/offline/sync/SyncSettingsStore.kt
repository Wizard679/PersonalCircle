package com.personalcircle.offline.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Credentials live only in Android Keystore-backed preferences. */
class SyncSettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val secure: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            "webdav-credentials",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
    private val state = appContext.getSharedPreferences("webdav-sync-state", Context.MODE_PRIVATE)

    fun get(): WebDavConfig = WebDavConfig(
        endpoint = secure.getString(KEY_ENDPOINT, DEFAULT_ENDPOINT).orEmpty(),
        username = secure.getString(KEY_USERNAME, "").orEmpty(),
        password = secure.getString(KEY_PASSWORD, "").orEmpty(),
        wifiAutoSync = secure.getBoolean(KEY_WIFI_AUTO, true),
        allowMobileManual = secure.getBoolean(KEY_MOBILE_MANUAL, false)
    )

    fun save(config: WebDavConfig) {
        val endpoint = config.endpoint.trim()
        require(endpoint.startsWith("https://", ignoreCase = true)) { "WebDAV 地址必须使用 HTTPS" }
        require(config.username.isNotBlank()) { "请填写坚果云账号" }
        require(config.password.isNotBlank()) { "请填写坚果云应用密码" }
        secure.edit()
            .putString(KEY_ENDPOINT, endpoint.trimEnd('/') + "/")
            .putString(KEY_USERNAME, config.username.trim())
            .putString(KEY_PASSWORD, config.password)
            .putBoolean(KEY_WIFI_AUTO, config.wifiAutoSync)
            .putBoolean(KEY_MOBILE_MANUAL, config.allowMobileManual)
            .apply()
    }

    fun lastLocalHash(): String = state.getString(KEY_LAST_LOCAL_HASH, "").orEmpty()
    fun lastRemoteSignature(): String = state.getString(KEY_LAST_REMOTE, "").orEmpty()
    fun lastMessage(): String = state.getString(KEY_LAST_MESSAGE, "尚未同步").orEmpty()
    fun lastSyncAt(): Long = state.getLong(KEY_LAST_SYNC_AT, 0L)

    fun clear() {
        secure.edit().clear().apply()
        state.edit().clear().apply()
    }

    fun markSuccess(localHash: String, remoteSignature: String, message: String) {
        state.edit()
            .putString(KEY_LAST_LOCAL_HASH, localHash)
            .putString(KEY_LAST_REMOTE, remoteSignature)
            .putString(KEY_LAST_MESSAGE, message)
            .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
            .apply()
    }

    fun markFailure(message: String) {
        state.edit()
            .putString(KEY_LAST_MESSAGE, message)
            .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
            .apply()
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://dav.jianguoyun.com/dav/"
        private const val KEY_ENDPOINT = "endpoint"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_WIFI_AUTO = "wifi-auto"
        private const val KEY_MOBILE_MANUAL = "mobile-manual"
        private const val KEY_LAST_LOCAL_HASH = "last-local-hash"
        private const val KEY_LAST_REMOTE = "last-remote-signature"
        private const val KEY_LAST_MESSAGE = "last-message"
        private const val KEY_LAST_SYNC_AT = "last-sync-at"
    }
}

data class WebDavConfig(
    val endpoint: String,
    val username: String,
    val password: String,
    val wifiAutoSync: Boolean = true,
    val allowMobileManual: Boolean = false
) {
    fun isConfigured() = endpoint.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    // Avoid accidentally exposing the application password through logs or exceptions.
    override fun toString(): String = "WebDavConfig(endpoint=$endpoint, configured=${isConfigured()})"
}
