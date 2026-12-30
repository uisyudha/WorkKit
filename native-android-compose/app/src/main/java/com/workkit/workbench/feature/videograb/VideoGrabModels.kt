package com.workkit.workbench.feature.videograb

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URI
import java.util.Locale

enum class VideoGrabMode(val apiMode: String, val label: String) {
    MP4("mp4", "Video (MP4)"),
    AUDIO("mp3", "Audio Only"),
}

enum class VideoGrabTaskStatus(val label: String) {
    EXTRACTING("Mengekstrak"),
    DOWNLOADING("Mengunduh"),
    MUXING("Menggabungkan"),
    SAVING("Menyimpan"),
    COMPLETED("Selesai"),
    FAILED("Gagal"),
    CANCELLED("Dibatalkan"),
}

data class MediaFormatOption(
    val id: String,
    val mode: String, // "mp4" | "mp3"
    val label: String,
    val quality: String,
    val detail: String,
    val ext: String,
    val height: Int? = null,
    val abr: Int? = null,
    val sizeBytes: Long? = null,
    val sizeEstimated: Boolean = false,
    val formatId: String = "",
)

data class VideoGrabInspectResult(
    val url: String,
    val title: String,
    val author: String = "",
    val durationSec: Double? = null,
    val ext: String = "mp4",
    val contentLength: Long = 0L,
    val extractor: String = "generic",
    val filename: String = "WorkKit_Media",
    val sourceType: String = "social",
    val formats: List<MediaFormatOption> = emptyList(),
    val needsWebView: Boolean = false,
    val note: String? = null,
) {
    val videoFormats: List<MediaFormatOption>
        get() = formats.filter { it.mode != "mp3" }

    val audioFormats: List<MediaFormatOption>
        get() = formats.filter { it.mode == "mp3" }
}

data class VideoGrabCandidate(
    val type: String, // "progressive" | "dash_pair" | "hls_native" | "hls_ffmpeg"
    val formatId: String = "",
    val streamUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
    val videoUrl: String = "",
    val videoHeaders: Map<String, String> = emptyMap(),
    val audioUrl: String = "",
    val audioHeaders: Map<String, String> = emptyMap(),
    val filename: String = "WorkKit_Media.mp4",
    val title: String = "WorkKit Media",
    val mimeType: String = "video/mp4",
    val contentLength: Long = 0L,
)

sealed class VideoGrabDownloadResponse {
    data class DirectFile(
        val filePath: String,
        val filename: String,
        val title: String,
        val sizeBytes: Long,
        val mimeType: String,
    ) : VideoGrabDownloadResponse()

    data class NeedsMux(
        val videoPath: String,
        val audioPath: String,
        val filename: String,
        val title: String,
        val mimeType: String,
    ) : VideoGrabDownloadResponse()

    data class NeedsNativeDownload(
        val candidate: VideoGrabCandidate,
        val alternateCandidates: List<VideoGrabCandidate> = emptyList(),
    ) : VideoGrabDownloadResponse()

    data class Error(
        val message: String,
        val cancelled: Boolean = false,
        val needsWebView: Boolean = false,
        val fallbackCandidates: List<VideoGrabCandidate> = emptyList(),
    ) : VideoGrabDownloadResponse()
}

data class VideoGrabTaskState(
    val id: String,
    val url: String,
    val title: String,
    val mode: VideoGrabMode,
    val qualityLabel: String,
    val filename: String,
    val status: VideoGrabTaskStatus,
    val progress: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val detail: String = "",
    val outputPath: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val isActive: Boolean
        get() = status == VideoGrabTaskStatus.EXTRACTING ||
            status == VideoGrabTaskStatus.DOWNLOADING ||
            status == VideoGrabTaskStatus.MUXING ||
            status == VideoGrabTaskStatus.SAVING
}

object VideoGrabParser {
    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val DIRECT_EXTS = setOf("mp4", "webm", "mkv", "mov", "m4v", "mp3", "m4a", "aac", "ogg", "opus", "wav")

