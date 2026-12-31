package com.workkit.workbench.plugin.netvnc

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun DashboardScreen(
    devices: List<NetworkDevice>,
    networkStatus: WifiNetworkStatus,
    onRefreshNetwork: () -> Unit,
    onQuickScan: () -> Unit,
    onDeviceClick: (NetworkDevice) -> Unit,
    onConnectVnc: (NetworkDevice) -> Unit,
    onToggleFavorite: (NetworkDevice) -> Unit,
    onQuickSave: (NetworkDevice) -> Unit,
) {
    val semantic = WorkBenchColors
    val savedCount = devices.count { it.isSaved }
    val onlineCount = devices.count { it.isOnline }
    val offlineCount = devices.count { !it.isOnline }
    val favorites = devices.filter { it.isFavorite }
    val recent = devices.sortedByDescending { it.lastSeen }.take(6)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Wi-Fi / Active Network Status Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (networkStatus.connected) semantic.tileTealBg
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                        ) {
                            Icon(
                                imageVector = if (networkStatus.connected) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
                                contentDescription = null,
                                tint = if (networkStatus.connected) semantic.tileTealFg
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = networkStatus.transportLabel,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = if (networkStatus.localIp.isNotBlank()) {
                                    "IP ${networkStatus.localIp} · Subnet ${networkStatus.subnetLabel}"
                                } else {
                                    "Subnet lokal belum terdeteksi"
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (networkStatus.gatewayIp.isNotBlank()) {
                                Text(
                                    text = "Gateway: ${networkStatus.gatewayIp}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(onClick = onRefreshNetwork) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Perbarui status jaringan")
                        }
                    }

                    Button(
                        onClick = onQuickScan,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Quick Scan Jaringan Lokal")
                    }
                }
            }
        }

        // 4 Summary Metrics (2x2 grid)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatMetricTile(
                        label = "Ditemukan",
                        value = devices.size.toString(),
                        containerColor = semantic.tileBlueBg,
                        contentColor = semantic.tileBlueFg,
                        modifier = Modifier.weight(1f),
                    )
                    StatMetricTile(
                        label = "Tersimpan",
                        value = savedCount.toString(),
                        containerColor = semantic.tileIndigoBg,
                        contentColor = semantic.tileIndigoFg,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatMetricTile(
                        label = "Online",
                        value = onlineCount.toString(),
                        containerColor = semantic.successContainer,
                        contentColor = semantic.onSuccessContainer,
                        modifier = Modifier.weight(1f),
                    )
                    StatMetricTile(
                        label = "Offline",
                        value = offlineCount.toString(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (favorites.isNotEmpty()) {
            item {
                Text(
                    text = "Perangkat Favorit (${favorites.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            items(favorites, key = { "fav_${it.id}" }) { device ->
                DeviceCard(
                    device = device,
                    onDetailClick = { onDeviceClick(device) },
                    onConnectClick = { onConnectVnc(device) },
                    onToggleFavorite = { onToggleFavorite(device) },
                )
            }
        }

        item {
            Text(
                text = "Terakhir Ditemukan",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
        }

        if (recent.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Belum ada perangkat tersimpan atau terpindai",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = "Ketuk Quick Scan untuk memindai jaringan Wi-Fi lokal atau tambahkan perangkat manual di menu Devices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(recent, key = { "recent_${it.id}" }) { device ->
                DeviceCard(
                    device = device,
                    onDetailClick = { onDeviceClick(device) },
                    onConnectClick = { onConnectVnc(device) },
                    onToggleFavorite = { onToggleFavorite(device) },
                    onQuickSave = { onQuickSave(device) },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
fun NetworkScannerScreen(
    networkStatus: WifiNetworkStatus,
    scanRangeInput: String,
    altPortsInput: String,
    scanProgress: ScanProgressState,
    discoveredDevices: List<NetworkDevice>,
    onRangeChange: (String) -> Unit,
    onAltPortsChange: (String) -> Unit,
    onUseAutoSubnet: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onViewDetails: (NetworkDevice) -> Unit,
    onConnectVnc: (NetworkDevice) -> Unit,
    onQuickSave: (NetworkDevice) -> Unit,
    onToggleFavorite: (NetworkDevice) -> Unit,
) {
    val semantic = WorkBenchColors
    val progressFloat = if (scanProgress.totalHosts > 0) {
        scanProgress.scannedHosts.toFloat() / scanProgress.totalHosts.toFloat()
    } else 0f

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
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
                                text = "Rentang Pemindaian IP",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = if (networkStatus.subnetLabel.isNotBlank()) {
                                    "Subnet aktif: ${networkStatus.subnetLabel} (IP lokal ${networkStatus.localIp})"
                                } else {
                                    "Tidak ada subnet Wi-Fi terdeteksi otomatis"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (networkStatus.suggestedRange.isNotBlank()) {
                            OutlinedButton(
                                onClick = onUseAutoSubnet,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp),
                            ) {
                                Text("Auto", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = scanRangeInput,
                        onValueChange = onRangeChange,
                        enabled = !scanProgress.isScanning,
                        label = { Text("IP Range / CIDR") },
                        placeholder = { Text("192.168.1.1 - 192.168.1.254") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = altPortsInput,
                        onValueChange = onAltPortsChange,
                        enabled = !scanProgress.isScanning,
                        label = { Text("Port VNC Alternatif (5900 selalu dicek)") },
                        placeholder = { Text("5901, 5902, 5903") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (scanProgress.isScanning) {
                            Button(
                                onClick = onStopScan,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Stop Scan")
                            }
                        } else {
                            Button(
                                onClick = onStartScan,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Start Scan")
                            }
                        }
                    }

                    if (scanProgress.isScanning || scanProgress.totalHosts > 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { progressFloat.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${scanProgress.scannedHosts}/${scanProgress.totalHosts} host dipindai",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${scanProgress.foundCount} perangkat ditemukan",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    if (scanProgress.statusMessage.isNotBlank()) {
                        Text(
                            text = scanProgress.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Transparent Android MAC limitation notice
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = semantic.warningContainer.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = semantic.onWarningContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = networkStatus.macAccessNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.onWarningContainer,
                    )
                }
            }
        }

        item {
            Text(
                text = "Hasil Pemindaian (${discoveredDevices.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
        }

        if (discoveredDevices.isEmpty()) {
            item {
                Text(
                    text = "Belum ada host online terdeteksi. Pastikan perangkat berada pada jaringan Wi-Fi yang sama lalu jalankan Start Scan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        } else {
            items(discoveredDevices, key = { "scan_${it.id}" }) { dev ->
                DeviceCard(
                    device = dev,
                    onDetailClick = { onViewDetails(dev) },
                    onConnectClick = { onConnectVnc(dev) },
                    onQuickSave = { onQuickSave(dev) },
                    onToggleFavorite = { onToggleFavorite(dev) },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
fun SavedDevicesScreen(
    devices: List<NetworkDevice>,
    onAddManual: () -> Unit,
    onDeviceClick: (NetworkDevice) -> Unit,
    onConnectVnc: (NetworkDevice) -> Unit,
    onToggleFavorite: (NetworkDevice) -> Unit,
    onFindDevice: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(DeviceFilter.ALL) }

    val filtered = remember(devices, query, filter) {
        val q = query.trim().lowercase()
        devices.filter { d ->
            val passFilter = when (filter) {
                DeviceFilter.ALL -> true
                DeviceFilter.ONLINE -> d.isOnline
                DeviceFilter.OFFLINE -> !d.isOnline
                DeviceFilter.FAVORITE -> d.isFavorite
            }
            if (!passFilter) return@filter false
            if (q.isEmpty()) return@filter true
            "${d.deviceName} ${d.currentIp} ${d.macAddress.orEmpty()} ${d.hostname} ${d.manufacturer}".lowercase().contains(q)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cari nama, IP, MAC, atau hostname...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Bersihkan")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DeviceFilter.entries) { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(f.label) },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Belum ada perangkat tersimpan yang cocok",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = "Tambahkan perangkat secara manual atau pindai jaringan untuk menyimpan secara permanen di Room Database.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onFindDevice, modifier = Modifier.weight(1f)) {
                                    Text("Pindai Jaringan")
                                }
                                OutlinedButton(onClick = onAddManual, modifier = Modifier.weight(1f)) {
                                    Text("Tambah Manual")
                                }
                            }
                        }
                    }
                }
            } else {
                items(filtered, key = { "saved_${it.id}" }) { device ->
                    DeviceCard(
                        device = device,
                        onDetailClick = { onDeviceClick(device) },
                        onConnectClick = { onConnectVnc(device) },
                        onToggleFavorite = { onToggleFavorite(device) },
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = onAddManual,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Icon(Icons.Outlined.Add, contentDescription = "Tambah perangkat manual")
        }
    }
}

@Composable
fun VncSettingsScreen(
    darkTheme: Boolean,
    settings: ScanSettings,
    onToggleTheme: () -> Unit,
    onUpdateSettings: (ScanSettings) -> Unit,
    onClearScanCache: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Tampilan & Tema",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mode Gelap", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Otomatis mengikuti tema WorkBench saat dibuka",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = darkTheme, onCheckedChange = { onToggleTheme() })
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Material 3 Dynamic Color", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "Gunakan warna dinamis wallpaper (Android 12+)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = settings.useDynamicColor,
                                onCheckedChange = { onUpdateSettings(settings.copy(useDynamicColor = it)) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Parameter Pemindaian LAN",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = "Timeout Probe TCP: ${settings.timeoutMs} ms",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = settings.timeoutMs.toFloat(),
                        onValueChange = { onUpdateSettings(settings.copy(timeoutMs = it.toInt())) },
                        valueRange = 200f..1500f,
                    )
                    Text(
                        text = "Konkurensi Scan: ${settings.concurrency} host paralel",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = settings.concurrency.toFloat(),
                        onValueChange = { onUpdateSettings(settings.copy(concurrency = it.toInt())) },
                        valueRange = 8f..64f,
                    )
                    OutlinedTextField(
                        value = settings.altVncPorts,
                        onValueChange = { onUpdateSettings(settings.copy(altVncPorts = it)) },
                        label = { Text("Port VNC Alternatif Default") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Keamanan & Data Lokal",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = "Sandi VNC tidak pernah disimpan plaintext di Room Database — hanya kunci referensi terenkripsi melalui Android Keystore (AES-256-GCM).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onClearScanCache,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bersihkan Cache Hasil Scan (Belum Disimpan)")
                    }
                }
            }
        }
    }
}
