package com.workkit.workbench.feature.editor

import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class EditorResolution(val shortSidePx: Int, val label: String) {
    ORIGINAL(0, "Original"),
    P1080(1080, "1080p"),
    P720(720, "720p"),
    P480(480, "480p"),
    P360(360, "360p"),
    CUSTOM(-1, "Custom"),
}

enum class EditorBitrateMode(val label: String) {
    AUTO("Auto"),
    TARGET_SIZE("Target MB"),
    CUSTOM_BITRATE("Bitrate"),
}

enum class EditorSpeedMode(val label: String, val description: String) {
    FAST("Auto HW", "Encoder hardware cepat dengan fallback otomatis"),
    BALANCED("Balanced", "Seimbang kecepatan & konsistensi ukuran"),
    QUALITY("Quality", "Mode VBR menjaga detail di bitrate ketat"),
    COPY("Lossless", "Berusaha menyalin stream tanpa re-encode bila kompatibel"),
}

enum class EditorCodec(val label: String, val badge: String) {
    H264("H.264", "H.264"),
    HEVC("H.265 (HEVC)", "H.265"),
}

enum class EditorScrubZoom(val spanSec: Double, val label: String) {
    FULL(0.0, "1×"),
    TEN_SEC(10.0, "10s"),
    THREE_SEC(3.0, "3s"),
}

data class CustomDimPreset(
    val label: String,
    val width: Int,
    val height: Int,
)

data class EditorClipMeta(
    val uid: String,
    val uriString: String,
    val name: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationSec: Double,
    val startSec: Double = 0.0,
    val endSec: Double = durationSec,
) {
    val trimmedDurationSec: Double
        get() = max(0.0, endSec - startSec)

    val isTrimmed: Boolean
        get() = startSec > 0.05 || endSec < durationSec - 0.05

    val shortSide: Int
        get() = max(144, min(width, height))
}

data class EditorHistorySnapshot(
    val clips: List<EditorClipMeta>,
    val selectedIndex: Int,
)

data class HighestClipMeta(
    val width: Int,
    val height: Int,
    val index: Int,
    val isMixed: Boolean,
)

data class EditorDimensions(
    val width: Int,
    val height: Int,
)

data class EditorTimelineOffset(
    val startOffsetSec: Double,
    val spanSec: Double,
)

data class EditorScrubWindow(
    val startSec: Double,
    val endSec: Double,
) {
    val spanSec: Double
        get() = max(0.1, endSec - startSec)
}

data class EditorExportPlan(
    val videoBitrate: Int,
    val audioBitrate: Int,
    val estimatedBytes: Long,
    val estSourceBps: Int,
)

object VideoEditorPlanner {
    val CUSTOM_DIM_PRESETS = listOf(
        CustomDimPreset("1080p HD", 1920, 1080),
        CustomDimPreset("9:16 Reels", 1080, 1920),
        CustomDimPreset("720p HD", 1280, 720),
        CustomDimPreset("Square", 1080, 1080),
    )

    fun toEvenDim(value: Double): Int {
        val even = (value / 2.0).roundToInt() * 2
        return max(144, even)
    }

