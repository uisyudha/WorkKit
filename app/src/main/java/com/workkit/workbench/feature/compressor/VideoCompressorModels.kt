package com.workkit.workbench.feature.compressor

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class CompressorResolution(val shortSidePx: Int, val label: String) {
    ORIGINAL(0, "Original"),
    P720(720, "720p"),
    P480(480, "480p"),
    P360(360, "360p"),
}

enum class CompressorPreset(val label: String, val sublabel: String, val ratio: Double) {
    BALANCED("Balanced", "~50%", 0.5),
    COMPACT("Small", "~33%", 0.33),
    ULTRA("Max", "~20%", 0.2),
    CUSTOM("Custom", "MB", 0.33),
}

enum class CompressorCodec(val label: String, val badge: String) {
    HEVC("H.265 (HEVC)", "H.265"),
    H264("H.264", "H.264"),
}

enum class CompressorSpeedMode(val label: String, val description: String) {
    FAST("Auto HW", "Prioritas encoder hardware cepat"),
    BALANCED("Balanced", "Seimbang kecepatan & ukuran"),
    QUALITY("Quality", "Mode VBR menjaga detail gambar"),
}

data class VideoSourceMeta(
    val uriString: String,
    val name: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationSec: Double,
) {
    val shortSide: Int
        get() = min(width, height).coerceAtLeast(1)

    val sourceTotalBps: Int
        get() = ((sizeBytes * 8.0) / max(1.0, durationSec)).roundToInt()
}

data class TargetDimensions(
    val width: Int,
    val height: Int,
)

data class CompressionPlan(
    val videoBitrate: Int,
    val audioBitrate: Int,
    val estimatedBytes: Long?,
    val savedPct: Int,
)

object VideoCompressorPlanner {
    fun toEvenDim(value: Double): Int {
        val even = ((value / 2.0).roundToInt()) * 2
        return max(144, even)
    }

