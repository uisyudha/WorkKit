package com.workkit.workbench.feature.compressor

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.database.MediaTaskEntity
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.domain.model.TaskStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Native Android Video Compressor powered by Media3 Transformer.
 * Uses Android Storage Access Framework (SAF) picker, MediaMetadataRetriever,
 * resolution scaling (`original/720/480/360`), and H.264/HEVC encoding.
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoCompressorScreen(
    mediaTaskDao: MediaTaskDao,
    appLogger: AppLogger,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var videoMetaText by remember { mutableStateOf<String?>(null) }
    var resolutionHeight by remember { mutableIntStateOf(720) } // 0 = original
    var codec by remember { mutableStateOf("H264") } // H264 | HEVC

    var processing by remember { mutableStateOf(false) }
    var progressPct by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var outputPath by remember { mutableStateOf<String?>(null) }
    var activeTransformer by remember { mutableStateOf<Transformer?>(null) }
    var activeTaskId by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            outputPath = null
            statusText = null
            videoMetaText = runCatching {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "?"
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "?"
                val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                retriever.release()
                "Resolusi: ${w}x${h} · Durasi: ${durMs / 1000} dtk"
            }.getOrDefault("Video terpilih")
        }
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
            delay(400L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeTransformer?.cancel()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Video Compressor") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Pilih Video Sumber", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(
                            enabled = !processing,
                            onClick = { picker.launch(arrayOf("video/*")) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (selectedUri == null) "Pilih Video dari Penyimpanan" else "Ganti Video")
                        }
                        if (!videoMetaText.isNullOrBlank()) {
                            Text(videoMetaText!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Target Resolusi", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "Asli", 720 to "720p", 480 to "480p", 360 to "360p").forEach { (h, label) ->
                                FilterChip(
                                    selected = resolutionHeight == h,
                                    enabled = !processing,
                                    onClick = { resolutionHeight = h },
                                    label = { Text(label) },
                                )
                            }
                        }
                        Text("Codec Output", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = codec == "H264", enabled = !processing, onClick = { codec = "H264" }, label = { Text("H.264") })
                            FilterChip(selected = codec == "HEVC", enabled = !processing, onClick = { codec = "HEVC" }, label = { Text("HEVC (H.265)") })
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            enabled = selectedUri != null && !processing,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val srcUri = selectedUri ?: return@Button
                                val taskId = "cmp_${UUID.randomUUID().toString().take(8)}"
                                val outDir = File(
                                    context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
                                    "WorkKit",
                                ).apply { mkdirs() }
                                val outFile = File(outDir, "compressed_${System.currentTimeMillis()}.mp4")
                                val mime = if (codec == "HEVC") MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
                                val videoEffects = mutableListOf<Effect>()
                                if (resolutionHeight > 0) {
                                    videoEffects.add(Presentation.createForHeight(resolutionHeight))
                                }
                                val edited = EditedMediaItem.Builder(MediaItem.fromUri(srcUri))
                                    .setEffects(Effects(emptyList(), videoEffects))
                                    .build()

                                val transformer = Transformer.Builder(context)
                                    .setVideoMimeType(mime)
                                    .addListener(object : Transformer.Listener {
                                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                            processing = false
                                            progressPct = 100
                                            activeTransformer = null
                                            outputPath = outFile.absolutePath
                                            val sizeMb = String.format("%.2f MB", outFile.length() / 1_048_576.0)
                                            statusText = "Selesai ($sizeMb): ${outFile.name}"
                                            scope.launch {
                                                mediaTaskDao.updateProgress(taskId, TaskStatus.SUCCESS.name, 100)
                                                appLogger.log("Compressor", "COMPLETED", statusText!!, LogLevel.SUCCESS)
                                            }
                                        }

                                        override fun onError(
                                            composition: Composition,
                                            exportResult: ExportResult,
                                            exportException: ExportException,
                                        ) {
                                            processing = false
                                            activeTransformer = null
                                            statusText = "Gagal: ${exportException.message}"
                                            scope.launch {
                                                mediaTaskDao.updateProgress(taskId, TaskStatus.FAILED.name, progressPct, exportException.message)
                                                appLogger.log("Compressor", "FAILED", statusText!!, LogLevel.ERROR, exportException.message)
                                            }
                                        }
                                    })
                                    .build()

                                activeTaskId = taskId
                                activeTransformer = transformer
                                processing = true
                                progressPct = 0
                                statusText = "Mengompres dengan Media3 Transformer..."
                                scope.launch {
                                    mediaTaskDao.upsert(
                                        MediaTaskEntity(
                                            id = taskId,
                                            tool = "Compressor",
                                            filename = outFile.name,
                                            detailLabel = "${if (resolutionHeight == 0) "Asli" else "${resolutionHeight}p"} · $codec",
                                            progress = 0,
                                            status = TaskStatus.RUNNING.name,
                                            errorMessage = null,
                                            createdAt = System.currentTimeMillis(),
                                        )
                                    )
                                }
                                transformer.start(edited, outFile.absolutePath)
                            },
                        ) {
                            Text(if (processing) "Memproses..." else "Mulai Kompresi")
                        }

                        if (processing) {
                            LinearProgressIndicator(
                                progress = { progressPct / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(
                                onClick = {
                                    activeTransformer?.cancel()
                                    processing = false
                                    activeTransformer = null
                                    statusText = "Kompresi dibatalkan."
                                    activeTaskId?.let { id ->
                                        scope.launch {
                                            mediaTaskDao.updateProgress(id, TaskStatus.FAILED.name, progressPct, "Dibatalkan pengguna")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Batalkan") }
                        }

                        if (!statusText.isNullOrBlank()) {
                            Text(statusText!!, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!outputPath.isNullOrBlank()) {
                            Text(
                                text = "Tersimpan di: $outputPath",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
