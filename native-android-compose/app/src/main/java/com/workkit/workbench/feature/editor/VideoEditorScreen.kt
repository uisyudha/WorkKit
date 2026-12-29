package com.workkit.workbench.feature.editor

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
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
import androidx.compose.material3.Slider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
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

data class EditorClipItem(
    val id: String,
    val uri: Uri,
    val label: String,
    val durationMs: Long,
    val startMs: Long,
    val endMs: Long,
)

/**
 * Native multi-clip Video Editor powered by Android Media3 Transformer Composition.
 * Supports picking multiple videos, per-clip start/end trimming, merging into a single MP4,
 * resolution scaling (`Asli`/`1080p`/`720p`/`480p`/`360p`), and H.264/HEVC encoding.
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoEditorScreen(
    mediaTaskDao: MediaTaskDao,
    appLogger: AppLogger,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var clips by remember { mutableStateOf<List<EditorClipItem>>(emptyList()) }
    var resolutionHeight by remember { mutableIntStateOf(0) } // 0 = original
    var codec by remember { mutableStateOf("H264") }

    var processing by remember { mutableStateOf(false) }
    var progressPct by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var outputPath by remember { mutableStateOf<String?>(null) }
    var activeTransformer by remember { mutableStateOf<Transformer?>(null) }
    var activeTaskId by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val loaded = uris.map { uri ->
                val durMs = runCatching {
                    val retriever = MediaMetadataRetriever()
                    retriever.setDataSource(context, uri)
                    val d = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 1000L
                    retriever.release()
                    d.coerceAtLeast(500L)
                }.getOrDefault(5000L)
                EditorClipItem(
                    id = UUID.randomUUID().toString(),
                    uri = uri,
                    label = uri.lastPathSegment?.substringAfterLast('/') ?: "Klip Video",
                    durationMs = durMs,
                    startMs = 0L,
                    endMs = durMs,
                )
            }
            clips = clips + loaded
            statusText = null
            outputPath = null
        }
    }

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
            delay(400L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { activeTransformer?.cancel() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Video Editor") },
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
                OutlinedButton(
                    enabled = !processing,
                    onClick = { picker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("+ Tambah Klip Video (${clips.size})")
                }
            }

            itemsIndexed(clips, key = { _, clip -> clip.id }) { index, clip ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "${index + 1}. ${clip.label}",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                enabled = !processing,
                                onClick = { clips = clips.filterNot { it.id == clip.id } },
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Hapus klip")
                            }
                        }
                        val durSec = (clip.durationMs / 1000f).coerceAtLeast(0.5f)
                        Text(
                            text = "Mulai: ${String.format("%.1f", clip.startMs / 1000f)} dtk · Akhir: ${String.format("%.1f", clip.endMs / 1000f)} dtk (Total ${String.format("%.1f", durSec)} dtk)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            enabled = !processing,
                            value = clip.startMs.toFloat(),
                            onValueChange = { v ->
                                val nextStart = v.toLong().coerceIn(0L, (clip.endMs - 250L).coerceAtLeast(0L))
                                clips = clips.map { if (it.id == clip.id) it.copy(startMs = nextStart) else it }
                            },
                            valueRange = 0f..clip.durationMs.toFloat(),
                        )
                        Slider(
                            enabled = !processing,
                            value = clip.endMs.toFloat(),
                            onValueChange = { v ->
                                val nextEnd = v.toLong().coerceIn((clip.startMs + 250L).coerceAtMost(clip.durationMs), clip.durationMs)
                                clips = clips.map { if (it.id == clip.id) it.copy(endMs = nextEnd) else it }
                            },
                            valueRange = 0f..clip.durationMs.toFloat(),
                        )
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
                        Text("Resolusi Ekspor", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "Asli", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p").forEach { (h, label) ->
                                FilterChip(
                                    selected = resolutionHeight == h,
                                    enabled = !processing,
                                    onClick = { resolutionHeight = h },
                                    label = { Text(label) },
                                )
                            }
                        }
                        Text("Codec", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = codec == "H264", enabled = !processing, onClick = { codec = "H264" }, label = { Text("H.264") })
                            FilterChip(selected = codec == "HEVC", enabled = !processing, onClick = { codec = "HEVC" }, label = { Text("HEVC") })
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            enabled = clips.isNotEmpty() && !processing,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val taskId = "edt_${UUID.randomUUID().toString().take(8)}"
                                val outDir = File(
                                    context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
                                    "WorkKit",
                                ).apply { mkdirs() }
                                val outFile = File(outDir, "edited_${System.currentTimeMillis()}.mp4")
                                val mime = if (codec == "HEVC") MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
                                val videoEffects = mutableListOf<Effect>()
                                if (resolutionHeight > 0) {
                                    videoEffects.add(Presentation.createForHeight(resolutionHeight))
                                }

                                val editedItems = clips.map { clip ->
                                    val item = MediaItem.Builder()
                                        .setUri(clip.uri)
                                        .setClippingConfiguration(
                                            MediaItem.ClippingConfiguration.Builder()
                                                .setStartPositionMs(clip.startMs)
                                                .setEndPositionMs(clip.endMs)
                                                .build()
                                        )
                                        .build()
                                    EditedMediaItem.Builder(item)
                                        .setEffects(Effects(emptyList(), videoEffects))
                                        .build()
                                }
                                val composition = Composition.Builder(EditedMediaItemSequence(editedItems)).build()

                                val transformer = Transformer.Builder(context)
                                    .setVideoMimeType(mime)
                                    .addListener(object : Transformer.Listener {
                                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                            processing = false
                                            progressPct = 100
                                            activeTransformer = null
                                            outputPath = outFile.absolutePath
                                            val sizeMb = String.format("%.2f MB", outFile.length() / 1_048_576.0)
                                            statusText = "Ekspor selesai ($sizeMb): ${outFile.name}"
                                            scope.launch {
                                                mediaTaskDao.updateProgress(taskId, TaskStatus.SUCCESS.name, 100)
                                                appLogger.log("Editor", "EXPORT_DONE", statusText!!, LogLevel.SUCCESS)
                                            }
                                        }

                                        override fun onError(
                                            composition: Composition,
                                            exportResult: ExportResult,
                                            exportException: ExportException,
                                        ) {
                                            processing = false
                                            activeTransformer = null
                                            statusText = "Gagal ekspor: ${exportException.message}"
                                            scope.launch {
                                                mediaTaskDao.updateProgress(taskId, TaskStatus.FAILED.name, progressPct, exportException.message)
                                                appLogger.log("Editor", "EXPORT_FAIL", statusText!!, LogLevel.ERROR, exportException.message)
                                            }
                                        }
                                    })
                                    .build()

                                activeTaskId = taskId
                                activeTransformer = transformer
                                processing = true
                                progressPct = 0
                                statusText = "Menggabungkan ${clips.size} klip dengan Media3..."
                                scope.launch {
                                    mediaTaskDao.upsert(
                                        MediaTaskEntity(
                                            id = taskId,
                                            tool = "Editor",
                                            filename = outFile.name,
                                            detailLabel = "${clips.size} klip · $codec",
                                            progress = 0,
                                            status = TaskStatus.RUNNING.name,
                                            errorMessage = null,
                                            createdAt = System.currentTimeMillis(),
                                        )
                                    )
                                }
                                transformer.start(composition, outFile.absolutePath)
                            },
                        ) {
                            Text(if (processing) "Mengekspor..." else "Trim & Gabung Video")
                        }

                        if (processing) {
                            LinearProgressIndicator(progress = { progressPct / 100f }, modifier = Modifier.fillMaxWidth())
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    activeTransformer?.cancel()
                                    processing = false
                                    activeTransformer = null
                                    statusText = "Ekspor dibatalkan."
                                    activeTaskId?.let { id ->
                                        scope.launch {
                                            mediaTaskDao.updateProgress(id, TaskStatus.FAILED.name, progressPct, "Dibatalkan pengguna")
                                        }
                                    }
                                },
                            ) { Text("Batalkan") }
                        }

                        if (!statusText.isNullOrBlank()) {
                            Text(statusText!!, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!outputPath.isNullOrBlank()) {
                            Text(outputPath!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
