package com.workkit.workbench.feature.editor

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.database.MediaTaskEntity
import com.workkit.workbench.core.designsystem.component.CompactTopAppBar
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.domain.model.TaskStatus
import com.workkit.workbench.feature.compressor.SavedCompressedVideo
import com.workkit.workbench.feature.compressor.VideoCompressorEngine
import com.workkit.workbench.feature.compressor.VideoCompressorPlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoEditorScreen(
    mediaTaskDao: MediaTaskDao,
    appLogger: AppLogger,
    videoOutputDir: String = "/Movies/WorkKit",
    autoRegisterGallery: Boolean = true,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = WorkBenchColors

    var clips by remember { mutableStateOf<List<EditorClipMeta>>(emptyList()) }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var loadingClips by remember { mutableStateOf(false) }

    val clipThumbs = remember { mutableStateMapOf<String, Bitmap>() }
    val clipFramesMap = remember { mutableStateMapOf<String, List<Bitmap>>() }
    var zoomFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }

    var historyPast by remember { mutableStateOf<List<EditorHistorySnapshot>>(emptyList()) }
    var historyFuture by remember { mutableStateOf<List<EditorHistorySnapshot>>(emptyList()) }

    var resolution by remember { mutableStateOf(EditorResolution.ORIGINAL) }
    var customWidth by remember { mutableStateOf("1920") }
    var customHeight by remember { mutableStateOf("1080") }
    var bitrateMode by remember { mutableStateOf(EditorBitrateMode.AUTO) }
    var customTargetMb by remember { mutableStateOf("20") }
    var customBitrateKbps by remember { mutableStateOf("2500") }
    var codec by remember { mutableStateOf(EditorCodec.H264) }
    var speedMode by remember { mutableStateOf(EditorSpeedMode.FAST) }

    var scrubZoom by remember { mutableStateOf(EditorScrubZoom.FULL) }
    var zoomAnchorSec by remember { mutableDoubleStateOf(0.0) }
    var reorderOpen by remember { mutableStateOf(false) }

    var currentSec by remember { mutableDoubleStateOf(0.0) }
    var isPlaying by remember { mutableStateOf(false) }
    var autoContinueNextClip by remember { mutableStateOf(false) }

    var processing by remember { mutableStateOf(false) }
    var progressPct by remember { mutableIntStateOf(0) }
    var savedOutput by remember { mutableStateOf<SavedCompressedVideo?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var activeTransformer by remember { mutableStateOf<Transformer?>(null) }
    var activeTaskId by remember { mutableStateOf<String?>(null) }
    var activeStagingFile by remember { mutableStateOf<File?>(null) }

    val safeIndex = if (clips.isNotEmpty()) selectedIndex.coerceIn(0, clips.lastIndex) else 0
    val activeClip = clips.getOrNull(safeIndex)

    val highestMeta = remember(clips) { VideoEditorPlanner.computeHighestClipMeta(clips) }
    val targetDims = remember(clips, resolution, customWidth, customHeight) {
        VideoEditorPlanner.computeTargetDimensions(clips, resolution, customWidth, customHeight)
    }
    val totalOutDuration = remember(clips) { VideoEditorPlanner.computeTotalDuration(clips) }
    val globalTimelineSec = remember(clips, safeIndex, currentSec) {
        VideoEditorPlanner.computeGlobalTimelineSec(clips, safeIndex, currentSec)
    }
    val scrubWindow = remember(activeClip, scrubZoom, zoomAnchorSec) {
        VideoEditorPlanner.computeScrubWindow(activeClip, scrubZoom, zoomAnchorSec)
    }
    val exportPlan = remember(clips, targetDims, bitrateMode, customTargetMb, customBitrateKbps) {
        VideoEditorPlanner.computeExportPlan(clips, targetDims, bitrateMode, customTargetMb, customBitrateKbps)
    }

    // Real ExoPlayer preview instance
    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeTransformer?.cancel()
            activeStagingFile?.let { runCatching { it.delete() } }
            exoPlayer.release()
        }
    }

    val pushHistory: () -> Unit = {
        historyPast = (historyPast + EditorHistorySnapshot(clips, safeIndex)).takeLast(25)
        historyFuture = emptyList()
    }

    val seekPlayerTo: (Double, Boolean) -> Unit = { targetSec, pauseFirst ->
        val clip = activeClip
        if (clip != null) {
            val clamped = targetSec.coerceIn(0.0, clip.durationSec)
            if (pauseFirst && exoPlayer.isPlaying) {
                exoPlayer.pause()
                isPlaying = false
            }
            exoPlayer.seekTo((clamped * 1000.0).toLong())
            currentSec = clamped
        }
    }

    // Load active clip URI into ExoPlayer whenever clip changes
    LaunchedEffect(activeClip?.uid) {
        scrubZoom = EditorScrubZoom.FULL
        zoomFrames = emptyList()
        val clip = activeClip
        if (clip == null) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            currentSec = 0.0
            isPlaying = false
            return@LaunchedEffect
        }
        val targetPos = if (currentSec in clip.startSec..clip.endSec) currentSec else clip.startSec
        zoomAnchorSec = targetPos
        exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(clip.uriString)))
        exoPlayer.prepare()
        exoPlayer.seekTo((targetPos * 1000.0).toLong())
        currentSec = targetPos
        if (autoContinueNextClip) {
            autoContinueNextClip = false
            exoPlayer.play()
            isPlaying = true
        }
    }

    // Poll playhead during ExoPlayer playback and enforce trim boundaries + clip auto-advance
    LaunchedEffect(isPlaying, activeClip?.uid, clips.size) {
        while (isPlaying && activeClip != null) {
            val clip = activeClip
            val posSec = exoPlayer.currentPosition / 1000.0
            currentSec = posSec.coerceIn(0.0, clip.durationSec)
            if (posSec >= clip.endSec - 0.05) {
                exoPlayer.pause()
                if (safeIndex < clips.lastIndex) {
                    autoContinueNextClip = true
                    val nextClip = clips[safeIndex + 1]
                    currentSec = nextClip.startSec
                    selectedIndex = safeIndex + 1
                } else {
                    isPlaying = false
                }
            }
            delay(60L)
        }
    }

    // Lazily extract base filmstrip frames for loaded clips
    LaunchedEffect(clips.map { it.uid }) {
        val missing = clips.firstOrNull { !clipFramesMap.containsKey(it.uriString) } ?: return@LaunchedEffect
        val frames = withContext(Dispatchers.IO) {
            VideoEditorEngine.extractFilmstripFrames(
                context = context,
                uri = Uri.parse(missing.uriString),
                startSec = 0.0,
                endSec = missing.durationSec,
                count = 10,
            )
        }
        if (frames.isNotEmpty()) {
            clipFramesMap[missing.uriString] = frames
            if (!clipThumbs.containsKey(missing.uriString)) {
                clipThumbs[missing.uriString] = frames.first()
            }
        }
    }

    // Extract zoomed filmstrip frames when 10s / 3s zoom is active
    LaunchedEffect(activeClip?.uid, scrubZoom, scrubWindow.startSec, scrubWindow.endSec) {
        val clip = activeClip ?: return@LaunchedEffect
        if (scrubZoom == EditorScrubZoom.FULL) {
            zoomFrames = emptyList()
            return@LaunchedEffect
        }
        delay(120L)
        val frames = withContext(Dispatchers.IO) {
            VideoEditorEngine.extractFilmstripFrames(
                context = context,
                uri = Uri.parse(clip.uriString),
                startSec = scrubWindow.startSec,
                endSec = scrubWindow.endSec,
                count = 10,
            )
        }
        zoomFrames = frames
    }

    // Poll Media3 Transformer export progress
    LaunchedEffect(processing, activeTransformer) {
        val tr = activeTransformer
        val holder = ProgressHolder()
        while (processing && tr != null) {
            if (tr.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                progressPct = holder.progress.coerceIn(0, 100)
                activeTaskId?.let { id ->
                    mediaTaskDao.updateProgress(id, TaskStatus.RUNNING.name, progressPct)
                }
            }
            delay(350L)
        }
    }

    val appendPickedUris: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                loadingClips = true
                errorMsg = null
                savedOutput = null
                val loaded = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        VideoEditorEngine.loadClipMetadata(context, uri).getOrNull()
                    }
                }
                if (loaded.isNotEmpty()) {
                    pushHistory()
                    loaded.forEach { item ->
                        item.initialThumb?.let { clipThumbs[item.meta.uriString] = it }
                    }
                    val firstNewIndex = clips.size
                    val nextList = clips + loaded.map { it.meta }
                    clips = nextList
                    if (firstNewIndex == 0) {
                        val best = VideoEditorPlanner.computeHighestClipMeta(nextList)
                        customWidth = VideoEditorPlanner.toEvenDim(best.width.toDouble()).toString()
                        customHeight = VideoEditorPlanner.toEvenDim(best.height.toDouble()).toString()
                        selectedIndex = 0
                        currentSec = 0.0
                    } else {
                        selectedIndex = firstNewIndex
                        currentSec = loaded.first().meta.startSec
                    }
                    appLogger.log("Editor", "ADD_CLIPS", "Menambahkan ${loaded.size} klip ke timeline")
                } else {
                    errorMsg = "Tidak ada video valid yang dapat dimuat."
                }
                loadingClips = false
            }
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20),
    ) { uris ->
        appendPickedUris(uris)
    }

    val filesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        appendPickedUris(uris)
    }

    val handleUndo: () -> Unit = {
        if (historyPast.isNotEmpty() && !processing) {
            val prev = historyPast.last()
            historyFuture = historyFuture + EditorHistorySnapshot(clips, safeIndex)
            historyPast = historyPast.dropLast(1)
            clips = prev.clips
            selectedIndex = prev.selectedIndex.coerceIn(0, max(0, prev.clips.lastIndex))
            exoPlayer.pause()
            isPlaying = false
            currentSec = prev.clips.getOrNull(selectedIndex)?.startSec ?: 0.0
        }
    }

    val handleRedo: () -> Unit = {
        if (historyFuture.isNotEmpty() && !processing) {
            val next = historyFuture.last()
            historyPast = (historyPast + EditorHistorySnapshot(clips, safeIndex)).takeLast(25)
            historyFuture = historyFuture.dropLast(1)
            clips = next.clips
            selectedIndex = next.selectedIndex.coerceIn(0, max(0, next.clips.lastIndex))
            exoPlayer.pause()
            isPlaying = false
            currentSec = next.clips.getOrNull(selectedIndex)?.startSec ?: 0.0
        }
    }

    val togglePlay: () -> Unit = {
        val clip = activeClip
        if (clip != null) {
            if (exoPlayer.isPlaying) {
                autoContinueNextClip = false
                exoPlayer.pause()
                isPlaying = false
            } else {
                val posSec = exoPlayer.currentPosition / 1000.0
                if (posSec < clip.startSec || posSec >= clip.endSec - 0.08) {
                    exoPlayer.seekTo((clip.startSec * 1000.0).toLong())
                    currentSec = clip.startSec
                }
                exoPlayer.play()
                isPlaying = true
            }
        }
    }

    val applyTrim: (Double, Double, Boolean) -> Unit = { nextStart, nextEnd, recordHistory ->
        val clip = activeClip
        if (clip != null) {
            if (recordHistory) pushHistory()
            val updated = VideoEditorPlanner.applyClipTrim(clip, nextStart, nextEnd)
            clips = clips.map { if (it.uid == clip.uid) updated else it }
        }
    }

    val stepPlayheadBy: (Double) -> Unit = { delta ->
        val clip = activeClip
        if (clip != null) {
            val next = (currentSec + delta).coerceIn(0.0, clip.durationSec)
            seekPlayerTo(next, true)
            if (scrubZoom != EditorScrubZoom.FULL && (next < scrubWindow.startSec || next > scrubWindow.endSec)) {
                zoomAnchorSec = next
            }
        }
    }

    val startExport: () -> Unit = {
        if (clips.isNotEmpty() && !processing) {
            exoPlayer.pause()
            isPlaying = false
            val taskId = "edt_${UUID.randomUUID().toString().take(8)}"
            val outputName = VideoEditorPlanner.buildOutputFilename(clips.size, resolution, codec)
            val stagingDir = File(context.cacheDir, "editor_staging").apply { mkdirs() }
            val stagingFile = File(stagingDir, outputName)
            if (stagingFile.exists()) stagingFile.delete()

            activeTaskId = taskId
            activeStagingFile = stagingFile
            savedOutput = null
            errorMsg = null
            progressPct = 0
            processing = true

            val composition = VideoEditorEngine.buildComposition(
                clips = clips,
                resolution = resolution,
                targetDims = targetDims,
                speedMode = speedMode,
            )

            val transformer = VideoEditorEngine.createTransformer(
                context = context,
                codec = codec,
                speedMode = speedMode,
                bitrateMode = bitrateMode,
                plan = exportPlan,
                onCompleted = {
                    scope.launch {
                        val savedRes = withContext(Dispatchers.IO) {
                            VideoCompressorEngine.saveCompressedToPublicGallery(
                                context = context,
                                stagedFile = stagingFile,
                                displayName = outputName,
                                targetSubDir = videoOutputDir,
                                autoRegisterGallery = autoRegisterGallery,
                            )
                        }
                        runCatching { stagingFile.delete() }
                        processing = false
                        activeTransformer = null
                        activeStagingFile = null

                        savedRes.onSuccess { saved ->
                            progressPct = 100
                            savedOutput = saved
                            mediaTaskDao.updateProgress(taskId, TaskStatus.SUCCESS.name, 100)
                            appLogger.log(
                                "Editor",
                                "EXPORT_DONE",
                                "Ekspor selesai: ${saved.filename} (${VideoCompressorPlanner.formatBytes(saved.sizeBytes)}) -> ${saved.displayPath}",
                                LogLevel.SUCCESS,
                            )
                            Toast.makeText(context, "Tersimpan di ${saved.displayPath}", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            errorMsg = "Gagal menyimpan hasil: ${err.message}"
                            mediaTaskDao.updateProgress(taskId, TaskStatus.FAILED.name, progressPct, errorMsg)
                            appLogger.log("Editor", "EXPORT_SAVE_FAIL", errorMsg!!, LogLevel.ERROR)
                        }
                    }
                },
                onError = { exportException ->
                    runCatching { stagingFile.delete() }
                    processing = false
                    activeTransformer = null
                    activeStagingFile = null
                    val msg = exportException.message ?: "Terjadi kesalahan encoding Media3."
                    errorMsg = "Ekspor gagal: $msg"
                    scope.launch {
                        mediaTaskDao.updateProgress(taskId, TaskStatus.FAILED.name, progressPct, msg)
                        appLogger.log("Editor", "EXPORT_FAIL", errorMsg!!, LogLevel.ERROR, msg)
                    }
                },
            )

            activeTransformer = transformer
            scope.launch {
                mediaTaskDao.upsert(
                    MediaTaskEntity(
                        id = taskId,
                        tool = "Editor",
                        filename = outputName,
                        detailLabel = "${clips.size} klip · ${targetDims.width}×${targetDims.height} · ${codec.badge}",
                        progress = 0,
                        status = TaskStatus.RUNNING.name,
                        errorMessage = null,
                        createdAt = System.currentTimeMillis(),
                    )
                )
                appLogger.log(
                    "Editor",
                    "EXPORT_START",
                    "Mengekspor ${clips.size} klip (${VideoEditorPlanner.shortTime(totalOutDuration)}) -> ${targetDims.width}x${targetDims.height} ${codec.badge}",
                )
            }
            transformer.start(composition, stagingFile.absolutePath)
        }
    }

    val headerBadge = if (clips.isEmpty()) {
        "MP4"
    } else if (resolution == EditorResolution.CUSTOM) {
        "${targetDims.width}×${targetDims.height}"
    } else {
        "${min(targetDims.width, targetDims.height)}p • ${codec.badge}"
    }

    val displayedFrames = if (activeClip != null && scrubZoom != EditorScrubZoom.FULL && zoomFrames.isNotEmpty()) {
        zoomFrames
    } else if (activeClip != null) {
        clipFramesMap[activeClip.uriString].orEmpty()
    } else {
        emptyList()
    }

    Scaffold(
        topBar = {
            CompactTopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Video Editor",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = semantic.tileIndigoBg,
                            border = BorderStroke(1.dp, semantic.tileIndigoFg.copy(alpha = 0.25f)),
                        ) {
                            Text(
                                text = headerBadge,
                                color = semantic.tileIndigoFg,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = historyPast.isNotEmpty() && !processing,
                        onClick = handleUndo,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = "Undo",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        enabled = historyFuture.isNotEmpty() && !processing,
                        onClick = handleRedo,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Redo,
                            contentDescription = "Redo",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        OutlinedButton(
                            enabled = !processing && !loadingClips,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(48.dp),
                            onClick = {
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                        ) {
                            Icon(Icons.Outlined.LibraryAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tambah")
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.size(48.dp),
                        ) {
                            IconButton(
                                enabled = !processing && !loadingClips,
                                onClick = { filesPicker.launch(arrayOf("video/*")) },
                            ) {
                                Icon(
                                    Icons.Outlined.FolderOpen,
                                    contentDescription = "Pilih dari berkas",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Button(
                            enabled = clips.isNotEmpty() && !processing && !loadingClips,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            onClick = startExport,
                        ) {
                            Icon(Icons.Outlined.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    processing -> "Ekspor ($progressPct%)"
                                    clips.size >= 2 -> "Ekspor (${clips.size} Klip)"
                                    else -> "Ekspor Video"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Zone 1: 16:9 ExoPlayer Preview Monitor + Transport Bar
            item(key = "preview_monitor") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0E1116))
                            .clickable(enabled = activeClip != null) { togglePlay() },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (activeClip != null) {
                            AndroidView(
                                factory = { ctx ->
                                    TextureView(ctx).also { tv ->
                                        exoPlayer.setVideoTextureView(tv)
                                    }
                                },
                                update = { tv ->
                                    exoPlayer.setVideoTextureView(tv)
                                },
                                modifier = Modifier.fillMaxSize(),
                            )

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color.Black.copy(alpha = 0.62f),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = "#${safeIndex + 1} ${activeClip.name}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }

                            if (!isPlaying) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.58f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                    modifier = Modifier.size(54.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.PlayArrow,
                                            contentDescription = "Putar",
                                            tint = Color.White,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(16.dp),
                            ) {
                                if (loadingClips) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                                    Text("Memuat klip video...", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                                } else {
                                    Icon(
                                        Icons.Outlined.VideoLibrary,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier.size(34.dp),
                                    )
                                    Text(
                                        text = "Tambahkan klip untuk mulai mengedit",
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            shape = RoundedCornerShape(12.dp),
                                            onClick = {
                                                galleryPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                                )
                                            },
                                        ) {
                                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Galeri")
                                        }
                                        OutlinedButton(
                                            shape = RoundedCornerShape(12.dp),
                                            onClick = { filesPicker.launch(arrayOf("video/*")) },
                                        ) {
                                            Text("Berkas", color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Transport & Global Scrubber Bar
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        IconButton(enabled = activeClip != null, onClick = togglePlay) {
                                            Icon(
                                                imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                                contentDescription = if (isPlaying) "Jeda" else "Putar",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${VideoEditorPlanner.shortTimeDec(globalTimelineSec)} / ${VideoEditorPlanner.shortTimeDec(totalOutDuration)}",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                    )
                                }

                                val frameNum = max(1, (currentSec * 30.0).roundToInt() + 1)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Text(
                                        text = "F$frameNum",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    )
                                }
                            }

                            Slider(
                                enabled = activeClip != null,
                                value = globalTimelineSec.toFloat().coerceIn(0f, max(0.1f, totalOutDuration.toFloat())),
                                valueRange = 0f..max(0.1f, totalOutDuration.toFloat()),
                                onValueChange = { nextGlobal ->
                                    val (idx, localSec) = VideoEditorPlanner.resolveGlobalSeek(clips, nextGlobal.toDouble())
                                    if (idx != safeIndex) {
                                        exoPlayer.pause()
                                        isPlaying = false
                                        currentSec = localSec
                                        selectedIndex = idx
                                    } else {
                                        seekPlayerTo(localSec, true)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Zone 2: Horizontal Multi-Clip Filmstrip Timeline
            item(key = "timeline_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "TIMELINE • ${clips.size} KLIP",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Total: ${VideoEditorPlanner.shortTime(totalOutDuration)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            itemsIndexed(clips, key = { _, c -> c.uid }) { idx, clip ->
                                val isSelected = idx == safeIndex
                                val cardWidth = (clip.trimmedDurationSec * 2.2 + 86.0).coerceIn(100.0, 168.0).dp
                                val thumb = clipThumbs[clip.uriString]
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    modifier = Modifier
                                        .width(cardWidth)
                                        .height(64.dp)
                                        .clickable {
                                            exoPlayer.pause()
                                            isPlaying = false
                                            autoContinueNextClip = false
                                            currentSec = clip.startSec
                                            selectedIndex = idx
                                        },
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        if (thumb != null) {
                                            Image(
                                                bitmap = thumb.asImageBitmap(),
                                                contentDescription = "Klip ${idx + 1}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = if (isSelected) 0.2f else 0.4f)),
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color.Black.copy(alpha = 0.68f),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp),
                                        ) {
                                            Text(
                                                text = "${clip.shortSide}p",
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                fontFamily = FontFamily.Monospace,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .background(Color.Black.copy(alpha = 0.68f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "#${idx + 1}",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = VideoEditorPlanner.shortTime(clip.trimmedDurationSec),
                                                color = if (isSelected) Color(0xFF93C5FD) else Color.White.copy(alpha = 0.9f),
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "add_clip_tile") {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .width(66.dp)
                                        .height(64.dp)
                                        .clickable(enabled = !processing) {
                                            galleryPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                            )
                                        },
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text("Klip", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Zone 3: Selected Clip Toolbar & Precision Frame Trimmer
            if (activeClip != null) {
                item(key = "clip_tools_trimmer") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "KLIP #${safeIndex + 1} (${activeClip.width}×${activeClip.height})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${VideoEditorPlanner.shortTimeDec(activeClip.startSec)} – ${VideoEditorPlanner.shortTimeDec(activeClip.endSec)}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            // Quick Action Strip: Split / Reorder / Duplicate / Delete
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                EditorQuickToolButton(
                                    icon = Icons.Outlined.ContentCut,
                                    label = "Split",
                                    enabled = !processing && activeClip.trimmedDurationSec >= 0.7,
                                    onClick = {
                                        val res = VideoEditorPlanner.splitClipAt(
                                            clips = clips,
                                            selectedIndex = safeIndex,
                                            currentSec = currentSec,
                                            newUid = "clip_${UUID.randomUUID().toString().take(8)}",
                                        )
                                        if (res != null) {
                                            pushHistory()
                                            val (nextList, nextIdx, splitPt) = res
                                            clips = nextList
                                            selectedIndex = nextIdx
                                            currentSec = splitPt
                                            exoPlayer.pause()
                                            isPlaying = false
                                            scope.launch {
                                                appLogger.log("Editor", "SPLIT", "Split klip #${safeIndex + 1} di ${VideoEditorPlanner.shortTimeDec(splitPt)}")
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                EditorQuickToolButton(
                                    icon = Icons.Outlined.SwapHoriz,
                                    label = "Urutkan",
                                    enabled = !processing && clips.size >= 2,
                                    active = reorderOpen && clips.size >= 2,
                                    onClick = { reorderOpen = !reorderOpen },
                                    modifier = Modifier.weight(1f),
                                )
                                EditorQuickToolButton(
                                    icon = Icons.Outlined.ContentCopy,
                                    label = "Duplikat",
                                    enabled = !processing,
                                    onClick = {
                                        pushHistory()
                                        val (nextList, nextIdx) = VideoEditorPlanner.duplicateClip(
                                            clips = clips,
                                            selectedIndex = safeIndex,
                                            newUid = "clip_${UUID.randomUUID().toString().take(8)}",
                                        )
                                        clips = nextList
                                        selectedIndex = nextIdx
                                        scope.launch {
                                            appLogger.log("Editor", "DUPLICATE", "Menduplikasi klip #${safeIndex + 1}")
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                EditorQuickToolButton(
                                    icon = Icons.Outlined.Delete,
                                    label = "Hapus",
                                    enabled = !processing,
                                    destructive = true,
                                    onClick = {
                                        pushHistory()
                                        val (nextList, nextIdx) = VideoEditorPlanner.removeClip(clips, safeIndex)
                                        clips = nextList
                                        selectedIndex = nextIdx
                                        currentSec = nextList.getOrNull(nextIdx)?.startSec ?: 0.0
                                        exoPlayer.pause()
                                        isPlaying = false
                                        if (nextList.size < 2) reorderOpen = false
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            if (reorderOpen && clips.size >= 2) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.padding(6.dp),
                                    ) {
                                        OutlinedButton(
                                            enabled = safeIndex > 0 && !processing,
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            onClick = {
                                                pushHistory()
                                                val (next, nextIdx) = VideoEditorPlanner.moveClip(clips, safeIndex, -1)
                                                clips = next
                                                selectedIndex = nextIdx
                                            },
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Kiri", fontSize = 12.sp)
                                        }
                                        Text(
                                            text = "Posisi #${safeIndex + 1} / ${clips.size}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        OutlinedButton(
                                            enabled = safeIndex < clips.lastIndex && !processing,
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            onClick = {
                                                pushHistory()
                                                val (next, nextIdx) = VideoEditorPlanner.moveClip(clips, safeIndex, 1)
                                                clips = next
                                                selectedIndex = nextIdx
                                            },
                                        ) {
                                            Text("Kanan", fontSize = 12.sp)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Zoom header row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(
                                        text = VideoEditorPlanner.shortTimeMs(currentSec),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Cut ${VideoEditorPlanner.shortTimeDec(activeClip.trimmedDurationSec)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (activeClip.isTrimmed) {
                                        TextButton(
                                            enabled = !processing,
                                            onClick = { applyTrim(0.0, activeClip.durationSec, true) },
                                        ) {
                                            Text("Reset", fontSize = 11.sp)
                                        }
                                    }
                                    EditorScrubZoom.entries.forEach { z ->
                                        val disabled = z != EditorScrubZoom.FULL && activeClip.durationSec <= z.spanSec
                                        FilterChip(
                                            selected = scrubZoom == z,
                                            enabled = !disabled,
                                            onClick = {
                                                zoomAnchorSec = currentSec
                                                scrubZoom = z
                                            },
                                            label = { Text(z.label, fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                                        )
                                    }
                                }
                            }

                            if (scrubZoom != EditorScrubZoom.FULL) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(
                                        enabled = scrubWindow.startSec > 0.05,
                                        onClick = { zoomAnchorSec = max(0.0, zoomAnchorSec - scrubZoom.spanSec * 0.65) },
                                    ) { Text("◀ Geser", fontSize = 11.sp) }
                                    Text(
                                        text = "${VideoEditorPlanner.shortTimeDec(scrubWindow.startSec)} – ${VideoEditorPlanner.shortTimeDec(scrubWindow.endSec)}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        enabled = scrubWindow.endSec < activeClip.durationSec - 0.05,
                                        onClick = { zoomAnchorSec = min(activeClip.durationSec, zoomAnchorSec + scrubZoom.spanSec * 0.65) },
                                    ) { Text("Geser ▶", fontSize = 11.sp) }
                                }
                            }

                            // Actual Frame Filmstrip Visualizer with In/Out Shade & Playhead Needle
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF141922)),
                            ) {
                                val trackWidth = maxWidth
                                val span = scrubWindow.spanSec
                                val leftFrac = ((activeClip.startSec - scrubWindow.startSec) / span).toFloat().coerceIn(0f, 1f)
                                val rightFrac = ((activeClip.endSec - scrubWindow.startSec) / span).toFloat().coerceIn(0f, 1f)
                                val playFrac = ((currentSec - scrubWindow.startSec) / span).toFloat().coerceIn(0f, 1f)

                                if (displayedFrames.isNotEmpty()) {
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        displayedFrames.forEach { bmp ->
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight(),
                                            )
                                        }
                                    }
                                } else {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Text(
                                            text = "Memuat frame filmstrip...",
                                            color = Color.White.copy(alpha = 0.7f),
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                        )
                                    }
                                }

                                // Dimmed trimmed-out regions
                                if (leftFrac > 0.005f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .width(trackWidth * leftFrac)
                                            .background(Color.Black.copy(alpha = 0.62f))
                                            .align(Alignment.CenterStart),
                                    )
                                }
                                if (rightFrac < 0.995f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .width(trackWidth * (1f - rightFrac))
                                            .background(Color.Black.copy(alpha = 0.62f))
                                            .align(Alignment.CenterEnd),
                                    )
                                }

                                // In / Out marker bars
                                Box(
                                    modifier = Modifier
                                        .offset(x = (trackWidth * leftFrac - 2.dp).coerceAtLeast(0.dp))
                                        .width(4.dp)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                                Box(
                                    modifier = Modifier
                                        .offset(x = (trackWidth * rightFrac - 2.dp).coerceAtLeast(0.dp))
                                        .width(4.dp)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary),
                                )

                                // Live Playhead Needle
                                Box(
                                    modifier = Modifier
                                        .offset(x = (trackWidth * playFrac - 1.dp).coerceAtLeast(0.dp))
                                        .width(2.dp)
                                        .fillMaxHeight()
                                        .background(Color.White),
                                )
                            }

                            // Precision scrubber slider right below filmstrip
                            Slider(
                                value = currentSec.toFloat().coerceIn(scrubWindow.startSec.toFloat(), scrubWindow.endSec.toFloat()),
                                valueRange = scrubWindow.startSec.toFloat()..max(scrubWindow.startSec.toFloat() + 0.1f, scrubWindow.endSec.toFloat()),
                                onValueChange = { sec -> seekPlayerTo(sec.toDouble(), true) },
                            )

                            // Frame-step & Mark In/Out strip
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                StepButton("-0.1s", onClick = { stepPlayheadBy(-0.1) }, modifier = Modifier.weight(1f))
                                StepButton("◀ 1f", accent = true, onClick = { stepPlayheadBy(-1.0 / 30.0) }, modifier = Modifier.weight(1f))
                                StepButton("Set In", highlight = true, onClick = { applyTrim(currentSec, activeClip.endSec, true) }, modifier = Modifier.weight(1.1f))
                                StepButton("Set Out", highlight = true, onClick = { applyTrim(activeClip.startSec, currentSec, true) }, modifier = Modifier.weight(1.1f))
                                StepButton("1f ▶", accent = true, onClick = { stepPlayheadBy(1.0 / 30.0) }, modifier = Modifier.weight(1f))
                                StepButton("+0.1s", onClick = { stepPlayheadBy(0.1) }, modifier = Modifier.weight(1f))
                            }

                            // Boundary -0.5s / +0.5s nudgers
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BoundaryNudgeRow(
                                    label = "In ${VideoEditorPlanner.shortTimeDec(activeClip.startSec)}",
                                    onMinus = { applyTrim(activeClip.startSec - 0.5, activeClip.endSec, true) },
                                    onPlus = { applyTrim(activeClip.startSec + 0.5, activeClip.endSec, true) },
                                    modifier = Modifier.weight(1f),
                                )
                                BoundaryNudgeRow(
                                    label = "Out ${VideoEditorPlanner.shortTimeDec(activeClip.endSec)}",
                                    onMinus = { applyTrim(activeClip.startSec, activeClip.endSec - 0.5, true) },
                                    onPlus = { applyTrim(activeClip.startSec, activeClip.endSec + 0.5, true) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // Zone 4: Export Settings Card
            item(key = "export_settings") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "PENGATURAN EKSPOR",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${targetDims.width}×${targetDims.height}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        // Resolution selector (2 clean rows of 3)
                        val resList = EditorResolution.entries
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            resList.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rowItems.forEach { opt ->
                                        val selected = resolution == opt
                                        val extra = if (opt == EditorResolution.ORIGINAL && clips.isNotEmpty()) {
                                            " (${min(highestMeta.width, highestMeta.height)}p)"
                                        } else {
                                            ""
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp)
                                                .clickable(enabled = !processing) {
                                                    resolution = opt
                                                    if (opt != EditorResolution.ORIGINAL && speedMode == EditorSpeedMode.COPY) {
                                                        speedMode = EditorSpeedMode.FAST
                                                    }
                                                },
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                                Text(
                                                    text = "${opt.label}$extra",
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (resolution == EditorResolution.ORIGINAL && highestMeta.isMixed) {
                            Text(
                                text = "Original otomatis memakai resolusi tertinggi (#${highestMeta.index + 1} ${highestMeta.width}×${highestMeta.height}) agar klip HD tetap tajam.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (resolution == EditorResolution.CUSTOM) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = customWidth,
                                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) customWidth = it },
                                        label = { Text("Lebar (px)") },
                                        singleLine = true,
                                        enabled = !processing,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        enabled = !processing,
                                        onClick = {
                                            val tmp = customWidth
                                            customWidth = customHeight
                                            customHeight = tmp
                                        },
                                    ) {
                                        Icon(Icons.Outlined.SwapHoriz, contentDescription = "Tukar lebar dan tinggi")
                                    }
                                    OutlinedTextField(
                                        value = customHeight,
                                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) customHeight = it },
                                        label = { Text("Tinggi (px)") },
                                        singleLine = true,
                                        enabled = !processing,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    VideoEditorPlanner.CUSTOM_DIM_PRESETS.forEach { preset ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable(enabled = !processing) {
                                                    customWidth = preset.width.toString()
                                                    customHeight = preset.height.toString()
                                                },
                                        ) {
                                            Text(
                                                text = preset.label,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Bitrate mode
                        Text(
                            text = "Bitrate & Ukuran Target",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val modes = EditorBitrateMode.entries
                            modes.forEachIndexed { idx, m ->
                                SegmentedButton(
                                    selected = bitrateMode == m,
                                    enabled = !processing,
                                    onClick = {
                                        bitrateMode = m
                                        if (m != EditorBitrateMode.AUTO && speedMode == EditorSpeedMode.COPY) {
                                            speedMode = EditorSpeedMode.FAST
                                        }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
                                    label = { Text(m.label, maxLines = 1, fontSize = 12.sp) },
                                )
                            }
                        }

                        if (bitrateMode == EditorBitrateMode.TARGET_SIZE) {
                            OutlinedTextField(
                                value = customTargetMb,
                                onValueChange = { if (it.length <= 6 && it.all { ch -> ch.isDigit() || ch == '.' || ch == ',' }) customTargetMb = it },
                                label = { Text("Target Ukuran File (MB)") },
                                suffix = { Text("MB") },
                                singleLine = true,
                                enabled = !processing,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else if (bitrateMode == EditorBitrateMode.CUSTOM_BITRATE) {
                            OutlinedTextField(
                                value = customBitrateKbps,
                                onValueChange = { if (it.length <= 5 && it.all(Char::isDigit)) customBitrateKbps = it },
                                label = { Text("Video Bitrate (kbps)") },
                                suffix = { Text("kbps") },
                                singleLine = true,
                                enabled = !processing,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Slider(
                                enabled = !processing,
                                value = (customBitrateKbps.toFloatOrNull() ?: 2500f).coerceIn(200f, 15000f),
                                valueRange = 200f..15000f,
                                onValueChange = { customBitrateKbps = it.roundToInt().toString() },
                            )
                        }

                        // Speed mode & Codec
                        Text(
                            text = "Kecepatan Export",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val speeds = EditorSpeedMode.entries
                            speeds.forEachIndexed { idx, s ->
                                val isDisabled = processing || (s == EditorSpeedMode.COPY && (resolution != EditorResolution.ORIGINAL || bitrateMode != EditorBitrateMode.AUTO))
                                SegmentedButton(
                                    selected = speedMode == s,
                                    enabled = !isDisabled,
                                    onClick = { speedMode = s },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = speeds.size),
                                    label = { Text(s.label, maxLines = 1, fontSize = 10.sp) },
                                )
                            }
                        }
                        Text(
                            text = speedMode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Codec Video", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            SingleChoiceSegmentedButtonRow {
                                EditorCodec.entries.forEachIndexed { idx, c ->
                                    SegmentedButton(
                                        selected = codec == c,
                                        enabled = !processing && speedMode != EditorSpeedMode.COPY,
                                        onClick = { codec = c },
                                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = EditorCodec.entries.size),
                                        label = { Text(c.badge, fontSize = 11.sp) },
                                    )
                                }
                            }
                        }

                        // Live estimate summary bar
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (speedMode == EditorSpeedMode.COPY) {
                                        "${targetDims.width}×${targetDims.height} • Lossless Copy"
                                    } else {
                                        "${targetDims.width}×${targetDims.height} • ${VideoEditorPlanner.formatBitrate(exportPlan.videoBitrate)}"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (speedMode == EditorSpeedMode.COPY && clips.isNotEmpty()) {
                                        "As Source"
                                    } else if (clips.isNotEmpty()) {
                                        "Est. ${VideoCompressorPlanner.formatBytes(exportPlan.estimatedBytes)}"
                                    } else {
                                        "Est. --"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            if (processing) {
                item(key = "export_progress") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (clips.size >= 2) "Menggabungkan & mengekspor..." else "Mengekspor MP4...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "$progressPct%",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progressPct / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                            OutlinedButton(
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    activeTransformer?.cancel()
                                    activeStagingFile?.let { runCatching { it.delete() } }
                                    activeStagingFile = null
                                    processing = false
                                    activeTransformer = null
                                    activeTaskId?.let { id ->
                                        scope.launch {
                                            mediaTaskDao.updateProgress(id, TaskStatus.FAILED.name, progressPct, "Dibatalkan pengguna")
                                        }
                                    }
                                    Toast.makeText(context, "Ekspor dibatalkan", Toast.LENGTH_SHORT).show()
                                },
                            ) {
                                Text("Batalkan Ekspor")
                            }
                        }
                    }
                }
            }

            if (!errorMsg.isNullOrBlank()) {
                item(key = "export_error") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }

            val saved = savedOutput
            if (saved != null) {
                item(key = "export_saved") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = semantic.tileGreenBg.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, semantic.tileGreenFg.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = semantic.tileGreenFg, modifier = Modifier.size(20.dp))
                                Text(
                                    text = "Selesai (${VideoCompressorPlanner.formatBytes(saved.sizeBytes)}): ${saved.displayPath}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (saved.outputUri != null) {
                                OutlinedButton(
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "video/mp4"
                                            putExtra(Intent.EXTRA_STREAM, saved.outputUri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Bagikan video hasil edit"))
                                    },
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Bagikan Video")
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun EditorQuickToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    destructive: Boolean = false,
) {
    val bg = when {
        destructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = if (enabled) 0.45f else 0.2f)
        active -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        destructive -> MaterialTheme.colorScheme.error
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(
            1.dp,
            when {
                active -> MaterialTheme.colorScheme.primary
                destructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = modifier
            .height(52.dp)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.height(2.dp))
            Text(label, fontSize = 11.sp, color = fg, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun StepButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    highlight: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlight) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .height(36.dp)
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (accent || highlight) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    highlight -> MaterialTheme.colorScheme.onSecondaryContainer
                    accent -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BoundaryNudgeRow(
    label: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(36.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Text(
                text = "-0.5s",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onMinus)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                text = "+0.5s",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onPlus)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
    }
}
