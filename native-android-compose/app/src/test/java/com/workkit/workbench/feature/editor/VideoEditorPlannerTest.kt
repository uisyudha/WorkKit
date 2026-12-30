package com.workkit.workbench.feature.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoEditorPlannerTest {

    private val clipA = EditorClipMeta(
        uid = "a",
        uriString = "content://media/video/1",
        name = "intro.mp4",
        sizeBytes = 20L * 1_048_576L,
        width = 1920,
        height = 1080,
        durationSec = 20.0,
        startSec = 2.0,
        endSec = 12.0,
    )

    private val clipB = EditorClipMeta(
        uid = "b",
        uriString = "content://media/video/2",
        name = "main.mp4",
        sizeBytes = 15L * 1_048_576L,
        width = 1280,
        height = 720,
        durationSec = 15.0,
        startSec = 0.0,
        endSec = 15.0,
    )

    @Test
    fun `computeHighestClipMeta and target dimensions handle mixed clips and custom presets`() {
        val highest = VideoEditorPlanner.computeHighestClipMeta(listOf(clipB, clipA))
        assertEquals(1920, highest.width)
        assertEquals(1080, highest.height)
        assertEquals(1, highest.index)
        assertTrue(highest.isMixed)

        val dims720 = VideoEditorPlanner.computeTargetDimensions(listOf(clipA, clipB), EditorResolution.P720, "1080", "1920")
        assertEquals(1280, dims720.width)
        assertEquals(720, dims720.height)

        val customReels = VideoEditorPlanner.computeTargetDimensions(listOf(clipA), EditorResolution.CUSTOM, "1080", "1920")
        assertEquals(1080, customReels.width)
        assertEquals(1920, customReels.height)
    }

    @Test
    fun `timeline offsets, global seek, and scrub window work accurately`() {
        val clips = listOf(clipA, clipB)
        assertEquals(25.0, VideoEditorPlanner.computeTotalDuration(clips), 0.001)
        assertEquals(15.0, VideoEditorPlanner.computeGlobalTimelineSec(clips, 1, 5.0), 0.001)

        val (seekIdx, seekLocal) = VideoEditorPlanner.resolveGlobalSeek(clips, 14.0)
        assertEquals(1, seekIdx)
        assertEquals(4.0, seekLocal, 0.001)

        val win3s = VideoEditorPlanner.computeScrubWindow(clipA, EditorScrubZoom.THREE_SEC, 5.0)
        assertEquals(3.5, win3s.startSec, 0.001)
        assertEquals(6.5, win3s.endSec, 0.001)
    }

    @Test
    fun `split, move, duplicate, and remove clips behave cleanly`() {
        val splitRes = VideoEditorPlanner.splitClipAt(listOf(clipA), 0, 6.0, "a2")
        assertNotNull(splitRes)
        val (splitClips, splitIdx, splitPt) = splitRes!!
        assertEquals(2, splitClips.size)
        assertEquals(1, splitIdx)
        assertEquals(6.0, splitPt, 0.001)
        assertEquals(6.0, splitClips[0].endSec, 0.001)
        assertEquals(6.0, splitClips[1].startSec, 0.001)

        val (moved, movedIdx) = VideoEditorPlanner.moveClip(listOf(clipA, clipB), 0, 1)
        assertEquals("b", moved[0].uid)
        assertEquals("a", moved[1].uid)
        assertEquals(1, movedIdx)

        val (duped, dupIdx) = VideoEditorPlanner.duplicateClip(listOf(clipA, clipB), 0, "a_copy")
        assertEquals(3, duped.size)
        assertEquals(1, dupIdx)
        assertEquals("a_copy", duped[1].uid)

        val (removed, remIdx) = VideoEditorPlanner.removeClip(duped, 1)
        assertEquals(2, removed.size)
        assertEquals(1, remIdx)
    }

    @Test
    fun `export plan computes auto, target-size, and custom bitrate modes`() {
        val clips = listOf(clipA, clipB)
        val dims = EditorDimensions(1920, 1080)

        val autoPlan = VideoEditorPlanner.computeExportPlan(clips, dims, EditorBitrateMode.AUTO, "20", "2500")
        assertTrue(autoPlan.videoBitrate >= 400_000)
        assertTrue(autoPlan.estimatedBytes > 0L)

        val targetPlan = VideoEditorPlanner.computeExportPlan(clips, dims, EditorBitrateMode.TARGET_SIZE, "10", "2500")
        assertTrue(targetPlan.estimatedBytes < 12L * 1_048_576L)

        val customPlan = VideoEditorPlanner.computeExportPlan(clips, dims, EditorBitrateMode.CUSTOM_BITRATE, "10", "3000")
        assertEquals(3_000_000, customPlan.videoBitrate)
    }

    @Test
    fun `time formatting and output filename helpers work accurately`() {
        assertEquals("01:05", VideoEditorPlanner.shortTime(65.0))
        assertEquals("01:05.4", VideoEditorPlanner.shortTimeDec(65.42))
        assertEquals("01:05.42", VideoEditorPlanner.shortTimeMs(65.429))
        assertEquals("4.50 Mbps", VideoEditorPlanner.formatBitrate(4_500_000))
        assertEquals("850 kbps", VideoEditorPlanner.formatBitrate(850_000))

        val outName = VideoEditorPlanner.buildOutputFilename(3, EditorResolution.P1080, EditorCodec.HEVC)
        assertTrue(outName.endsWith(".mp4"))
        assertTrue(outName.contains("3c_1080p_h265"))
        assertFalse(outName.contains(" "))
    }
}
