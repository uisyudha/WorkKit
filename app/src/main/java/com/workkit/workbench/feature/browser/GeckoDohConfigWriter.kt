package com.workkit.workbench.feature.browser

import android.content.Context
import com.workkit.workbench.domain.model.DohConfig
import com.workkit.workbench.domain.model.DohProviderId
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI

/**
 * Generates Mozilla GeckoView runtime config YAML (`network.trr.*`) for browser-scoped
 * DNS-over-HTTPS without modifying Android Private DNS or using a device VPN.
 *
 * `network.trr.mode`:
 * - 0: Disabled (system DNS)
 * - 2: DoH first, fallback to system DNS (normal mode)
 * - 3: DoH strictly enforced, NO system DNS fallback (strict mode)
 */
object GeckoDohConfigWriter {

    private const val CONFIG_FILE_NAME = "geckoview-doh-config.yaml"
    private val writeLock = Any()

    fun resolveEndpoint(config: DohConfig): String {
        return when (config.provider) {
            DohProviderId.CLOUDFLARE -> DohProviderId.CLOUDFLARE.endpoint
            DohProviderId.GOOGLE -> DohProviderId.GOOGLE.endpoint
            DohProviderId.ADGUARD -> DohProviderId.ADGUARD.endpoint
            DohProviderId.CUSTOM -> validateCustomHttpsUrl(config.customUrl)
                ?: DohProviderId.CLOUDFLARE.endpoint
        }
    }

    fun resolveBootstrapIp(config: DohConfig): String? {
        return when (config.provider) {
            DohProviderId.CLOUDFLARE -> DohProviderId.CLOUDFLARE.bootstrapIps.firstOrNull()
            DohProviderId.GOOGLE -> DohProviderId.GOOGLE.bootstrapIps.firstOrNull()
            DohProviderId.ADGUARD -> DohProviderId.ADGUARD.bootstrapIps.firstOrNull()
            DohProviderId.CUSTOM -> null
        }
    }

    fun validateCustomHttpsUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        if (!uri.userInfo.isNullOrEmpty()) return null
        val host = uri.host?.lowercase() ?: return null
        if (!host.contains('.') || host == "localhost" || host.endsWith(".local")) return null
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")) return null
        return trimmed
    }

    fun writeRuntimeConfig(context: Context, config: DohConfig): File {
        val file = File(context.filesDir, CONFIG_FILE_NAME)
        val trrMode = when {
            !config.enabled -> 0
            config.strictMode -> 3
            else -> 2
        }
        val endpoint = resolveEndpoint(config).replace("\"", "")
        val bootstrap = resolveBootstrapIp(config)?.replace("\"", "")

        val yaml = buildString {
            appendLine("prefs:")
            appendLine("  network.trr.mode: $trrMode")
            if (config.enabled) {
                appendLine("  network.trr.uri: \"$endpoint\"")
                appendLine("  network.trr.wait-for-portal: false")
                appendLine("  network.trr.allow-rfc1918: false")
                if (!bootstrap.isNullOrBlank()) {
                    appendLine("  network.trr.bootstrapAddr: \"$bootstrap\"")
                }
            }
        }
        synchronized(writeLock) {
            val tmp = File.createTempFile("$CONFIG_FILE_NAME.", ".tmp", context.filesDir)
            try {
                FileOutputStream(tmp).use { fos ->
                    fos.write(yaml.toByteArray(Charsets.UTF_8))
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
                if (!tmp.renameTo(file)) {
                    throw IOException("Failed to atomically replace $CONFIG_FILE_NAME")
                }
                return file
            } finally {
                if (tmp.exists()) {
                    tmp.delete()
                }
            }
        }
    }
}
