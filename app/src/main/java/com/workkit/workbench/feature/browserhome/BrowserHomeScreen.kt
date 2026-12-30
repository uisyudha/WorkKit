package com.workkit.workbench.feature.browserhome

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RemoveModerator
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.QuickAccessShortcut
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.feature.main.WorkBenchUiState
import java.net.URI

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserHomeScreen(
    uiState: WorkBenchUiState,
    hasBrowserSession: Boolean,
    lastBrowserTitle: String?,
    lastBrowserUrl: String?,
    onSubmitUrl: (String) -> Unit,
    onToggleAdShield: () -> Unit,
    onRefreshBrowser: () -> Unit,
    onOpenActiveBrowser: () -> Unit,
    onOpenTool: (ToolId) -> Unit,
    onSeeAllTools: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLogs: () -> Unit,
    onAddShortcut: (String, String) -> Unit,
    onUpdateShortcut: (String, String, String) -> Unit,
    onDeleteShortcut: (String) -> Unit,
    onResetShortcuts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var addressInput by remember { mutableStateOf("") }
    var manageShortcutsOpen by remember { mutableStateOf(false) }
    var editingShortcutId by remember { mutableStateOf<String?>(null) }
    var draftLabel by remember { mutableStateOf("") }
    var draftUrl by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val semantic = WorkBenchColors
    val runningQueueCount = uiState.activeDownloadCount + uiState.activeTaskCount
    val errorLogCount = uiState.errorLogCount
    val workspaceHasIssue = errorLogCount > 0
    val workspaceRunning = runningQueueCount > 0
    val domainDisplay = remember(lastBrowserUrl) { extractDomainDisplay(lastBrowserUrl) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Pill Search / Address Bar matching BrowserHomeView.tsx (NO microphone / voice search)
        item {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = if (semantic.isDark) 0.dp else 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (addressInput.isEmpty()) {
                            Text(
                                text = "Cari atau ketik URL...",
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = addressInput,
                            onValueChange = { addressInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    val trimmed = addressInput.trim()
                                    if (trimmed.isNotEmpty()) {
                                        onSubmitUrl(trimmed)
                                        addressInput = ""
                                    }
                                }
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (addressInput.isNotEmpty()) {
                        IconButton(
                            onClick = { addressInput = "" },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Bersihkan kolom pencarian",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Clickable AdBlock / Mati pill button
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (uiState.preferences.adShieldEnabled) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (uiState.preferences.adShieldEnabled) {
                                MaterialTheme.colorScheme.outlineVariant
                            } else {
                                Color.Transparent
                            },
                        ),
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onToggleAdShield),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp),
                        ) {
                            Icon(
                                imageVector = if (uiState.preferences.adShieldEnabled) {
                                    Icons.Outlined.Shield
                                } else {
                                    Icons.Outlined.RemoveModerator
                                },
                                contentDescription = null,
                                tint = if (uiState.preferences.adShieldEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = if (uiState.preferences.adShieldEnabled) "AdBlock" else "Mati",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = if (uiState.preferences.adShieldEnabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                maxLines = 1,
                            )
                        }
                    }

                    // Refresh active browser session
                    IconButton(
                        onClick = onRefreshBrowser,
                        enabled = hasBrowserSession,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Muat ulang halaman aktif",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = if (hasBrowserSession) 1f else 0.35f,
                            ),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // 2. Akses Cepat — 5-column circular tiles with brand marks + Tambah + Kelola
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Akses Cepat",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    TextButton(
                        onClick = {
                            editingShortcutId = null
                            draftLabel = ""
                            draftUrl = ""
                            formError = null
                            manageShortcutsOpen = true
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Kelola",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    val primaryShortcuts = uiState.shortcuts.take(4)
                    primaryShortcuts.forEach { shortcut ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSubmitUrl(shortcut.url) }
                                .padding(vertical = 2.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shadowElevation = if (semantic.isDark) 0.dp else 1.5.dp,
                                modifier = Modifier.size(54.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    ShortcutBrandIcon(shortcut.brandKey)
                                }
                            }
                            Text(
                                text = shortcut.label,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    // Fill empty slots if user deleted defaults
                    repeat((4 - primaryShortcuts.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    // Circular Tambah (+) button
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                editingShortcutId = null
                                draftLabel = ""
                                draftUrl = ""
                                formError = null
                                manageShortcutsOpen = true
                            }
                            .padding(vertical = 2.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shadowElevation = if (semantic.isDark) 0.dp else 1.5.dp,
                            modifier = Modifier.size(54.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = "Tambah pintasan",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(25.dp),
                                )
                            }
                        }
                        Text(
                            text = "Tambah",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }

                // Overflow shortcuts (> 4)
                if (uiState.shortcuts.size > 4) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(uiState.shortcuts.drop(4), key = { it.id }) { extra ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onSubmitUrl(extra.url) },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = extra.label,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Alat Cepat — Exact 4 pastel-tinted quick tool tiles
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Alat Cepat",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    TextButton(
                        onClick = onSeeAllTools,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Lihat Semua (${ToolId.entries.size})",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickToolTile(
                        label = "Video Grab",
                        icon = Icons.Outlined.Download,
                        tileBg = semantic.tileBlueBg,
                        iconFg = semantic.tileBlueFg,
                        onClick = { onOpenTool(ToolId.VIDEO_GRAB) },
                        modifier = Modifier.weight(1f),
                    )
                    QuickToolTile(
                        label = "Compressor",
                        icon = Icons.Outlined.Compress,
                        tileBg = semantic.tileTealBg,
                        iconFg = semantic.tileTealFg,
                        onClick = { onOpenTool(ToolId.COMPRESSOR) },
                        modifier = Modifier.weight(1f),
                    )
                    QuickToolTile(
                        label = "SATUSEHAT",
                        icon = Icons.Outlined.HealthAndSafety,
                        tileBg = semantic.tileGreenBg,
                        iconFg = semantic.tileGreenFg,
                        onClick = { onOpenTool(ToolId.HEALTH_API) },
                        modifier = Modifier.weight(1f),
                    )
                    QuickToolTile(
                        label = "Download",
                        icon = Icons.Outlined.FolderCopy,
                        tileBg = semantic.tileIndigoBg,
                        iconFg = semantic.tileIndigoFg,
                        onClick = { onOpenTool(ToolId.DOWNLOAD_MANAGER) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 4. Ringkasan Workspace — Bordered card with semantic status
        item {
            val statusLabel = when {
                workspaceHasIssue -> "Periksa Status"
                workspaceRunning -> "Sedang Aktif"
                else -> "Status WorkBench"
            }
            val statusColor = when {
                workspaceHasIssue -> MaterialTheme.colorScheme.error
                workspaceRunning -> semantic.warning
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val statusNote = when {
                workspaceHasIssue -> "Terdapat catatan error terbaru. Ketuk Log untuk memeriksa."
                workspaceRunning -> "$runningQueueCount tugas sedang diproses di latar belakang."
                else -> "Modul lokal tersedia dan layanan terintegrasi siap digunakan."
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = if (semantic.isDark) 0.dp else 1.5.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Ringkasan Workspace",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = statusColor,
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onOpenQueue),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlaylistPlay,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Antrean Aktif: $runningQueueCount",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onOpenLogs),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ReceiptLong,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = if (errorLogCount > 0) {
                                        "Log Terbaru: ${uiState.logs.size} ($errorLogCount!)"
                                    } else {
                                        "Log Terbaru: ${uiState.logs.size}"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = if (errorLogCount > 0) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onSeeAllTools),
                        ) {
                            Text(
                                text = "Lihat Semua Modul",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    Text(
                        text = statusNote,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 5. Terakhir Dikunjungi — Hero Smart Browser Card matching React UI
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Terakhir Dikunjungi",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    TextButton(
                        onClick = onOpenActiveBrowser,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Fitur Browser",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = if (semantic.isDark) 0.dp else 1.5.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "Smart Browser",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (hasBrowserSession) semantic.success else MaterialTheme.colorScheme.primary,
                                        ),
                                )
                                Text(
                                    text = if (hasBrowserSession) "Aktif" else "Siap",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = if (hasBrowserSession) semantic.success else MaterialTheme.colorScheme.primary,
                                )
                            }

                            if (hasBrowserSession && (!lastBrowserTitle.isNullOrBlank() || domainDisplay.isNotBlank())) {
                                val subtitle = buildString {
                                    if (!lastBrowserTitle.isNullOrBlank()) append(lastBrowserTitle)
                                    if (!lastBrowserTitle.isNullOrBlank() && domainDisplay.isNotBlank()) append(" · ")
                                    if (domainDisplay.isNotBlank()) append(domainDisplay)
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Text(
                                text = "Peramban bebas iklan, video sniffer otomatis, YT PiP, dan pengunduh media.",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Button(
                            onClick = onOpenActiveBrowser,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(
                                text = "Buka Peramban",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Optional compact history rows when available
        if (uiState.history.isNotEmpty()) {
            items(uiState.history.take(4), key = { it.id }) { entry ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSubmitUrl(entry.url) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = entry.domain,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    // Kelola Akses Cepat Dialog
    if (manageShortcutsOpen) {
        AlertDialog(
            onDismissRequest = { manageShortcutsOpen = false },
            title = { Text("Kelola Akses Cepat") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = draftLabel,
                        onValueChange = { draftLabel = it; formError = null },
                        label = { Text("Nama pintasan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it; formError = null },
                        label = { Text("URL situs (mis. wikipedia.org)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!formError.isNullOrBlank()) {
                        Text(
                            text = formError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val label = draftLabel.trim()
                                val url = draftUrl.trim()
                                if (label.isEmpty() || url.isEmpty() || url.contains(' ')) {
                                    formError = "Nama dan URL valid wajib diisi."
                                } else {
                                    val editing = editingShortcutId
                                    if (editing != null) {
                                        onUpdateShortcut(editing, label, url)
                                    } else {
                                        onAddShortcut(label, url)
                                    }
                                    editingShortcutId = null
                                    draftLabel = ""
                                    draftUrl = ""
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (editingShortcutId != null) "Simpan Perubahan" else "Tambah Pintasan")
                        }
                        if (editingShortcutId != null) {
                            TextButton(onClick = {
                                editingShortcutId = null
                                draftLabel = ""
                                draftUrl = ""
                            }) {
                                Text("Batal")
                            }
                        }
                    }

                    HorizontalDivider()
                    uiState.shortcuts.forEach { sc ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sc.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(
                                    text = extractDomainDisplay(sc.url).ifBlank { sc.url },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingShortcutId = sc.id
                                    draftLabel = sc.label
                                    draftUrl = sc.url
                                    formError = null
                                },
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit ${sc.label}", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onDeleteShortcut(sc.id) }) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = "Hapus ${sc.label}",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    TextButton(onClick = {
                        onResetShortcuts()
                        editingShortcutId = null
                        draftLabel = ""
                        draftUrl = ""
                    }) {
                        Text("Reset ke Default")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { manageShortcutsOpen = false }) { Text("Selesai") }
            },
        )
    }
}

@Composable
private fun QuickToolTile(
    label: String,
    icon: ImageVector,
    tileBg: Color,
    iconFg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = if (WorkBenchColors.isDark) 0.dp else 1.5.dp,
        modifier = modifier
            .height(96.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tileBg),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconFg,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ShortcutBrandIcon(brandKey: String) {
    when (brandKey.lowercase()) {
        "google" -> {
            Canvas(modifier = Modifier.size(26.dp)) {
                val strokeWidth = size.minDimension * 0.20f
                val inset = strokeWidth / 2f
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val tl = Offset(inset, inset)
                drawArc(Color(0xFFEA4335), startAngle = 205f, sweepAngle = 110f, useCenter = false, topLeft = tl, size = arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Butt))
                drawArc(Color(0xFFFBBC05), startAngle = 135f, sweepAngle = 70f, useCenter = false, topLeft = tl, size = arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Butt))
                drawArc(Color(0xFF34A853), startAngle = 45f, sweepAngle = 90f, useCenter = false, topLeft = tl, size = arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Butt))
                drawArc(Color(0xFF4285F4), startAngle = 0f, sweepAngle = 45f, useCenter = false, topLeft = tl, size = arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Butt))
                drawLine(
                    color = Color(0xFF4285F4),
                    start = Offset(size.width * 0.50f, size.height * 0.50f),
                    end = Offset(size.width - inset * 0.2f, size.height * 0.50f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Butt,
                )
            }
        }
        "youtube" -> {
            Canvas(modifier = Modifier.size(width = 30.dp, height = 22.dp)) {
                drawRoundRect(
                    color = Color(0xFFFF0000),
                    cornerRadius = CornerRadius(size.height * 0.28f, size.height * 0.28f),
                )
                val tri = Path().apply {
                    moveTo(size.width * 0.40f, size.height * 0.27f)
                    lineTo(size.width * 0.40f, size.height * 0.73f)
                    lineTo(size.width * 0.69f, size.height * 0.50f)
                    close()
                }
                drawPath(tri, color = Color.White)
            }
        }
        "youtube_music" -> {
            Canvas(modifier = Modifier.size(28.dp)) {
                val radius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(color = Color(0xFFFF0000), radius = radius, center = center)
                drawCircle(
                    color = Color.White,
                    radius = radius * 0.62f,
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx()),
                )
                val tri = Path().apply {
                    moveTo(size.width * 0.43f, size.height * 0.34f)
                    lineTo(size.width * 0.43f, size.height * 0.66f)
                    lineTo(size.width * 0.68f, size.height * 0.50f)
                    close()
                }
                drawPath(tri, color = Color.White)
            }
        }
        "spotify" -> {
            Canvas(modifier = Modifier.size(28.dp)) {
                val radius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(color = Color(0xFF1DB954), radius = radius, center = center)
                val wave1 = Path().apply {
                    moveTo(size.width * 0.24f, size.height * 0.39f)
                    quadraticTo(size.width * 0.51f, size.height * 0.28f, size.width * 0.78f, size.height * 0.43f)
                }
                val wave2 = Path().apply {
                    moveTo(size.width * 0.28f, size.height * 0.53f)
                    quadraticTo(size.width * 0.50f, size.height * 0.44f, size.width * 0.73f, size.height * 0.56f)
                }
                val wave3 = Path().apply {
                    moveTo(size.width * 0.32f, size.height * 0.66f)
                    quadraticTo(size.width * 0.49f, size.height * 0.59f, size.width * 0.68f, size.height * 0.69f)
                }
                drawPath(wave1, color = Color(0xFF121212), style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
                drawPath(wave2, color = Color(0xFF121212), style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
                drawPath(wave3, color = Color(0xFF121212), style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        "wikipedia" -> {
            Text(
                text = "W",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        "jkn" -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Canvas(modifier = Modifier.size(width = 30.dp, height = 10.dp)) {
                    val blueArc = Path().apply {
                        moveTo(size.width * 0.08f, size.height * 0.85f)
                        quadraticTo(size.width * 0.50f, -size.height * 0.30f, size.width * 0.92f, size.height * 0.80f)
                    }
                    val greenArc = Path().apply {
                        moveTo(size.width * 0.18f, size.height * 0.95f)
                        quadraticTo(size.width * 0.50f, size.height * 0.10f, size.width * 0.82f, size.height * 0.92f)
                    }
                    drawPath(blueArc, color = Color(0xFF1976B9), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(greenArc, color = Color(0xFF239B62), style = Stroke(2.0.dp.toPx(), cap = StrokeCap.Round))
                }
                Text(
                    text = "Jkn",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF239B62),
                    lineHeight = 12.sp,
                    letterSpacing = (-0.4).sp,
                )
            }
        }
        else -> {
            Icon(
                imageVector = Icons.Outlined.Public,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

private fun extractDomainDisplay(rawUrl: String?): String {
    if (rawUrl.isNullOrBlank()) return ""
    return runCatching { URI(rawUrl).host?.removePrefix("www.") ?: "" }.getOrDefault("")
}
