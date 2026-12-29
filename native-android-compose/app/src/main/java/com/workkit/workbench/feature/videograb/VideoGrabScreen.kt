package com.workkit.workbench.feature.videograb

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.domain.model.LogLevel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoGrabScreen(
    inspector: VideoGrabInspector,
    appLogger: AppLogger,
    onEnqueueDownload: (String, String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var urlInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var resultInfo by remember { mutableStateOf<InspectedMediaInfo?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("VideoGrab") },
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
                        Text("Deteksi Media dari URL", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it; errorMsg = null },
                            label = { Text("Tempel URL video / audio / YouTube") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = urlInput.isNotBlank() && !busy,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                scope.launch {
                                    busy = true
                                    errorMsg = null
                                    val res = inspector.inspect(urlInput)
                                    res.onSuccess { info ->
                                        resultInfo = info
                                        appLogger.log("VideoGrab", "INSPECT", "Terdeteksi: ${info.title} (${info.sourceType})")
                                    }.onFailure { err ->
                                        resultInfo = null
                                        errorMsg = err.message
                                        appLogger.log("VideoGrab", "INSPECT_FAIL", err.message ?: "Error", LogLevel.WARNING)
                                    }
                                    busy = false
                                }
                            },
                        ) {
                            Text(if (busy) "Memeriksa..." else "Periksa URL")
                        }
                        if (!errorMsg.isNullOrBlank()) {
                            Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (resultInfo != null) {
                val info = resultInfo!!
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(info.title, style = MaterialTheme.typography.titleMedium)
                            val sizeLabel = if (info.contentLength > 0) {
                                String.format("%.2f MB", info.contentLength / 1_048_576.0)
                            } else {
                                "Ukuran tidak diketahui"
                            }
                            Text(
                                text = "${info.sourceType.uppercase()} · ${info.mimeType} · $sizeLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!info.note.isNullOrBlank()) {
                                Text(info.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (info.canDirectDownload) {
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onEnqueueDownload(info.url, info.title) },
                                ) { Text("Kirim ke Download Manager") }
                            } else {
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onOpenInBrowser(info.url) },
                                ) { Text("Buka di Smart Browser") }
                            }
                        }
                    }
                }
            }
        }
    }
}
