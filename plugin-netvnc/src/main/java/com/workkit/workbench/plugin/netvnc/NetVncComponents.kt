package com.workkit.workbench.plugin.netvnc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun deviceTypeIcon(type: DeviceType): ImageVector = when (type) {
    DeviceType.DESKTOP -> Icons.Outlined.Computer
    DeviceType.SERVER -> Icons.Outlined.Dns
    DeviceType.RASPBERRY_PI -> Icons.Outlined.Memory
    DeviceType.ROUTER -> Icons.Outlined.Router
    DeviceType.PHONE -> Icons.Outlined.Smartphone
    DeviceType.UNKNOWN -> Icons.Outlined.DevicesOther
}

fun formatTimestamp(ms: Long): String {
    if (ms <= 0L) return "—"
    return SimpleDateFormat("dd MMM HH:mm", Locale.forLanguageTag("id-ID")).format(Date(ms))
}

@Composable
fun StatMetricTile(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = contentColor,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun DeviceCard(
    device: NetworkDevice,
    onDetailClick: () -> Unit,
    onConnectClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    onQuickSave: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val semantic = WorkBenchColors
    val statusBg = if (device.isOnline) semantic.successContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val statusFg = if (device.isOnline) semantic.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onDetailClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (device.vncBanner.isNotBlank()) semantic.tileTealBg
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                ) {
                    Icon(
                        imageVector = if (device.vncBanner.isNotBlank()) Icons.Outlined.DesktopWindows else deviceTypeIcon(device.deviceType),
                        contentDescription = null,
                        tint = if (device.vncBanner.isNotBlank()) semantic.tileTealFg
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(21.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = device.deviceName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(shape = RoundedCornerShape(6.dp), color = statusBg) {
                            Text(
                                text = if (device.isOnline) "Online" else "Offline",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = statusFg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    Text(
                        text = buildString {
                            append(device.currentIp)
                            append(" · Port ${device.vncPort}")
                            if (device.vncBanner.isNotBlank()) append(" (${device.vncBanner})")
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Text(
                        text = buildString {
                            val macText = device.macAddress?.takeIf { it.isNotBlank() } ?: "MAC terbatas"
                            append(macText)
                            if (device.manufacturer.isNotBlank()) {
                                append(" · ${device.manufacturer}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (onToggleFavorite != null) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (device.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Favorit",
                            tint = if (device.isFavorite) semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (device.dhcpIpChanged && device.lastKnownIp.isNotBlank() && device.lastKnownIp != device.currentIp) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = semantic.warningContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "IP berubah (DHCP): ${device.lastKnownIp} → ${device.currentIp}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = semantic.onWarningContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onDetailClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).height(36.dp),
                ) {
                    Text("Detail", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                if (!device.isSaved && onQuickSave != null) {
                    OutlinedButton(
                        onClick = onQuickSave,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp),
                    ) {
                        Text("Simpan", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                Button(
                    onClick = onConnectClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).height(36.dp),
                ) {
                    Text("Connect", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun AddEditDeviceDialog(
    initial: NetworkDevice?,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        ip: String,
        mac: String,
        port: Int,
        type: DeviceType,
        manufacturer: String,
        hostname: String,
        isFavorite: Boolean,
        password: String?,
    ) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.deviceName.orEmpty()) }
    var ip by remember(initial) { mutableStateOf(initial?.currentIp.orEmpty()) }
    var mac by remember(initial) { mutableStateOf(initial?.macAddress.orEmpty()) }
    var portStr by remember(initial) { mutableStateOf((initial?.vncPort ?: 5900).toString()) }
    var manufacturer by remember(initial) { mutableStateOf(initial?.manufacturer.orEmpty()) }
    var hostname by remember(initial) { mutableStateOf(initial?.hostname.orEmpty()) }
    var deviceType by remember(initial) { mutableStateOf(initial?.deviceType ?: DeviceType.DESKTOP) }
    var isFavorite by remember(initial) { mutableStateOf(initial?.isFavorite ?: false) }
    var password by remember(initial) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Perangkat" else "Edit Perangkat") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Perangkat") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it; errorMsg = null },
                    label = { Text("IP Address (wajib)") },
                    placeholder = { Text("192.168.1.10") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = portStr,
                        onValueChange = { portStr = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port VNC") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.width(108.dp),
                    )
                    OutlinedTextField(
                        value = mac,
                        onValueChange = { mac = it },
                        label = { Text("MAC (opsional)") },
                        placeholder = { Text("AA:BB:CC:...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = hostname,
                    onValueChange = { hostname = it },
                    label = { Text("Hostname (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = manufacturer,
                    onValueChange = { manufacturer = it },
                    label = { Text("Manufacturer (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (initial?.passwordRef != null) "Sandi Baru (kosongkan jika tetap)" else "Sandi VNC (terenkripsi)") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = "Tampilkan sandi",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Tipe Perangkat",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DeviceType.entries.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowItems.forEach { t ->
                                FilterChip(
                                    selected = deviceType == t,
                                    onClick = { deviceType = t },
                                    label = { Text(t.label, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Tandai sebagai Favorit", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isFavorite, onCheckedChange = { isFavorite = it })
                }

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmedIp = ip.trim()
                    val parsedPort = portStr.toIntOrNull() ?: 5900
                    when {
                        !IpRangeParser.isValidIpv4(trimmedIp) -> {
                            errorMsg = "Format IPv4 tidak valid."
                        }
                        parsedPort !in 1..65535 -> {
                            errorMsg = "Port VNC harus antara 1 - 65535."
                        }
                        mac.isNotBlank() && DhcpIdentityMatcher.normalizeMac(mac) == null -> {
                            errorMsg = "Format MAC harus seperti AA:BB:CC:DD:EE:FF."
                        }
                        else -> {
                            onConfirm(
                                name.trim(),
                                trimmedIp,
                                mac.trim(),
                                parsedPort,
                                deviceType,
                                manufacturer.trim(),
                                hostname.trim(),
                                isFavorite,
                                password.takeIf { it.isNotEmpty() },
                            )
                        }
                    }
                },
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
    )
}
