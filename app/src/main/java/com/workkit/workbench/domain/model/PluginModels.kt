package com.workkit.workbench.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI
import java.util.Locale

object WorkBenchPluginContract {
    const val CORE_PACKAGE_NAME = "com.workkit.workbench"

    const val VIDEO_GRAB_PLUGIN_ID = "videograb"
    const val VIDEO_GRAB_PACKAGE_NAME = "com.workkit.workbench.plugin.videograb"
    const val ACTION_OPEN_VIDEO_GRAB = "com.workkit.workbench.action.OPEN_VIDEO_GRAB"

    const val HEALTH_API_PLUGIN_ID = "health"
    const val HEALTH_API_PACKAGE_NAME = "com.workkit.workbench.plugin.health"
    const val ACTION_OPEN_HEALTH_API = "com.workkit.workbench.action.OPEN_HEALTH_API"

    const val MEDIA_PLUGIN_ID = "media"
    const val MEDIA_PACKAGE_NAME = "com.workkit.workbench.plugin.media"
    const val ACTION_OPEN_MEDIA_STUDIO = "com.workkit.workbench.action.OPEN_MEDIA_STUDIO"

    const val NET_VNC_PLUGIN_ID = "netvnc"
    const val NET_VNC_PACKAGE_NAME = "com.workkit.workbench.plugin.netvnc"
    const val ACTION_OPEN_NET_VNC = "com.workkit.workbench.action.OPEN_NET_VNC"

    const val EXTRA_INITIAL_URL = "initial_url"
    const val EXTRA_MEDIA_MODE = "media_mode"
    const val MEDIA_MODE_COMPRESSOR = "compressor"
    const val MEDIA_MODE_EDITOR = "editor"
    const val EXTRA_VIDEO_OUTPUT_DIR = "video_output_dir"
    const val EXTRA_AUDIO_OUTPUT_DIR = "audio_output_dir"
    const val EXTRA_AUTO_REGISTER_GALLERY = "auto_register_gallery"
    const val EXTRA_DARK_THEME = "dark_theme"

    val TOGGLEABLE_BUILTIN_MODULES: List<ToolId> = listOf(
        ToolId.IMAGE_CONVERTER,
        ToolId.DOWNLOAD_MANAGER,
    )
}

@Serializable
data class CoreAppReleaseInfo(
    val versionName: String = "",
    val versionCode: Long = 0L,
    val downloadUrl: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val releaseNotes: String = "",
)

@Serializable
data class PluginManifest(
    val schemaVersion: Int = 1,
    val updatedAt: String = "",
    val coreApp: CoreAppReleaseInfo? = null,
    val plugins: List<RemotePluginEntry> = emptyList(),
)

@Serializable
data class RemotePluginEntry(
    val id: String,
    val name: String,
    val packageName: String,
    val description: String = "",
    val versionName: String,
    val versionCode: Long,
    val downloadUrl: String,
    val sizeBytes: Long = 0L,
    val sha256: String,
    val minCoreVersionCode: Int = 1,
    val releaseNotes: String = "",
)

data class InstalledPluginInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val certSha256: String? = null,
)

enum class CoreUpdateStatus(val label: String) {
    UNKNOWN("Belum Dicek"),
    UP_TO_DATE("Sudah Terbaru"),
    UPDATE_AVAILABLE("Update Tersedia"),
}

enum class PluginInstallStatus(val label: String) {
    NOT_INSTALLED("Belum Terpasang"),
    UPDATE_AVAILABLE("Update Tersedia"),
    INSTALLED("Terpasang"),
    INCOMPATIBLE("Perlu Update Core"),
}

data class PluginItemState(
    val entry: RemotePluginEntry,
    val installed: InstalledPluginInfo? = null,
    val status: PluginInstallStatus = PluginInstallStatus.NOT_INSTALLED,
    val signatureMatchesCore: Boolean = true,
)

object PluginManifestHelper {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")

