package com.workkit.workbench.feature.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSegmentPlannerTest {

    @Test
    fun clampThreads_enforcesRangeOneToSix() {
        assertEquals(1, DownloadSegmentPlanner.clampThreads(-5))
        assertEquals(1, DownloadSegmentPlanner.clampThreads(0))
        assertEquals(3, DownloadSegmentPlanner.clampThreads(3))
        assertEquals(6, DownloadSegmentPlanner.clampThreads(12))
    }

    @Test
    fun shouldUseSegmented_requiresRangeSizeAndMultipleThreads() {
        assertTrue(DownloadSegmentPlanner.shouldUseSegmented(5_000_000L, supportsRange = true, requestedThreads = 4))
        assertFalse(DownloadSegmentPlanner.shouldUseSegmented(5_000_000L, supportsRange = false, requestedThreads = 4))
        assertFalse(DownloadSegmentPlanner.shouldUseSegmented(500_000L, supportsRange = true, requestedThreads = 4))
        assertFalse(DownloadSegmentPlanner.shouldUseSegmented(5_000_000L, supportsRange = true, requestedThreads = 1))
    }

    @Test
    fun computeSegments_coversEveryByteWithoutGapsOrOverlap() {
        val total = 10_000_003L
        val segments = DownloadSegmentPlanner.computeSegments(total, requestedThreads = 4)
        assertEquals(4, segments.size)
        assertEquals(0L, segments.first().startByte)
        assertEquals(total - 1L, segments.last().endByte)
        assertEquals(total, segments.sumOf { it.lengthBytes })
        for (i in 1 until segments.size) {
            assertEquals(segments[i - 1].endByte + 1L, segments[i].startByte)
        }
    }

    @Test
    fun computeSegments_reducesCountForSmallFiles() {
        val segments = DownloadSegmentPlanner.computeSegments(
            totalBytes = 400_000L,
            requestedThreads = 6,
            minChunkBytes = 250_000L,
        )
        assertEquals(1, segments.size)
        assertEquals(0L, segments[0].startByte)
        assertEquals(399_999L, segments[0].endByte)
    }

    @Test
    fun computeCombinedProgress_clampsSafely() {
        assertEquals(0, DownloadSegmentPlanner.computeCombinedProgress(500L, 0L))
        assertEquals(50, DownloadSegmentPlanner.computeCombinedProgress(500L, 1000L))
        assertEquals(100, DownloadSegmentPlanner.computeCombinedProgress(1500L, 1000L))
    }
}