    fun shortTime(sec: Double): String {
        if (!sec.isFinite() || sec < 0.0) return "00:00"
        val mins = floor(sec / 60.0).toInt()
        val secs = floor(sec % 60.0).toInt()
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun shortTimeDec(sec: Double): String {
        if (!sec.isFinite() || sec < 0.0) return "00:00.0"
        val mins = floor(sec / 60.0).toInt()
        val secs = floor(sec % 60.0).toInt()
        val dec = floor((sec % 1.0) * 10.0).toInt()
        return String.format(Locale.US, "%02d:%02d.%d", mins, secs, dec)
    }

    fun shortTimeMs(sec: Double): String {
        if (!sec.isFinite() || sec < 0.0) return "00:00.00"
        val mins = floor(sec / 60.0).toInt()
        val secs = floor(sec % 60.0).toInt()
        val cs = floor((sec % 1.0) * 100.0).toInt()
        return String.format(Locale.US, "%02d:%02d.%02d", mins, secs, cs)
    }

    fun formatBitrate(bps: Int): String {
        if (bps >= 1_000_000) {
            return String.format(Locale.US, "%.2f Mbps", bps / 1_000_000.0)
        }
        return "${(bps / 1000.0).roundToInt()} kbps"
    }

    fun defaultBitrateForResolution(shortSide: Int): Int = when {
        shortSide >= 2160 -> 12_000_000
        shortSide >= 1440 -> 8_000_000
        shortSide >= 1080 -> 4_500_000
        shortSide >= 720 -> 2_500_000
        shortSide >= 480 -> 1_200_000
        else -> 750_000
    }

    fun computeHighestClipMeta(clips: List<EditorClipMeta>): HighestClipMeta {
        if (clips.isEmpty()) {
            return HighestClipMeta(width = 1920, height = 1080, index = 0, isMixed = false)
        }
        var bestIdx = 0
        var bestPixels = clips[0].width.toLong() * clips[0].height.toLong()
        var isMixed = false
        for (i in 1 until clips.size) {
            val c = clips[i]
            if (c.width != clips[0].width || c.height != clips[0].height) {
                isMixed = true
            }
            val px = c.width.toLong() * c.height.toLong()
            if (px > bestPixels) {
                bestPixels = px
                bestIdx = i
            }
        }
        return HighestClipMeta(
            width = clips[bestIdx].width,
            height = clips[bestIdx].height,
            index = bestIdx,
            isMixed = isMixed,
        )
    }

    fun computeTargetDimensions(
        clips: List<EditorClipMeta>,
        resolution: EditorResolution,
        customWidth: String,
        customHeight: String,
    ): EditorDimensions {
        val highest = computeHighestClipMeta(clips)
        val maxW = highest.width.toDouble()
        val maxH = highest.height.toDouble()
        val maxShort = max(144.0, min(maxW, maxH))

        return when (resolution) {
            EditorResolution.ORIGINAL -> EditorDimensions(toEvenDim(maxW), toEvenDim(maxH))
            EditorResolution.CUSTOM -> {
                val parsedW = customWidth.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 144.0 } ?: maxW
                val parsedH = customHeight.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 144.0 } ?: maxH
                EditorDimensions(toEvenDim(parsedW.coerceAtMost(3840.0)), toEvenDim(parsedH.coerceAtMost(3840.0)))
            }
            else -> {
                val scale = resolution.shortSidePx.toDouble() / maxShort
                EditorDimensions(toEvenDim(maxW * scale), toEvenDim(maxH * scale))
            }
        }
    }

    fun computeTotalDuration(clips: List<EditorClipMeta>): Double =
        clips.sumOf { it.trimmedDurationSec }

    fun computeTimelineOffsets(clips: List<EditorClipMeta>): List<EditorTimelineOffset> {
        var acc = 0.0
        return clips.map { clip ->
            val span = clip.trimmedDurationSec
            val offset = EditorTimelineOffset(startOffsetSec = acc, spanSec = span)
            acc += span
            offset
        }
    }

    fun computeGlobalTimelineSec(
        clips: List<EditorClipMeta>,
        selectedIndex: Int,
        currentLocalSec: Double,
    ): Double {
        if (clips.isEmpty()) return 0.0
        val safeIdx = selectedIndex.coerceIn(0, clips.lastIndex)
        val offsets = computeTimelineOffsets(clips)
        val active = clips[safeIdx]
        val local = (currentLocalSec - active.startSec).coerceIn(0.0, active.trimmedDurationSec)
        return offsets[safeIdx].startOffsetSec + local
    }

    fun resolveGlobalSeek(
        clips: List<EditorClipMeta>,
        targetGlobalSec: Double,
    ): Pair<Int, Double> {
        if (clips.isEmpty()) return 0 to 0.0
        val offsets = computeTimelineOffsets(clips)
        for (i in clips.indices) {
            val off = offsets[i]
            if (targetGlobalSec <= off.startOffsetSec + off.spanSec || i == clips.lastIndex) {
                val localOffset = (targetGlobalSec - off.startOffsetSec).coerceIn(0.0, off.spanSec)
                return i to (clips[i].startSec + localOffset)
            }
        }
        val last = clips.last()
        return clips.lastIndex to last.endSec
    }

    fun computeScrubWindow(
        clip: EditorClipMeta?,
        zoom: EditorScrubZoom,
        anchorSec: Double,
    ): EditorScrubWindow {
        if (clip == null) return EditorScrubWindow(0.0, 1.0)
        val dur = max(0.1, clip.durationSec)
        if (zoom == EditorScrubZoom.FULL || dur <= zoom.spanSec) {
            return EditorScrubWindow(0.0, dur)
        }
        val half = zoom.spanSec / 2.0
        val start = (anchorSec - half).coerceIn(0.0, dur - zoom.spanSec)
        return EditorScrubWindow(start, start + zoom.spanSec)
    }

    fun computeExportPlan(
        clips: List<EditorClipMeta>,
        targetDims: EditorDimensions,
        bitrateMode: EditorBitrateMode,
        customTargetMb: String,
        customBitrateKbps: String,
    ): EditorExportPlan {
        val totalOutDuration = max(0.5, computeTotalDuration(clips))
        val targetShort = min(targetDims.width, targetDims.height)

        val totalSrcBytes = clips.sumOf { c ->
            val ratio = if (c.durationSec > 0.0) c.trimmedDurationSec / c.durationSec else 1.0
            c.sizeBytes * ratio
        }
        val estSourceBps = if (clips.isNotEmpty()) {
            ((totalSrcBytes * 8.0) / totalOutDuration).roundToInt()
        } else {
            defaultBitrateForResolution(targetShort)
        }

        return when (bitrateMode) {
            EditorBitrateMode.TARGET_SIZE -> {
                val parsedMb = max(0.5, customTargetMb.replace(',', '.').toDoubleOrNull() ?: 1.0)
                val desiredTotalBytes = parsedMb * 1_048_576.0 * 0.96
                val desiredTotalBps = max(180_000, ((desiredTotalBytes * 8.0) / totalOutDuration).roundToInt())
                val audioBitrate = min(
                    if (desiredTotalBps <= 450_000) 64_000 else 128_000,
                    max(32_000, (desiredTotalBps * 0.22).roundToInt()),
                )
                val videoBitrate = (desiredTotalBps - audioBitrate).coerceIn(120_000, 25_000_000)
                val estimatedBytes = (((videoBitrate + audioBitrate) / 8.0) * totalOutDuration).roundToLong()
                EditorExportPlan(videoBitrate, audioBitrate, estimatedBytes, estSourceBps)
            }
            EditorBitrateMode.CUSTOM_BITRATE -> {
                val parsedKbps = (customBitrateKbps.toDoubleOrNull() ?: 2500.0).coerceIn(120.0, 35_000.0)
                val videoBitrate = (parsedKbps * 1000.0).roundToInt()
                val audioBitrate = when {
                    videoBitrate < 700_000 -> 64_000
                    videoBitrate < 1_400_000 -> 96_000
                    else -> 128_000
                }
                val estimatedBytes = (((videoBitrate + audioBitrate) / 8.0) * totalOutDuration).roundToLong()
                EditorExportPlan(videoBitrate, audioBitrate, estimatedBytes, estSourceBps)
            }
            EditorBitrateMode.AUTO -> {
                val resDefault = defaultBitrateForResolution(targetShort)
                val videoBitrate = if (clips.isNotEmpty()) {
                    estSourceBps
                        .times(0.95)
                        .coerceAtMost(resDefault * 1.4)
                        .coerceAtLeast(resDefault * 0.75)
                        .coerceIn(400_000.0, 18_000_000.0)
                        .roundToInt()
                } else {
                    resDefault
                }
                val audioBitrate = 128_000
                val estimatedBytes = (((videoBitrate + audioBitrate) / 8.0) * totalOutDuration).roundToLong()
                EditorExportPlan(videoBitrate, audioBitrate, estimatedBytes, estSourceBps)
            }
        }
    }

    fun applyClipTrim(clip: EditorClipMeta, nextStart: Double, nextEnd: Double): EditorClipMeta {
        val minSpan = min(0.3, clip.durationSec * 0.5)
        val clampedStart = nextStart.coerceIn(0.0, max(0.0, nextEnd - minSpan))
        val clampedEnd = nextEnd.coerceIn(min(clip.durationSec, clampedStart + minSpan), clip.durationSec)
        return clip.copy(startSec = clampedStart, endSec = clampedEnd)
    }

    fun splitClipAt(
        clips: List<EditorClipMeta>,
        selectedIndex: Int,
        currentSec: Double,
        newUid: String,
    ): Triple<List<EditorClipMeta>, Int, Double>? {
        if (clips.isEmpty()) return null
        val safeIdx = selectedIndex.coerceIn(0, clips.lastIndex)
        val active = clips[safeIdx]
        val span = active.trimmedDurationSec
        if (span < 0.7) return null

        val splitPoint = if (currentSec > active.startSec + 0.3 && currentSec < active.endSec - 0.3) {
            currentSec
        } else {
            active.startSec + span / 2.0
        }

        val first = active.copy(endSec = splitPoint)
        val second = active.copy(uid = newUid, startSec = splitPoint)
        val next = clips.toMutableList()
        next.removeAt(safeIdx)
        next.add(safeIdx, first)
        next.add(safeIdx + 1, second)
        return Triple(next, safeIdx + 1, splitPoint)
    }

    fun moveClip(
        clips: List<EditorClipMeta>,
        selectedIndex: Int,
        delta: Int,
    ): Pair<List<EditorClipMeta>, Int> {
        if (clips.size < 2) return clips to selectedIndex
        val safeIdx = selectedIndex.coerceIn(0, clips.lastIndex)
        val target = safeIdx + delta
        if (target !in clips.indices) return clips to safeIdx
        val next = clips.toMutableList()
        val moved = next.removeAt(safeIdx)
        next.add(target, moved)
        return next to target
    }

    fun duplicateClip(
        clips: List<EditorClipMeta>,
        selectedIndex: Int,
        newUid: String,
    ): Pair<List<EditorClipMeta>, Int> {
        if (clips.isEmpty()) return clips to selectedIndex
        val safeIdx = selectedIndex.coerceIn(0, clips.lastIndex)
        val copy = clips[safeIdx].copy(uid = newUid)
        val next = clips.toMutableList()
        next.add(safeIdx + 1, copy)
        return next to (safeIdx + 1)
    }

    fun removeClip(
        clips: List<EditorClipMeta>,
        selectedIndex: Int,
    ): Pair<List<EditorClipMeta>, Int> {
        if (clips.isEmpty()) return clips to 0
        val safeIdx = selectedIndex.coerceIn(0, clips.lastIndex)
        if (clips.size == 1) return emptyList<EditorClipMeta>() to 0
        val next = clips.filterIndexed { i, _ -> i != safeIdx }
        val nextSelected = if (safeIdx >= next.size) next.lastIndex else safeIdx
        return next to nextSelected
    }

    fun buildOutputFilename(clipCount: Int, resolution: EditorResolution, codec: EditorCodec): String {
        val resTag = if (resolution == EditorResolution.ORIGINAL) "orig" else if (resolution == EditorResolution.CUSTOM) "custom" else "${resolution.shortSidePx}p"
        val codecTag = if (codec == EditorCodec.HEVC) "h265" else "h264"
        return "WorkKit_Edit_${clipCount}c_${resTag}_${codecTag}_${System.currentTimeMillis() % 10000}.mp4"
    }
}