    fun defaultFallbackEntries(): List<RemotePluginEntry> = listOf(
        RemotePluginEntry(
            id = WorkBenchPluginContract.VIDEO_GRAB_PLUGIN_ID,
            name = "Video Grab",
            packageName = WorkBenchPluginContract.VIDEO_GRAB_PACKAGE_NAME,
            description = "Ekstraktor Python yt-dlp untuk unduh video MP4 & audio saja (M4A/WEBM/OPUS).",
            versionName = "—",
            versionCode = 0L,
            downloadUrl = "",
            sizeBytes = 0L,
            sha256 = "",
            minCoreVersionCode = 1,
        ),
        RemotePluginEntry(
            id = WorkBenchPluginContract.HEALTH_API_PLUGIN_ID,
            name = "SATUSEHAT & JKN",
            packageName = WorkBenchPluginContract.HEALTH_API_PACKAGE_NAME,
            description = "Eksplorasi API FHIR R4 SATUSEHAT (193 op) & BPJS VClaim (87 endpoint) dengan dekripsi AES-256.",
            versionName = "—",
            versionCode = 0L,
            downloadUrl = "",
            sizeBytes = 0L,
            sha256 = "",
            minCoreVersionCode = 1,
        ),
        RemotePluginEntry(
            id = WorkBenchPluginContract.MEDIA_PLUGIN_ID,
            name = "Media Studio",
            packageName = WorkBenchPluginContract.MEDIA_PACKAGE_NAME,
            description = "Kompresor & Editor video lokal berbasis Media3 Transformer (H.264/HEVC, potong, gabung, preset ukuran).",
            versionName = "—",
            versionCode = 0L,
            downloadUrl = "",
            sizeBytes = 0L,
            sha256 = "",
            minCoreVersionCode = 1,
        ),
        RemotePluginEntry(
            id = WorkBenchPluginContract.NET_VNC_PLUGIN_ID,
            name = "Network VNC Manager",
            packageName = WorkBenchPluginContract.NET_VNC_PACKAGE_NAME,
            description = "Pemindai jaringan lokal, pelacakan IP DHCP (MAC-based), manajemen perangkat Room, dan remote desktop VNC.",
            versionName = "—",
            versionCode = 0L,
            downloadUrl = "",
            sizeBytes = 0L,
            sha256 = "",
            minCoreVersionCode = 1,
        ),
    )

    fun parseManifest(rawJson: String): Result<PluginManifest> = runCatching {
        val parsed = json.decodeFromString<PluginManifest>(rawJson)
        val validPlugins = parsed.plugins.filter { entry ->
            entry.id.isNotBlank() &&
                entry.packageName.isNotBlank() &&
                entry.name.isNotBlank() &&
                entry.versionCode > 0L
        }
        val validCore = parsed.coreApp?.takeIf {
            it.versionCode > 0L && it.versionName.isNotBlank()
        }
        parsed.copy(coreApp = validCore, plugins = validPlugins)
    }

    fun isValidSha256Hex(hex: String): Boolean = SHA256_REGEX.matches(hex.trim())

    fun validateDownloadUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val path = uri.path?.lowercase(Locale.ROOT).orEmpty()
        return scheme == "https" && host.contains('.') && path.endsWith(".apk")
    }

    fun normalizeManifestUrl(rawInput: String): String? {
        val trimmed = rawInput.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.contains(' ')) return null
        if (REPO_SLUG_REGEX.matches(trimmed)) {
            return "https://github.com/$trimmed/releases/download/latest/plugins.json"
        }
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (scheme != "https" || !host.contains('.')) return null
        if (host == "github.com" && uri.path.orEmpty().trim('/').split('/').size == 2) {
            val slug = uri.path.trim('/')
            if (REPO_SLUG_REGEX.matches(slug)) {
                return "https://github.com/$slug/releases/download/latest/plugins.json"
            }
        }
        return trimmed
    }

    fun computeCoreUpdateStatus(
        coreRelease: CoreAppReleaseInfo?,
        installedVersionCode: Long,
    ): CoreUpdateStatus {
        if (coreRelease == null || coreRelease.versionCode <= 0L) {
            return CoreUpdateStatus.UNKNOWN
        }
        return if (coreRelease.versionCode > installedVersionCode) {
            CoreUpdateStatus.UPDATE_AVAILABLE
        } else {
            CoreUpdateStatus.UP_TO_DATE
        }
    }

    fun computeInstallStatus(
        entry: RemotePluginEntry,
        installed: InstalledPluginInfo?,
        coreVersionCode: Int,
    ): PluginInstallStatus {
        if (coreVersionCode < entry.minCoreVersionCode) {
            return PluginInstallStatus.INCOMPATIBLE
        }
        if (installed == null) {
            return PluginInstallStatus.NOT_INSTALLED
        }
        return if (entry.versionCode > installed.versionCode) {
            PluginInstallStatus.UPDATE_AVAILABLE
        } else {
            PluginInstallStatus.INSTALLED
        }
    }

    fun isSafeId(id: String): String =
        id.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "plugin" }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        return when {
            bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
            bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
            else -> "$bytes B"
        }
    }
}
