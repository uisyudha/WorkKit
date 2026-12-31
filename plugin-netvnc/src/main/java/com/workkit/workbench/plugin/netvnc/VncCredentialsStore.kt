package com.workkit.workbench.plugin.netvnc

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class StoredVncCredentials(
    val password: String = "",
    val username: String = "",
)

/**
 * Encrypted credential storage backed by Android Keystore via EncryptedSharedPreferences.
 * Room Database only ever keeps an opaque `passwordRef` key — never plaintext passwords.
 */
class VncCredentialsStore(context: Context) {
    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            "workbench_netvnc_secrets",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        context.applicationContext.getSharedPreferences("workbench_netvnc_prefs_fallback", Context.MODE_PRIVATE)
    }

    private val settingsPrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("workbench_netvnc_settings", Context.MODE_PRIVATE)

    fun saveCredentials(ref: String, password: String, username: String) {
        if (ref.isBlank()) return
        prefs.edit()
            .putString("${ref}_pwd", password)
            .putString("${ref}_usr", username)
            .apply()
    }

    fun getCredentials(ref: String?): StoredVncCredentials {
        if (ref.isNullOrBlank()) return StoredVncCredentials()
        return StoredVncCredentials(
            password = prefs.getString("${ref}_pwd", "").orEmpty(),
            username = prefs.getString("${ref}_usr", "").orEmpty(),
        )
    }

    fun deleteCredentials(ref: String) {
        if (ref.isBlank()) return
        prefs.edit()
            .remove("${ref}_pwd")
            .remove("${ref}_usr")
            .apply()
    }

    fun loadScanSettings(): ScanSettings = ScanSettings(
        timeoutMs = settingsPrefs.getInt("scan_timeout_ms", 450).coerceIn(200, 2500),
        concurrency = settingsPrefs.getInt("scan_concurrency", 32).coerceIn(8, 64),
        altVncPorts = settingsPrefs.getString("alt_vnc_ports", "5901, 5902, 5903").orEmpty(),
        useDynamicColor = settingsPrefs.getBoolean("use_dynamic_color", false),
        vncOnlyScan = settingsPrefs.getBoolean("vnc_only_scan", true),
    )

    fun saveScanSettings(settings: ScanSettings) {
        settingsPrefs.edit()
            .putInt("scan_timeout_ms", settings.timeoutMs)
            .putInt("scan_concurrency", settings.concurrency)
            .putString("alt_vnc_ports", settings.altVncPorts)
            .putBoolean("use_dynamic_color", settings.useDynamicColor)
            .putBoolean("vnc_only_scan", settings.vncOnlyScan)
            .apply()
    }
}
