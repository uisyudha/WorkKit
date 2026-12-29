package com.workkit.workbench.feature.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.workkit.workbench.core.database.DownloadDao
import com.workkit.workbench.core.database.DownloadEntity
import com.workkit.workbench.domain.model.DownloadStatus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DownloadWorkerEntryPoint {
    fun downloadDao(): DownloadDao
    fun okHttpClient(): OkHttpClient
}

/**
 * Resumable HTTP Range CoroutineWorker backed by OkHttp + Room.
 * Writes to `<filename>.part` so paused or interrupted transfers resume seamlessly
 * using `Range: bytes=<existing>-` whenever the server supports byte ranges.
 */
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(KEY_ID) ?: return@withContext Result.failure()
        val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val filename = sanitizeFilename(inputData.getString(KEY_FILENAME) ?: "download_${System.currentTimeMillis()}")
        val source = inputData.getString(KEY_SOURCE) ?: "direct"
        val createdAt = inputData.getLong(KEY_CREATED_AT, System.currentTimeMillis())

        val deps = EntryPointAccessors.fromApplication(applicationContext, DownloadWorkerEntryPoint::class.java)
        val downloadDao = deps.downloadDao()
        val client = deps.okHttpClient()

        ensureChannel(applicationContext)

        val outputDir = File(
            applicationContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: applicationContext.filesDir,
            "WorkKit",
        ).apply { mkdirs() }
        val targetFile = File(outputDir, filename)
        val partFile = File(outputDir, "$filename.part")

        var existingBytes = if (partFile.exists()) partFile.length() else 0L

        downloadDao.upsert(
            DownloadEntity(
                id = id,
                title = filename,
                filename = filename,
                url = url,
                source = source,
                status = DownloadStatus.CONNECTING.name,
                progress = 0,
                downloadedBytes = existingBytes,
                totalBytes = 0L,
                supportsRange = false,
                targetDir = outputDir.absolutePath,
                errorMessage = null,
                createdAt = createdAt,
            )
        )

        val reqBuilder = Request.Builder().url(url)
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        try {
            client.newCall(reqBuilder.build()).execute().use { response ->
                val isPartial = response.code == 206
                if (!response.isSuccessful && !isPartial) {
                    val msg = "HTTP ${response.code} ${response.message}"
                    downloadDao.updateStatus(id, DownloadStatus.FAILED.name, msg)
                    return@withContext Result.failure(workDataOf("error" to msg))
                }

                val acceptRanges = response.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                val supportsRange = isPartial || acceptRanges
                val body = response.body ?: throw IllegalStateException("Respons kosong dari server")
                val contentLen = body.contentLength()

                val totalBytes = when {
                    isPartial && contentLen > 0 -> existingBytes + contentLen
                    !isPartial && contentLen > 0 -> contentLen
                    else -> 0L
                }

                if (!isPartial && existingBytes > 0L) {
                    // Server ignored Range header; restart cleanly from 0
                    existingBytes = 0L
                    if (partFile.exists()) partFile.delete()
                }

                var downloaded = existingBytes
                var lastEmitMs = 0L

                RandomAccessFile(partFile, "rw").use { raf ->
                    raf.seek(downloaded)
                    val buffer = ByteArray(32 * 1024)
                    body.byteStream().use { input ->
                        while (true) {
                            if (isStopped) {
                                downloadDao.upsert(
                                    DownloadEntity(
                                        id = id,
                                        title = filename,
                                        filename = filename,
                                        url = url,
                                        source = source,
                                        status = DownloadStatus.PAUSED.name,
                                        progress = calcProgress(downloaded, totalBytes),
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        supportsRange = supportsRange,
                                        targetDir = outputDir.absolutePath,
                                        errorMessage = null,
                                        createdAt = createdAt,
                                    )
                                )
                                return@withContext Result.success()
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            raf.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs > 400L) {
                                lastEmitMs = now
                                val pct = calcProgress(downloaded, totalBytes)
                                downloadDao.upsert(
                                    DownloadEntity(
                                        id = id,
                                        title = filename,
                                        filename = filename,
                                        url = url,
                                        source = source,
                                        status = DownloadStatus.DOWNLOADING.name,
                                        progress = pct,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        supportsRange = supportsRange,
                                        targetDir = outputDir.absolutePath,
                                        errorMessage = null,
                                        createdAt = createdAt,
                                    )
                                )
                                notifyProgress(applicationContext, id.hashCode(), filename, pct, false)
                            }
                        }
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                downloadDao.upsert(
                    DownloadEntity(
                        id = id,
                        title = filename,
                        filename = filename,
                        url = url,
                        source = source,
                        status = DownloadStatus.COMPLETED.name,
                        progress = 100,
                        downloadedBytes = downloaded,
                        totalBytes = if (totalBytes > 0) totalBytes else downloaded,
                        supportsRange = supportsRange,
                        targetDir = targetFile.absolutePath,
                        errorMessage = null,
                        createdAt = createdAt,
                    )
                )
                notifyProgress(applicationContext, id.hashCode(), filename, 100, true)
                Result.success()
            }
        } catch (err: Exception) {
            val msg = err.message ?: "Gagal mengunduh berkas"
            downloadDao.updateStatus(id, DownloadStatus.FAILED.name, msg)
            Result.failure(workDataOf("error" to msg))
        }
    }

    private fun calcProgress(downloaded: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
    }

    private fun sanitizeFilename(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_')
        return if (cleaned.isNotBlank()) cleaned.take(90) else "download_${System.currentTimeMillis()}"
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Unduhan WorkBench", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
    }

    private fun notifyProgress(ctx: Context, notifId: Int, filename: String, progress: Int, done: Boolean) {
        runCatching {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(filename)
                .setContentText(if (done) "Unduhan selesai" else "Mengunduh $progress%")
                .setProgress(100, progress, progress == 0 && !done)
                .setOngoing(!done)
                .build()
            nm.notify(notifId, notif)
        }
    }

    companion object {
        const val CHANNEL_ID = "workbench_downloads"
        const val KEY_ID = "dl_id"
        const val KEY_URL = "dl_url"
        const val KEY_FILENAME = "dl_filename"
        const val KEY_SOURCE = "dl_source"
        const val KEY_CREATED_AT = "dl_created_at"
    }
}
