package com.workkit.workbench.feature.imageconverter

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Transform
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.database.MediaTaskEntity
import com.workkit.workbench.core.designsystem.component.CompactTopAppBar
import com.workkit.workbench.core.designsystem.component.WorkBenchCompactTextField
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.domain.model.TaskStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Native Material 3 batch Image Converter with full feature parity to the React/Capacitor version:
 * - Multi-select from Gallery (Photo Picker) & Files (including HEIC/HEIF/HEIFZ/AVIF)
 * - Output formats: JPG, PNG (lossless), WEBP (lossy/lossless), PDF (single or merged multi-page)
 * - Quality slider (10%-100%) + quick presets + 100% same-format passthrough
 * - Optional resize with aspect-ratio lock + width presets
 * - Saves directly to public MediaStore (`Pictures/WorkKit`, `Documents/WorkKit`, `Download/WorkKit`)
 *   instead of hidden `Android/data`, plus instant FileProvider sharing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageConverterScreen(
    mediaTaskDao: MediaTaskDao,
    appLogger: AppLogger,
    autoRegisterGallery: Boolean = true,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = WorkBenchColors

    var sources by remember { mutableStateOf<List<LoadedImageSource>>(emptyList()) }
    var results by remember { mutableStateOf<List<ConvertedImageItem>>(emptyList()) }
    var loadingFiles by remember { mutableStateOf(false) }

    var outputFormat by remember { mutableStateOf(ImageOutputFormat.JPG) }
    var quality by remember { mutableFloatStateOf(85f) }
    var resizeEnabled by remember { mutableStateOf(false) }
    var maintainAspectRatio by remember { mutableStateOf(true) }
    var maxWidthInput by remember { mutableStateOf("1280") }
    var maxHeightInput by remember { mutableStateOf("1280") }
    var combinePdf by remember { mutableStateOf(true) }
    var saveFolder by remember { mutableStateOf(ImageSaveFolder.PICTURES) }

    var converting by remember { mutableStateOf(false) }
    var progressPct by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("Siap dikonversi") }
    var busyResultId by remember { mutableStateOf<String?>(null) }
    var savingAll by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val totalSourceBytes = remember(sources) { sources.sumOf { it.meta.originalSizeBytes } }
    val totalOutputBytes = remember(results) { results.sumOf { it.meta.outputSizeBytes } }
    val resolvedPreviewDir = remember(saveFolder, outputFormat) {
        ImageConverterPlanner.resolvePublicSaveTarget(saveFolder, outputFormat)
    }

    fun clearResults() {
        if (results.isNotEmpty()) {
            results = emptyList()
            scope.launch(Dispatchers.IO) {
                ImageConverterEngine.clearStagingCache(context)
            }
        }
    }

    fun handleIncomingUris(uris: List<Uri>) {
        if (uris.isEmpty() || loadingFiles) return
        errorMsg = null
        clearResults()
        loadingFiles = true
        scope.launch {
            val loaded = mutableListOf<LoadedImageSource>()
            val errors = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    val res = ImageConverterEngine.loadImageSource(context, uri)
                    res.onSuccess { loaded.add(it) }
                        .onFailure { err ->
                            errors.add(err.message ?: "Format tidak didukung")
                        }
                }
            }
            if (loaded.isNotEmpty()) {
                sources = sources + loaded
                appLogger.log(
                    "Image Converter",
                    "LOAD_IMAGES",
                    "Memuat ${loaded.size} gambar (${loaded.joinToString { it.meta.originalFormat }})",
                    LogLevel.INFO,
                )
            }
            if (errors.isNotEmpty()) {
                errorMsg = errors.first()
                appLogger.log("Image Converter", "LOAD_WARN", errors.first(), LogLevel.WARNING)
            }
            loadingFiles = false
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        handleIncomingUris(uris)
    }

    val filesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        handleIncomingUris(uris)
    }

    fun startConvert() {
        if (sources.isEmpty() || converting || loadingFiles) return
        val snapshotSources = sources
        val options = ImageConvertOptions(
            format = outputFormat,
            quality = quality.roundToInt().coerceIn(10, 100),
            resizeEnabled = resizeEnabled,
            maintainAspectRatio = maintainAspectRatio,
            maxWidth = maxWidthInput.toIntOrNull() ?: 1280,
            maxHeight = maxHeightInput.toIntOrNull() ?: 1280,
            combinePdf = outputFormat == ImageOutputFormat.PDF && snapshotSources.size > 1 && combinePdf,
        )
        val taskId = "img_${UUID.randomUUID().toString().take(8)}"

        errorMsg = null
        results = emptyList()
        converting = true
        progressPct = 5
        statusText = "Menyiapkan konversi..."

        scope.launch {
            withContext(Dispatchers.IO) {
                ImageConverterEngine.clearStagingCache(context)
            }
            mediaTaskDao.upsert(
                MediaTaskEntity(
                    id = taskId,
                    tool = "Image Converter",
                    filename = "${snapshotSources.size} berkas -> ${options.format.label}",
                    detailLabel = if (options.format == ImageOutputFormat.PNG) "Lossless" else "Kualitas ${options.quality}%",
                    progress = 0,
                    status = TaskStatus.RUNNING.name,
                    errorMessage = null,
                    createdAt = System.currentTimeMillis(),
                )
            )

            val convertResult = withContext(Dispatchers.IO) {
                ImageConverterEngine.convertBatch(
                    context = context,
                    sources = snapshotSources,
                    options = options,
                    onProgress = { pct, label ->
                        scope.launch {
                            progressPct = pct
                            statusText = label
                        }
                    },
                )
            }

            converting = false
            convertResult.onSuccess { converted ->
                results = converted
                progressPct = 100
                statusText = "${converted.size} hasil siap disimpan ke ${resolvedPreviewDir.displayDir}"
                mediaTaskDao.updateProgress(taskId, TaskStatus.SUCCESS.name, 100)
                appLogger.log(
                    "Image Converter",
                    "CONVERT_DONE",
                    "Berhasil mengonversi ${snapshotSources.size} gambar ke ${options.format.label} (${converted.size} berkas output).",
                    LogLevel.SUCCESS,
                )
            }.onFailure { err ->
                val msg = err.message ?: "Gagal mengonversi gambar."
                errorMsg = msg
                statusText = "Konversi gagal"
                mediaTaskDao.updateProgress(taskId, TaskStatus.FAILED.name, progressPct, msg)
                appLogger.log("Image Converter", "CONVERT_FAIL", msg, LogLevel.ERROR, err.stackTraceToString())
            }
        }
    }

    fun saveOne(item: ConvertedImageItem) {
        if (busyResultId != null || savingAll) return
        busyResultId = item.meta.id
        errorMsg = null
        scope.launch {
            val savedRes = withContext(Dispatchers.IO) {
                ImageConverterEngine.saveToPublicStorage(
                    context = context,
                    item = item.meta,
                    selectedFolder = saveFolder,
                    autoRegisterGallery = autoRegisterGallery,
                )
            }
            busyResultId = null
            savedRes.onSuccess { saved ->
                results = results.map { cur ->
                    if (cur.meta.id == item.meta.id) {
                        cur.copy(
                            meta = cur.meta.copy(
                                savedDisplayPath = saved.displayPath,
                                savedUriString = saved.outputUri.toString(),
                            )
                        )
                    } else {
                        cur
                    }
                }
                Toast.makeText(context, "Tersimpan di ${saved.displayPath}", Toast.LENGTH_SHORT).show()
                appLogger.log("Image Converter", "SAVE_PUBLIC", "Tersimpan ke ${saved.displayPath}", LogLevel.SUCCESS)
            }.onFailure { err ->
                val msg = err.message ?: "Gagal menyimpan berkas ke penyimpanan publik."
                errorMsg = msg
                appLogger.log("Image Converter", "SAVE_FAIL", msg, LogLevel.ERROR)
            }
        }
    }

    fun saveAll() {
        if (results.isEmpty() || savingAll || busyResultId != null) return
        savingAll = true
        errorMsg = null
        scope.launch {
            var savedCount = 0
            val snapshot = results
            for (item in snapshot) {
                if (item.meta.savedUriString != null) {
                    savedCount++
                    continue
                }
                val savedRes = withContext(Dispatchers.IO) {
                    ImageConverterEngine.saveToPublicStorage(
                        context = context,
                        item = item.meta,
                        selectedFolder = saveFolder,
                        autoRegisterGallery = autoRegisterGallery,
                    )
                }
                savedRes.onSuccess { saved ->
                    savedCount++
                    results = results.map { cur ->
                        if (cur.meta.id == item.meta.id) {
                            cur.copy(
                                meta = cur.meta.copy(
                                    savedDisplayPath = saved.displayPath,
                                    savedUriString = saved.outputUri.toString(),
                                )
                            )
                        } else {
                            cur
                        }
                    }
                }.onFailure { err ->
                    errorMsg = err.message ?: "Gagal menyimpan sebagian berkas."
                    appLogger.log("Image Converter", "SAVE_ALL_FAIL", errorMsg!!, LogLevel.ERROR)
                }
            }
            savingAll = false
            if (savedCount > 0) {
                Toast.makeText(
                    context,
                    "$savedCount berkas disimpan ke ${resolvedPreviewDir.displayDir}",
                    Toast.LENGTH_SHORT,
                ).show()
                appLogger.log(
                    "Image Converter",
                    "SAVE_ALL_DONE",
                    "$savedCount berkas hasil disimpan ke ${resolvedPreviewDir.displayDir}",
                    LogLevel.SUCCESS,
                )
            }
        }
    }

    fun shareOne(item: ConvertedImageItem) {
        if (busyResultId != null) return
        busyResultId = item.meta.id
        errorMsg = null
        try {
            val intent = ImageConverterEngine.buildShareIntent(context, item.meta)
            context.startActivity(Intent.createChooser(intent, "Bagikan ${item.meta.outputFilename}"))
            scope.launch {
                appLogger.log("Image Converter", "SHARE", "Membagikan ${item.meta.outputFilename}", LogLevel.INFO)
            }
        } catch (err: Throwable) {
            val msg = err.message ?: "Gagal membagikan berkas."
            errorMsg = msg
            scope.launch {
                appLogger.log("Image Converter", "SHARE_FAIL", msg, LogLevel.WARNING)
            }
        } finally {
            busyResultId = null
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
                            text = "Image Converter",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = semantic.tileTealBg,
                            border = BorderStroke(1.dp, semantic.tileTealFg.copy(alpha = 0.25f)),
                        ) {
                            Text(
                                text = "Lokal",
                                color = semantic.tileTealFg,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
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
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Button(
                        enabled = sources.isNotEmpty() && !converting && !loadingFiles,
                        onClick = { startConvert() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        if (converting) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Mengonversi ke ${outputFormat.label}...")
                        } else {
                            Icon(Icons.Outlined.Transform, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Convert ke ${outputFormat.label}")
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
            // STEP 1: SOURCE IMAGES
            item(key = "section_sources_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "1. SUMBER GAMBAR",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (sources.isNotEmpty()) {
                        TextButton(
                            enabled = !converting,
                            onClick = {
                                sources = emptyList()
                                clearResults()
                                progressPct = 0
                                statusText = "Siap dikonversi"
                                errorMsg = null
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Text(
                                text = "Hapus Semua (${sources.size})",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }

            item(key = "picker_buttons") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        enabled = !loadingFiles && !converting,
                        onClick = {
                            galleryPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Galeri")
                    }
                    OutlinedButton(
                        enabled = !loadingFiles && !converting,
                        onClick = {
                            filesPicker.launch(arrayOf("image/*", "application/octet-stream"))
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Berkas")
                    }
                }
            }

            item(key = "drop_card") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !loadingFiles && !converting) {
                            filesPicker.launch(arrayOf("image/*", "application/octet-stream"))
                        },
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        if (loadingFiles) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        } else {
                            Icon(
                                Icons.Outlined.AddPhotoAlternate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Text(
                            text = when {
                                loadingFiles -> "Memproses pratinjau & dekode HEIC/HEIFZ..."
                                sources.isEmpty() -> "Pilih banyak gambar sekaligus dari Galeri atau Berkas"
                                else -> "Tambah gambar lain ke antrean konversi"
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Mendukung JPG, PNG, WEBP, AVIF, GIF, BMP, HEIC, HEIF, & HEIFZ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (!errorMsg.isNullOrBlank()) {
                item(key = "error_banner") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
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
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (sources.isNotEmpty()) {
                items(items = sources, key = { it.meta.id }) { src ->
                    SourceImageCard(
                        source = src,
                        enabled = !converting,
                        onRemove = {
                            sources = sources.filterNot { it.meta.id == src.meta.id }
                            clearResults()
                        },
                    )
                }

                item(key = "sources_summary") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${sources.size} gambar siap dikonversi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Total ${ImageConverterPlanner.formatBytes(totalSourceBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // STEP 2: OUTPUT FORMAT
            item(key = "format_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "2. FORMAT TUJUAN",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = outputFormat.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val formats = ImageOutputFormat.entries
                        formats.forEachIndexed { idx, fmt ->
                            SegmentedButton(
                                selected = outputFormat == fmt,
                                enabled = !converting,
                                onClick = { outputFormat = fmt },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = formats.size),
                                label = {
                                    Text(
                                        text = fmt.label,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                    )
                                },
                            )
                        }
                    }

                    if (outputFormat == ImageOutputFormat.PDF && sources.size > 1) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Gabung ke 1 Dokumen PDF",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = if (combinePdf) {
                                            "${sources.size} halaman dalam 1 berkas PDF"
                                        } else {
                                            "Buat 1 berkas PDF terpisah per gambar"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = combinePdf,
                                    enabled = !converting,
                                    onCheckedChange = { combinePdf = it },
                                )
                            }
                        }
                    }
                }
            }

            // STEP 3: QUALITY & RESIZE
            item(key = "quality_resize_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "3. KUALITAS & RESIZE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val isPng = outputFormat == ImageOutputFormat.PNG
                            val qualityInt = quality.roundToInt()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Kualitas Kompresi", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = when {
                                        isPng -> "Lossless (100%)"
                                        qualityInt >= 100 -> "Tanpa Kompresi (100%)"
                                        else -> "$qualityInt%"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            Slider(
                                enabled = !isPng && !converting,
                                value = if (isPng) 100f else quality,
                                onValueChange = { quality = (it / 5f).roundToInt() * 5f },
                                valueRange = 10f..100f,
                                steps = 17,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("10% (Kecil)", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("55%", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("100% (Asli)", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ImageConverterPlanner.QUALITY_PRESETS.forEach { (presetVal, label) ->
                                    val selected = !isPng && qualityInt == presetVal
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainer
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .clickable(enabled = !isPng && !converting) { quality = presetVal.toFloat() },
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isPng) 0.45f else 1f)
                                                },
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = when {
                                    isPng -> "Format PNG bersifat lossless — piksel asli terjaga 100% tanpa pengurangan kualitas."
                                    qualityInt >= 100 -> "Mode 100% menjaga kualitas penuh tanpa kompresi lossy tambahan (file sama disalin utuh saat ukuran asli)."
                                    else -> "Pilih \"Asli 100%\" atau format PNG jika tidak ingin kualitas gambar dikompresi."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Ubah Ukuran (Resize)", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = when {
                                            !resizeEnabled -> "Pertahankan resolusi piksel asli"
                                            maintainAspectRatio -> "Lebar maks. ${maxWidthInput.ifBlank { "1280" }} px · Rasio asli"
                                            else -> "Ukuran tepat ${maxWidthInput.ifBlank { "1280" }}×${maxHeightInput.ifBlank { "1280" }} px"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = resizeEnabled,
                                    enabled = !converting,
                                    onCheckedChange = { resizeEnabled = it },
                                )
                            }

                            if (resizeEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Pertahankan Rasio Aspek", style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = maintainAspectRatio,
                                        enabled = !converting,
                                        onCheckedChange = { maintainAspectRatio = it },
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ImageConverterPlanner.WIDTH_PRESETS.forEach { presetW ->
                                        val selected = maxWidthInput == presetW.toString()
                                        FilterChip(
                                            selected = selected,
                                            enabled = !converting,
                                            onClick = { maxWidthInput = presetW.toString() },
                                            label = { Text("$presetW px", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    WorkBenchCompactTextField(
                                        value = maxWidthInput,
                                        enabled = !converting,
                                        onValueChange = { next -> maxWidthInput = next.filter { it.isDigit() }.take(4) },
                                        label = if (maintainAspectRatio) "Lebar Maksimal" else "Lebar",
                                        placeholder = "1920",
                                        suffix = "px",
                                        isMonospace = true,
                                        keyboardType = KeyboardType.Number,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (!maintainAspectRatio) {
                                        WorkBenchCompactTextField(
                                            value = maxHeightInput,
                                            enabled = !converting,
                                            onValueChange = { next -> maxHeightInput = next.filter { it.isDigit() }.take(4) },
                                            label = "Tinggi",
                                            placeholder = "1080",
                                            suffix = "px",
                                            isMonospace = true,
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // PUBLIC SAVE FOLDER CARD (always visible so users know outputs go to public storage, not Android/data)
            item(key = "save_folder_card") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Folder Simpan Publik", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = resolvedPreviewDir.displayDir,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ImageSaveFolder.entries.forEach { dir ->
                                FilterChip(
                                    selected = saveFolder == dir,
                                    enabled = !savingAll,
                                    onClick = { saveFolder = dir },
                                    label = { Text(dir.label, fontSize = 12.sp) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Text(
                            text = resolvedPreviewDir.fallbackNote
                                ?: "Berkas disimpan langsung ke penyimpanan publik via MediaStore agar mudah dipindah & dibuka di Galeri / File Manager.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // SUMMARY & PROGRESS CARD
            item(key = "summary_progress_card") {
                val badgeBg = when {
                    converting -> semantic.warningContainer
                    results.isNotEmpty() -> semantic.successContainer
                    else -> MaterialTheme.colorScheme.secondaryContainer
                }
                val badgeFg = when {
                    converting -> semantic.onWarningContainer
                    results.isNotEmpty() -> semantic.onSuccessContainer
                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (sources.isNotEmpty()) {
                                        val left = if (sources.size == 1) sources.first().meta.originalFormat else "${sources.size} GAMBAR"
                                        "$left → ${outputFormat.label}"
                                    } else {
                                        "PILIH GAMBAR → ${outputFormat.label}"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = when {
                                        converting -> statusText
                                        results.isNotEmpty() -> "${ImageConverterPlanner.formatBytes(totalSourceBytes)} → ${ImageConverterPlanner.formatBytes(totalOutputBytes)}"
                                        outputFormat == ImageOutputFormat.PNG -> "Lossless Native Decoder"
                                        else -> "Kualitas ${quality.roundToInt()}% · Offline"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = badgeBg,
                            ) {
                                Text(
                                    text = when {
                                        converting -> "Proses"
                                        results.isNotEmpty() -> "Selesai"
                                        else -> "Siap"
                                    },
                                    color = badgeFg,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        if (converting || results.isNotEmpty()) {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "$progressPct%",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (progressPct / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                            )
                        }
                    }
                }
            }

            // STEP 4: RESULTS
            if (results.isNotEmpty()) {
                item(key = "results_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "4. HASIL KONVERSI (${results.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (results.size > 1) {
                            OutlinedButton(
                                enabled = !savingAll && busyResultId == null,
                                onClick = { saveAll() },
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp),
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (savingAll) "Menyimpan..." else "Simpan Semua", fontSize = 12.sp)
                            }
                        }
                    }
                }

                items(items = results, key = { it.meta.id }) { res ->
                    ResultImageCard(
                        item = res,
                        isBusy = busyResultId == res.meta.id || savingAll,
                        onSave = { saveOne(res) },
                        onShare = { shareOne(res) },
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SourceImageCard(
    source: LoadedImageSource,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val semantic = WorkBenchColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                val thumb = source.thumbnail
                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = "Pratinjau ${source.meta.name}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.Outlined.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = source.meta.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = semantic.tileBlueBg,
                    ) {
                        Text(
                            text = source.meta.originalFormat,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.tileBlueFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = "${ImageConverterPlanner.formatBytes(source.meta.originalSizeBytes)} · ${source.meta.width}×${source.meta.height} px",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(
                enabled = enabled,
                onClick = onRemove,
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Hapus ${source.meta.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResultImageCard(
    item: ConvertedImageItem,
    isBusy: Boolean,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    val semantic = WorkBenchColors
    val meta = item.meta
    val diffRatio = ImageConverterPlanner.computeSavingsPercent(meta.sourceSizeBytes, meta.outputSizeBytes)
    val alreadySaved = !meta.savedDisplayPath.isNullOrBlank()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (alreadySaved) semantic.tileGreenFg.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    val thumb = item.thumbnail
                    if (thumb != null) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Hasil ${meta.outputFilename}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Outlined.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (meta.outputFormat == ImageOutputFormat.PDF) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.7f))
                                .padding(vertical = 2.dp),
                        ) {
                            Text(
                                text = if ((meta.pageCount ?: 1) > 1) "PDF · ${meta.pageCount}p" else "PDF",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = meta.outputFilename,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (diffRatio > 0) semantic.successContainer else MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Text(
                                text = when {
                                    diffRatio > 0 -> "Hemat $diffRatio%"
                                    diffRatio < 0 -> "+${abs(diffRatio)}%"
                                    else -> "Sama"
                                },
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = if (diffRatio > 0) semantic.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = ImageConverterPlanner.formatBytes(meta.sourceSizeBytes),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough,
                        )
                        Text("→", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = ImageConverterPlanner.formatBytes(meta.outputSizeBytes),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "· ${meta.width}×${meta.height}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (alreadySaved) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = semantic.tileGreenFg,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Tersimpan: ${meta.savedDisplayPath}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = semantic.tileGreenFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    enabled = !isBusy,
                    onClick = onSave,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                ) {
                    Icon(
                        if (alreadySaved) Icons.Outlined.CheckCircle else Icons.Outlined.SaveAlt,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (alreadySaved) "Simpan Ulang" else "Simpan", fontSize = 13.sp)
                }
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = onShare,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bagikan", fontSize = 13.sp)
                }
            }
        }
    }
}
