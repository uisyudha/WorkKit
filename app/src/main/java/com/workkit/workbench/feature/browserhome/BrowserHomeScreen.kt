package com.workkit.workbench.feature.browserhome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Public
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.BrowserHistoryItem
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.feature.main.WorkBenchUiState
import java.net.URI
import java.util.Locale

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
    val recentHistory = remember(uiState.history) { uiState.history.take(6) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 1. Anchor Element: Tonal Omnibox & AdBlock Toggle (NO microphone / voice search)
        item(key = "omnibox") {
            OmniboxSearchBar(
                query = addressInput,
                onQueryChange = { addressInput = it },
                onSubmit = {
                    val trimmed = addressInput.trim()
                    if (trimmed.isNotEmpty()) {
                        onSubmitUrl(trimmed)
                        addressInput = ""
                    }
                },
                adShieldEnabled = uiState.preferences.adShieldEnabled,
                onToggleAdShield = onToggleAdShield,
                hasBrowserSession = hasBrowserSession,
                onRefresh = onRefreshBrowser,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        // 2. Akses Cepat — tonal circular tiles (no heavy borders)
        item(key = "quick_access") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader(
                    title = "Akses Cepat",
                    actionLabel = "Kelola",
                    onActionClick = {
                        editingShortcutId = null
                        draftLabel = ""
                        draftUrl = ""
                        formError = null
                        manageShortcutsOpen = true
                    },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    val primaryShortcuts = uiState.shortcuts.take(4)
                    primaryShortcuts.forEach { shortcut ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSubmitUrl(shortcut.url) }
                                .padding(vertical = 4.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.size(52.dp),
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

                    repeat((4 - primaryShortcuts.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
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
                            .padding(vertical = 4.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = "Tambah pintasan",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp),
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

                if (uiState.shortcuts.size > 4) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        items(uiState.shortcuts.drop(4), key = { it.id }) { extra ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(CircleShape)
                                    .clickable { onSubmitUrl(extra.url) },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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

        // 3. Alat Cepat — up to 4 clean tonal tiles respecting disabledModules
        item(key = "quick_tools") {
            val disabled = uiState.preferences.disabledModules
            val allQuickCandidates = listOf(
                Triple(ToolId.VIDEO_GRAB, "Video Grab", Icons.Outlined.Download) to (semantic.tileBlueBg to semantic.tileBlueFg),
                Triple(ToolId.COMPRESSOR, "Compressor", Icons.Outlined.Compress) to (semantic.tileTealBg to semantic.tileTealFg),
                Triple(ToolId.HEALTH_API, "SATUSEHAT", Icons.Outlined.HealthAndSafety) to (semantic.tileGreenBg to semantic.tileGreenFg),
                Triple(ToolId.DOWNLOAD_MANAGER, "Download", Icons.Outlined.FolderCopy) to (semantic.tileIndigoBg to semantic.tileIndigoFg),
                Triple(ToolId.EDITOR, "Editor", Icons.Outlined.ContentCut) to (semantic.tileTealBg to semantic.tileTealFg),
                Triple(ToolId.IMAGE_CONVERTER, "Gambar", Icons.Outlined.Image) to (semantic.tileBlueBg to semantic.tileBlueFg),
            )
            val activeQuickTools = allQuickCandidates
                .filter { (meta, _) ->
                    meta.first == ToolId.VIDEO_GRAB ||
                        meta.first == ToolId.HEALTH_API ||
                        meta.first == ToolId.COMPRESSOR ||
                        meta.first == ToolId.EDITOR ||
                        !disabled.contains(meta.first.name)
                }
                .take(4)
            val visibleModuleCount = ToolId.entries.count { tool ->
                tool == ToolId.SMART_BROWSER ||
                    tool == ToolId.VIDEO_GRAB ||
                    tool == ToolId.HEALTH_API ||
                    tool == ToolId.COMPRESSOR ||
                    tool == ToolId.EDITOR ||
                    tool == ToolId.NET_VNC ||
                    !disabled.contains(tool.name)
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader(
                    title = "Alat Cepat",
                    actionLabel = "Lihat Semua ($visibleModuleCount)",
                    onActionClick = onSeeAllTools,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    activeQuickTools.forEach { (meta, colors) ->
                        val (toolId, label, icon) = meta
                        QuickToolTile(
                            label = label,
                            icon = icon,
                            tileBg = colors.first,
                            iconFg = colors.second,
                            onClick = { onOpenTool(toolId) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat((4 - activeQuickTools.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // 4. Ringkasan Workspace — single tonal surface with hairline divider
        item(key = "workspace_summary") {
            val statusLabel = when {
                workspaceHasIssue -> "Periksa Log"
                workspaceRunning -> "Sedang Aktif"
                else -> "Siap"
            }
            val statusColor = when {
                workspaceHasIssue -> MaterialTheme.colorScheme.error
                workspaceRunning -> semantic.warning
                else -> MaterialTheme.colorScheme.primary
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Ringkasan Workspace",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor),
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor,
                            )
                        }
                    }

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )

                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onOpenQueue)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.PlaylistPlay,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Antrean: $runningQueueCount",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onOpenLogs)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                                    contentDescription = null,
                                    tint = if (errorLogCount > 0) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = if (errorLogCount > 0) {
                                        "Log: ${uiState.logs.size} ($errorLogCount!)"
                                    } else {
                                        "Log: ${uiState.logs.size}"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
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
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onSeeAllTools)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "Semua Modul",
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
                }
            }
        }

        // 5. Terakhir Dikunjungi — ONE unified tonal container with hairline dividers (no nested cards!)
        item(key = "recent_history") {
            RecentVisitedSection(
                hasBrowserSession = hasBrowserSession,
                lastBrowserTitle = lastBrowserTitle,
                domainDisplay = domainDisplay,
                history = recentHistory,
                onOpenBrowser = onOpenActiveBrowser,
                onHistoryClick = { onSubmitUrl(it.url) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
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
private fun OmniboxSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    adShieldEnabled: Boolean,
    onToggleAdShield: () -> Unit,
    hasBrowserSession: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shieldBgColor by animateColorAsState(
        targetValue = if (adShieldEnabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = tween(200),
        label = "AdBlockBg",
    )
    val shieldContentColor by animateColorAsState(
        targetValue = if (adShieldEnabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(200),
        label = "AdBlockContent",
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Cari atau ketik URL...",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.5.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Bersihkan",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = shieldBgColor,
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Switch, onClick = onToggleAdShield),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (adShieldEnabled) Icons.Outlined.Shield else Icons.Outlined.RemoveModerator,
                            contentDescription = null,
                            tint = shieldContentColor,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = if (adShieldEnabled) "Blokir" else "Nonaktif",
                            style = MaterialTheme.typography.labelMedium,
                            color = shieldContentColor,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        IconButton(
            onClick = onRefresh,
            enabled = hasBrowserSession,
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = "Muat ulang halaman aktif",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = if (hasBrowserSession) 1f else 0.35f,
                ),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        TextButton(
            onClick = onActionClick,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            modifier = Modifier.defaultMinSize(minHeight = 40.dp),
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun RecentVisitedSection(
    hasBrowserSession: Boolean,
    lastBrowserTitle: String?,
    domainDisplay: String,
    history: List<BrowserHistoryItem>,
    onOpenBrowser: () -> Unit,
    onHistoryClick: (BrowserHistoryItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader(
            title = "Terakhir Dikunjungi",
            actionLabel = "Buka Peramban",
            onActionClick = onOpenBrowser,
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Active session row (clean single row, no marketing filler)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clickable(onClick = onOpenBrowser)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = if (hasBrowserSession && !lastBrowserTitle.isNullOrBlank()) {
                                lastBrowserTitle
                            } else {
                                "Sesi Peramban"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                hasBrowserSession && domainDisplay.isNotBlank() -> domainDisplay
                                hasBrowserSession -> "Tab aktif siap dilanjutkan"
                                else -> "Belum ada tab aktif"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onOpenBrowser,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Text(
                            text = if (hasBrowserSession) "Lanjutkan" else "Buka",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                )

                // Grouped history rows with calm fade transition (no nested boxes, hairline dividers)
                AnimatedContent(
                    targetState = history.isEmpty(),
                    transitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith
                            fadeOut(animationSpec = tween(180))
                    },
                    label = "RecentHistoryTransition",
                ) { isEmpty ->
                    if (isEmpty) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Belum ada riwayat halaman",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Situs yang dibuka di Peramban akan tersusun rapi di sini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            history.forEachIndexed { index, entry ->
                                RecentHistoryRow(
                                    entry = entry,
                                    onClick = { onHistoryClick(entry) },
                                )
                                if (index < history.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.padding(start = 62.dp, end = 14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentHistoryRow(
    entry: BrowserHistoryItem,
    onClick: () -> Unit,
) {
    val host = remember(entry.domain, entry.url) {
        entry.domain.ifBlank { extractDomainDisplay(entry.url) }
    }
    val initial = remember(host, entry.title) {
        val seed = host.ifBlank { entry.title }.trim()
        seed.firstOrNull()?.uppercaseChar()?.toString() ?: ""
    }
    val timeLabel = remember(entry.visitedAt) { formatRelativeVisitTime(entry.visitedAt) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (initial.isNotEmpty() && initial.first().isLetterOrDigit()) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = entry.title.ifBlank { host.ifBlank { entry.url } },
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = host.ifBlank { entry.url },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (timeLabel.isNotEmpty()) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(16.dp),
            )
        }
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
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .height(90.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tileBg),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconFg,
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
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
    when (brandKey.lowercase(Locale.ROOT)) {
        "google" -> {
            Canvas(modifier = Modifier.size(25.dp)) {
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
            Canvas(modifier = Modifier.size(width = 28.dp, height = 20.dp)) {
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
            Canvas(modifier = Modifier.size(26.dp)) {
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
            Canvas(modifier = Modifier.size(26.dp)) {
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
                drawPath(wave1, color = Color(0xFF121212), style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
                drawPath(wave2, color = Color(0xFF121212), style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round))
                drawPath(wave3, color = Color(0xFF121212), style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        "wikipedia" -> {
            Text(
                text = "W",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        "jkn" -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Canvas(modifier = Modifier.size(width = 28.dp, height = 10.dp)) {
                    val blueArc = Path().apply {
                        moveTo(size.width * 0.08f, size.height * 0.85f)
                        quadraticTo(size.width * 0.50f, -size.height * 0.30f, size.width * 0.92f, size.height * 0.80f)
                    }
                    val greenArc = Path().apply {
                        moveTo(size.width * 0.18f, size.height * 0.95f)
                        quadraticTo(size.width * 0.50f, size.height * 0.10f, size.width * 0.82f, size.height * 0.92f)
                    }
                    drawPath(blueArc, color = Color(0xFF1976B9), style = Stroke(2.1.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(greenArc, color = Color(0xFF239B62), style = Stroke(1.9.dp.toPx(), cap = StrokeCap.Round))
                }
                Text(
                    text = "Jkn",
                    fontSize = 11.sp,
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
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

private fun extractDomainDisplay(rawUrl: String?): String {
    if (rawUrl.isNullOrBlank()) return ""
    return runCatching { URI(rawUrl).host?.removePrefix("www.") ?: "" }.getOrDefault("")
}

private fun formatRelativeVisitTime(visitedAtMs: Long): String {
    if (visitedAtMs <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - visitedAtMs).coerceAtLeast(0L)
    val minutes = diffMs / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 1L -> "Baru saja"
        minutes < 60L -> "$minutes mnt"
        hours < 24L -> "$hours jam"
        days < 7L -> "$days hr"
        else -> "${days / 7L} mgg"
    }
}
