package com.workkit.workbench.feature.videograb

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StopCircle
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.designsystem.component.CompactTopAppBar
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.LogLevel
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoGrabScreen(
    extractorEngine: VideoGrabExtractorEngine,
    appLogger: AppLogger,
    videoOutputDir: String,
    audioOutputDir: String,
    autoRegisterGallery: Boolean,
    onOpenDownloadManager: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val semantic = WorkBenchColors

    val tasks by extractorEngine.tasks.collectAsStateWithLifecycle()

    var urlInput by remember { mutableStateOf("") }
    var inspecting by remember { mutableStateOf(false) }
    var inspectResult by remember { mutableStateOf<VideoGrabInspectResult?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var errorNeedsWebView by remember { mutableStateOf(false) }

    var selectedMode by remember { mutableStateOf(VideoGrabMode.MP4) }
    var selectedFormatId by remember { mutableStateOf<String?>(null) }
    var audioContainerFilter by remember { mutableStateOf("ALL") }

    val audioContainers = remember(inspectResult) {
        val info = inspectResult ?: return@remember emptyList()
        VideoGrabParser.availableAudioContainers(info.formats)
    }

    val availableOptions = remember(inspectResult, selectedMode, audioContainerFilter) {
        val info = inspectResult ?: return@remember emptyList()
        if (selectedMode == VideoGrabMode.AUDIO) {
            val baseAudio = info.audioFormats.ifEmpty {
                VideoGrabParser.defaultFallbackFormats(info.contentLength, info.ext)
                    .filter { it.mode == "mp3" }
            }
            VideoGrabParser.filterAudioFormatsByExt(baseAudio, audioContainerFilter)
                .ifEmpty { baseAudio }
        } else {
            info.videoFormats.ifEmpty {
                VideoGrabParser.defaultFallbackFormats(info.contentLength, info.ext)
                    .filter { it.mode != "mp3" }
            }
        }
    }

    LaunchedEffect(inspectResult, selectedMode, audioContainerFilter) {
        val info = inspectResult ?: return@LaunchedEffect
        val valid = availableOptions.any { it.id == selectedFormatId }
        if (!valid) {
            selectedFormatId = availableOptions.firstOrNull()?.id
                ?: VideoGrabParser.pickDefaultOption(info.formats, selectedMode)?.id
        }
    }

    val selectedOption = remember(availableOptions, selectedFormatId) {
        availableOptions.firstOrNull { it.id == selectedFormatId } ?: availableOptions.firstOrNull()
    }

    val runInspect: (String) -> Unit = { raw ->
        val trimmed = raw.trim()
        if (!VideoGrabParser.isValidHttpUrl(trimmed)) {
            errorMsg = "Masukkan URL http:// atau https:// yang valid."
            errorNeedsWebView = false
        } else {
            scope.launch {
                inspecting = true
                errorMsg = null
                errorNeedsWebView = false
                val res = extractorEngine.inspect(trimmed)
                res.onSuccess { info ->
                    inspectResult = info
                    audioContainerFilter = "ALL"
                    val nextMode = if (info.videoFormats.isEmpty() && info.audioFormats.isNotEmpty()) {
                        VideoGrabMode.AUDIO
                    } else {
                        selectedMode
                    }
                    selectedMode = nextMode
                    selectedFormatId = VideoGrabParser.pickDefaultOption(info.formats, nextMode)?.id
                    appLogger.log(
                        "Video Grab",
                        "INSPECT",
                        "Terdeteksi: ${info.title} (${info.formats.size} format, ${info.extractor})",
                        LogLevel.SUCCESS,
                    )
                }.onFailure { err ->
                    inspectResult = null
                    errorMsg = err.message ?: "Gagal memeriksa tautan media."
                    errorNeedsWebView = (err as? VideoGrabInspectException)?.needsWebView == true
                    appLogger.log("Video Grab", "INSPECT_FAIL", errorMsg ?: "Error", LogLevel.WARNING)
                }
                inspecting = false
            }
        }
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
                            text = "Video Grab",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = semantic.tileBlueBg,
                            border = BorderStroke(1.dp, semantic.tileBlueFg.copy(alpha = 0.25f)),
                        ) {
                            Text(
                                text = "YT-DLP",
                                color = semantic.tileBlueFg,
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
                        onClick = onOpenDownloadManager,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Downloading,
                            contentDescription = "Download Manager",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )
        },
        bottomBar = {
            val info = inspectResult
            val option = selectedOption
            if (info != null && option != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        val sizeText = VideoGrabParser.formatOptionSize(option)
                        val btnLabel = if (selectedMode == VideoGrabMode.AUDIO) {
                            "Download Audio ${option.label} ($sizeText)"
                        } else {
                            "Download ${option.label} ($sizeText)"
                        }
                        Button(
                            enabled = !inspecting,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .height(50.dp),
                            onClick = {
                                extractorEngine.startDownload(
                                    info = info,
                                    option = option,
                                    preferOriginalAudio = true,
                                    videoOutputDir = videoOutputDir,
                                    audioOutputDir = audioOutputDir,
                                    autoRegisterGallery = autoRegisterGallery,
                                )
                                Toast.makeText(
                                    context,
                                    "Unduhan dimulai: ${info.title}",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                        ) {
                            Icon(
                                imageVector = if (selectedMode == VideoGrabMode.AUDIO) {
                                    Icons.Outlined.AudioFile
                                } else {
                                    Icons.Outlined.Download
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = btnLabel,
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
            // Card 1: URL Input & Extract Trigger
            item {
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(semantic.tileBlueBg),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.VideoLibrary,
                                    contentDescription = null,
                                    tint = semantic.tileBlueFg,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Tautan Video / Audio",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "YouTube, TikTok, Instagram, X, Facebook, & URL MP4 langsung",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = {
                                urlInput = it
                                errorMsg = null
                                errorNeedsWebView = false
                            },
                            placeholder = { Text("https://youtube.com/watch?v=...") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Link, contentDescription = null)
                            },
                            trailingIcon = {
                                if (urlInput.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            urlInput = ""
                                            errorMsg = null
                                            errorNeedsWebView = false
                                        },
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Hapus URL")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Search,
                            ),
                            keyboardActions = KeyboardActions(
                                onSearch = { if (!inspecting) runInspect(urlInput) },
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                shape = RoundedCornerShape(12.dp),
                                enabled = !inspecting,
                                onClick = {
                                    val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                    if (pasted.isNotBlank()) {
                                        urlInput = pasted
                                        errorMsg = null
                                        if (VideoGrabParser.isValidHttpUrl(pasted)) {
                                            runInspect(pasted)
                                        }
                                    } else {
                                        Toast.makeText(context, "Clipboard kosong", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            ) {
                                Icon(
                                    Icons.Outlined.ContentPaste,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tempel")
                            }

                            Button(
                                shape = RoundedCornerShape(12.dp),
                                enabled = urlInput.isNotBlank() && !inspecting,
                                modifier = Modifier.weight(1f),
                                onClick = { runInspect(urlInput) },
                            ) {
                                if (inspecting) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Mengekstrak...")
                                } else {
                                    Icon(
                                        Icons.Outlined.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Periksa URL & Kualitas")
                                }
                            }
                        }

                        if (!errorMsg.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                    if (errorNeedsWebView && VideoGrabParser.isValidHttpUrl(urlInput)) {
                                        OutlinedButton(
                                            onClick = { onOpenInBrowser(urlInput.trim()) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(
                                                Icons.Outlined.OpenInBrowser,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Buka di Smart Browser (Halaman Terproteksi)")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Card 2: Active / Latest Download Progress
            if (tasks.isNotEmpty()) {
                val primaryTask = tasks.first()
                item(key = "active_task_${primaryTask.id}") {
                    VideoGrabTaskCard(
                        task = primaryTask,
                        onCancel = { extractorEngine.cancelTask(primaryTask.id) },
                        onOpenDownloadManager = onOpenDownloadManager,
                    )
                }
                if (tasks.size > 1) {
                    item(key = "recent_tasks_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Riwayat Unduhan (${tasks.size - 1})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = extractorEngine::clearFinishedTasks) {
                                Text("Bersihkan selesai")
                            }
                        }
                    }
                    items(tasks.drop(1).take(5), key = { it.id }) { task ->
                        VideoGrabTaskCard(
                            task = task,
                            onCancel = { extractorEngine.cancelTask(task.id) },
                            onOpenDownloadManager = onOpenDownloadManager,
                            compact = true,
                        )
                    }
                }
            }

            // Card 3: Inspected Media Info + Mode Tabs + Quality Options
            val info = inspectResult
            if (info != null) {
                item(key = "media_info") {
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
                            // Media summary row
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(sourceBadgeColor(info.sourceType).copy(alpha = 0.14f)),
                                ) {
                                    Icon(
                                        imageVector = if (selectedMode == VideoGrabMode.AUDIO) {
                                            Icons.Outlined.AudioFile
                                        } else {
                                            Icons.Outlined.Movie
                                        },
                                        contentDescription = null,
                                        tint = sourceBadgeColor(info.sourceType),
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = info.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val durationBadge = VideoGrabParser.formatDurationBadge(info.durationSec)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = info.author.ifBlank { info.sourceType.uppercase(Locale.ROOT) },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (durationBadge.isNotBlank()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Schedule,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                                Text(
                                                    text = durationBadge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                        ) {
                                            Text(
                                                text = info.extractor.uppercase(Locale.ROOT),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            // Mode Switcher: Video (MP4) vs Audio Only
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                val modes = listOf(VideoGrabMode.MP4, VideoGrabMode.AUDIO)
                                modes.forEachIndexed { idx, mode ->
                                    val count = if (mode == VideoGrabMode.AUDIO) info.audioFormats.size else info.videoFormats.size
                                    SegmentedButton(
                                        selected = selectedMode == mode,
                                        onClick = { selectedMode = mode },
                                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
                                        icon = {
                                            SegmentedButtonDefaults.Icon(active = selectedMode == mode)
                                        },
                                        label = {
                                            Text(
                                                text = if (count > 0) "${mode.label} ($count)" else mode.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontSize = 12.sp,
                                            )
                                        },
                                    )
                                }
                            }

                            // Audio Only container filter & note
                            if (selectedMode == VideoGrabMode.AUDIO) {
                                if (audioContainers.size > 1) {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        item {
                                            FilterChip(
                                                selected = audioContainerFilter == "ALL",
                                                onClick = { audioContainerFilter = "ALL" },
                                                label = { Text("Semua (${info.audioFormats.size})") },
                                            )
                                        }
                                        items(audioContainers) { ext ->
                                            val count = info.audioFormats.count { it.ext.equals(ext, ignoreCase = true) }
                                            FilterChip(
                                                selected = audioContainerFilter.equals(ext, ignoreCase = true),
                                                onClick = { audioContainerFilter = ext },
                                                label = { Text("${ext.uppercase(Locale.ROOT)} ($count)") },
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = semantic.tileTealBg.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, semantic.tileTealFg.copy(alpha = 0.25f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Pilih bitrate & format audio di bawah (Tinggi / Standar / Hemat). Audio diunduh langsung dari stream asli tanpa re-encoding MP3 FFmpeg.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }

                            // Quality option list
                            Text(
                                text = if (selectedMode == VideoGrabMode.AUDIO) {
                                    "Pilih Kualitas Audio (${availableOptions.size})"
                                } else {
                                    "Pilih Resolusi Video"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                availableOptions.forEach { option ->
                                    val isSelected = selectedOption?.id == option.id
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedFormatId = option.id },
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { selectedFormatId = option.id },
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = option.label,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    if (selectedMode == VideoGrabMode.AUDIO) {
                                                        val tier = VideoGrabParser.audioQualityTierLabel(option.abr)
                                                        val (tierBg, tierFg) = when (tier) {
                                                            "Tinggi" -> semantic.tileGreenBg to semantic.tileGreenFg
                                                            "Standar" -> semantic.tileBlueBg to semantic.tileBlueFg
                                                            else -> semantic.tileTealBg to semantic.tileTealFg
                                                        }
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = tierBg,
                                                        ) {
                                                            Text(
                                                                text = tier,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = tierFg,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = option.detail.ifBlank { option.ext.uppercase(Locale.ROOT) },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Text(
                                                text = VideoGrabParser.formatOptionSize(option),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            // Destination hint
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 2.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Simpan ke: ${if (selectedMode == VideoGrabMode.AUDIO) audioOutputDir else videoOutputDir}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else if (!inspecting && tasks.isEmpty()) {
                // Clean empty-state guidance
                item(key = "empty_hint") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = "Siap mengambil video atau audio",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Tempel tautan dari YouTube, TikTok, Instagram, atau media langsung untuk memilih resolusi MP4 atau mengunduh audio saja menggunakan ekstraktor Python yt-dlp.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun VideoGrabTaskCard(
    task: VideoGrabTaskState,
    onCancel: () -> Unit,
    onOpenDownloadManager: () -> Unit,
    compact: Boolean = false,
) {
    val semantic = WorkBenchColors
    val accent = when (task.status) {
        VideoGrabTaskStatus.COMPLETED -> semantic.tileGreenFg
        VideoGrabTaskStatus.FAILED -> MaterialTheme.colorScheme.error
        VideoGrabTaskStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (task.isActive) accent.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 12.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = when (task.status) {
                        VideoGrabTaskStatus.COMPLETED -> Icons.Outlined.CheckCircle
                        VideoGrabTaskStatus.FAILED -> Icons.Outlined.ErrorOutline
                        VideoGrabTaskStatus.CANCELLED -> Icons.Outlined.StopCircle
                        else -> Icons.Outlined.Downloading
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${task.status.label} • ${task.mode.label} • ${task.qualityLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (task.isActive || task.status == VideoGrabTaskStatus.COMPLETED) {
                    Text(
                        text = "${task.progress}%",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                }
            }

            if (task.isActive) {
                if (task.status == VideoGrabTaskStatus.EXTRACTING && task.progress <= 5) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { task.progress.coerceIn(0, 100) / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }
            }

            val statusNote = task.errorMessage ?: task.detail
            if (statusNote.isNotBlank()) {
                Text(
                    text = statusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == VideoGrabTaskStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!compact) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (task.isActive) {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Batalkan")
                        }
                    }
                    TextButton(
                        onClick = onOpenDownloadManager,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Download Manager")
                    }
                }
            }
        }
    }
}

private fun sourceBadgeColor(sourceType: String): Color = when (sourceType) {
    "youtube" -> Color(0xFFFF0000)
    "instagram" -> Color(0xFFE1306C)
    "tiktok" -> Color(0xFF111111)
    "facebook" -> Color(0xFF1877F2)
    "twitter" -> Color(0xFF1DA1F2)
    "reddit" -> Color(0xFFFF4500)
    "vimeo" -> Color(0xFF1AB7EA)
    else -> Color(0xFF2563EB)
}
