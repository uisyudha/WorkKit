package com.workkit.workbench.plugin.netvnc

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun DeviceDetailsScreen(
    device: NetworkDevice,
    ipHistory: List<IpChangeRecord>,
    pinging: Boolean,
    pingResult: PingResult?,
    onBack: () -> Unit,
    onConnectVnc: () -> Unit,
    onEditDevice: () -> Unit,
    onDeleteDevice: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPingTest: () -> Unit,
) {
    val semantic = WorkBenchColors
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            WorkBenchModuleTopBar(
                title = device.deviceName,
                subtitle = "Detail Perangkat",
                onBackToWorkBench = onBack,
                actions = {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (device.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Favorit",
                            tint = if (device.isFavorite) semantic.warning else MaterialTheme.colorScheme.onSurface,
                        )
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DetailRow("Status", if (device.isOnline) "Online" else "Offline")
                        DetailRow("IP Saat Ini", device.currentIp, mono = true)
                        if (device.lastKnownIp.isNotBlank() && device.lastKnownIp != device.currentIp) {
                            DetailRow("IP Sebelumnya", device.lastKnownIp, mono = true)
                        }
                        DetailRow("Alamat MAC", device.macAddress?.takeIf { it.isNotBlank() } ?: "Terbatas oleh Android", mono = true)
                        DetailRow("Hostname", device.hostname.ifBlank { "—" })
                        DetailRow("Produsen", device.manufacturer.ifBlank { "Tidak diketahui" })
                        DetailRow("Tipe", device.deviceType.label)
                        DetailRow("Port VNC", if (device.vncPort > 0) device.vncPort.toString() else "Non-VNC", mono = device.vncPort > 0)
                        if (device.vncBanner.isNotBlank()) {
                            DetailRow("Protokol VNC", device.vncBanner, mono = true)
                        }
                        DetailRow("Terakhir Terlihat", formatTimestamp(device.lastSeen))
                        DetailRow("Kredensial", if (device.passwordRef != null) "Tersimpan (AES-256)" else "Belum disimpan")
                    }
                }
            }

            if (pingResult != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (pingResult.reachable) semantic.successContainer else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = pingResult.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pingResult.reachable) semantic.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            // Actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onConnectVnc,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.DesktopWindows, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Hubungkan VNC")
                    }
                    OutlinedButton(
                        enabled = !pinging,
                        onClick = onPingTest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (pinging) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (pinging) "Menguji Koneksi..." else "Uji Koneksi")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onEditDevice,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Edit")
                        }
                        OutlinedButton(
                            onClick = onDeleteDevice,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Hapus")
                        }
                    }
                }
            }

            // DHCP IP Change History
            item {
                Text(
                    text = "Riwayat Perubahan IP (DHCP)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
            }

            if (ipHistory.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Belum ada perubahan IP tercatat untuk perangkat ini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            } else {
                items(ipHistory, key = { it.id }) { rec ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "${rec.previousIp} → ${rec.newIp}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                )
                                Text(
                                    text = "Sumber: ${rec.source}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = formatTimestamp(rec.detectedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.Medium,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
}

@Composable
fun VncConnectionScreen(
    device: NetworkDevice,
    savedCredentials: StoredVncCredentials,
    sessionState: VncSessionState,
    onBack: () -> Unit,
    onConnect: (host: String, port: Int, password: String, username: String, timeoutSec: Int, saveCreds: Boolean) -> Unit,
) {
    var host by remember(device.id) { mutableStateOf(device.currentIp) }
    var portStr by remember(device.id) { mutableStateOf(device.vncPort.toString()) }
    var username by remember(device.id, savedCredentials) { mutableStateOf(savedCredentials.username) }
    var password by remember(device.id, savedCredentials) { mutableStateOf(savedCredentials.password) }
    var showPassword by remember { mutableStateOf(false) }
    var timeoutSec by remember { mutableIntStateOf(8) }
    var saveCreds by remember { mutableStateOf(true) }
    var formError by remember { mutableStateOf<String?>(null) }

    val isConnecting = sessionState is VncSessionState.Connecting

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            WorkBenchModuleTopBar(
                title = "Koneksi VNC",
                subtitle = device.deviceName,
                onBackToWorkBench = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NetVncCompactTextField(
                                value = host,
                                onValueChange = { host = it; formError = null },
                                label = "IP Address / Host",
                                placeholder = "192.168.1.10",
                                isMonospace = true,
                                modifier = Modifier.weight(1f),
                            )
                            NetVncCompactTextField(
                                value = portStr,
                                onValueChange = { portStr = it.filter(Char::isDigit).take(5) },
                                label = "Port",
                                placeholder = "5900",
                                isMonospace = true,
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.width(100.dp),
                            )
                        }
                        NetVncCompactTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = "Username (opsional)",
                            placeholder = "admin",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        NetVncCompactTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = "Password VNC",
                            placeholder = "••••••••",
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingContent = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = "Tampilkan sandi",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        NetVncInlineInputRow(
                            icon = Icons.Outlined.Timer,
                            label = "Batas Waktu Koneksi",
                            description = "Rentang 3 – 25 detik",
                            value = timeoutSec.toString(),
                            onValueChange = { raw ->
                                val parsed = raw.filter(Char::isDigit).toIntOrNull()
                                if (parsed != null) timeoutSec = parsed.coerceIn(3, 25)
                            },
                            placeholder = "8",
                            suffix = "dtk",
                            isMonospace = true,
                            keyboardType = KeyboardType.Number,
                            inputWidth = 72.dp,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Simpan kredensial terenkripsi", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "Disimpan di Android Keystore, bukan plaintext Room",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = saveCreds, onCheckedChange = { saveCreds = it })
                        }
                    }
                }
            }

            if (sessionState is VncSessionState.Connecting) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Text(
                                text = sessionState.stage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            } else if (sessionState is VncSessionState.Error) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = sessionState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            if (!formError.isNullOrBlank()) {
                item {
                    Text(
                        text = formError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            item {
                Button(
                    enabled = !isConnecting,
                    onClick = {
                        val port = portStr.toIntOrNull() ?: 5900
                        when {
                            host.isBlank() -> formError = "IP Address atau hostname wajib diisi."
                            port !in 1..65535 -> formError = "Port harus antara 1 - 65535."
                            else -> onConnect(host.trim(), port, password, username.trim(), timeoutSec, saveCreds)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text(if (isConnecting) "Menghubungkan..." else "Connect")
                }
            }

            item {
                Text(
                    text = "Mendukung protokol RFB 3.3 / 3.7 / 3.8 (None & VNC Authentication standar dengan encoding Raw, CopyRect, dan DesktopSize).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun RemoteDesktopScreen(
    device: NetworkDevice,
    framebuffer: Bitmap?,
    frameVersion: Long,
    sessionState: VncSessionState,
    onExitFullscreen: () -> Unit,
    onDisconnect: () -> Unit,
    onRefreshFrame: () -> Unit,
    onPointerEvent: (x: Int, y: Int, buttonMask: Int) -> Unit,
    onKeyEvent: (keysym: Int, pressed: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var fitToScreen by remember { mutableStateOf(true) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var showKeyboardBar by remember { mutableStateOf(false) }
    var textDraft by remember { mutableStateOf("") }
    var showHud by remember { mutableStateOf(true) }

    val connectedInfo = sessionState as? VncSessionState.Connected
    val fbWidth = framebuffer?.width ?: connectedInfo?.width ?: 1
    val fbHeight = framebuffer?.height ?: connectedInfo?.height ?: 1

    fun mapTouchToRemote(local: Offset): Pair<Int, Int>? {
        if (canvasSize.width <= 0 || canvasSize.height <= 0 || fbWidth <= 0 || fbHeight <= 0) return null
        val effectiveScale = if (fitToScreen) {
            minOf(
                canvasSize.width.toFloat() / fbWidth.toFloat(),
                canvasSize.height.toFloat() / fbHeight.toFloat(),
            ) * scale
        } else {
            scale
        }
        val renderedW = fbWidth * effectiveScale
        val renderedH = fbHeight * effectiveScale
        val left = (canvasSize.width - renderedW) / 2f + offset.x
        val top = (canvasSize.height - renderedH) / 2f + offset.y
        val rx = ((local.x - left) / effectiveScale).toInt().coerceIn(0, fbWidth - 1)
        val ry = ((local.y - top) / effectiveScale).toInt().coerceIn(0, fbHeight - 1)
        return rx to ry
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Remote framebuffer canvas with Zoom, Pan, and Mouse/Touch events
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(fitToScreen, fbWidth, fbHeight) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(0.5f, 5f)
                        offset += pan
                    }
                }
                .pointerInput(fitToScreen, fbWidth, fbHeight, scale, offset, canvasSize) {
                    detectTapGestures(
                        onTap = { pos ->
                            mapTouchToRemote(pos)?.let { (x, y) ->
                                scope.launch {
                                    onPointerEvent(x, y, 1) // left button down
                                    onPointerEvent(x, y, 0) // release
                                }
                            }
                        },
                        onLongPress = { pos ->
                            mapTouchToRemote(pos)?.let { (x, y) ->
                                scope.launch {
                                    onPointerEvent(x, y, 4) // right button down
                                    onPointerEvent(x, y, 0) // release
                                }
                            }
                        },
                        onDoubleTap = {
                            showHud = !showHud
                        },
                    )
                },
        ) {
            if (framebuffer != null && frameVersion >= 0L) {
                val imgBmp = remember(framebuffer, frameVersion) { framebuffer.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Remote desktop ${device.deviceName}",
                    contentScale = if (fitToScreen) ContentScale.Fit else ContentScale.None,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(color = Color.White)
                    Text(
                        text = "Menunggu frame dari ${device.currentIp}...",
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        // Top overlay HUD (connection status + exit fullscreen + disconnect)
        if (showHud) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onExitFullscreen) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Keluar fullscreen", tint = Color.White)
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (connectedInfo != null) Color(0xFF34B67A)
                                else Color(0xFFEA6E6A)
                            ),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = connectedInfo?.desktopName ?: device.deviceName,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (connectedInfo != null) {
                                "${connectedInfo.width}×${connectedInfo.height} · ${connectedInfo.lastLatencyMs} ms · ${(scale * 100).toInt()}%"
                            } else {
                                "Terputus"
                            },
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            maxLines = 1,
                        )
                    }
                    IconButton(onClick = onRefreshFrame) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Muat ulang layar", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onDisconnect) {
                        Icon(Icons.Outlined.Close, contentDescription = "Putuskan", tint = Color(0xFFEA6E6A), modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Bottom remote controls (Zoom / Fit / 1:1 / Keyboard)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showKeyboardBar) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.White.copy(alpha = 0.12f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp),
                                    ) {
                                        if (textDraft.isEmpty()) {
                                            Text(
                                                text = "Ketik teks ke PC...",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White.copy(alpha = 0.55f),
                                                maxLines = 1,
                                            )
                                        }
                                        BasicTextField(
                                            value = textDraft,
                                            onValueChange = { textDraft = it },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                color = Color.White,
                                            ),
                                            cursorBrush = SolidColor(Color(0xFF83C5F4)),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        val payload = textDraft
                                        textDraft = ""
                                        scope.launch {
                                            payload.forEach { ch ->
                                                val sym = VncKeySyms.forChar(ch)
                                                onKeyEvent(sym, true)
                                                onKeyEvent(sym, false)
                                            }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Outlined.Send, contentDescription = "Kirim teks", tint = Color.White)
                                }
                            }
                            val specialKeys = listOf(
                                "Esc" to VncKeySyms.ESCAPE,
                                "Tab" to VncKeySyms.TAB,
                                "Enter" to VncKeySyms.RETURN,
                                "Bksp" to VncKeySyms.BACKSPACE,
                                "Del" to VncKeySyms.DELETE,
                                "←" to VncKeySyms.LEFT,
                                "↑" to VncKeySyms.UP,
                                "↓" to VncKeySyms.DOWN,
                                "→" to VncKeySyms.RIGHT,
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(specialKeys) { (label, sym) ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.White.copy(alpha = 0.16f),
                                        onClick = {
                                            scope.launch {
                                                onKeyEvent(sym, true)
                                                onKeyEvent(sym, false)
                                            }
                                        },
                                    ) {
                                        Text(
                                            text = label,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { scale = (scale - 0.25f).coerceAtLeast(0.5f) }) {
                            Icon(Icons.Outlined.ZoomOut, contentDescription = "Perkecil", tint = Color.White)
                        }
                        IconButton(onClick = { scale = (scale + 0.25f).coerceAtMost(5f) }) {
                            Icon(Icons.Outlined.ZoomIn, contentDescription = "Perbesar", tint = Color.White)
                        }
                        IconButton(
                            onClick = {
                                fitToScreen = !fitToScreen
                                scale = 1f
                                offset = Offset.Zero
                            },
                        ) {
                            Icon(
                                imageVector = if (fitToScreen) Icons.Outlined.ZoomOutMap else Icons.Outlined.FitScreen,
                                contentDescription = if (fitToScreen) "Asli 1:1" else "Sesuaikan Layar",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = { showKeyboardBar = !showKeyboardBar },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Keyboard,
                                contentDescription = "Keyboard",
                                tint = if (showKeyboardBar) Color(0xFF83C5F4) else Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}