    fun isValidHttpUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        return (scheme == "http" || scheme == "https") && host.contains('.')
    }

    fun detectSourceType(rawUrl: String, extractor: String = ""): String {
        val extLower = extractor.lowercase(Locale.ROOT)
        val urlLower = rawUrl.lowercase(Locale.ROOT)
        val pathNoQuery = urlLower.substringBefore('?').substringBefore('#')

        return when {
            extLower.contains("youtube") || urlLower.contains("youtube.com") || urlLower.contains("youtu.be") -> "youtube"
            extLower.contains("instagram") || urlLower.contains("instagram.com") -> "instagram"
            extLower.contains("tiktok") || urlLower.contains("tiktok.com") -> "tiktok"
            extLower.contains("twitter") || urlLower.contains("twitter.com") || urlLower.contains("x.com") -> "twitter"
            extLower.contains("facebook") || urlLower.contains("facebook.com") || urlLower.contains("fb.watch") -> "facebook"
            extLower.contains("reddit") || urlLower.contains("reddit.com") -> "reddit"
            extLower.contains("vimeo") || urlLower.contains("vimeo.com") -> "vimeo"
            pathNoQuery.endsWith(".m3u8") -> "hls"
            DIRECT_EXTS.any { pathNoQuery.endsWith(".$it") } -> "direct"
            else -> "social"
        }
    }

    fun sanitizeFilename(raw: String, fallback: String = "WorkKit_Media"): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.', '_')
            .take(80)
        return cleaned.ifBlank { fallback }
    }

    fun formatDurationBadge(seconds: Double?): String {
        if (seconds == null || seconds <= 0.0 || !seconds.isFinite()) return ""
        val total = seconds.toLong()
        val hrs = total / 3600
        val mins = (total % 3600) / 60
        val secs = total % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        return when {
            bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
            bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
            else -> "$bytes B"
        }
    }

    fun formatOptionSize(option: MediaFormatOption?): String {
        val bytes = option?.sizeBytes ?: return "Ukuran otomatis"
        if (bytes <= 0L) return "Ukuran otomatis"
        val formatted = formatBytes(bytes)
        return if (option.sizeEstimated) "~$formatted" else formatted
    }

    fun pickDefaultOption(formats: List<MediaFormatOption>, mode: VideoGrabMode): MediaFormatOption? {
        val filtered = formats.filter {
            if (mode == VideoGrabMode.AUDIO) it.mode == "mp3" else it.mode != "mp3"
        }
        if (filtered.isEmpty()) return null
        return if (mode == VideoGrabMode.MP4) {
            filtered.firstOrNull { (it.height ?: 0) == 1080 }
                ?: filtered.firstOrNull { (it.height ?: 0) == 720 }
                ?: filtered.first()
        } else {
            filtered.firstOrNull { it.ext.equals("m4a", ignoreCase = true) } ?: filtered.first()
        }
    }

    fun inferMediaExtension(filename: String, mimeType: String, mode: VideoGrabMode): String {
        val fromName = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (fromName in DIRECT_EXTS) return fromName
        val mime = mimeType.lowercase(Locale.ROOT)
        return when {
            mime.contains("mp4") -> if (mode == VideoGrabMode.AUDIO) "m4a" else "mp4"
            mime.contains("m4a") || mime.contains("mp4a") -> "m4a"
            mime.contains("webm") -> "webm"
            mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
            mime.contains("opus") || mime.contains("ogg") -> "ogg"
            mode == VideoGrabMode.AUDIO -> "m4a"
            else -> "mp4"
        }
    }

    fun inferMimeType(filename: String, mode: VideoGrabMode): String {
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "m4a", "aac" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "webm" -> if (mode == VideoGrabMode.AUDIO) "audio/webm" else "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            else -> if (mode == VideoGrabMode.AUDIO) "audio/mp4" else "video/mp4"
        }
    }

    fun audioQualityTierLabel(abr: Int?): String {
        val bitrate = abr ?: 128
        return when {
            bitrate >= 128 -> "Tinggi"
            bitrate >= 96 -> "Standar"
            else -> "Hemat"
        }
    }

    fun availableAudioContainers(formats: List<MediaFormatOption>): List<String> {
        val priority = mapOf("m4a" to 0, "mp3" to 1, "webm" to 2, "opus" to 3, "ogg" to 4, "aac" to 5)
        return formats
            .filter { it.mode == "mp3" }
            .map { it.ext.lowercase(Locale.ROOT) }
            .distinct()
            .sortedBy { priority[it] ?: 99 }
    }

    fun filterAudioFormatsByExt(formats: List<MediaFormatOption>, extFilter: String): List<MediaFormatOption> {
        val audioOnly = formats.filter { it.mode == "mp3" }
        val sorted = audioOnly.sortedWith(
            compareByDescending<MediaFormatOption> { it.abr ?: 0 }
                .thenBy { if (it.ext.equals("m4a", ignoreCase = true)) 0 else 1 }
        )
        if (extFilter.equals("ALL", ignoreCase = true) || extFilter.isBlank()) {
            return sorted
        }
        return sorted.filter { it.ext.equals(extFilter, ignoreCase = true) }
    }

    fun defaultFallbackFormats(contentLength: Long = 0L, ext: String = "mp4"): List<MediaFormatOption> {
        val lowerExt = ext.lowercase(Locale.ROOT)
        val isAudioOnly = lowerExt in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav")
        val list = mutableListOf<MediaFormatOption>()
        if (!isAudioOnly) {
            list.add(
                MediaFormatOption(
                    id = "mp4_best",
                    mode = "mp4",
                    label = "Kualitas Terbaik (MP4)",
                    quality = "1080p",
                    detail = "${lowerExt.uppercase(Locale.ROOT)} • Auto",
                    ext = if (lowerExt == "webm") "webm" else "mp4",
                    height = 1080,
                    sizeBytes = contentLength.takeIf { it > 0L },
                    sizeEstimated = false,
                )
            )
            list.add(
                MediaFormatOption(
                    id = "mp4_720",
                    mode = "mp4",
                    label = "720p HD",
                    quality = "720p",
                    detail = "MP4 • Hemat kuota",
                    ext = "mp4",
                    height = 720,
                    sizeBytes = null,
                    sizeEstimated = true,
                )
            )
        }
        list.add(
            MediaFormatOption(
                id = "audio_best",
                mode = "mp3",
                label = "Audio Asli Terbaik",
                quality = "best",
                detail = "${if (isAudioOnly) lowerExt.uppercase(Locale.ROOT) else "M4A"} • Audio saja",
                ext = if (isAudioOnly) lowerExt else "m4a",
                abr = 128,
                sizeBytes = if (isAudioOnly) contentLength.takeIf { it > 0L } else null,
                sizeEstimated = !isAudioOnly,
            )
        )
        return list
    }

    fun parseInspectJson(rawJson: String, sourceUrl: String): Result<VideoGrabInspectResult> {
        return runCatching {
            val root = jsonParser.parseToJsonElement(rawJson).jsonObject
            val ok = root["ok"]?.jsonPrimitive?.booleanOrNull ?: false
            if (!ok) {
                val errMsg = root.stringOrNull("error") ?: "Gagal mengekstrak metadata media."
                val needsWeb = root["needsWebView"]?.jsonPrimitive?.booleanOrNull ?: false
                throw VideoGrabInspectException(errMsg, needsWeb)
            }

            val title = root.stringOrNull("title") ?: "WorkKit Media"
            val author = root.stringOrNull("author").orEmpty()
            val duration = root["duration"]?.jsonPrimitive?.doubleOrNull
            val ext = root.stringOrNull("ext") ?: "mp4"
            val contentLength = root["contentLength"]?.jsonPrimitive?.longOrNull ?: 0L
            val extractor = root.stringOrNull("extractor") ?: "generic"
            val filename = sanitizeFilename(root.stringOrNull("filename") ?: title)
            val formatsArray = root["formats"] as? JsonArray
            val parsedFormats = formatsArray?.mapNotNull { parseFormatOption(it) }.orEmpty()
            val finalFormats = if (parsedFormats.isNotEmpty()) parsedFormats else defaultFallbackFormats(contentLength, ext)

            VideoGrabInspectResult(
                url = sourceUrl,
                title = title,
                author = author,
                durationSec = duration,
                ext = ext,
                contentLength = contentLength,
                extractor = extractor,
                filename = filename,
                sourceType = detectSourceType(sourceUrl, extractor),
                formats = finalFormats,
                needsWebView = false,
                note = null,
            )
        }
    }

    fun parseDownloadJson(rawJson: String): VideoGrabDownloadResponse {
        val root = runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return VideoGrabDownloadResponse.Error("Respon extractor tidak valid.")

        val ok = root["ok"]?.jsonPrimitive?.booleanOrNull ?: false
        if (!ok) {
            val fallbacks = (root["fallbackCandidates"] as? JsonArray)
                ?.mapNotNull { parseCandidate(it) }
                .orEmpty()
            return VideoGrabDownloadResponse.Error(
                message = root.stringOrNull("error") ?: "Gagal mengunduh media.",
                cancelled = root["cancelled"]?.jsonPrimitive?.booleanOrNull ?: false,
                needsWebView = root["needsWebView"]?.jsonPrimitive?.booleanOrNull ?: false,
                fallbackCandidates = fallbacks,
            )
        }

        if (root["needsNativeDownload"]?.jsonPrimitive?.booleanOrNull == true) {
            val primary = root["candidate"]?.let { parseCandidate(it) }
                ?: return VideoGrabDownloadResponse.Error("Kandidat unduhan tidak ditemukan.")
            val alternates = (root["alternateCandidates"] as? JsonArray)
                ?.mapNotNull { parseCandidate(it) }
                .orEmpty()
            return VideoGrabDownloadResponse.NeedsNativeDownload(primary, alternates)
        }

        if (root["needsMux"]?.jsonPrimitive?.booleanOrNull == true) {
            val vPath = root.stringOrNull("videoPath").orEmpty()
            val aPath = root.stringOrNull("audioPath").orEmpty()
            if (vPath.isBlank() || aPath.isBlank()) {
                return VideoGrabDownloadResponse.Error("Stream terpisah tidak lengkap untuk digabungkan.")
            }
            return VideoGrabDownloadResponse.NeedsMux(
                videoPath = vPath,
                audioPath = aPath,
                filename = sanitizeFilename(root.stringOrNull("filename") ?: "WorkKit_Video.mp4"),
                title = root.stringOrNull("title") ?: "WorkKit Video",
                mimeType = root.stringOrNull("mimeType") ?: "video/mp4",
            )
        }

        val filePath = root.stringOrNull("filePath").orEmpty()
        if (filePath.isBlank()) {
            return VideoGrabDownloadResponse.Error("Path file hasil unduhan kosong.")
        }
        val filename = sanitizeFilename(root.stringOrNull("filename") ?: "WorkKit_Media.mp4")
        return VideoGrabDownloadResponse.DirectFile(
            filePath = filePath,
            filename = filename,
            title = root.stringOrNull("title") ?: filename,
            sizeBytes = root["sizeBytes"]?.jsonPrimitive?.longOrNull ?: 0L,
            mimeType = root.stringOrNull("mimeType") ?: "video/mp4",
        )
    }

    private fun parseFormatOption(el: JsonElement): MediaFormatOption? {
        val obj = el as? JsonObject ?: return null
        val id = obj.stringOrNull("id") ?: return null
        val mode = obj.stringOrNull("mode") ?: "mp4"
        val label = obj.stringOrNull("label") ?: obj.stringOrNull("quality") ?: "Auto"
        val quality = obj.stringOrNull("quality") ?: label
        val detail = obj.stringOrNull("detail").orEmpty()
        val ext = obj.stringOrNull("ext") ?: if (mode == "mp3") "m4a" else "mp4"
        val height = obj["height"]?.jsonPrimitive?.intOrNull
        val abr = obj["abr"]?.jsonPrimitive?.intOrNull
        val sizeBytes = obj["sizeBytes"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }
        val sizeEstimated = obj["sizeEstimated"]?.jsonPrimitive?.booleanOrNull ?: false
        val formatId = obj.stringOrNull("formatId").orEmpty()
        return MediaFormatOption(
            id = id,
            mode = mode,
            label = label,
            quality = quality,
            detail = detail,
            ext = ext,
            height = height,
            abr = abr,
            sizeBytes = sizeBytes,
            sizeEstimated = sizeEstimated,
            formatId = formatId,
        )
    }

    private fun parseCandidate(el: JsonElement): VideoGrabCandidate? {
        val obj = el as? JsonObject ?: return null
        val type = obj.stringOrNull("type") ?: "progressive"
        return VideoGrabCandidate(
            type = type,
            formatId = obj.stringOrNull("formatId").orEmpty(),
            streamUrl = obj.stringOrNull("streamUrl").orEmpty(),
            headers = obj.stringMap("headers"),
            videoUrl = obj.stringOrNull("videoUrl").orEmpty(),
            videoHeaders = obj.stringMap("videoHeaders"),
            audioUrl = obj.stringOrNull("audioUrl").orEmpty(),
            audioHeaders = obj.stringMap("audioHeaders"),
            filename = sanitizeFilename(obj.stringOrNull("filename") ?: "WorkKit_Media.mp4"),
            title = obj.stringOrNull("title") ?: "WorkKit Media",
            mimeType = obj.stringOrNull("mimeType") ?: "video/mp4",
            contentLength = obj["contentLength"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val primitive = this[key]?.jsonPrimitive ?: return null
        val content = primitive.content
        return if (content == "null" || content.isBlank()) null else content
    }

    private fun JsonObject.stringMap(key: String): Map<String, String> {
        val obj = this[key] as? JsonObject ?: return emptyMap()
        val result = LinkedHashMap<String, String>()
        for ((k, v) in obj) {
            val str = runCatching { v.jsonPrimitive.content }.getOrNull()
            if (!str.isNullOrBlank() && str != "null") {
                result[k] = str
            }
        }
        return result
    }
}

class VideoGrabInspectException(
    override val message: String,
    val needsWebView: Boolean = false,
) : Exception(message)
