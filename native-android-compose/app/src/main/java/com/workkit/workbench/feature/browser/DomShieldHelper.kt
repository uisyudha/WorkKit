package com.workkit.workbench.feature.browser

import java.net.URI
import java.net.URLDecoder

data class YouTubeMediaMeta(
    val videoId: String,
    val canonicalUrl: String,
    val embedUrl: String,
)

data class BrowserDiagnosticsSummary(
    val activeUrl: String,
    val host: String?,
    val isHttps: Boolean,
    val isPrivate: Boolean,
    val desktopMode: Boolean,
    val adShieldEnabled: Boolean,
    val isSiteWhitelisted: Boolean,
    val isTurnstileSafeMode: Boolean,
    val domShieldInstalled: Boolean,
    val filterRuleCount: Int,
    val blockedAds: Int,
    val blockedPopups: Int,
    val blockedRedirects: Int,
)

/**
 * Pure-Kotlin helper utilities for WorkKit DOM Shield, Turnstile safe-mode detection,
 * YouTube video metadata extraction, and diagnostics snapshot construction.
 */
object DomShieldHelper {
    private val YOUTUBE_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    fun normalizeHost(urlOrHost: String): String? {
        val raw = urlOrHost.trim()
        if (raw.isEmpty()) return null
        val host = if (raw.contains("://")) {
            runCatching { URI(raw).host }.getOrNull()
        } else {
            raw.substringBefore('/').substringBefore(':').substringBefore('?')
        }
        return host?.trim()?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
    }

    fun isHostExempt(urlOrHost: String, exceptions: Set<String>): Boolean {
        val host = normalizeHost(urlOrHost) ?: return false
        return exceptions.any { entry ->
            val clean = normalizeHost(entry) ?: return@any false
            host == clean || host.endsWith(".$clean")
        }
    }

    fun isTurnstileHostOrUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.contains("challenges.cloudflare.com") || lower.contains("__cf_chl_")) {
            return true
        }
        val host = normalizeHost(url) ?: return false
        return host == "challenges.cloudflare.com" || host.endsWith(".challenges.cloudflare.com")
    }

    fun extractYouTubeMeta(url: String): YouTubeMediaMeta? {
        val raw = url.trim()
        if (raw.isEmpty()) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val path = uri.path.orEmpty()

        val videoId = when {
            host == "youtu.be" -> path.trim('/').substringBefore('/').takeIf { YOUTUBE_ID_REGEX.matches(it) }
            host == "youtube.com" || host == "youtube-nocookie.com" -> {
                when {
                    path.startsWith("/watch") -> parseQueryParam(uri.rawQuery, "v")
                    path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
                    path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
                    path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
                    else -> null
                }?.takeIf { YOUTUBE_ID_REGEX.matches(it) }
            }
            else -> null
        } ?: return null

        return YouTubeMediaMeta(
            videoId = videoId,
            canonicalUrl = "https://www.youtube.com/watch?v=$videoId",
            embedUrl = "https://www.youtube-nocookie.com/embed/$videoId?autoplay=1&playsinline=1",
        )
    }

    fun buildDiagnostics(
        tab: BrowserTabUiState?,
        adShieldEnabled: Boolean,
        exceptions: Set<String>,
        domShieldInstalled: Boolean,
        filterRuleCount: Int,
    ): BrowserDiagnosticsSummary {
        val activeUrl = tab?.url.orEmpty()
        val host = normalizeHost(activeUrl)
        return BrowserDiagnosticsSummary(
            activeUrl = activeUrl,
            host = host,
            isHttps = activeUrl.startsWith("https://", ignoreCase = true),
            isPrivate = tab?.isPrivate == true,
            desktopMode = tab?.desktopMode == true,
            adShieldEnabled = adShieldEnabled,
            isSiteWhitelisted = host != null && isHostExempt(host, exceptions),
            isTurnstileSafeMode = isTurnstileHostOrUrl(activeUrl),
            domShieldInstalled = domShieldInstalled,
            filterRuleCount = filterRuleCount,
            blockedAds = tab?.blockedAds ?: 0,
            blockedPopups = tab?.blockedPopups ?: 0,
            blockedRedirects = tab?.blockedRedirects ?: 0,
        )
    }

    private fun parseQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        return rawQuery.split('&')
            .asSequence()
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val k = pair.substring(0, idx)
                if (k == key) {
                    runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrNull()
                } else {
                    null
                }
            }
            .firstOrNull()
    }
}
