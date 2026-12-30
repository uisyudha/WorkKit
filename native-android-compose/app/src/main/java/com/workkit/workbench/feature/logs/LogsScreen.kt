package com.workkit.workbench.feature.logs

import android.widget.Toast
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.feature.main.WorkBenchUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    uiState: WorkBenchUiState,
    onSelectFilter: (String) -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val modules = listOf(
        "ALL",
        "Smart Browser",
        "Video Grab",
        "Compressor",
        "Editor",
        "Image Converter",
        "Download Manager",
        "API Explorer",
    )
    val levelOptions = listOf<LogLevel?>(null, LogLevel.INFO, LogLevel.SUCCESS, LogLevel.WARNING, LogLevel.ERROR)

    var searchQuery by remember { mutableStateOf("") }
    var selectedLevel by remember { mutableStateOf<LogLevel?>(null) }
    var expandedLogId by remember { mutableStateOf<String?>(null) }
    var confirmClearOpen by remember { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val semantic = WorkBenchColors
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val filtered = remember(uiState.logs, uiState.logModuleFilter, searchQuery, selectedLevel) {
        val q = searchQuery.trim().lowercase()
        uiState.logs.filter { entry ->
            if (uiState.logModuleFilter != "ALL" && !entry.module.equals(uiState.logModuleFilter, ignoreCase = true)) {
                return@filter false
            }
            if (selectedLevel != null && entry.level != selectedLevel) {
                return@filter false
            }
            if (q.isNotEmpty()) {
                val hay = "${entry.module} ${entry.eventType} ${entry.message} ${entry.errorDetail.orEmpty()}".lowercase()
                if (!hay.contains(q)) return@filter false
            }
            true
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Log Aktivitas",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = "${filtered.size} dari ${uiState.logs.size} catatan log",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { confirmClearOpen = true },
                    enabled = uiState.logs.isNotEmpty(),
                ) {
                    Text("Bersihkan", color = if (uiState.logs.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Search box
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari pesan, modul, atau event...") },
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

        // Level filter row
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(levelOptions) { lv ->
                    val label = lv?.label ?: "Semua Level"
                    FilterChip(
                        selected = selectedLevel == lv,
                        onClick = { selectedLevel = lv },
                        label = { Text(label) },
                    )
                }
            }
        }

        // Module filter row
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(modules) { mod ->
                    FilterChip(
                        selected = uiState.logModuleFilter == mod,
                        onClick = { onSelectFilter(mod) },
                        label = { Text(if (mod == "ALL") "Semua Modul" else mod) },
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
                        text = "Belum ada log yang cocok dengan filter saat ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { entry ->
                val isExpanded = expandedLogId == entry.id
                val levelColor = when (entry.level) {
                    LogLevel.SUCCESS -> semantic.success
                    LogLevel.WARNING -> semantic.warning
                    LogLevel.ERROR -> MaterialTheme.colorScheme.error
                    LogLevel.INFO -> MaterialTheme.colorScheme.primary
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { expandedLogId = if (isExpanded) null else entry.id },
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(levelColor),
                                )
                                Text(
                                    text = "${entry.module} · ${entry.eventType}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = levelColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = formatter.format(Date(entry.timestamp)),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (!entry.errorDetail.isNullOrBlank()) {
                            Text(
                                text = entry.errorDetail,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp),
                                color = MaterialTheme.colorScheme.error,
                                maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (isExpanded) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = {
                                        val payload = buildString {
                                            append("[${formatter.format(Date(entry.timestamp))}] ")
                                            append("[${entry.level.label}] ")
                                            append("${entry.module} / ${entry.eventType}\n")
                                            append(entry.message)
                                            if (!entry.errorDetail.isNullOrBlank()) {
                                                append("\nDetail: ${entry.errorDetail}")
                                            }
                                        }
                                        clipboard.setText(AnnotatedString(payload))
                                        Toast.makeText(context, "Log disalin", Toast.LENGTH_SHORT).show()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text("  Salin Log", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClearOpen) {
        AlertDialog(
            onDismissRequest = { confirmClearOpen = false },
            title = { Text("Hapus Semua Log?") },
            text = { Text("Seluruh ${uiState.logs.size} catatan log aktivitas akan dihapus secara permanen.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearOpen = false
                        onClearLogs()
                    },
                ) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearOpen = false }) {
                    Text("Batal")
                }
            },
        )
    }
}
