package com.workkit.workbench.domain.model

import kotlinx.serialization.Serializable

enum class ToolId(val routeKey: String, val displayName: String) {
    SMART_BROWSER("smart-browser", "Smart Browser"),
    VIDEO_GRAB("videograb", "VideoGrab"),
    COMPRESSOR("compressor", "Video Compressor"),
    EDITOR("editor", "Video Editor"),
    IMAGE_CONVERTER("image-converter", "Image Converter"),
    HEALTH_API("health-api", "SATUSEHAT & JKN"),
    DOWNLOAD_MANAGER("download-manager", "Download Manager"),
}

enum class HomeTab(val label: String) {
    BROWSER("Browser"),
    TOOLS("Tools"),
    QUEUE("Queue"),
    LOGS("Logs"),
}

enum class LogLevel(val label: String) {
    INFO("Info"),
    SUCCESS("Sukses"),
    WARNING("Peringatan"),
    ERROR("Error"),
}

enum class SearchEngineId(val label: String, val queryUrlPrefix: String) {
    GOOGLE("Google", "https://www.google.com/search?q="),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
    BING("Bing", "https://www.bing.com/search?q="),
    BRAVE("Brave", "https://search.brave.com/search?q="),
}

enum class DohProviderId(val label: String, val endpoint: String, val bootstrapIps: List<String>) {
    CLOUDFLARE("Cloudflare", "https://cloudflare-dns.com/dns-query", listOf("1.1.1.1", "1.0.0.1")),
    GOOGLE("Google", "https://dns.google/dns-query", listOf("8.8.8.8", "8.8.4.4")),
    ADGUARD("AdGuard DNS", "https://dns.adguard-dns.com/dns-query", listOf("94.140.14.14", "94.140.15.15")),
    CUSTOM("Custom", "", emptyList()),
}

enum class DownloadStatus {
    QUEUED,
    CONNECTING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
    WAITING_WIFI,
}

enum class TaskStatus {
    RUNNING,
    SUCCESS,
    FAILED,
}

@Serializable
data class QuickAccessShortcut(
    val id: String,
    val label: String,
    val url: String,
    val brandKey: String = "custom",
)

data class BrowserHistoryItem(
    val id: String,
    val url: String,
    val title: String,
    val domain: String,
    val visitedAt: Long,
)

data class BookmarkItem(
    val id: String,
    val url: String,
    val title: String,
    val createdAt: Long,
)

data class DownloadItem(
    val id: String,
    val title: String,
    val filename: String,
    val url: String,
    val source: String,
    val status: DownloadStatus,
    val progress: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val supportsRange: Boolean,
    val targetDir: String,
    val errorMessage: String? = null,
    val createdAt: Long,
)

data class MediaTaskItem(
    val id: String,
    val tool: String,
    val filename: String,
    val detailLabel: String,
    val progress: Int,
    val status: TaskStatus,
    val errorMessage: String? = null,
    val createdAt: Long,
)

data class AppLogEntry(
    val id: String,
    val module: String,
    val eventType: String,
    val message: String,
    val level: LogLevel,
    val errorDetail: String? = null,
    val timestamp: Long,
)

data class DohConfig(
    val enabled: Boolean = true,
    val provider: DohProviderId = DohProviderId.CLOUDFLARE,
    val customUrl: String = "",
    val strictMode: Boolean = false,
)

data class AdBlockStats(
    val blockedAds: Long = 0L,
    val blockedPopups: Long = 0L,
    val blockedRedirects: Long = 0L,
)

data class UserPreferences(
    val darkTheme: Boolean = false,
    val adShieldEnabled: Boolean = true,
    val privacyMode: Boolean = false,
    val searchEngine: SearchEngineId = SearchEngineId.GOOGLE,
    val dohConfig: DohConfig = DohConfig(),
    val adBlockStats: AdBlockStats = AdBlockStats(),
    val maxConcurrentDownloads: Int = 3,
    val wifiOnlyDownloads: Boolean = false,
    val downloadDir: String = "/Download/WorkKit",
    val videoOutputDir: String = "/Movies/WorkKit",
    val audioOutputDir: String = "/Music/WorkKit",
    val autoRegisterGallery: Boolean = true,
)
