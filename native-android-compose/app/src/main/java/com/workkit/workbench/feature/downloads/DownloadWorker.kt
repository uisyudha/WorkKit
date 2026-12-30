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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DownloadWorkerEntryPoint {
    fun downloadDao(): DownloadDao
    fun okHttpClient(): OkHttpClient
}

private data class ProbeResult(
    val totalBytes: Long,
    val supportsRange: Boolean,
)

/**
 * Resumable HTTP Range CoroutineWorker backed by OkHttp + Room.
 *
 * - Probes `Accept-Ranges: bytes` & `Content-Length` via `HEAD` (falling back to `Range: bytes=0-0`).
 * - When supported and file >= 1 MB with `threads > 1`, downloads 2..6 parallel byte-range
 *   segments (`<id>.seg_<idx>.part`) and merges them cleanly upon completion.
 * - Otherwise gracefully falls back to single-stream resumable `<filename>.part` download.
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
        val requestedThreads = DownloadSegmentPlanner.clampThreads(
            inputData.getInt(KEY_THREADS, 3)
        )

        val deps = EntryPointAccessors.fromApplication(applicationContext, DownloadWorkerEntryPoint::class.java)
        val downloadDao = deps.downloadDao()
        val client = deps.okHttpClient()

        ensureChannel(applicationContext)

        val outputDir = File(
            applicationContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: applicationContext.filesDir,
            "WorkKit",
        ).apply { mkdirs() }
        val targetFile = File(outputDir, filename)

        downloadDao.upsert(
            DownloadEntity(
                id = id,
                title = filename,
                filename = filename,
                url = url,
                source = source,
                status = DownloadStatus.CONNECTING.name,
                progress = 0,
                downloadedBytes = 0L,
                totalBytes = 0L,
                supportsRange = false,
                targetDir = outputDir.absolutePath,
                errorMessage = null,
                createdAt = createdAt,
            )
        )

        try {
            val probe = probeServer(client, url)
            val useSegmented = DownloadSegmentPlanner.shouldUseSegmented(
                totalBytes = probe.totalBytes,
                supportsRange = probe.supportsRange,
                requestedThreads = requestedThreads,
            )

            if (useSegmented) {
                runSegmentedDownload(
                    id = id,
                    url = url,
                    filename = filename,
                    source = source,
                    createdAt = createdAt,
                    totalBytes = probe.totalBytes,
                    threads = requestedThreads,
                    outputDir = outputDir,
                    targetFile = targetFile,
                    downloadDao = downloadDao,
                    client = client,
                )
            } else {
                runSingleStreamDownload(
                    id = id,
                    url = url,
                    filename = filename,
                    source = source,
                    createdAt = createdAt,
                    outputDir = outputDir,
                    targetFile = targetFile,
                    downloadDao = downloadDao,
                    client = client,
                )
            }
        } catch (err: Exception) {
            val msg = err.message ?: "Gagal mengunduh berkas"
            downloadDao.updateStatus(id, DownloadStatus.FAILED.name, msg)
            Result.failure(workDataOf("error" to msg))
        }
    }

    private fun probeServer(client: OkHttpClient, url: String): ProbeResult {
        val headResult = runCatching {
            val req = Request.Builder().url(url).head().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                val contentLength = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                ProbeResult(
                    totalBytes = contentLength.coerceAtLeast(0L),
                    supportsRange = acceptRanges && contentLength > 0L,
                )
            }
        }.getOrNull()

        if (headResult != null && headResult.totalBytes > 0L) {
            return headResult
        }

        // Fallback probe with Range: bytes=0-0
        return runCatching {
            val req = Request.Builder().url(url).header("Range", "bytes=0-0").build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 206) {
                    val contentRange = resp.header("Content-Range").orEmpty()
                    val total = contentRange.substringAfter('/', "").trim().toLongOrNull() ?: 0L
                    ProbeResult(totalBytes = total, supportsRange = total > 0L)
                } else {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                    ProbeResult(totalBytes = len.coerceAtLeast(0L), supportsRange = false)
                }
            }
        }.getOrDefault(ProbeResult(totalBytes = 0L, supportsRange = false))
    }

    private suspend fun runSegmentedDownload(
        id: String,
        url: String,
        filename: String,
        source: String,
        createdAt: Long,
        totalBytes: Long,
        threads: Int,
        outputDir: File,
        targetFile: File,
        downloadDao: DownloadDao,
        client: OkHttpClient,
    ): Result {
        val segments = DownloadSegmentPlanner.computeSegments(totalBytes, threads)
        val segmentFiles = segments.map { File(outputDir, "$id.seg_${it.index}.part") }
        val combinedDownloaded = AtomicLong(0L)
        val lastEmitMs = AtomicLong(0L)

        // Pre-seed resume progress from already downloaded segment bytes
        segments.forEachIndexed { idx, seg ->
            val f = segmentFiles[idx]
            if (f.exists()) {
                val existing = f.length().coerceAtMost(seg.lengthBytes)
                combinedDownloaded.addAndGet(existing)
            }
        }

        coroutineScope {
            val tasks = segments.mapIndexed { idx, seg ->
                val segFile = segmentFiles[idx]
                async(Dispatchers.IO) {
                    var existing = if (segFile.exists()) segFile.length() else 0L
                    if (existing >= seg.lengthBytes) {
                        return@async true
                    }
                    val reqStart = seg.startByte + existing
                    val req = Request.Builder()
                        .url(url)
                        .header("Range", "bytes=$reqStart-${seg.endByte}")
                        .build()

                    client.newCall(req).execute().use { response ->
                        if (response.code != 206 && !(response.isSuccessful && existing == 0L && seg.startByte == 0L)) {
                            throw IllegalStateException("Server menolak Range segmen ${seg.index + 1} (HTTP ${response.code})")
                        }
                        val body = response.body ?: throw IllegalStateException("Respons segmen kosong")
                        RandomAccessFile(segFile, "rw").use { raf ->
                            raf.seek(existing)
                            val buffer = ByteArray(32 * 1024)
                            body.byteStream().use { input ->
                                while (existing < seg.lengthBytes) {
                                    if (isStopped) return@async false
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    val allowed = (seg.lengthBytes - existing).toInt().coerceAtMost(read)
                                    raf.write(buffer, 0, allowed)
                                    existing += allowed
                                    val totalDone = combinedDownloaded.addAndGet(allowed.toLong())

                                    val now = System.currentTimeMillis()
                                    val prevEmit = lastEmitMs.get()
                                    if (now - prevEmit > 350L && lastEmitMs.compareAndSet(prevEmit, now)) {
                                        val pct = DownloadSegmentPlanner.computeCombinedProgress(totalDone, totalBytes)
                                        downloadDao.upsert(
                                            DownloadEntity(
                                                id = id,
                                                title = filename,
                                                filename = filename,
                                                url = url,
                                                source = source,
                                                status = DownloadStatus.DOWNLOADING.name,
                                                progress = pct,
                                                downloadedBytes = totalDone.coerceAtMost(totalBytes),
                                                totalBytes = totalBytes,
                                                supportsRange = true,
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
                    }
                    true
                }
            }
            val outcomes = tasks.awaitAll()
            if (isStopped || outcomes.any { !it }) {
                val done = combinedDownloaded.get().coerceAtMost(totalBytes)
                downloadDao.upsert(
                    DownloadEntity(
                        id = id,
                        title = filename,
                        filename = filename,
                        url = url,
                        source = source,
                        status = DownloadStatus.PAUSED.name,
                        progress = DownloadSegmentPlanner.computeCombinedProgress(done, totalBytes),
                        downloadedBytes = done,
                        totalBytes = totalBytes,
                        supportsRange = true,
                        targetDir = outputDir.absolutePath,
                        errorMessage = null,
                        createdAt = createdAt,
                    )
                )
                return@coroutineScope Result.success()
            }
            null
        }?.let { return it }

        // Merge segments sequentially into target file
        if (targetFile.exists()) targetFile.delete()
        FileOutputStream(targetFile).use { output ->
            val buf = ByteArray(64 * 1024)
            segmentFiles.forEach { segFile ->
                FileInputStream(segFile).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                    }
                }
            }
        }
        segmentFiles.forEach { runCatching { it.delete() } }

        val finalSize = targetFile.length().coerceAtLeast(totalBytes)
        downloadDao.upsert(
            DownloadEntity(
                id = id,
                title = filename,
                filename = filename,
                url = url,
                source = source,
                status = DownloadStatus.COMPLETED.name,
                progress = 100,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                supportsRange = true,
                targetDir = targetFile.absolutePath,
                errorMessage = null,
                createdAt = createdAt,
            )
        )
        notifyProgress(applicationContext, id.hashCode(), filename, 100, true)
        return Result.success()
    }

    private suspend fun runSingleStreamDownload(
        id: String,
        url: String,
        filename: String,
        source: String,
        createdAt: Long,
        outputDir: File,
        targetFile: File,
        downloadDao: DownloadDao,
        client: OkHttpClient,
    ): Result {
        val partFile = File(outputDir, "$filename.part")
        var existingBytes = if (partFile.exists()) partFile.length() else 0L

        val reqBuilder = Request.Builder().url(url)
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val isPartial = response.code == 206
            if (!response.isSuccessful && !isPartial) {
                val msg = "HTTP ${response.code} ${response.message}"
                downloadDao.updateStatus(id, DownloadStatus.FAILED.name, msg)
                return Result.failure(workDataOf("error" to msg))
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
                                    progress = DownloadSegmentPlanner.computeCombinedProgress(downloaded, totalBytes),
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                    supportsRange = supportsRange,
                                    targetDir = outputDir.absolutePath,
                                    errorMessage = null,
                                    createdAt = createdAt,
                                )
                            )
                            return Result.success()
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        raf.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs > 400L) {
                            lastEmitMs = now
                            val pct = DownloadSegmentPlanner.computeCombinedProgress(downloaded, totalBytes)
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
            return Result.success()
        }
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
        const val KEY_THREADS = "dl_threads"
    }
}
