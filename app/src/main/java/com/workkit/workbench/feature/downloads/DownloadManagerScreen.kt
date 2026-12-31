package com.workkit.workbench.feature.downloads

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import com.workkit.workbench.core.designsystem.component.CompactTopAppBar
import com.workkit.workbench.core.designsystem.component.WorkBenchCompactTextField
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.DownloadItem
import com.workkit.workbench.domain.model.DownloadStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadManagerScreen(
    downloads: List<DownloadItem>,
    wifiOnly: Boolean,
    maxConcurrentDownloads: Int = 3,
    onToggleWifiOnly: (Boolean) -> Unit,
    onEnqueueUrl: (String, String?) -> Unit,
    onInspectMagnet: (String) -> Unit,
    onInspectTorrentFile: (ByteArray, String) -> ParsedTorrentFile? = { _, _ -> null },
    onPause: (String) -> Unit,
    onResume: (DownloadItem) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val threadCount = DownloadSegmentPlanner.clampThreads(maxConcurrentDownloads)
    var category by remember { mutableStateOf("ALL") }
    var showAddDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }
    var addError by remember { mutableStateOf<String?>(null) }
    var inspectedTorrent by remember { mutableStateOf<ParsedTorrentFile?>(null) }

    val torrentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val displayName = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            } ?: "torrent"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Tidak dapat membaca berkas")
            val parsed = onInspectTorrentFile(bytes, displayName)
                ?: TorrentParser.parseTorrentBytes(bytes, displayName)
            if (parsed != null) {
                inspectedTorrent = parsed
                category = "TORRENT"
            } else {
                Toast.makeText(context, "Berkas .torrent tidak valid atau rusak", Toast.LENGTH_SHORT).show()
            }
        }.onFailure { err ->
            Toast.makeText(context, "Gagal membaca .torrent: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val transferSamples = remember { mutableStateMapOf<String, TransferSample>() }

    LaunchedEffect(downloads) {
        val now = System.currentTimeMillis()
        val liveIds = downloads.map { it.id }.toSet()
        transferSamples.keys.filterNot { it in liveIds }.forEach { transferSamples.remove(it) }

        downloads.forEach { item ->
            if (item.status == DownloadStatus.DOWNLOADING) {
                val prev = transferSamples[item.id]
                if (prev == null) {
                    transferSamples[item.id] = TransferSample(item.downloadedBytes, now, 0.0)
                } else {
                    val deltaBytes = item.downloadedBytes - prev.bytes
                    val deltaMs = now - prev.timestampMs
                    if (deltaMs >= 250L && deltaBytes >= 0L) {
                        val instantBps = DownloadFormatters.computeSpeedBps(deltaBytes, deltaMs)
                        val smoothed = DownloadFormatters.smoothSpeed(prev.smoothedSpeedBps, instantBps)
                        transferSamples[item.id] = TransferSample(item.downloadedBytes, now, smoothed)
                    }
                }
            } else {
                transferSamples.remove(item.id)
            }
        }
    }

    val activeCount = downloads.count {
        it.status in setOf(
            DownloadStatus.QUEUED,
            DownloadStatus.CONNECTING,
            DownloadStatus.DOWNLOADING,
            DownloadStatus.WAITING_WIFI,
        )
    }
    val completedCount = downloads.count { it.status == DownloadStatus.COMPLETED }
    val totalSpeedBps = transferSamples.values.sumOf { it.smoothedSpeedBps }

    val filtered = downloads.filter { item ->
        when (category) {
            "ACTIVE" -> item.status in setOf(
                DownloadStatus.QUEUED,
                DownloadStatus.CONNECTING,
                DownloadStatus.DOWNLOADING,
                DownloadStatus.PAUSED,
                DownloadStatus.WAITING_WIFI,
            )
            "DONE" -> item.status == DownloadStatus.COMPLETED
            "TORRENT" -> item.source == "torrent"
            else -> true
        }
    }

    Scaffold(
        topBar = {
            CompactTopAppBar(
                title = {
                    Text(
                        text = "Download Manager",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                        onClick = { torrentPicker.launch(arrayOf("application/x-bittorrent", "*/*")) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = "Buka berkas .torrent",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Outlined.Add, contentDescription = "Tambah unduhan")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            MetricItem("Aktif", "$activeCount / $threadCount")
                            MetricItem("Selesai", completedCount.toString())
                            MetricItem("Koneksi", "$threadCount segmen")
                            MetricItem("Kecepatan", DownloadFormatters.formatSpeed(totalSpeedBps))
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Hanya unduh melalui Wi-Fi", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = wifiOnly, onCheckedChange = onToggleWifiOnly)
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("ALL" to "Semua", "ACTIVE" to "Aktif", "DONE" to "Selesai", "TORRENT" to "Torrent").forEach { (key, label) ->
                            item {
                                FilterChip(
                                    selected = category == key,
                                    onClick = { category = key },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Belum ada unduhan di kategori ini. Tekan tombol + untuk menambah URL HTTP/HTTPS atau tautan magnet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    val speedBps = transferSamples[item.id]?.smoothedSpeedBps ?: 0.0
                    DownloadCard(
                        item = item,
                        speedBps = speedBps,
                        onPause = { onPause(item.id) },
                        onResume = { onResume(item) },
                        onCancel = { onCancel(item.id) },
                        onDelete = { onDelete(item.id) },
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                addError = null
            },
            title = { Text("Tambah Unduhan / Magnet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    WorkBenchCompactTextField(
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            addError = null
                        },
                        label = "URL HTTP/HTTPS atau magnet:?",
                        placeholder = "https://... atau magnet:?xt=...",
                        errorText = addError,
                        isMonospace = true,
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    WorkBenchCompactTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = "Nama berkas (opsional)",
                        placeholder = "Otomatis dari URL",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val raw = urlInput.trim()
                    when {
                        TorrentParser.isMagnetUri(raw) -> {
                            onInspectMagnet(raw)
                            urlInput = ""
                            nameInput = ""
                            showAddDialog = false
                        }
                        TorrentParser.isDirectHttpUrl(raw) -> {
                            onEnqueueUrl(raw, nameInput.trim().ifBlank { null })
                            urlInput = ""
                            nameInput = ""
                            showAddDialog = false
                        }
                        else -> addError = "Masukkan URL http(s):// atau magnet:? yang valid."
                    }
                }) { Text("Tambahkan") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddDialog = false
                    addError = null
                }) { Text("Batal") }
            },
        )
    }

    val torrentDetails = inspectedTorrent
    if (torrentDetails != null) {
        AlertDialog(
            onDismissRequest = { inspectedTorrent = null },
            title = { Text("Metadata .torrent") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = torrentDetails.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "InfoHash (SHA-1): ${torrentDetails.infoHash}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Total: ${DownloadFormatters.formatBytes(torrentDetails.totalBytes)} · Piece: ${DownloadFormatters.formatBytes(torrentDetails.pieceLength)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (torrentDetails.files.isNotEmpty()) {
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "Berkas (${torrentDetails.files.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        torrentDetails.files.take(25).forEach { file ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = file.path,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = DownloadFormatters.formatBytes(file.lengthBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (torrentDetails.trackers.isNotEmpty()) {
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "Tracker (${torrentDetails.trackers.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        torrentDetails.trackers.take(10).forEach { tr ->
                            Text(
                                text = tr,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (torrentDetails.webSeeds.isNotEmpty()) {
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "WebSeeds (${torrentDetails.webSeeds.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        torrentDetails.webSeeds.take(6).forEach { ws ->
                            Text(
                                text = ws,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectedTorrent = null }) { Text("Tutup") }
            },
        )
    }
}

@Composable
private fun MetricItem(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DownloadCard(
    item: DownloadItem,
    speedBps: Double,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = WorkBenchColors
    val (badgeBg, badgeFg) = when (item.status) {
        DownloadStatus.COMPLETED -> semantic.successContainer to semantic.onSuccessContainer
        DownloadStatus.DOWNLOADING, DownloadStatus.CONNECTING -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        DownloadStatus.PAUSED, DownloadStatus.WAITING_WIFI, DownloadStatus.QUEUED -> semantic.warningContainer to semantic.onWarningContainer
        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }

    val etaSeconds = if (item.status == DownloadStatus.DOWNLOADING) {
        DownloadFormatters.computeEtaSeconds(item.downloadedBytes, item.totalBytes, speedBps)
    } else null

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = item.filename,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeBg,
                        ) {
                            Text(
                                text = DownloadFormatters.statusLabel(item.status),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = badgeFg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = item.source + if (item.supportsRange) " · Range" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val sizeText = if (item.totalBytes > 0) {
                        "${DownloadFormatters.formatBytes(item.downloadedBytes)} / ${DownloadFormatters.formatBytes(item.totalBytes)}"
                    } else if (item.downloadedBytes > 0) {
                        DownloadFormatters.formatBytes(item.downloadedBytes)
                    } else {
                        "-"
                    }
                    val transferMeta = if (item.status == DownloadStatus.DOWNLOADING && speedBps > 0.0) {
                        "$sizeText · ${DownloadFormatters.formatSpeed(speedBps)} · ETA ${DownloadFormatters.formatEta(etaSeconds)}"
                    } else {
                        sizeText
                    }
                    Text(
                        text = transferMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (item.source != "torrent") {
                    when (item.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.CONNECTING, DownloadStatus.QUEUED -> {
                            IconButton(onClick = onPause) {
                                Icon(Icons.Outlined.Pause, contentDescription = "Jeda")
                            }
                        }
                        DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                            IconButton(onClick = onResume) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = "Lanjutkan")
                            }
                        }
                        else -> Unit
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Hapus")
                }
            }
            if (item.status != DownloadStatus.COMPLETED && item.source != "torrent") {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { item.progress.coerceIn(0, 100) / 100f },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${item.progress.coerceIn(0, 100)}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!item.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = item.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.source == "torrent") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text("Batalkan") }
                }
            }
        }
    }
}
