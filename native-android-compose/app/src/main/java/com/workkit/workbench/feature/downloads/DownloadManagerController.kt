package com.workkit.workbench.feature.downloads

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.DownloadDao
import com.workkit.workbench.core.database.DownloadEntity
import com.workkit.workbench.domain.model.DownloadItem
import com.workkit.workbench.domain.model.DownloadStatus
import com.workkit.workbench.domain.model.LogLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadManagerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao,
    private val appLogger: AppLogger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    fun enqueueHttpDownload(
        url: String,
        filenameHint: String? = null,
        source: String = "direct",
        wifiOnly: Boolean = false,
        threadCount: Int = 3,
    ) {
        val trimmedUrl = url.trim()
        val id = "dl_${UUID.randomUUID().toString().take(8)}"
        val filename = filenameHint?.takeIf { it.isNotBlank() } ?: guessFilename(trimmedUrl)
        val createdAt = System.currentTimeMillis()
        val clampedThreads = DownloadSegmentPlanner.clampThreads(threadCount)

        scope.launch {
            downloadDao.upsert(
                DownloadEntity(
                    id = id,
                    title = filename,
                    filename = filename,
                    url = trimmedUrl,
                    source = source,
                    status = DownloadStatus.QUEUED.name,
                    progress = 0,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    supportsRange = true,
                    targetDir = "Downloads/WorkKit",
                    errorMessage = null,
                    createdAt = createdAt,
                )
            )
            scheduleWorker(id, trimmedUrl, filename, source, createdAt, wifiOnly, clampedThreads)
            appLogger.log(
                "Download Manager",
                "ENQUEUE",
                "Unduhan dijadwalkan ($clampedThreads koneksi): $filename",
                LogLevel.INFO,
            )
        }
    }

    fun registerMagnetInspection(rawMagnet: String): ParsedMagnetInfo? {
        val info = TorrentParser.parseMagnet(rawMagnet) ?: return null
        val id = "tor_${info.infoHash.take(8)}"
        scope.launch {
            downloadDao.upsert(
                DownloadEntity(
                    id = id,
                    title = info.displayName,
                    filename = "${info.displayName} (${info.trackers.size} tracker)",
                    url = info.magnetUri,
                    source = "torrent",
                    status = DownloadStatus.PAUSED.name,
                    progress = 0,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    supportsRange = false,
                    targetDir = "Torrent Metadata",
                    errorMessage = "Inspeksi metadata magnet berhasil. Mesin peer P2P tidak dibundel.",
                    createdAt = System.currentTimeMillis(),
                )
            )
            appLogger.log("Download Manager", "TORRENT_INSPECT", "Magnet diparse: ${info.displayName}")
        }
        return info
    }

    fun registerTorrentFileInspection(bytes: ByteArray, fallbackName: String = "torrent"): ParsedTorrentFile? {
        val parsed = TorrentParser.parseTorrentBytes(bytes, fallbackName) ?: return null
        val id = "tor_${parsed.infoHash.take(8)}"
        scope.launch {
            downloadDao.upsert(
                DownloadEntity(
                    id = id,
                    title = parsed.name,
                    filename = "${parsed.name} (${parsed.files.size} berkas · ${parsed.trackers.size} tracker)",
                    url = "urn:btih:${parsed.infoHash}",
                    source = "torrent",
                    status = DownloadStatus.PAUSED.name,
                    progress = 0,
                    downloadedBytes = 0L,
                    totalBytes = parsed.totalBytes,
                    supportsRange = false,
                    targetDir = "Torrent Metadata",
                    errorMessage = "Inspeksi berkas .torrent berhasil (SHA-1: ${parsed.infoHash.take(12)}...). Mesin peer P2P tidak dibundel.",
                    createdAt = System.currentTimeMillis(),
                )
            )
            appLogger.log(
                "Download Manager",
                "TORRENT_FILE_INSPECT",
                "Berkas .torrent diparse: ${parsed.name} (${parsed.files.size} berkas)",
            )
        }
        return parsed
    }

    fun pauseDownload(id: String) {
        workManager.cancelUniqueWork(uniqueName(id))
        scope.launch {
            downloadDao.updateStatus(id, DownloadStatus.PAUSED.name)
            appLogger.log("Download Manager", "PAUSE", "Unduhan dijeda ($id)")
        }
    }

    fun resumeDownload(item: DownloadItem, wifiOnly: Boolean, threadCount: Int = 3) {
        if (item.source == "torrent") return
        val clampedThreads = DownloadSegmentPlanner.clampThreads(threadCount)
        scope.launch {
            downloadDao.updateStatus(item.id, DownloadStatus.QUEUED.name)
            scheduleWorker(item.id, item.url, item.filename, item.source, item.createdAt, wifiOnly, clampedThreads)
            appLogger.log("Download Manager", "RESUME", "Melanjutkan unduhan ($clampedThreads koneksi): ${item.filename}")
        }
    }

    fun cancelDownload(id: String) {
        workManager.cancelUniqueWork(uniqueName(id))
        scope.launch {
            downloadDao.updateStatus(id, DownloadStatus.CANCELLED.name)
            appLogger.log("Download Manager", "CANCEL", "Unduhan dibatalkan ($id)", LogLevel.WARNING)
        }
    }

    fun deleteDownload(id: String) {
        workManager.cancelUniqueWork(uniqueName(id))
        scope.launch {
            downloadDao.deleteById(id)
        }
    }

    private fun scheduleWorker(
        id: String,
        url: String,
        filename: String,
        source: String,
        createdAt: Long,
        wifiOnly: Boolean,
        threadCount: Int,
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_ID to id,
                    DownloadWorker.KEY_URL to url,
                    DownloadWorker.KEY_FILENAME to filename,
                    DownloadWorker.KEY_SOURCE to source,
                    DownloadWorker.KEY_CREATED_AT to createdAt,
                    DownloadWorker.KEY_THREADS to DownloadSegmentPlanner.clampThreads(threadCount),
                )
            )
            .addTag(id)
            .build()

        workManager.enqueueUniqueWork(uniqueName(id), ExistingWorkPolicy.REPLACE, request)
    }

    private fun uniqueName(id: String): String = "workbench_dl_$id"

    private fun guessFilename(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val last = clean.substringAfterLast('/')
        return if (last.contains('.') && last.length in 3..80) last else "file_${System.currentTimeMillis()}"
    }
}
