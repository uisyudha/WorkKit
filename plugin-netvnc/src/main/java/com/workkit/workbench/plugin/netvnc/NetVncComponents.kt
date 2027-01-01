package com.workkit.workbench.plugin.netvnc

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
    onMoveGroup: (() -> Unit)? = null,
    groupColorHex: Long? = null,
    groupDisplayLabel: String? = null,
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
                            if (device.vncPort > 0 && device.vncBanner.isNotBlank()) {
                                append(" · Port ${device.vncPort} (${device.vncBanner})")
                            } else if (device.vncPort > 0 && device.isSaved) {
                                append(" · Port ${device.vncPort}")
                            } else {
                                append(" · Non-VNC")
                            }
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
                    val shownGroupLabel = (groupDisplayLabel ?: device.groupName).trim()
                    if (shownGroupLabel.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (groupColorHex != null) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(groupColorHex)),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            Text(
                                text = shownGroupLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (onMoveGroup != null || onToggleFavorite != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onMoveGroup != null) {
                            IconButton(onClick = onMoveGroup) {
                                Icon(
                                    imageVector = Icons.Outlined.FolderOpen,
                                    contentDescription = "Pindah grup",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        if (onToggleFavorite != null) {
                            IconButton(onClick = onToggleFavorite) {
                                Icon(
                                    imageVector = if (device.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                    contentDescription = "Favorit",
                                    tint = if (device.isFavorite) semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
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
                    Text("Hubungkan", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun AddEditDeviceDialog(
    initial: NetworkDevice?,
    existingGroups: List<String> = emptyList(),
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
        groupName: String,
    ) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.deviceName.orEmpty()) }
    var ip by remember(initial) { mutableStateOf(initial?.currentIp.orEmpty()) }
    var mac by remember(initial) { mutableStateOf(initial?.macAddress.orEmpty()) }
    var portStr by remember(initial) { mutableStateOf((initial?.vncPort ?: 5900).toString()) }
    var manufacturer by remember(initial) { mutableStateOf(initial?.manufacturer.orEmpty()) }
    var hostname by remember(initial) { mutableStateOf(initial?.hostname.orEmpty()) }
    var groupName by remember(initial) { mutableStateOf(initial?.groupName.orEmpty()) }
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
                NetVncCompactTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Nama Perangkat",
                    placeholder = "PC Kantor",
                    modifier = Modifier.fillMaxWidth(),
                )
                NetVncCompactTextField(
                    value = ip,
                    onValueChange = { ip = it; errorMsg = null },
                    label = "IP Address (wajib)",
                    placeholder = "192.168.1.10",
                    isMonospace = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NetVncCompactTextField(
                        value = portStr,
                        onValueChange = { portStr = it.filter(Char::isDigit).take(5) },
                        label = "Port VNC",
                        placeholder = "5900",
                        isMonospace = true,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.width(108.dp),
                    )
                    NetVncCompactTextField(
                        value = mac,
                        onValueChange = { mac = it },
                        label = "MAC (opsional)",
                        placeholder = "AA:BB:CC:...",
                        isMonospace = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                NetVncCompactTextField(
                    value = hostname,
                    onValueChange = { hostname = it },
                    label = "Hostname (opsional)",
                    placeholder = "desktop.local",
                    isMonospace = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                NetVncCompactTextField(
                    value = manufacturer,
                    onValueChange = { manufacturer = it },
                    label = "Manufacturer (opsional)",
                    placeholder = "Apple / Intel / TP-Link",
                    modifier = Modifier.fillMaxWidth(),
                )
                NetVncCompactTextField(
                    value = groupName,
                    onValueChange = { groupName = it.take(32) },
                    label = "Grup / Segmen (opsional)",
                    placeholder = "Kantor, Lab, Rumah...",
                    modifier = Modifier.fillMaxWidth(),
                )
                if (existingGroups.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        existingGroups.forEach { existing ->
                            val selected = DeviceGroupingHelper.normalizeGroupName(groupName)
                                .equals(existing, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { groupName = if (selected) "" else existing },
                                label = {
                                    Text(
                                        text = existing,
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                            )
                        }
                    }
                }
                NetVncCompactTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = if (initial?.passwordRef != null) "Sandi Baru (kosongkan jika tetap)" else "Sandi VNC (terenkripsi)",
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
                                DeviceGroupingHelper.normalizeGroupName(groupName),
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

@Composable
fun NetVncInlineInputRow(
    icon: ImageVector,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    placeholder: String = "",
    suffix: String? = null,
    isMonospace: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    inputWidth: Dp = 96.dp,
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.4f)
            isFocused -> MaterialTheme.colorScheme.surfaceContainerLowest
            else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
        },
        animationSpec = tween(150),
        label = "NetVncInlineBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused && enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0f)
        },
        animationSpec = tween(150),
        label = "NetVncInlineBorder",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled) { focusRequester.requestFocus() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Surface(
            modifier = Modifier
                .width(inputWidth)
                .height(32.dp),
            shape = RoundedCornerShape(8.dp),
            color = containerColor,
            border = BorderStroke(1.2.dp, borderColor),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default,
                                textAlign = TextAlign.End,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        enabled = enabled,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.5.sp,
                            color = if (enabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = FontWeight.Medium,
                            fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default,
                            textAlign = TextAlign.End,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { isFocused = it.isFocused },
                    )
                }
                if (!suffix.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = suffix,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun NetVncCompactTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    errorText: String? = null,
    isMonospace: Boolean = false,
    enabled: Boolean = true,
    fieldHeight: Dp = 42.dp,
    cornerRadius: Dp = 10.dp,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val hasError = !errorText.isNullOrBlank()
    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.4f)
            isFocused -> MaterialTheme.colorScheme.surfaceContainerLowest
            else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        },
        animationSpec = tween(150),
        label = "NetVncFieldBg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            hasError -> MaterialTheme.colorScheme.error
            isFocused && enabled -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0f)
        },
        animationSpec = tween(150),
        label = "NetVncFieldBorder",
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(fieldHeight)
                .clickable(enabled = enabled) { focusRequester.requestFocus() },
            shape = RoundedCornerShape(cornerRadius),
            color = containerColor,
            border = BorderStroke(1.2.dp, borderColor),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, end = if (trailingContent != null) 4.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        enabled = enabled,
                        singleLine = true,
                        visualTransformation = visualTransformation,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = keyboardType,
                            imeAction = imeAction,
                        ),
                        keyboardActions = KeyboardActions(),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                            fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { isFocused = it.isFocused },
                    )
                }
                trailingContent?.invoke()
            }
        }

        if (hasError) {
            Text(
                text = errorText!!,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Normal),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
fun NetVncSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    NetVncCompactTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = placeholder,
        leadingIcon = Icons.Outlined.Search,
        fieldHeight = 44.dp,
        cornerRadius = 12.dp,
        imeAction = ImeAction.Search,
        modifier = modifier,
        trailingContent = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Bersihkan pencarian",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
    )
}
