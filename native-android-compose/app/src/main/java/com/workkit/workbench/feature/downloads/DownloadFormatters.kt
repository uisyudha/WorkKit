package com.workkit.workbench.feature.downloads

import com.workkit.workbench.domain.model.DownloadStatus
import java.util.Locale

data class TransferSample(
    val bytes: Long,
    val timestampMs: Long,
    val smoothedSpeedBps: Double,
)

object DownloadFormatters {
    private const val KB = 1024.0
    private const val MB = 1_048_576.0
    private const val GB = 1_073_741_824.0

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= GB.toLong() -> String.format(Locale.US, "%.2f GB", safe / GB)
            safe >= MB.toLong() -> String.format(Locale.US, "%.1f MB", safe / MB)
            safe >= KB.toLong() -> String.format(Locale.US, "%.1f KB", safe / KB)
            else -> "$safe B"
        }
    }

    fun computeSpeedBps(deltaBytes: Long, deltaMs: Long): Double {
        if (deltaBytes <= 0L || deltaMs <= 0L) return 0.0
        return (deltaBytes.toDouble() * 1000.0) / deltaMs.toDouble()
    }

    fun smoothSpeed(previousBps: Double, sampleBps: Double, alpha: Double = 0.35): Double {
        if (sampleBps <= 0.0) return 0.0
        if (previousBps <= 0.0) return sampleBps
        return (alpha * sampleBps) + ((1.0 - alpha) * previousBps)
    }

    fun formatSpeed(bytesPerSec: Double): String {
        if (bytesPerSec <= 0.0) return "-"
        return when {
            bytesPerSec >= GB -> String.format(Locale.US, "%.2f GB/s", bytesPerSec / GB)
            bytesPerSec >= MB -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / MB)
            bytesPerSec >= KB -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / KB)
            else -> String.format(Locale.US, "%.0f B/s", bytesPerSec)
        }
    }

    fun computeEtaSeconds(downloadedBytes: Long, totalBytes: Long, speedBps: Double): Long? {
        if (totalBytes <= 0L || speedBps <= 0.0) return null
        val remaining = totalBytes - downloadedBytes
        if (remaining <= 0L) return 0L
        return (remaining.toDouble() / speedBps).toLong()
    }

    fun formatEta(etaSeconds: Long?): String {
        if (etaSeconds == null || etaSeconds < 0L) return "-"
        val h = etaSeconds / 3600L
        val m = (etaSeconds % 3600L) / 60L
        val s = etaSeconds % 60L
        return when {
            h > 0L -> String.format(Locale.US, "%dj %02dm", h, m)
            m > 0L -> String.format(Locale.US, "%dm %02dd", m, s)
            else -> "${s}d"
        }
    }

    fun statusLabel(status: DownloadStatus): String = when (status) {
        DownloadStatus.QUEUED -> "Antre"
        DownloadStatus.CONNECTING -> "Menghubungkan"
        DownloadStatus.DOWNLOADING -> "Mengunduh"
        DownloadStatus.PAUSED -> "Dijeda"
        DownloadStatus.COMPLETED -> "Selesai"
        DownloadStatus.FAILED -> "Gagal"
        DownloadStatus.CANCELLED -> "Dibatalkan"
        DownloadStatus.WAITING_WIFI -> "Menunggu Wi-Fi"
    }
}
