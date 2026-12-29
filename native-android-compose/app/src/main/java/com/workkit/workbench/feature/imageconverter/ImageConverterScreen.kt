package com.workkit.workbench.feature.imageconverter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.database.MediaTaskEntity
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.domain.model.TaskStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Native batch Image Converter supporting JPEG, PNG, WEBP, HEIC/HEIF input (API 28+ ImageDecoder),
 * and multi-page PDF export using Android's native `PdfDocument`.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImageConverterScreen(
    mediaTaskDao: MediaTaskDao,
    appLogger: AppLogger,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var format by remember { mutableStateOf("JPEG") } // JPEG | PNG | WEBP | PDF
    var quality by remember { mutableFloatStateOf(88f) }
    var processing by remember { mutableStateOf(false) }
    var progressPct by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            selectedUris = uris
            statusText = "${uris.size} gambar dipilih."
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Image Converter") },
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
                        Text("Pilih Gambar (JPG/PNG/WebP/HEIC)", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(
                            enabled = !processing,
                            onClick = { picker.launch(arrayOf("image/*")) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (selectedUris.isEmpty()) "Pilih Gambar" else "Ganti Gambar (${selectedUris.size} terpilih)")
                        }
                        Text("Format Output", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("JPEG", "PNG", "WEBP", "PDF").forEach { fmt ->
                                FilterChip(
                                    selected = format == fmt,
                                    enabled = !processing,
                                    onClick = { format = fmt },
                                    label = { Text(fmt) },
                                )
                            }
                        }
                        if (format != "PNG") {
                            Text("Kualitas: ${quality.toInt()}%", style = MaterialTheme.typography.bodySmall)
                            Slider(
                                enabled = !processing,
                                value = quality,
                                onValueChange = { quality = it },
                                valueRange = 50f..100f,
                            )
                        }
                        Button(
                            enabled = selectedUris.isNotEmpty() && !processing,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val uris = selectedUris
                                val taskId = "img_${UUID.randomUUID().toString().take(8)}"
                                processing = true
                                progressPct = 0
                                statusText = "Mengonversi ${uris.size} gambar ke $format..."

                                scope.launch {
                                    mediaTaskDao.upsert(
                                        MediaTaskEntity(
                                            id = taskId,
                                            tool = "Image Converter",
                                            filename = "${uris.size} berkas -> $format",
                                            detailLabel = "Kualitas ${quality.toInt()}%",
                                            progress = 0,
                                            status = TaskStatus.RUNNING.name,
                                            errorMessage = null,
                                            createdAt = System.currentTimeMillis(),
                                        )
                                    )
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            if (format == "PDF") {
                                                convertImagesToPdf(context, uris) { pct -> progressPct = pct }
                                            } else {
                                                convertImagesBatch(context, uris, format, quality.toInt()) { pct -> progressPct = pct }
                                            }
                                        }
                                    }
                                    processing = false
                                    result.onSuccess { msg ->
                                        progressPct = 100
                                        statusText = msg
                                        mediaTaskDao.updateProgress(taskId, TaskStatus.SUCCESS.name, 100)
                                        appLogger.log("Image Converter", "DONE", msg, LogLevel.SUCCESS)
                                    }.onFailure { err ->
                                        statusText = "Gagal: ${err.message}"
                                        mediaTaskDao.updateProgress(taskId, TaskStatus.FAILED.name, progressPct, err.message)
                                        appLogger.log("Image Converter", "FAIL", statusText!!, LogLevel.ERROR, err.message)
                                    }
                                }
                            },
                        ) {
                            Text(if (processing) "Memproses..." else "Konversi Sekarang")
                        }
                        if (processing) {
                            LinearProgressIndicator(progress = { progressPct / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                        if (!statusText.isNullOrBlank()) {
                            Text(statusText!!, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

private fun decodeBitmap(context: Context, uri: Uri): Bitmap {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: throw IllegalStateException("Tidak dapat membuka gambar")
    }
}

private fun convertImagesBatch(
    context: Context,
    uris: List<Uri>,
    format: String,
    quality: Int,
    onProgress: (Int) -> Unit,
): String {
    val outDir = File(
        context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
        "WorkKit",
    ).apply { mkdirs() }
    val (ext, compressFmt) = when (format) {
        "PNG" -> "png" to Bitmap.CompressFormat.PNG
        "WEBP" -> {
            val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            "webp" to fmt
        }
        else -> "jpg" to Bitmap.CompressFormat.JPEG
    }

    uris.forEachIndexed { idx, uri ->
        val bmp = decodeBitmap(context, uri)
        val outFile = File(outDir, "conv_${System.currentTimeMillis()}_${idx + 1}.$ext")
        FileOutputStream(outFile).use { fos ->
            bmp.compress(compressFmt, quality.coerceIn(50, 100), fos)
        }
        bmp.recycle()
        onProgress((((idx + 1) * 100f) / uris.size).toInt().coerceIn(0, 100))
    }
    return "Selesai! ${uris.size} berkas $format disimpan di ${outDir.absolutePath}"
}

private fun convertImagesToPdf(
    context: Context,
    uris: List<Uri>,
    onProgress: (Int) -> Unit,
): String {
    val outDir = File(
        context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
        "WorkKit",
    ).apply { mkdirs() }
    val outFile = File(outDir, "workbench_${System.currentTimeMillis()}.pdf")
    val pdf = PdfDocument()
    try {
        uris.forEachIndexed { idx, uri ->
            val bmp = decodeBitmap(context, uri)
            val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, idx + 1).create()
            val page = pdf.startPage(pageInfo)
            page.canvas.drawBitmap(bmp, 0f, 0f, null)
            pdf.finishPage(page)
            bmp.recycle()
            onProgress((((idx + 1) * 100f) / uris.size).toInt().coerceIn(0, 100))
        }
        FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
    } finally {
        pdf.close()
    }
    return "PDF ${uris.size} halaman tersimpan di ${outFile.absolutePath}"
}
