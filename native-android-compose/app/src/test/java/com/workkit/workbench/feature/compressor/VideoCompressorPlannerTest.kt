package com.workkit.workbench.feature.compressor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCompressorPlannerTest {

    private val sample1080p = VideoSourceMeta(
        uriString = "content://media/video/1",
        name = "Liburan: Pantai*2026.mp4",
        sizeBytes = 60L * 1_048_576L, // 60 MB
        width = 1920,
        height = 1080,
        durationSec = 60.0,
    )

    @Test
    fun `computeTargetDimensions handles landscape and portrait with even numbers`() {
        val landscape720 = VideoCompressorPlanner.computeTargetDimensions(sample1080p, CompressorResolution.P720)
        assertEquals(1280, landscape720.width)
        assertEquals(720, landscape720.height)

        val portrait = sample1080p.copy(width = 1080, height = 1920)
        val portrait720 = VideoCompressorPlanner.computeTargetDimensions(portrait, CompressorResolution.P720)
        assertEquals(720, portrait720.width)
        assertEquals(1280, portrait720.height)
    }

    @Test
    fun `isResolutionDisabled and resolveResolutionAfterPick guard small videos`() {
        val small480 = sample1080p.copy(width = 854, height = 480)
        assertFalse(VideoCompressorPlanner.isResolutionDisabled(CompressorResolution.ORIGINAL, small480))
        assertTrue(VideoCompressorPlanner.isResolutionDisabled(CompressorResolution.P720, small480))
        assertTrue(VideoCompressorPlanner.isResolutionDisabled(CompressorResolution.P480, small480))
        assertFalse(VideoCompressorPlanner.isResolutionDisabled(CompressorResolution.P360, small480))

        assertEquals(
            CompressorResolution.ORIGINAL,
            VideoCompressorPlanner.resolveResolutionAfterPick(CompressorResolution.P720, 854, 480),
        )
        assertEquals(
            CompressorResolution.P720,
            VideoCompressorPlanner.resolveResolutionAfterPick(CompressorResolution.P720, 1920, 1080),
        )
    }

    @Test
    fun `computeCompressionPlan computes balanced, compact, ultra, and custom targets`() {
        val balanced = VideoCompressorPlanner.computeCompressionPlan(sample1080p, CompressorPreset.BALANCED, "10")
        val ultra = VideoCompressorPlanner.computeCompressionPlan(sample1080p, CompressorPreset.ULTRA, "10")
        assertTrue(balanced.videoBitrate > ultra.videoBitrate)
        assertEquals(128_000, balanced.audioBitrate)
        assertEquals(64_000, ultra.audioBitrate)
        assertNotNull(balanced.estimatedBytes)
        assertTrue(ultra.savedPct > balanced.savedPct)

        val custom = VideoCompressorPlanner.computeCompressionPlan(sample1080p, CompressorPreset.CUSTOM, "12")
        assertNotNull(custom.estimatedBytes)
        assertTrue(custom.estimatedBytes!! < sample1080p.sizeBytes)
    }

    @Test
    fun `shouldShowResolutionTip warns only when 1080p original has tight bitrate`() {
        val tightPlan = CompressionPlan(videoBitrate = 700_000, audioBitrate = 64_000, estimatedBytes = 5_000_000L, savedPct = 80)
        assertTrue(VideoCompressorPlanner.shouldShowResolutionTip(sample1080p, CompressorResolution.ORIGINAL, tightPlan))
        assertFalse(VideoCompressorPlanner.shouldShowResolutionTip(sample1080p, CompressorResolution.P720, tightPlan))

        val highPlan = tightPlan.copy(videoBitrate = 2_500_000)
        assertFalse(VideoCompressorPlanner.shouldShowResolutionTip(sample1080p, CompressorResolution.ORIGINAL, highPlan))
    }

    @Test
    fun `format helpers and buildOutputFilename behave cleanly`() {
        assertEquals("1:00", VideoCompressorPlanner.formatDurationShort(60.0))
        assertEquals("1:01:05", VideoCompressorPlanner.formatDurationShort(3665.0))
        assertEquals("2.5 Mbps", VideoCompressorPlanner.formatBitrateMbps(2_500_000))
        assertEquals("850 kbps", VideoCompressorPlanner.formatBitrateMbps(850_000))
        assertEquals("60.0 MB", VideoCompressorPlanner.formatBytes(60L * 1_048_576L))
        assertEquals(67, VideoCompressorPlanner.computeActualSavedPct(60L, 20L))

        val outName = VideoCompressorPlanner.buildOutputFilename(sample1080p.name, CompressorResolution.P720, CompressorCodec.HEVC)
        assertTrue(outName.endsWith(".mp4"))
        assertTrue(outName.contains("720p_h265"))
        assertFalse(outName.contains(":"))
        assertFalse(outName.contains("*"))
    }
}
