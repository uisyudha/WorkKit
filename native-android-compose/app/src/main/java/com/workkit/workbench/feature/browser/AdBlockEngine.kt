package com.workkit.workbench.feature.browser

import android.content.Context
import com.workkit.workbench.domain.model.FilterListId
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

data class AdBlockSnapshot(
    val blockedDomains: Set<String>,
    val updatedAtMs: Long,
    val ruleCount: Int,
)

enum class NavigationDecision {
    ALLOW,
    BLOCK_AD,
    BLOCK_POPUP,
    BLOCK_REDIRECT,
    BLOCK_EXTERNAL_INTENT,
}

/**
 * Native Kotlin AdBlock, popup, redirect & external-intent shield for GeckoView Smart Browser.
 *
 * Safety guarantees carried over from the WorkBench v1.3.1 bug fix:
 * - Atomic `.tmp` staging + `fsync` + rename on Dispatchers.IO (never blocks UI thread)
 * - Concurrency Mutex preventing overlapping filter updates
 * - Immutable `@Volatile` snapshot swap so navigation checks are lock-free
 * - Startup orphan `.tmp` cleanup & corruption recovery back to bundled rules
 */
@Singleton
class AdBlockEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val updateMutex = Mutex()
    private val rulesDir = File(context.filesDir, "adblock")
    private val activeRulesFile = File(rulesDir, "blocked_domains.txt")
    private val tempRulesFile = File(rulesDir, "blocked_domains.txt.tmp")

    @Volatile
    private var snapshot: AdBlockSnapshot = AdBlockSnapshot(
        blockedDomains = BUNDLED_DOMAINS,
        updatedAtMs = 0L,
        ruleCount = BUNDLED_DOMAINS.size,
    )

    @Volatile
    private var initialized = false

    fun getRuleCount(): Int = snapshot.ruleCount

    suspend fun ensureInitialized() = withContext(Dispatchers.IO) {
        if (initialized) return@withContext
        rulesDir.mkdirs()
        if (tempRulesFile.exists()) {
            tempRulesFile.delete()
        }
        if (activeRulesFile.exists()) {
            runCatching {
                val domains = parseDomainsFromText(activeRulesFile.readText(Charsets.UTF_8))
                if (domains.size >= 10) {
                    snapshot = AdBlockSnapshot(
                        blockedDomains = BUNDLED_DOMAINS + domains,
                        updatedAtMs = activeRulesFile.lastModified(),
                        ruleCount = (BUNDLED_DOMAINS + domains).size,
                    )
                } else {
                    activeRulesFile.delete()
                }
            }.onFailure {
                activeRulesFile.delete()
            }
        }
        initialized = true
    }

    suspend fun refreshFromRemoteLists(
        enabledListKeys: Set<String> = FilterListId.DEFAULT_ENABLED_KEYS,
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (!updateMutex.tryLock()) {
            return@withContext Result.failure(IllegalStateException("Pembaruan filter sedang berjalan"))
        }
        try {
            rulesDir.mkdirs()
            val targets = FilterListId.entries.filter { it.key in enabledListKeys }
            if (targets.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Aktifkan minimal satu daftar filter"))
            }
            val merged = LinkedHashSet<String>(BUNDLED_DOMAINS)
            for (listDef in targets) {
                runCatching {
                    val req = Request.Builder().url(listDef.sourceUrl).build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            if (body.length in 64..15_000_000 && !body.trimStart().startsWith("<")) {
                                merged.addAll(parseDomainsFromText(body))
                            }
                        }
                    }
                }
            }
            if (merged.size <= BUNDLED_DOMAINS.size) {
                return@withContext Result.failure(IllegalStateException("Tidak ada aturan baru yang berhasil diunduh"))
            }
            val payload = merged.joinToString("\n")
            FileOutputStream(tempRulesFile).use { fos ->
                fos.write(payload.toByteArray(Charsets.UTF_8))
                fos.flush()
                fos.fd.sync()
            }
            if (!tempRulesFile.renameTo(activeRulesFile)) {
                activeRulesFile.writeText(payload, Charsets.UTF_8)
                tempRulesFile.delete()
            }
            snapshot = AdBlockSnapshot(
                blockedDomains = merged,
                updatedAtMs = System.currentTimeMillis(),
                ruleCount = merged.size,
            )
            Result.success(merged.size)
        } finally {
            if (tempRulesFile.exists()) tempRulesFile.delete()
            updateMutex.unlock()
        }
    }

    fun evaluateNavigation(
        targetUrl: String,
        currentPageUrl: String?,
        adShieldEnabled: Boolean,
        isRedirect: Boolean,
        hasUserGesture: Boolean,
        exceptions: Set<String> = emptySet(),
    ): NavigationDecision {
        val lower = targetUrl.trim().lowercase()
        if (lower.isEmpty()) return NavigationDecision.ALLOW

        if (BLOCKED_INTENT_SCHEMES.any { lower.startsWith(it) }) {
            return NavigationDecision.BLOCK_EXTERNAL_INTENT
        }
        if (!adShieldEnabled) return NavigationDecision.ALLOW

        val targetHost = extractHost(lower) ?: return NavigationDecision.ALLOW
        val currentHost = currentPageUrl?.let { extractHost(it.lowercase()) }

        // Per-site whitelist exceptions override ad/popup blocking
        if (exceptions.isNotEmpty() && (isHostMatch(currentHost, exceptions) || isHostMatch(targetHost, exceptions))) {
            return NavigationDecision.ALLOW
        }

        // Never block Cloudflare Turnstile challenge endpoints
        if (targetHost == "challenges.cloudflare.com" || targetHost.endsWith(".challenges.cloudflare.com")) {
            return NavigationDecision.ALLOW
        }

        if (isDomainBlocked(targetHost)) {
            return NavigationDecision.BLOCK_AD
        }
        if (SUSPICIOUS_PATH_KEYWORDS.any { lower.contains(it) }) {
            return if (isRedirect) NavigationDecision.BLOCK_REDIRECT else NavigationDecision.BLOCK_AD
        }
        if (isRedirect && !hasUserGesture && currentHost != null && targetHost != currentHost) {
            if (isSuspiciousCrossOriginRedirect(targetHost)) {
                return NavigationDecision.BLOCK_REDIRECT
            }
        }
        return NavigationDecision.ALLOW
    }

    fun shouldBlockPopup(
        targetUrl: String,
        openerUrl: String?,
        adShieldEnabled: Boolean,
        exceptions: Set<String> = emptySet(),
    ): Boolean {
        if (!adShieldEnabled) return false
        val lower = targetUrl.trim().lowercase()
        if (lower.startsWith("about:blank") || lower.isEmpty()) return true
        if (BLOCKED_INTENT_SCHEMES.any { lower.startsWith(it) }) return true
        val targetHost = extractHost(lower) ?: return true
        val openerHost = openerUrl?.let { extractHost(it.lowercase()) }
        if (exceptions.isNotEmpty() && (isHostMatch(openerHost, exceptions) || isHostMatch(targetHost, exceptions))) {
            return false
        }
        if (isDomainBlocked(targetHost)) return true
        if (SUSPICIOUS_PATH_KEYWORDS.any { lower.contains(it) }) return true
        if (openerHost != null && targetHost != openerHost && isSuspiciousCrossOriginRedirect(targetHost)) {
            return true
        }
        return false
    }

    private fun isDomainBlocked(host: String): Boolean {
        val blocked = snapshot.blockedDomains
        return isHostMatch(host, blocked)
    }

    private fun isHostMatch(host: String?, set: Set<String>): Boolean {
        if (host.isNullOrBlank() || set.isEmpty()) return false
        var candidate = host.lowercase().removePrefix("www.")
        while (true) {
            if (candidate in set) return true
            val dot = candidate.indexOf('.')
            if (dot < 0 || dot == candidate.lastIndex) return false
            candidate = candidate.substring(dot + 1)
        }
    }

    private fun isSuspiciousCrossOriginRedirect(host: String): Boolean {
        return SUSPICIOUS_HOST_KEYWORDS.any { host.contains(it) }
    }

    private fun parseDomainsFromText(raw: String): Set<String> {
        val result = HashSet<String>(4096)
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("!") || trimmed.startsWith("#") || trimmed.startsWith("[")) {
                return@forEach
            }
            when {
                trimmed.startsWith("||") && !trimmed.contains("##") -> {
                    val rest = trimmed.removePrefix("||")
                    val host = rest.substringBefore('^').substringBefore('/').substringBefore('$').lowercase()
                    if (isValidDomain(host)) result.add(host)
                }
                trimmed.startsWith("0.0.0.0 ") || trimmed.startsWith("127.0.0.1 ") -> {
                    val host = trimmed.substringAfter(' ').trim().substringBefore('#').trim().lowercase()
                    if (isValidDomain(host)) result.add(host)
                }
            }
        }
        return result
    }

    private fun isValidDomain(host: String): Boolean {
        if (host.length < 4 || host.length > 253 || !host.contains('.') || host.contains('*')) return false
        return host != "localhost" && host != "0.0.0.0" && !host.startsWith("127.")
    }

    private fun extractHost(url: String): String? =
        runCatching { URI(url).host?.lowercase() }.getOrNull()

    companion object {
        fun normalizeExceptionHost(raw: String): String? {
            val trimmed = raw.trim().lowercase()
            if (trimmed.isEmpty() || trimmed.contains(' ')) return null
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
            val host = runCatching { URI(withScheme).host?.lowercase()?.removePrefix("www.") }.getOrNull()
                ?: return null
            if (!host.contains('.') || host.length < 4 || host.length > 253) return null
            return host
        }

        private val BLOCKED_INTENT_SCHEMES = listOf(
            "intent:", "market:", "shopee:", "tokopedia:", "lazada:", "blibli:",
            "bukalapak:", "gojek:", "grab:", "dana:", "ovo:", "whatsapp:", "tg:",
            "fb:", "instagram:", "tiktok:", "snssdk",
        )

        private val SUSPICIOUS_PATH_KEYWORDS = listOf(
            "/popunder", "/adserver", "vast.xml", "/clickunder",
        )

        private val SUSPICIOUS_HOST_KEYWORDS = listOf(
            "popads", "popcash", "propellerads", "adsterra", "exoclick",
            "juicyads", "trafficjunky", "onclickalgo", "betteradsystem", "doubleclick",
        )

        val BUNDLED_DOMAINS: Set<String> = setOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "popads.net", "popcash.net", "propellerads.com", "adsterra.com",
            "exoclick.com", "juicyads.com", "trafficjunky.net", "mgid.com",
            "taboola.com", "outbrain.com", "adnxs.com", "criteo.com",
            "criteo.net", "histats.com", "onclickalgo.com", "betteradsystem.com",
            "scorecardresearch.com", "quantserve.com", "pubmatic.com", "rubiconproject.com",
            "moatads.com", "adcolony.com", "applovin.com", "unityads.unity3d.com",
            "advertising.com", "zedo.com", "revcontent.com", "bidswitch.net",
        )
    }
}
