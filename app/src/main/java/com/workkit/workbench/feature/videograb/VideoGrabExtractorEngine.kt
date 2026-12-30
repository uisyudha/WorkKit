package com.workkit.workbench.feature.videograb

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.DownloadDao
import com.workkit.workbench.core.database.DownloadEntity
import com.workkit.workbench.domain.model.DownloadStatus
import com.workkit.workbench.domain.model.LogLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Invoked directly by Chaquopy Python `videograb_extractor.py` during progress hooks.
 * Kept from ProGuard stripping via proguard-rules.pro.
 */
class VideoGrabCallbackBridge(
    private val cancelledIds: ConcurrentHashMap<String, Boolean>,
    private val onProgressUpdate: (taskId: String, progress: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
) {
    fun isCancelled(taskId: String): Boolean = cancelledIds[taskId] == true

    fun emitProgress(taskId: String, progress: Int, downloadedBytes: Long, totalBytes: Long) {
        onProgressUpdate(taskId, progress.coerceIn(0, 100), downloadedBytes, totalBytes)
    }
}

@Singleton
class VideoGrabExtractorEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val downloadDao: DownloadDao,
    private val appLogger: AppLogger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancelledIds = ConcurrentHashMap<String, Boolean>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val lastDbSyncMs = ConcurrentHashMap<String, Long>()
    private val pythonLock = Any()

    private val _tasks = MutableStateFlow<List<VideoGrabTaskState>>(emptyList())
    val tasks: StateFlow<List<VideoGrabTaskState>> = _tasks.asStateFlow()

    private val callbackBridge = VideoGrabCallbackBridge(
        cancelledIds = cancelledIds,
        onProgressUpdate = { taskId, progress, downloaded, total ->
            updateTaskProgress(
                taskId = taskId,
                status = VideoGrabTaskStatus.DOWNLOADING,
                progress = progress,
                downloadedBytes = downloaded,
                totalBytes = total,
                detail = if (total > 0L) {
                    "${VideoGrabParser.formatBytes(downloaded)} / ${VideoGrabParser.formatBytes(total)}"
                } else if (downloaded > 0L) {
                    VideoGrabParser.formatBytes(downloaded)
                } else {
                    "Mengunduh stream..."
                },
            )
        },
    )

    private fun ensurePython(): Result<Python> = runCatching {
        synchronized(pythonLock) {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(context))
            }
            Python.getInstance()
        }
    }

    suspend fun inspect(rawUrl: String): Result<VideoGrabInspectResult> = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!VideoGrabParser.isValidHttpUrl(url)) {
            return@withContext Result.failure(
                IllegalArgumentException("Masukkan URL http:// atau https:// yang valid.")
            )
        }

        // Primary path: on-device Chaquopy Python yt-dlp extractor
        val pythonResult = ensurePython().mapCatching { py ->
            val module = py.getModule("videograb_extractor")
            val rawJson = module.callAttr("inspect_url", url, null).toString()
            VideoGrabParser.parseInspectJson(rawJson, url).getOrThrow()
        }

        if (pythonResult.isSuccess) {
            return@withContext pythonResult
        }

        val pyErr = pythonResult.exceptionOrNull()
        val needsWebView = (pyErr as? VideoGrabInspectException)?.needsWebView == true

        // Secondary fallback: probe direct media URL via OkHttp HEAD
        val directProbe = probeDirectUrl(url)
        if (directProbe != null) {
            return@withContext Result.success(directProbe)
        }

        // Enrich YouTube error with oEmbed title so the user gets helpful context
        val sourceType = VideoGrabParser.detectSourceType(url)
        val oembedTitle = if (sourceType == "youtube") fetchYouTubeOembedTitle(url) else null
        val errMessage = buildString {
            if (!oembedTitle.isNullOrBlank()) {
                append("\"$oembedTitle\" — ")
            }
            append(pyErr?.message?.take(220) ?: "Gagal memeriksa tautan media.")
        }

        Result.failure(VideoGrabInspectException(errMessage, needsWebView = needsWebView))
    }

    fun startDownload(
        info: VideoGrabInspectResult,
        option: MediaFormatOption,
        preferOriginalAudio: Boolean,
        videoOutputDir: String,
        audioOutputDir: String,
        autoRegisterGallery: Boolean,
    ): String {
        val taskId = "vg_${UUID.randomUUID().toString().take(8)}"
        val mode = if (option.mode == "mp3") VideoGrabMode.AUDIO else VideoGrabMode.MP4
        val ext = if (mode == VideoGrabMode.AUDIO) {
            if (option.ext.lowercase() in setOf("m4a", "webm", "ogg", "opus", "mp3", "aac")) option.ext.lowercase() else "m4a"
        } else {
            if (option.ext.lowercase() in setOf("mp4", "webm", "mov")) option.ext.lowercase() else "mp4"
        }
        val baseName = VideoGrabParser.sanitizeFilename(info.filename.ifBlank { info.title })
        val filename = "$baseName.$ext"
        val targetDir = if (mode == VideoGrabMode.AUDIO) audioOutputDir else videoOutputDir

        val initialTask = VideoGrabTaskState(
            id = taskId,
            url = info.url,
            title = info.title,
            mode = mode,
            qualityLabel = option.label,
            filename = filename,
            status = VideoGrabTaskStatus.EXTRACTING,
            progress = 2,
            totalBytes = option.sizeBytes ?: 0L,
            detail = "Menyiapkan ekstraktor Python yt-dlp...",
        )
        _tasks.update { listOf(initialTask) + it.take(19) }
        cancelledIds.remove(taskId)

        val job = scope.launch {
            appLogger.log("Video Grab", "START", "Memulai unduhan ${mode.label} (${option.label}): ${info.title}")
            val stagingDir = File(context.cacheDir, "videograb_staging/$taskId").apply { mkdirs() }
            try {
                syncTaskToRoom(
                    taskId = taskId,
                    title = info.title,
                    filename = filename,
                    url = info.url,
                    status = DownloadStatus.CONNECTING,
                    progress = 2,
                    downloaded = 0L,
                    total = option.sizeBytes ?: 0L,
                    targetDir = targetDir,
                    errorMessage = null,
                    createdAt = initialTask.createdAt,
                )

                val downloaded = executeDownloadPipeline(
                    taskId = taskId,
                    url = info.url,
                    title = info.title,
                    preferredFilename = filename,
                    mode = mode,
                    quality = option.quality,
                    preferredFormatId = option.formatId,
                    stagingDir = stagingDir,
                )

                if (isCancelled(taskId)) throw CancellationException("Dibatalkan oleh pengguna")

                var finalFile = downloaded.file
                var finalMime = downloaded.mimeType
                var finalFilename = downloaded.filename

                // Audio Only: extract standalone M4A audio track if we received a video container
                if (mode == VideoGrabMode.AUDIO) {
                    val lower = finalFile.name.lowercase()
                    if (lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".mkv")) {
                        updateTaskStatus(
                            taskId = taskId,
                            status = VideoGrabTaskStatus.MUXING,
                            progress = 96,
                            detail = "Mengekstrak trek audio M4A...",
                        )
                        val m4aFile = File(stagingDir, "${baseName}_audio.m4a")
                        val extracted = VideoGrabMuxer.extractAudioTrackToM4a(finalFile, m4aFile)
                        if (extracted) {
                            finalFile = m4aFile
                            finalMime = "audio/mp4"
                            finalFilename = "$baseName.m4a"
                        }
                    } else {
                        val realExt = VideoGrabParser.inferMediaExtension(finalFile.name, finalMime, mode)
                        finalFilename = "$baseName.$realExt"
                        finalMime = VideoGrabParser.inferMimeType(finalFilename, mode)
                    }
                } else {
                    val realExt = VideoGrabParser.inferMediaExtension(finalFile.name, finalMime, mode)
                    finalFilename = "${VideoGrabParser.sanitizeFilename(finalFilename.substringBeforeLast('.'))}.$realExt"
                    finalMime = VideoGrabParser.inferMimeType(finalFilename, mode)
                }

                updateTaskStatus(
                    taskId = taskId,
                    status = VideoGrabTaskStatus.SAVING,
                    progress = 98,
                    detail = "Menyimpan ke $targetDir...",
                )

                val savedPath = VideoGrabMuxer.saveToPublicMediaStore(
                    context = context,
                    sourceFile = finalFile,
                    displayName = finalFilename,
                    mimeType = finalMime,
                    isAudio = mode == VideoGrabMode.AUDIO,
                    relativeSubDir = targetDir,
                    autoRegisterGallery = autoRegisterGallery,
                ).getOrThrow()

                val finalBytes = finalFile.length()
                _tasks.update { list ->
                    list.map {
                        if (it.id == taskId) {
                            it.copy(
                                filename = finalFilename,
                                status = VideoGrabTaskStatus.COMPLETED,
                                progress = 100,
                                downloadedBytes = finalBytes,
                                totalBytes = finalBytes,
                                outputPath = savedPath,
                                detail = "Tersimpan di $savedPath",
                            )
                        } else {
                            it
                        }
                    }
                }
                syncTaskToRoom(
                    taskId = taskId,
                    title = info.title,
                    filename = finalFilename,
                    url = info.url,
                    status = DownloadStatus.COMPLETED,
                    progress = 100,
                    downloaded = finalBytes,
                    total = finalBytes,
                    targetDir = savedPath,
                    errorMessage = null,
                    createdAt = initialTask.createdAt,
                )
                appLogger.log(
                    "Video Grab",
                    "DONE",
                    "Selesai: $finalFilename (${VideoGrabParser.formatBytes(finalBytes)}) -> $savedPath",
                    LogLevel.SUCCESS,
                )
            } catch (e: CancellationException) {
                markTaskCancelled(taskId, info.title, filename, info.url, targetDir, initialTask.createdAt)
            } catch (e: Throwable) {
                if (isCancelled(taskId)) {
                    markTaskCancelled(taskId, info.title, filename, info.url, targetDir, initialTask.createdAt)
                } else {
                    val msg = e.message?.take(260) ?: "Terjadi kesalahan saat mengunduh media."
                    _tasks.update { list ->
                        list.map {
                            if (it.id == taskId) {
                                it.copy(
                                    status = VideoGrabTaskStatus.FAILED,
                                    detail = "Gagal mengunduh",
                                    errorMessage = msg,
                                )
                            } else {
                                it
                            }
                        }
                    }
                    syncTaskToRoom(
                        taskId = taskId,
                        title = info.title,
                        filename = filename,
                        url = info.url,
                        status = DownloadStatus.FAILED,
                        progress = 0,
                        downloaded = 0L,
                        total = option.sizeBytes ?: 0L,
                        targetDir = targetDir,
                        errorMessage = msg,
                        createdAt = initialTask.createdAt,
                    )
                    appLogger.log("Video Grab", "FAIL", "Gagal (${info.title}): $msg", LogLevel.ERROR, e.stackTraceToString().take(800))
                }
            } finally {
                activeJobs.remove(taskId)
                cancelledIds.remove(taskId)
                lastDbSyncMs.remove(taskId)
                runCatching { stagingDir.deleteRecursively() }
            }
        }

        activeJobs[taskId] = job
        return taskId
    }

    fun cancelTask(taskId: String) {
        cancelledIds[taskId] = true
        activeJobs[taskId]?.cancel()
        _tasks.update { list ->
            list.map {
                if (it.id == taskId && it.isActive) {
                    it.copy(status = VideoGrabTaskStatus.CANCELLED, detail = "Dibatalkan oleh pengguna")
                } else {
                    it
                }
            }
        }
        scope.launch {
            runCatching { downloadDao.updateStatus(taskId, DownloadStatus.CANCELLED.name, "Dibatalkan pengguna") }
            appLogger.log("Video Grab", "CANCEL", "Unduhan $taskId dibatalkan", LogLevel.WARNING)
        }
    }

    fun clearFinishedTasks() {
        _tasks.update { list -> list.filter { it.isActive } }
    }

    private fun isCancelled(taskId: String): Boolean = cancelledIds[taskId] == true

    private data class StagedMediaResult(
        val file: File,
        val filename: String,
        val mimeType: String,
    )

    private fun executeDownloadPipeline(
        taskId: String,
        url: String,
        title: String,
        preferredFilename: String,
        mode: VideoGrabMode,
        quality: String,
        preferredFormatId: String,
        stagingDir: File,
    ): StagedMediaResult {
        // Direct HTTP media link shortcut when URL itself is a playable file
        val isDirectUrl = VideoGrabParser.detectSourceType(url) == "direct"
        if (isDirectUrl) {
            val outFile = File(stagingDir, preferredFilename)
            val ok = downloadFileWithOkHttp(taskId, url, emptyMap(), outFile, 0, 95)
            if (ok && outFile.exists() && outFile.length() > 0L) {
                val mime = VideoGrabParser.inferMimeType(preferredFilename, mode)
                return StagedMediaResult(outFile, preferredFilename, mime)
            }
        }

        val py = ensurePython().getOrThrow()
        val module = py.getModule("videograb_extractor")

        // First pass: fast native direct candidate extraction (progressive or dash_pair)
        val fastRaw = module.callAttr(
            "download_media",
            url,
            stagingDir.absolutePath,
            mode.apiMode,
            quality,
            callbackBridge,
            taskId,
            preferredFormatId,
            true,
        ).toString()

        when (val response = VideoGrabParser.parseDownloadJson(fastRaw)) {
            is VideoGrabDownloadResponse.DirectFile -> {
                return StagedMediaResult(File(response.filePath), response.filename, response.mimeType)
            }
            is VideoGrabDownloadResponse.NeedsMux -> {
                return muxDownloadedPair(taskId, response.videoPath, response.audioPath, response.filename, response.mimeType, stagingDir)
            }
            is VideoGrabDownloadResponse.NeedsNativeDownload -> {
                val candidates = listOf(response.candidate) + response.alternateCandidates
                for (cand in candidates) {
                    if (isCancelled(taskId)) throw CancellationException("Dibatalkan")
                    val nativeResult = tryDownloadCandidate(taskId, cand, stagingDir)
                    if (nativeResult != null) return nativeResult
                }
                // Fall through to full Python yt-dlp download if native streaming failed
            }
            is VideoGrabDownloadResponse.Error -> {
                if (response.cancelled) throw CancellationException(response.message)
                for (cand in response.fallbackCandidates) {
                    if (isCancelled(taskId)) throw CancellationException("Dibatalkan")
                    val nativeResult = tryDownloadCandidate(taskId, cand, stagingDir)
                    if (nativeResult != null) return nativeResult
                }
            }
        }

        if (isCancelled(taskId)) throw CancellationException("Dibatalkan")

        // Fallback pass: direct Python yt-dlp download
        updateTaskStatus(
            taskId = taskId,
            status = VideoGrabTaskStatus.DOWNLOADING,
            progress = 5,
            detail = "Mengunduh lewat engine Python yt-dlp...",
        )
        val ytdlpRaw = module.callAttr(
            "download_media_ytdlp",
            url,
            stagingDir.absolutePath,
            mode.apiMode,
            quality,
            callbackBridge,
            taskId,
            preferredFormatId,
        ).toString()

        return when (val ytdlpResp = VideoGrabParser.parseDownloadJson(ytdlpRaw)) {
            is VideoGrabDownloadResponse.DirectFile -> {
                StagedMediaResult(File(ytdlpResp.filePath), ytdlpResp.filename, ytdlpResp.mimeType)
            }
            is VideoGrabDownloadResponse.NeedsMux -> {
                muxDownloadedPair(taskId, ytdlpResp.videoPath, ytdlpResp.audioPath, ytdlpResp.filename, ytdlpResp.mimeType, stagingDir)
            }
            is VideoGrabDownloadResponse.NeedsNativeDownload -> {
                tryDownloadCandidate(taskId, ytdlpResp.candidate, stagingDir)
                    ?: throw IllegalStateException("Gagal mengunduh stream media dari $title.")
            }
            is VideoGrabDownloadResponse.Error -> {
                if (ytdlpResp.cancelled) throw CancellationException(ytdlpResp.message)
                throw IllegalStateException(ytdlpResp.message)
            }
        }
    }

    private fun tryDownloadCandidate(
        taskId: String,
        candidate: VideoGrabCandidate,
        stagingDir: File,
    ): StagedMediaResult? {
        return when (candidate.type) {
            "progressive" -> {
                if (candidate.streamUrl.isBlank()) return null
                val outFile = File(stagingDir, candidate.filename)
                val ok = downloadFileWithOkHttp(taskId, candidate.streamUrl, candidate.headers, outFile, 2, 95)
                if (ok && outFile.exists() && outFile.length() > 0L) {
                    StagedMediaResult(outFile, candidate.filename, candidate.mimeType)
                } else {
                    runCatching { outFile.delete() }
                    null
                }
            }
            "dash_pair" -> {
                if (candidate.videoUrl.isBlank() || candidate.audioUrl.isBlank()) return null
                val vFile = File(stagingDir, "dash_video.mp4")
                val aFile = File(stagingDir, "dash_audio.m4a")
                val vOk = downloadFileWithOkHttp(taskId, candidate.videoUrl, candidate.videoHeaders, vFile, 2, 74)
                if (!vOk || isCancelled(taskId)) {
                    runCatching { vFile.delete() }
                    return null
                }
                val aOk = downloadFileWithOkHttp(taskId, candidate.audioUrl, candidate.audioHeaders, aFile, 74, 94)
                if (!aOk || isCancelled(taskId)) {
                    runCatching { vFile.delete() }
                    runCatching { aFile.delete() }
                    return null
                }
                muxDownloadedPair(taskId, vFile.absolutePath, aFile.absolutePath, candidate.filename, "video/mp4", stagingDir)
            }
            else -> null
        }
    }

    private fun muxDownloadedPair(
        taskId: String,
        videoPath: String,
        audioPath: String,
        filename: String,
        mimeType: String,
        stagingDir: File,
    ): StagedMediaResult {
        updateTaskStatus(
            taskId = taskId,
            status = VideoGrabTaskStatus.MUXING,
            progress = 95,
            detail = "Menggabungkan video & audio (MediaMuxer)...",
        )
        val vFile = File(videoPath)
        val aFile = File(audioPath)
        val outName = "${filename.substringBeforeLast('.')}.mp4"
        val outFile = File(stagingDir, outName)
        val muxed = VideoGrabMuxer.muxVideoAndAudio(vFile, aFile, outFile)
        runCatching { vFile.delete() }
        runCatching { aFile.delete() }
        if (!muxed || !outFile.exists() || outFile.length() <= 0L) {
            throw IllegalStateException("Gagal menggabungkan trek video dan audio.")
        }
        return StagedMediaResult(outFile, outName, mimeType.ifBlank { "video/mp4" })
    }

    private fun downloadFileWithOkHttp(
        taskId: String,
        url: String,
        headers: Map<String, String>,
        outFile: File,
        startPct: Int,
        endPct: Int,
    ): Boolean {
        return runCatching {
            val reqBuilder = Request.Builder().url(url)
            var hasUa = false
            headers.forEach { (k, v) ->
                if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                reqBuilder.header(k, v)
            }
            if (!hasUa) {
                reqBuilder.header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            }

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching false
                val body = resp.body ?: return@runCatching false
                val total = body.contentLength()
                var downloaded = 0L
                val buf = ByteArray(64 * 1024)
                outFile.parentFile?.mkdirs()

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            if (isCancelled(taskId)) throw CancellationException("Dibatalkan")
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val scaled = if (total > 0L) {
                                startPct + ((downloaded.toDouble() / total.toDouble()) * (endPct - startPct)).toInt()
                            } else {
                                startPct + ((downloaded / 524_288L) % (endPct - startPct).coerceAtLeast(1)).toInt()
                            }
                            updateTaskProgress(
                                taskId = taskId,
                                status = VideoGrabTaskStatus.DOWNLOADING,
                                progress = scaled.coerceIn(startPct, endPct),
                                downloadedBytes = downloaded,
                                totalBytes = total.coerceAtLeast(0L),
                                detail = if (total > 0L) {
                                    "${VideoGrabParser.formatBytes(downloaded)} / ${VideoGrabParser.formatBytes(total)}"
                                } else {
                                    VideoGrabParser.formatBytes(downloaded)
                                },
                            )
                        }
                        output.flush()
                    }
                }
                downloaded > 0L
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            false
        }
    }

    private fun probeDirectUrl(url: String): VideoGrabInspectResult? = runCatching {
        val req = Request.Builder().url(url).head().build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val ct = resp.header("Content-Type").orEmpty().lowercase()
            val len = resp.header("Content-Length")?.toLongOrNull() ?: 0L
            val isDirect = ct.startsWith("video/") || ct.startsWith("audio/") ||
                VideoGrabParser.detectSourceType(url) == "direct"
            if (!isDirect) return@use null
            val rawName = url.substringBefore('?').substringAfterLast('/').ifBlank { "media_download.mp4" }
            val ext = VideoGrabParser.inferMediaExtension(rawName, ct, VideoGrabMode.MP4)
            VideoGrabInspectResult(
                url = url,
                title = rawName.substringBeforeLast('.').ifBlank { "Media Langsung" },
                author = "Direct HTTP",
                ext = ext,
                contentLength = len,
                extractor = "direct",
                filename = VideoGrabParser.sanitizeFilename(rawName.substringBeforeLast('.')),
                sourceType = "direct",
                formats = VideoGrabParser.defaultFallbackFormats(len, ext),
            )
        }
    }.getOrNull()

    private fun fetchYouTubeOembedTitle(url: String): String? = runCatching {
        val encoded = URLEncoder.encode(url, "UTF-8")
        val req = Request.Builder().url("https://www.youtube.com/oembed?url=$encoded&format=json").build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string().orEmpty()
            json.parseToJsonElement(body).jsonObject["title"]?.jsonPrimitive?.content
        }
    }.getOrNull()

    private fun updateTaskStatus(taskId: String, status: VideoGrabTaskStatus, progress: Int, detail: String) {
        _tasks.update { list ->
            list.map {
                if (it.id == taskId) it.copy(status = status, progress = progress.coerceIn(0, 100), detail = detail)
                else it
            }
        }
    }

    private fun updateTaskProgress(
        taskId: String,
        status: VideoGrabTaskStatus,
        progress: Int,
        downloadedBytes: Long,
        totalBytes: Long,
        detail: String,
    ) {
        _tasks.update { list ->
            list.map {
                if (it.id == taskId) {
                    it.copy(
                        status = status,
                        progress = progress.coerceIn(0, 100),
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                        detail = detail,
                    )
                } else {
                    it
                }
            }
        }
        val now = System.currentTimeMillis()
        val prev = lastDbSyncMs[taskId] ?: 0L
        if (now - prev >= 500L) {
            lastDbSyncMs[taskId] = now
            val snapshot = _tasks.value.firstOrNull { it.id == taskId } ?: return
            scope.launch {
                syncTaskToRoom(
                    taskId = snapshot.id,
                    title = snapshot.title,
                    filename = snapshot.filename,
                    url = snapshot.url,
                    status = DownloadStatus.DOWNLOADING,
                    progress = snapshot.progress,
                    downloaded = snapshot.downloadedBytes,
                    total = snapshot.totalBytes,
                    targetDir = if (snapshot.mode == VideoGrabMode.AUDIO) "Music/WorkKit" else "Movies/WorkKit",
                    errorMessage = null,
                    createdAt = snapshot.createdAt,
                )
            }
        }
    }

    private suspend fun markTaskCancelled(
        taskId: String,
        title: String,
        filename: String,
        url: String,
        targetDir: String,
        createdAt: Long,
    ) {
        _tasks.update { list ->
            list.map {
                if (it.id == taskId) it.copy(status = VideoGrabTaskStatus.CANCELLED, detail = "Dibatalkan oleh pengguna")
                else it
            }
        }
        syncTaskToRoom(
            taskId = taskId,
            title = title,
            filename = filename,
            url = url,
            status = DownloadStatus.CANCELLED,
            progress = 0,
            downloaded = 0L,
            total = 0L,
            targetDir = targetDir,
            errorMessage = "Dibatalkan oleh pengguna",
            createdAt = createdAt,
        )
    }

    private suspend fun syncTaskToRoom(
        taskId: String,
        title: String,
        filename: String,
        url: String,
        status: DownloadStatus,
        progress: Int,
        downloaded: Long,
        total: Long,
        targetDir: String,
        errorMessage: String?,
        createdAt: Long,
    ) {
        runCatching {
            downloadDao.upsert(
                DownloadEntity(
                    id = taskId,
                    title = title,
                    filename = filename,
                    url = url,
                    source = "videograb",
                    status = status.name,
                    progress = progress.coerceIn(0, 100),
                    downloadedBytes = downloaded,
                    totalBytes = total,
                    supportsRange = true,
                    targetDir = targetDir,
                    errorMessage = errorMessage,
                    createdAt = createdAt,
                )
            )
        }
    }
}
