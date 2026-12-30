package com.workkit.workbench.feature.compressor

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.database.MediaTaskEntity
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.domain.model.TaskStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoCompressorScreen(
    mediaTaskDao: MediaTaskDao,
    appLogger: AppLogger,
    videoOutputDir: String = "/Movies/WorkKit",
    autoRegisterGallery: Boolean = true,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = WorkBenchColors

    var loadedSource by remember { mutableStateOf<LoadedVideoSource?>(null) }
    var loadingSource by remember { mutableStateOf(false) }

    var resolution by remember { mutableStateOf(CompressorResolution.P720) }
    var preset by remember { mutableStateOf(CompressorPreset.COMPACT) }
    var customTargetMb by remember { mutableStateOf("10") }
    var codec by remember { mutableStateOf(CompressorCodec.H264) }
    var speedMode by remember { mutableStateOf(CompressorSpeedMode.FAST) }

    var processing by remember { mutableStateOf(false) }
    var progressPct by remember { mutableIntStateOf(0) }
    var savedOutput by remember { mutableStateOf<SavedCompressedVideo?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var activeTransformer by remember { mutableStateOf<Transformer?>(null) }
    var activeTaskId by remember { mutableStateOf<String?>(null) }
    var activeStagingFile by remember { mutableStateOf<File?>(null) }

    val sourceMeta = loadedSource?.meta
    val targetDims = remember(sourceMeta, resolution) {
        VideoCompressorPlanner.computeTargetDimensions(sourceMeta, resolution)
    }
    val compressionPlan = remember(sourceMeta, preset, customTargetMb) {
        VideoCompressorPlanner.computeCompressionPlan(sourceMeta, preset, customTargetMb)
    }
    val showResolutionTip = remember(sourceMeta, resolution, compressionPlan) {
        VideoCompressorPlanner.shouldShowResolutionTip(sourceMeta, resolution, compressionPlan)
    }
    val actualSavedPct = remember(savedOutput, sourceMeta) {
        val out = savedOutput ?: return@remember null
        val src = sourceMeta ?: return@remember null
        VideoCompressorPlanner.computeActualSavedPct(src.sizeBytes, out.sizeBytes)
    }

    val loadPickedUri: (Uri) -> Unit = { uri ->
        scope.launch {
            loadingSource = true
            errorMsg = null
            savedOutput = null
            progressPct = 0
            val result = withContext(Dispatchers.IO) {
                VideoCompressorEngine.loadSourceMetadata(context, uri)
            }
            result.onSuccess { loaded ->
                loadedSource = loaded
                customTargetMb = VideoCompressorPlanner.defaultCustomTargetMb(loaded.meta.sizeBytes)
                resolution = VideoCompressorPlanner.resolveResolutionAfterPick(
                    current = resolution,
                    sourceWidth = loaded.meta.width,
                    sourceHeight = loaded.meta.height,
                )
                appLogger.log(
                    "Compressor",
                    "LOADED",
                    "Memuat ${loaded.meta.name} (${loaded.meta.width}x${loaded.meta.height}, ${VideoCompressorPlanner.formatBytes(loaded.meta.sizeBytes)})",
                )
            }.onFailure { err ->
                errorMsg = "Gagal membaca video: ${err.message ?: "Format tidak didukung"}"
                appLogger.log("Compressor", "LOAD_FAIL", errorMsg!!, LogLevel.ERROR)
            }
            loadingSource = false
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) loadPickedUri(uri)
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) loadPickedUri(uri)
    }

    LaunchedEffect(processing, activeTransformer) {
        val tr = activeTransformer
        val holder = ProgressHolder()
        while (processing && tr != null) {
            val state = tr.getProgress(holder)
            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                progressPct = holder.progress.coerceIn(0, 100)
                activeTaskId?.let { id ->
                    mediaTaskDao.updateProgress(id, TaskStatus.RUNNING.name, progressPct)
                }
            }
            delay(350L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeTransformer?.cancel()
            activeStagingFile?.let { runCatching { it.delete() } }
        }
    }

    val startCompression: () -> Unit = {
        val source = loadedSource
        if (source != null && !processing) {
            val taskId = "cmp_${UUID.randomUUID().toString().take(8)}"
            val outputName = VideoCompressorPlanner.buildOutputFilename(source.meta.name, resolution, codec)
            val stagingDir = File(context.cacheDir, "compressor_staging").apply { mkdirs() }
            val stagingFile = File(stagingDir, outputName)
            if (stagingFile.exists()) stagingFile.delete()

            activeTaskId = taskId
            activeStagingFile = stagingFile
            savedOutput = null
            errorMsg = null
            progressPct = 0
            processing = true

            val editedItem = VideoCompressorEngine.buildEditedMediaItem(
                srcUri = source.uri,
                resolution = resolution,
                targetDims = targetDims,
            )

            val transformer = VideoCompressorEngine.createTransformer(
                context = context,
                codec = codec,
                speedMode = speedMode,
                plan = compressionPlan,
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
                            val pct = VideoCompressorPlanner.computeActualSavedPct(source.meta.sizeBytes, saved.sizeBytes)
                            mediaTaskDao.updateProgress(taskId, TaskStatus.SUCCESS.name, 100)
                            appLogger.log(
                                "Compressor",
                                "COMPLETED",
                                "Selesai: ${saved.filename} (${VideoCompressorPlanner.formatBytes(saved.sizeBytes)}${if (pct != null) ", -$pct%" else ""}) -> ${saved.displayPath}",
                                LogLevel.SUCCESS,
                            )
                            Toast.makeText(context, "Tersimpan di ${saved.displayPath}", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            errorMsg = "Gagal menyimpan hasil: ${err.message}"
                            mediaTaskDao.updateProgress(taskId, TaskStatus.FAILED.name, progressPct, errorMsg)
                            appLogger.log("Compressor", "SAVE_FAIL", errorMsg!!, LogLevel.ERROR)
                        }
                    }
                },
                onError = { exportException ->
                    runCatching { stagingFile.delete() }
                    processing = false
                    activeTransformer = null
                    activeStagingFile = null
                    val msg = exportException.message ?: "Terjadi kesalahan encoding Media3."
                    errorMsg = "Kompresi gagal: $msg"
                    scope.launch {
                        mediaTaskDao.updateProgress(taskId, TaskStatus.FAILED.name, progressPct, msg)
                        appLogger.log("Compressor", "FAILED", errorMsg!!, LogLevel.ERROR, msg)
                    }
                },
            )

            activeTransformer = transformer
            scope.launch {
                mediaTaskDao.upsert(
                    MediaTaskEntity(
                        id = taskId,
                        tool = "Compressor",
                        filename = outputName,
                        detailLabel = "${resolution.label} · ${codec.badge} · ${preset.label}",
                        progress = 0,
                        status = TaskStatus.RUNNING.name,
                        errorMessage = null,
                        createdAt = System.currentTimeMillis(),
                    )
                )
                appLogger.log(
                    "Compressor",
                    "START",
                    "Kompresi ${source.meta.name} -> ${targetDims.width}x${targetDims.height} ${codec.badge} (${VideoCompressorPlanner.formatBitrateMbps(compressionPlan.videoBitrate)})",
                )
            }
            transformer.start(editedItem, stagingFile.absolutePath)
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    windowInsets = WindowInsets(0),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Video Compressor", fontWeight = FontWeight.Bold)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = semantic.tileTealBg,
                                border = BorderStroke(1.dp, semantic.tileTealFg.copy(alpha = 0.25f)),
                            ) {
                                Text(
                                    text = codec.badge,
                                    color = semantic.tileTealFg,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                )
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Button(
                        enabled = loadedSource != null && !processing && !loadingSource,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .height(50.dp),
                        onClick = startCompression,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Compress,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (processing) "Mengompres ($progressPct%)" else "Mulai Kompresi",
                            fontWeight = FontWeight.SemiBold,
                        )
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
            // Step 1: Source Picker + Media Preview Card
            item(key = "source_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "1. SUMBER VIDEO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            enabled = !processing && !loadingSource,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            onClick = {
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                        ) {
                            Icon(
                                Icons.Outlined.PhotoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Galeri", fontWeight = FontWeight.Medium)
                        }

                        OutlinedButton(
                            enabled = !processing && !loadingSource,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            onClick = {
                                filePicker.launch(arrayOf("video/*"))
                            },
                        ) {
                            Icon(
                                Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Berkas", fontWeight = FontWeight.Medium)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .width(96.dp)
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer),
                            ) {
                                val thumb = loadedSource?.thumbnail
                                when {
                                    loadingSource -> CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    thumb != null -> Image(
                                        bitmap = thumb.asImageBitmap(),
                                        contentDescription = "Thumbnail video",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    else -> Icon(
                                        Icons.Outlined.Videocam,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = sourceMeta?.name ?: "Belum ada video dipilih",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (sourceMeta != null) {
                                    Text(
                                        text = "${VideoCompressorPlanner.formatBytes(sourceMeta.sizeBytes)} • ${sourceMeta.width}×${sourceMeta.height}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "${VideoCompressorPlanner.formatDurationShort(sourceMeta.durationSec)} • ${VideoCompressorPlanner.formatBitrateMbps(sourceMeta.sourceTotalBps)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    Text(
                                        text = "Pilih klip dari Galeri atau Berkas (MP4, MKV, MOV, WEBM)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Step 2: Quality Settings
            item(key = "quality_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "2. PENGATURAN KUALITAS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // Resolution Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Resolusi Output",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (sourceMeta != null) "${targetDims.width}×${targetDims.height}" else "Original",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                val options = CompressorResolution.entries
                                options.forEachIndexed { idx, opt ->
                                    val disabled = VideoCompressorPlanner.isResolutionDisabled(opt, sourceMeta)
                                    SegmentedButton(
                                        selected = resolution == opt,
                                        enabled = !processing && !disabled,
                                        onClick = { resolution = opt },
                                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                                        label = {
                                            Text(
                                                text = opt.label,
                                                maxLines = 1,
                                                fontSize = 12.sp,
                                            )
                                        },
                                    )
                                }
                            }

                            Text(
                                text = if (resolution == CompressorResolution.ORIGINAL) {
                                    "Menjaga resolusi asli video sambil menekan bitrate untuk mengecilkan ukuran file."
                                } else {
                                    "Menurunkan resolusi ke ${resolution.label} (rasio aspek tetap terjaga) agar hasil tetap tajam di bitrate rendah."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Compression Target, Codec & Encoding Speed Card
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
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Target Kompresi",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                SingleChoiceSegmentedButtonRow {
                                    CompressorCodec.entries.forEachIndexed { idx, item ->
                                        SegmentedButton(
                                            selected = codec == item,
                                            enabled = !processing,
                                            onClick = { codec = item },
                                            shape = SegmentedButtonDefaults.itemShape(
                                                index = idx,
                                                count = CompressorCodec.entries.size,
                                            ),
                                            label = { Text(item.badge, fontSize = 11.sp) },
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CompressorPreset.entries.forEach { p ->
                                    val selected = preset == p
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        border = BorderStroke(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable(enabled = !processing) { preset = p },
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                        ) {
                                            Text(
                                                text = p.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = p.sublabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }

                            if (preset == CompressorPreset.CUSTOM) {
                                OutlinedTextField(
                                    value = customTargetMb,
                                    onValueChange = { next ->
                                        if (next.length <= 6 && next.all { it.isDigit() || it == '.' || it == ',' }) {
                                            customTargetMb = next
                                        }
                                    },
                                    label = { Text("Target Ukuran (MB)") },
                                    suffix = { Text("MB") },
                                    singleLine = true,
                                    enabled = !processing,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "MODE ENCODING",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    val modes = CompressorSpeedMode.entries
                                    modes.forEachIndexed { idx, mode ->
                                        SegmentedButton(
                                            selected = speedMode == mode,
                                            enabled = !processing,
                                            onClick = { speedMode = mode },
                                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
                                            label = { Text(mode.label, maxLines = 1, fontSize = 11.sp) },
                                        )
                                    }
                                }
                            }

                            Text(
                                text = if (codec == CompressorCodec.HEVC) {
                                    "H.265 (HEVC) lebih hemat detail di bitrate rendah, namun encoding bisa lebih lambat di perangkat tertentu. ${speedMode.description}."
                                } else {
                                    "H.264 cepat & kompatibel di semua perangkat dengan ukuran target MB yang presisi. ${speedMode.description}."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (showResolutionTip && sourceMeta != null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = semantic.warningContainer.copy(alpha = 0.65f),
                                    border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(10.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.WarningAmber,
                                            contentDescription = null,
                                            tint = semantic.warning,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Bitrate target cukup ketat untuk resolusi ${sourceMeta.shortSide}p. Turunkan ke 720p atau 480p untuk hasil lebih tajam dan cepat.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.onWarningContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Step 3: Estimated Output & Progress Card
            item(key = "output_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "PERKIRAAN HASIL",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val headline = when {
                                    savedOutput != null -> {
                                        val s = VideoCompressorPlanner.formatBytes(savedOutput!!.sizeBytes)
                                        if (actualSavedPct != null) "Selesai: $s (-$actualSavedPct%)" else "Selesai: $s"
                                    }
                                    compressionPlan.estimatedBytes != null -> {
                                        "~${VideoCompressorPlanner.formatBytes(compressionPlan.estimatedBytes!!)} • Hemat ${compressionPlan.savedPct}%"
                                    }
                                    else -> "Hemat ~${compressionPlan.savedPct}% (MP4)"
                                }
                                Text(
                                    text = headline,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Audio ${VideoCompressorPlanner.formatBitrateMbps(compressionPlan.audioBitrate)} AAC • Output $videoOutputDir",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = semantic.tileGreenBg,
                            ) {
                                Text(
                                    text = VideoCompressorPlanner.formatBitrateMbps(compressionPlan.videoBitrate),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.tileGreenFg,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }

                        if (processing) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Memproses video dengan Media3...",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = "$progressPct%",
                                    style = MaterialTheme.typography.labelMedium,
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
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    activeTransformer?.cancel()
                                    activeStagingFile?.let { runCatching { it.delete() } }
                                    activeStagingFile = null
                                    processing = false
                                    activeTransformer = null
                                    errorMsg = null
                                    activeTaskId?.let { id ->
                                        scope.launch {
                                            mediaTaskDao.updateProgress(id, TaskStatus.FAILED.name, progressPct, "Dibatalkan pengguna")
                                        }
                                    }
                                    Toast.makeText(context, "Kompresi dibatalkan", Toast.LENGTH_SHORT).show()
                                },
                            ) {
                                Text("Batalkan Kompresi")
                            }
                        }
                    }
                }
            }

            if (!errorMsg.isNullOrBlank()) {
                item(key = "error_banner") {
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
                            Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = errorMsg!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            val saved = savedOutput
            if (saved != null) {
                item(key = "saved_result") {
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
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = semantic.tileGreenFg,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Tersimpan di ${saved.displayPath}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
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
                                        context.startActivity(Intent.createChooser(share, "Bagikan video hasil kompresi"))
                                    },
                                ) {
                                    Icon(
                                        Icons.Outlined.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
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
