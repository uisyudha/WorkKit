package com.workkit.workbench.feature.tools

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.feature.main.WorkBenchUiState

private data class ToolCardMeta(
    val id: ToolId,
    val subtitle: String,
    val phaseNote: String,
    val icon: ImageVector,
)

@Composable
fun ToolsHubScreen(
    uiState: WorkBenchUiState,
    onOpenTool: (ToolId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modules = listOf(
        ToolCardMeta(
            ToolId.SMART_BROWSER,
            "GeckoView engine, multi-tab, adblock, video sniffer & DoH",
            "Fase 4 — Siap uji perangkat (DoH network.trr.*)",
            Icons.Outlined.Public,
        ),
        ToolCardMeta(
            ToolId.VIDEO_GRAB,
            "Inspeksi URL media, oEmbed YouTube & kirim ke unduhan",
            "Native OkHttp aktif (ekstraksi yt-dlp belum dibundel)",
            Icons.Outlined.Download,
        ),
        ToolCardMeta(
            ToolId.COMPRESSOR,
            "Kompresi video HEVC/H.264 berbasis Media3 Transformer",
            "Native Media3 Transformer aktif",
            Icons.Outlined.Compress,
        ),
        ToolCardMeta(
            ToolId.EDITOR,
            "Trim & gabung multi-klip MP4 berbasis Media3",
            "Native Media3 Composition aktif",
            Icons.Outlined.ContentCut,
        ),
        ToolCardMeta(
            ToolId.IMAGE_CONVERTER,
            "Konversi batch JPG/PNG/WebP/HEIC & ekspor PDF",
            "Native ImageDecoder + PdfDocument aktif",
            Icons.Outlined.Image,
        ),
        ToolCardMeta(
            ToolId.HEALTH_API,
            "SATUSEHAT FHIR R4 (193 op) & BPJS VClaim (HMAC + AES/LZ)",
            "Native OkHttp + EncryptedPrefs aktif",
            Icons.Outlined.HealthAndSafety,
        ),
        ToolCardMeta(
            ToolId.DOWNLOAD_MANAGER,
            "Unduhan resume HTTP Range & inspeksi magnet (${uiState.downloads.size})",
            "Native WorkManager aktif",
            Icons.Outlined.Download,
        ),
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(text = "Tools Hub", style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${modules.size} modul WorkBench terdeteksi dari audit kode sumber.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(modules, key = { it.id.name }) { meta ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenTool(meta.id) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = meta.icon,
                            contentDescription = meta.id.displayName,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = meta.id.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = meta.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = meta.phaseNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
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