    fun formatDurationShort(seconds: Double): String {
        if (!seconds.isFinite() || seconds <= 0.0) return "0:00"
        val total = seconds.roundToLong()
        val hrs = total / 3600L
        val mins = (total % 3600L) / 60L
        val secs = total % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatBitrateMbps(bps: Int): String {
        if (bps >= 1_000_000) {
            return String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
        }
        return "${(bps / 1000.0).roundToInt()} kbps"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        return when {
            bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
            bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
            else -> "$bytes B"
        }
    }

    fun defaultCustomTargetMb(sizeBytes: Long): String {
        val mb = ((sizeBytes / 1_048_576.0) * 0.33).roundToInt()
        return max(1, mb).toString()
    }

    fun resolveResolutionAfterPick(
        current: CompressorResolution,
        sourceWidth: Int,
        sourceHeight: Int,
    ): CompressorResolution {
        val shortSide = min(sourceWidth, sourceHeight)
        return if (current != CompressorResolution.ORIGINAL && shortSide <= current.shortSidePx) {
            CompressorResolution.ORIGINAL
        } else {
            current
        }
    }

    fun isResolutionDisabled(
        option: CompressorResolution,
        source: VideoSourceMeta?,
    ): Boolean {
        if (option == CompressorResolution.ORIGINAL || source == null) return false
        return source.shortSide <= option.shortSidePx
    }

    fun computeTargetDimensions(
        source: VideoSourceMeta?,
        resolution: CompressorResolution,
    ): TargetDimensions {
        if (source == null) return TargetDimensions(1920, 1080)
        val shortSide = source.shortSide
        if (resolution == CompressorResolution.ORIGINAL || shortSide <= resolution.shortSidePx) {
            return TargetDimensions(
                width = toEvenDim(source.width.toDouble()),
                height = toEvenDim(source.height.toDouble()),
            )
        }
        val scale = resolution.shortSidePx.toDouble() / shortSide.toDouble()
        return TargetDimensions(
            width = toEvenDim(source.width * scale),
            height = toEvenDim(source.height * scale),
        )
    }

    fun computeCompressionPlan(
        source: VideoSourceMeta?,
        preset: CompressorPreset,
        customTargetMbInput: String,
    ): CompressionPlan {
        if (source == null) {
            val savedPct = ((1.0 - preset.ratio) * 100.0).roundToInt()
            return CompressionPlan(
                videoBitrate = when (preset) {
                    CompressorPreset.BALANCED -> 1_600_000
                    CompressorPreset.ULTRA -> 550_000
                    else -> 900_000
                },
                audioBitrate = when (preset) {
                    CompressorPreset.BALANCED -> 128_000
                    CompressorPreset.ULTRA -> 64_000
                    else -> 96_000
                },
                estimatedBytes = null,
                savedPct = savedPct,
            )
        }

        val duration = max(1.0, source.durationSec)
        val parsedMb = max(0.5, customTargetMbInput.replace(',', '.').toDoubleOrNull() ?: 1.0)
        val desiredTotalBytes = if (preset == CompressorPreset.CUSTOM) {
            min(source.sizeBytes * 0.95, parsedMb * 1_048_576.0 * 0.96)
        } else {
            source.sizeBytes * preset.ratio * 0.97
        }

        val desiredTotalBps = max(200_000, ((desiredTotalBytes * 8.0) / duration).roundToInt())
        val ratioVsSource = desiredTotalBytes / max(1.0, source.sizeBytes.toDouble())

        var audioBitrate = when {
            preset == CompressorPreset.BALANCED || (preset == CompressorPreset.CUSTOM && ratioVsSource >= 0.45) -> 128_000
            preset == CompressorPreset.ULTRA || (preset == CompressorPreset.CUSTOM && ratioVsSource <= 0.25) -> 64_000
            else -> 96_000
        }
        audioBitrate = min(audioBitrate, max(32_000, (desiredTotalBps * 0.25).roundToInt()))

        val videoBitrate = (desiredTotalBps - audioBitrate).coerceIn(140_000, 10_000_000)
        val estimatedBytes = (((videoBitrate + audioBitrate) / 8.0) * duration).roundToLong()
        val savedPct = if (source.sizeBytes > 0L) {
            ((1.0 - estimatedBytes.toDouble() / source.sizeBytes.toDouble()) * 100.0).roundToInt().coerceIn(0, 95)
        } else {
            0
        }

        return CompressionPlan(
            videoBitrate = videoBitrate,
            audioBitrate = audioBitrate,
            estimatedBytes = estimatedBytes,
            savedPct = savedPct,
        )
    }

    fun shouldShowResolutionTip(
        source: VideoSourceMeta?,
        resolution: CompressorResolution,
        plan: CompressionPlan,
    ): Boolean = source != null &&
        resolution == CompressorResolution.ORIGINAL &&
        source.shortSide >= 1080 &&
        plan.videoBitrate < 900_000

    fun computeActualSavedPct(sourceBytes: Long, outputBytes: Long): Int? {
        if (sourceBytes <= 0L || outputBytes <= 0L) return null
        return ((1.0 - outputBytes.toDouble() / sourceBytes.toDouble()) * 100.0).roundToInt().coerceIn(0, 99)
    }

    fun buildOutputFilename(sourceName: String, resolution: CompressorResolution, codec: CompressorCodec): String {
        val base = sourceName
            .substringBeforeLast('.')
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]+"), "_")
            .replace(Regex("\\s+"), "_")
            .trim('_', '.', ' ')
            .take(48)
            .ifBlank { "WorkKit_Video" }
        val resTag = if (resolution == CompressorResolution.ORIGINAL) "orig" else "${resolution.shortSidePx}p"
        val codecTag = if (codec == CompressorCodec.HEVC) "h265" else "h264"
        return "${base}_${resTag}_${codecTag}_${System.currentTimeMillis() % 10000}.mp4"
    }
}
