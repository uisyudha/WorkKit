package com.workkit.workbench.feature.downloads

import com.workkit.workbench.domain.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadFormattersTest {

    @Test
    fun formatBytes_scalesAcrossUnits() {
        assertEquals("0 B", DownloadFormatters.formatBytes(0))
        assertEquals("512 B", DownloadFormatters.formatBytes(512))
        assertEquals("2.0 KB", DownloadFormatters.formatBytes(2048))
        assertEquals("1.5 MB", DownloadFormatters.formatBytes(1_572_864))
        assertEquals("1.00 GB", DownloadFormatters.formatBytes(1_073_741_824))
    }

    @Test
    fun computeSpeedBps_andFormatSpeed() {
        val bps = DownloadFormatters.computeSpeedBps(deltaBytes = 1_048_576, deltaMs = 500)
        assertEquals(2_097_152.0, bps, 1.0)
        assertEquals("2.0 MB/s", DownloadFormatters.formatSpeed(bps))
        assertEquals("-", DownloadFormatters.formatSpeed(0.0))
        assertEquals("512 KB/s", DownloadFormatters.formatSpeed(512.0 * 1024.0))
    }

    @Test
    fun computeEtaSeconds_andFormatEta() {
        assertEquals(50L, DownloadFormatters.computeEtaSeconds(downloadedBytes = 500, totalBytes = 1000, speedBps = 10.0))
        assertNull(DownloadFormatters.computeEtaSeconds(downloadedBytes = 500, totalBytes = 0, speedBps = 10.0))
        assertNull(DownloadFormatters.computeEtaSeconds(downloadedBytes = 500, totalBytes = 1000, speedBps = 0.0))
        assertEquals("45d", DownloadFormatters.formatEta(45))
        assertEquals("2m 05d", DownloadFormatters.formatEta(125))
        assertEquals("1j 02m", DownloadFormatters.formatEta(3720))
        assertEquals("-", DownloadFormatters.formatEta(null))
    }

    @Test
    fun smoothSpeed_blendsPreviousAndNewSample() {
        val smoothed = DownloadFormatters.smoothSpeed(previousBps = 1000.0, sampleBps = 2000.0, alpha = 0.5)
        assertEquals(1500.0, smoothed, 0.01)
        assertEquals(2000.0, DownloadFormatters.smoothSpeed(previousBps = 0.0, sampleBps = 2000.0), 0.01)
    }

    @Test
    fun statusLabel_returnsLocalizedStrings() {
        assertEquals("Mengunduh", DownloadFormatters.statusLabel(DownloadStatus.DOWNLOADING))
        assertEquals("Menunggu Wi-Fi", DownloadFormatters.statusLabel(DownloadStatus.WAITING_WIFI))
        assertEquals("Selesai", DownloadFormatters.statusLabel(DownloadStatus.COMPLETED))
    }
}
