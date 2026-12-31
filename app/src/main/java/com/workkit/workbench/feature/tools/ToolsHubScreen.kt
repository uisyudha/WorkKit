package com.workkit.workbench.feature.tools

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.DownloadStatus
import com.workkit.workbench.domain.model.TaskStatus
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.feature.main.WorkBenchUiState

private enum class ToolCategory(val label: String) {
    ALL("Semua"),
    MEDIA("Media & Browser"),
    API("API & Unduhan"),
}

private enum class BadgeTone {
    SUCCESS,
    ACCENT,
    NEUTRAL,
    WARNING,
}

private data class ToolCardMeta(
    val id: ToolId,
    val category: ToolCategory,
    val description: String,
    val keywords: String,
    val defaultBadge: String,
    val badgeTone: BadgeTone,
    val icon: ImageVector,
    val iconTinted: Boolean,
)

@Composable
fun ToolsHubScreen(
    uiState: WorkBenchUiState,
    onOpenTool: (ToolId) -> Unit,
    isVideoGrabInstalled: Boolean = false,
    isHealthPluginInstalled: Boolean = false,
    isMediaPluginInstalled: Boolean = false,
    isNetVncPluginInstalled: Boolean = false,
    onOpenPluginManager: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(ToolCategory.ALL) }
    val semantic = WorkBenchColors

    val activeDownloadCount = uiState.downloads.count {
        it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.CONNECTING ||
            it.status == DownloadStatus.QUEUED
    }
    val activeCompressorCount = uiState.mediaTasks.count {
        it.status == TaskStatus.RUNNING && it.tool.contains("Compressor", ignoreCase = true)
    }
    val activeEditorCount = uiState.mediaTasks.count {
        it.status == TaskStatus.RUNNING && it.tool.contains("Editor", ignoreCase = true)
    }

    val modules = remember {
        listOf(
            ToolCardMeta(
                id = ToolId.SMART_BROWSER,
                category = ToolCategory.MEDIA,
                description = "Peramban bebas iklan, YT PiP & Video Sniffer otomatis",
                keywords = "browser web adblock youtube pip sniffer m3u8 doh",
                defaultBadge = "Siap",
                badgeTone = BadgeTone.SUCCESS,
                icon = Icons.Outlined.Public,
                iconTinted = true,
            ),
            ToolCardMeta(
                id = ToolId.VIDEO_GRAB,
                category = ToolCategory.MEDIA,
                description = "Plugin on-demand dari GitHub (yt-dlp Python) untuk unduh video MP4 & audio",
                keywords = "download url youtube yt-dlp mp3 m4a mp4 audio kualitas extractor plugin",
                defaultBadge = "Plugin",
                badgeTone = BadgeTone.ACCENT,
                icon = Icons.Outlined.Download,
                iconTinted = true,
            ),
            ToolCardMeta(
                id = ToolId.COMPRESSOR,
                category = ToolCategory.MEDIA,
                description = "Plugin Media Studio (Media3) — perkecil ukuran video lokal H.264/HEVC",
                keywords = "kompres video ukuran kecil h264 hevc lokal media studio plugin",
                defaultBadge = "Plugin",
                badgeTone = BadgeTone.ACCENT,
                icon = Icons.Outlined.Compress,
                iconTinted = true,
            ),
            ToolCardMeta(
                id = ToolId.EDITOR,
                category = ToolCategory.MEDIA,
                description = "Plugin Media Studio (Media3) — potong presisi & gabung klip video lokal",
                keywords = "edit trim split merge gabung klip video lokal media studio plugin",
                defaultBadge = "Plugin",
                badgeTone = BadgeTone.ACCENT,
                icon = Icons.Outlined.ContentCut,
                iconTinted = true,
            ),
            ToolCardMeta(
                id = ToolId.IMAGE_CONVERTER,
                category = ToolCategory.MEDIA,
                description = "Konversi & kompres JPG, PNG, WEBP, HEIC & ekspor PDF",
                keywords = "gambar image converter foto heic heif webp png jpg pdf",
                defaultBadge = "Lokal",
                badgeTone = BadgeTone.ACCENT,
                icon = Icons.Outlined.Image,
                iconTinted = true,
            ),
            ToolCardMeta(
                id = ToolId.HEALTH_API,
                category = ToolCategory.API,
                description = "Plugin on-demand FHIR R4 SATUSEHAT (193 op) & BPJS VClaim (87 endpoint)",
                keywords = "api health satusehat fhir jkn bpjs vclaim plugin",
                defaultBadge = "Plugin",
                badgeTone = BadgeTone.ACCENT,
                icon = Icons.Outlined.HealthAndSafety,
                iconTinted = true,
            ),
            ToolCardMeta(
                id = ToolId.NET_VNC,
                category = ToolCategory.API,
                description = "Plugin LAN scanner, pelacakan IP DHCP (MAC-based), dan remote desktop VNC",
                keywords = "network vnc lan scanner ip mac dhcp remote desktop rfb plugin",
                defaultBadge = "Plugin",
                badgeTone = BadgeTone.ACCENT,
                icon = Icons.Outlined.Router,
                iconTinted = true,
            ),
            ToolCardMeta(
                id = ToolId.DOWNLOAD_MANAGER,
                category = ToolCategory.API,
                description = "Unduhan HTTP Range resumable & inspeksi tautan magnet",
                keywords = "unduhan transfer manager torrent magnet range pause",
                defaultBadge = "Siap",
                badgeTone = BadgeTone.ACCENT,
                icon = Icons.Outlined.Downloading,
                iconTinted = true,
            ),
        )
    }

    val disabledModules = uiState.preferences.disabledModules
    val enabledModules = remember(modules, disabledModules) {
        modules.filter { mod ->
            mod.id == ToolId.SMART_BROWSER ||
                mod.id == ToolId.VIDEO_GRAB ||
                mod.id == ToolId.HEALTH_API ||
                mod.id == ToolId.COMPRESSOR ||
                mod.id == ToolId.EDITOR ||
                mod.id == ToolId.NET_VNC ||
                !disabledModules.contains(mod.id.name)
        }
    }

    val filtered = remember(searchQuery, selectedCategory, enabledModules) {
        val q = searchQuery.trim().lowercase()
        enabledModules.filter { mod ->
            if (selectedCategory != ToolCategory.ALL && mod.category != selectedCategory) return@filter false
            if (q.isEmpty()) return@filter true
            val hay = "${mod.id.displayName} ${mod.description} ${mod.keywords}".lowercase()
            hay.contains(q)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Modul & Alat",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    text = "${enabledModules.size} modul aktif untuk browser, media lokal, unduhan, dan API kesehatan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Compact entry to Plugin Manager & Module Toggles
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenPluginManager),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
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
                            imageVector = Icons.Outlined.SystemUpdateAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Kelola Modul & Plugin",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = buildString {
                                val installedCount = listOf(
                                    isVideoGrabInstalled,
                                    isHealthPluginInstalled,
                                    isMediaPluginInstalled,
                                    isNetVncPluginInstalled,
                                ).count { it }
                                append("$installedCount/4 plugin terpasang · cek update WorkBench & atur modul")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Search input
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari modul atau fitur...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Bersihkan")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Category filter chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ToolCategory.entries) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Tidak ada modul yang cocok dengan pencarian \"$searchQuery\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(filtered, key = { it.id.name }) { meta ->
                val dynamicBadge = when (meta.id) {
                    ToolId.VIDEO_GRAB -> if (isVideoGrabInstalled) "Terpasang" to BadgeTone.SUCCESS else "Pasang" to BadgeTone.ACCENT
                    ToolId.HEALTH_API -> if (isHealthPluginInstalled) "Terpasang" to BadgeTone.SUCCESS else "Pasang" to BadgeTone.ACCENT
                    ToolId.NET_VNC -> if (isNetVncPluginInstalled) "Terpasang" to BadgeTone.SUCCESS else "Pasang" to BadgeTone.ACCENT
                    ToolId.COMPRESSOR -> if (activeCompressorCount > 0) {
                        "$activeCompressorCount aktif" to BadgeTone.WARNING
                    } else if (isMediaPluginInstalled) {
                        "Terpasang" to BadgeTone.SUCCESS
                    } else {
                        "Pasang" to BadgeTone.ACCENT
                    }
                    ToolId.EDITOR -> if (activeEditorCount > 0) {
                        "$activeEditorCount aktif" to BadgeTone.WARNING
                    } else if (isMediaPluginInstalled) {
                        "Terpasang" to BadgeTone.SUCCESS
                    } else {
                        "Pasang" to BadgeTone.ACCENT
                    }
                    ToolId.DOWNLOAD_MANAGER -> if (activeDownloadCount > 0) "$activeDownloadCount aktif" to BadgeTone.WARNING else meta.defaultBadge to meta.badgeTone
                    else -> meta.defaultBadge to meta.badgeTone
                }

                val badgeBg: Color
                val badgeFg: Color
                when (dynamicBadge.second) {
                    BadgeTone.SUCCESS -> {
                        badgeBg = semantic.successContainer
                        badgeFg = semantic.onSuccessContainer
                    }
                    BadgeTone.WARNING -> {
                        badgeBg = semantic.warningContainer
                        badgeFg = semantic.onWarningContainer
                    }
                    BadgeTone.ACCENT -> {
                        badgeBg = MaterialTheme.colorScheme.primaryContainer
                        badgeFg = MaterialTheme.colorScheme.onPrimaryContainer
                    }
                    BadgeTone.NEUTRAL -> {
                        badgeBg = MaterialTheme.colorScheme.surfaceContainer
                        badgeFg = MaterialTheme.colorScheme.onSurfaceVariant
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = if (semantic.isDark) 0.dp else 1.5.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpenTool(meta.id) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (meta.iconTinted) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                ),
                        ) {
                            Icon(
                                imageVector = meta.icon,
                                contentDescription = meta.id.displayName,
                                tint = if (meta.iconTinted) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = meta.id.displayName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = badgeBg,
                                ) {
                                    Text(
                                        text = dynamicBadge.first,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = meta.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
