package com.workkit.workbench.feature.browserhome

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.feature.main.WorkBenchUiState

@Composable
fun BrowserHomeScreen(
    uiState: WorkBenchUiState,
    onSubmitUrl: (String) -> Unit,
    onOpenTool: (ToolId) -> Unit,
    onSeeAllTools: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var addressInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Search / URL Bar (intentionally NO microphone / voice-search control)
        item {
            OutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Cari atau ketik URL",
                    )
                },
                trailingIcon = {
                    if (uiState.preferences.adShieldEnabled) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = "AdBlock aktif",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "AdBlock",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                placeholder = {
                    Text("Cari atau ketik URL (${uiState.effectiveSearchEngine.label})...")
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (addressInput.isNotBlank()) {
                            onSubmitUrl(addressInput)
                            addressInput = ""
                        }
                    }
                ),
            )
        }

        // Quick Access Favorites
        item {
            Text(
                text = "Akses Cepat",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(uiState.shortcuts, key = { it.id }) { shortcut ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(68.dp)
                            .clickable { onSubmitUrl(shortcut.url) },
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = shortcut.label,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(14.dp)
                                    .size(24.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = shortcut.label,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Quick Tools Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "Alat Cepat", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onSeeAllTools) {
                    Text("Lihat Semua (${ToolId.entries.size})")
                }
            }
            val quickTools = listOf(
                Triple(ToolId.VIDEO_GRAB, "VideoGrab", Icons.Outlined.Download),
                Triple(ToolId.COMPRESSOR, "Compressor", Icons.Outlined.Compress),
                Triple(ToolId.EDITOR, "Editor", Icons.Outlined.ContentCut),
                Triple(ToolId.HEALTH_API, "SATUSEHAT", Icons.Outlined.HealthAndSafety),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                quickTools.forEach { (id, label, icon) ->
                    QuickToolCard(
                        label = label,
                        icon = icon,
                        onClick = { onOpenTool(id) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickToolCard(
                    label = "Image Conv",
                    icon = Icons.Outlined.Image,
                    onClick = { onOpenTool(ToolId.IMAGE_CONVERTER) },
                    modifier = Modifier.weight(1f),
                )
                QuickToolCard(
                    label = "Portal JKN",
                    icon = Icons.Outlined.HealthAndSafety,
                    onClick = { onOpenTool(ToolId.HEALTH_API) },
                    modifier = Modifier.weight(1f),
                )
                QuickToolCard(
                    label = "Downloads",
                    icon = Icons.Outlined.Download,
                    onClick = { onOpenTool(ToolId.DOWNLOAD_MANAGER) },
                    modifier = Modifier.weight(1f),
                )
                QuickToolCard(
                    label = "Browser",
                    icon = Icons.Outlined.Public,
                    onClick = { onOpenTool(ToolId.SMART_BROWSER) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Workspace Summary
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Ringkasan Workspace", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Unduhan Aktif: ${uiState.activeDownloadCount}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable(onClick = onOpenQueue),
                        )
                        Text(
                            text = "Tugas Aktif: ${uiState.activeTaskCount}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable(onClick = onOpenQueue),
                        )
                        Text(
                            text = "Log: ${uiState.logs.size}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable(onClick = onOpenLogs),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val dohText = if (uiState.preferences.dohConfig.enabled) {
                        "DoH ${uiState.preferences.dohConfig.provider.label} aktif (scope browser)"
                    } else {
                        "DoH nonaktif"
                    }
                    Text(
                        text = dohText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Recently Visited Websites
        item {
            Text(text = "Terakhir Dikunjungi", style = MaterialTheme.typography.titleMedium)
        }
        if (uiState.history.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Belum ada riwayat penelusuran. Ketik URL atau pilih pintasan di atas untuk membuka Smart Browser (GeckoView).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(uiState.history.take(5), key = { it.id }) { entry ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSubmitUrl(entry.url) },
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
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

@Composable
private fun QuickToolCard(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 4.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(8.dp),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
