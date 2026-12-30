package com.workkit.workbench.feature.health

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors

private enum class ResponseViewMode {
    SUMMARY,
    PRETTY,
    RAW,
}

@Composable
fun HealthResponseViewer(
    response: HealthApiResponse,
    platform: String,
    modifier: Modifier = Modifier,
    onUseVariable: ((varName: String, value: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val semantic = WorkBenchColors
    val isBpjs = platform == "BPJS"
    val isSatuSehat = platform == "SATUSEHAT"

    val tabs = remember(platform) {
        when {
            isSatuSehat -> listOf(
                ResponseViewMode.SUMMARY to "Ringkasan",
                ResponseViewMode.PRETTY to "JSON Cantik",
            )
            isBpjs -> listOf(
                ResponseViewMode.SUMMARY to "Ringkasan",
                ResponseViewMode.PRETTY to "JSON Dekripsi",
                ResponseViewMode.RAW to "Respons Mentah",
            )
            else -> listOf(
                ResponseViewMode.PRETTY to "JSON Cantik",
                ResponseViewMode.RAW to "Respons Mentah",
            )
        }
    }

    var mode by remember(response.url, response.statusCode, response.latencyMs, platform) {
        val defaultMode = when {
            !response.error.isNullOrBlank() -> if (isSatuSehat) ResponseViewMode.PRETTY else ResponseViewMode.RAW
            isBpjs && response.decryptStatus == "decrypt-failed" -> ResponseViewMode.RAW
            (isSatuSehat || isBpjs) && response.body.trim().startsWith("{") -> ResponseViewMode.SUMMARY
            response.body.trim().startsWith("{") || response.body.trim().startsWith("[") -> ResponseViewMode.PRETTY
            else -> if (isSatuSehat) ResponseViewMode.PRETTY else ResponseViewMode.RAW
        }
        mutableStateOf(defaultMode)
    }

    val prettyText = remember(response.body) {
        HealthResponseParser.prettyPrintJson(response.body)
    }
    val rawPrettyText = remember(response.rawBody) {
        HealthResponseParser.prettyPrintJson(response.rawBody)
    }
    val fhirSummary = remember(response.body, platform) {
        if (isSatuSehat) HealthResponseParser.parseFhirSummary(response.body) else null
    }
    val bpjsSummary = remember(response.body, platform) {
        if (isBpjs) HealthResponseParser.parseBpjsSummary(response.body) else null
    }

    val statusBg = when (response.statusCode) {
        in 200..299 -> semantic.successContainer
        in 300..399 -> semantic.warningContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val statusFg = when (response.statusCode) {
        in 200..299 -> semantic.onSuccessContainer
        in 300..399 -> semantic.onWarningContainer
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Status row + copy button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusBg,
                ) {
                    Text(
                        text = if (response.statusCode > 0) "HTTP ${response.statusCode}" else "GAGAL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Text(
                    text = "${response.latencyMs} ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isBpjs && response.decrypted) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = semantic.tileTealBg,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LockOpen,
                                contentDescription = null,
                                tint = semantic.tileTealFg,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "AES-256 + LZString",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = semantic.tileTealFg,
                                maxLines = 1,
                            )
                        }
                    }
                } else if (isBpjs && response.decryptStatus == "decrypt-failed") {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = "Decrypt Error",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                } else if (isSatuSehat && fhirSummary != null) {
                    val count = fhirSummary.total ?: fhirSummary.entryCount
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = if (fhirSummary.isBundle) "$count entri" else fhirSummary.resourceType,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            val copyPayload = when (mode) {
                ResponseViewMode.PRETTY -> prettyText
                ResponseViewMode.RAW -> response.error ?: response.rawBody.ifBlank { response.body }
                ResponseViewMode.SUMMARY -> prettyText.ifBlank { response.body }
            }
            TextButton(
                enabled = copyPayload.isNotBlank(),
                onClick = {
                    clipboard.setText(AnnotatedString(copyPayload))
                    Toast.makeText(context, "Respons disalin", Toast.LENGTH_SHORT).show()
                },
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Salin", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Request debug strip (BPJS headers or URL preview)
        if (isBpjs && (response.url.isNotBlank() || response.sentHeaders.isNotEmpty())) {
            RequestDebugStrip(response)
        } else if (response.url.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${response.method} ${response.url}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        // Network/request error banner
        if (!response.error.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = response.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
            if (response.body.isBlank()) return
        }

        // Decrypt error banner for BPJS
        if (isBpjs && response.decryptStatus == "decrypt-failed" && !response.decryptError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = semantic.warningContainer,
                border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = semantic.onWarningContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Dekripsi otomatis BPJS gagal",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.onWarningContainer,
                        )
                        Text(
                            text = "${response.decryptError}. Periksa Cons ID, Secret Key, dan X-timestamp lalu lihat tab Respons Mentah.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.onWarningContainer,
                        )
                    }
                }
            }
        }

        // View mode chips
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEach { (tabMode, label) ->
                FilterChip(
                    selected = mode == tabMode,
                    onClick = { mode = tabMode },
                    label = { Text(label) },
                )
            }
        }

        val exportFilename = remember(platform, response.method, response.statusCode) {
            "${platform.lowercase()}_${response.method.lowercase()}_${response.statusCode}_${System.currentTimeMillis() / 1000}.json"
        }

        when (mode) {
            ResponseViewMode.SUMMARY -> {
                when {
                    fhirSummary != null -> FhirSummaryView(
                        summary = fhirSummary,
                        onUseVariable = onUseVariable,
                    )
                    bpjsSummary != null -> BpjsSummaryView(bpjsSummary)
                    else -> CodeBlock(
                        text = prettyText.take(24_000).ifBlank { "(body kosong)" },
                        exportFilename = exportFilename,
                        exportFullPayload = prettyText.ifBlank { response.body },
                    )
                }
            }
            ResponseViewMode.PRETTY -> CodeBlock(
                text = prettyText.take(24_000).ifBlank { "(body kosong)" },
                exportFilename = exportFilename,
                exportFullPayload = prettyText.ifBlank { response.body },
            )
            ResponseViewMode.RAW -> CodeBlock(
                text = (if (rawPrettyText.isNotBlank()) rawPrettyText else response.rawBody)
                    .take(24_000)
                    .ifBlank { response.body.take(24_000).ifBlank { "(body kosong)" } },
                exportFilename = "raw_$exportFilename",
                exportFullPayload = (if (rawPrettyText.isNotBlank()) rawPrettyText else response.rawBody)
                    .ifBlank { response.body },
            )
        }
    }
}

@Composable
private fun RequestDebugStrip(response: HealthApiResponse) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "${response.method} ${response.url}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val consId = response.sentHeaders["X-cons-id"]
            val timestamp = response.sentHeaders["X-timestamp"]
            val contentType = response.sentHeaders["Content-Type"]
            val metaLine = buildList {
                if (!consId.isNullOrBlank()) add("X-cons-id: $consId")
                if (!timestamp.isNullOrBlank()) add("X-timestamp: $timestamp")
                if (!contentType.isNullOrBlank()) add("Content-Type: $contentType")
            }.joinToString("  •  ")
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FhirSummaryView(
    summary: FhirSummary,
    onUseVariable: ((varName: String, value: String) -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (summary.isBundle) {
                        "FHIR Bundle · ${summary.total ?: summary.entryCount} entri"
                    } else {
                        "FHIR ${summary.resourceType}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                FieldList(summary.headlineFields)
            }
        }
        summary.records.forEach { record ->
            SummaryRecordCard(record = record, onUseVariable = onUseVariable)
        }
        if (summary.isBundle && summary.entryCount > summary.records.size) {
            Text(
                text = "Menampilkan ${summary.records.size} dari ${summary.entryCount} entri. Lihat tab JSON Cantik untuk data lengkap.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BpjsSummaryView(summary: BpjsSummary) {
    val semantic = WorkBenchColors
    val isOk = summary.metaCode == "200" || summary.metaCode == "1"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (summary.metaCode != null || summary.metaMessage != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isOk) semantic.successContainer else semantic.warningContainer,
                border = BorderStroke(
                    1.dp,
                    if (isOk) semantic.success.copy(alpha = 0.35f) else semantic.warning.copy(alpha = 0.35f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${summary.payloadType}${summary.listCount?.let { " ($it item)" } ?: ""}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isOk) semantic.onSuccessContainer else semantic.onWarningContainer,
                    )
                    Text(
                        text = "metaData ${summary.metaCode ?: "-"}: ${summary.metaMessage ?: "-"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOk) semantic.onSuccessContainer else semantic.onWarningContainer,
                    )
                }
            }
        }
        summary.records.forEach { record ->
            SummaryRecordCard(record = record, onUseVariable = null)
        }
        if (summary.listCount != null && summary.listCount > summary.records.size) {
            Text(
                text = "Menampilkan ${summary.records.size} dari ${summary.listCount} item. Lihat tab JSON Dekripsi untuk data lengkap.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryRecordCard(
    record: SummaryRecord,
    onUseVariable: ((varName: String, value: String) -> Unit)?,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = record.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!record.subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Text(
                            text = record.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (record.fields.isNotEmpty()) {
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                FieldList(record.fields)
            }
            if (onUseVariable != null && !record.suggestedVarName.isNullOrBlank() && !record.resourceId.isNullOrBlank()) {
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { onUseVariable(record.suggestedVarName, record.resourceId) },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Pakai ID → {{${record.suggestedVarName}}}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldList(fields: List<SummaryField>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        fields.forEach { field ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = field.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(96.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = field.value,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CodeBlock(
    text: String,
    exportFilename: String = "response.json",
    exportFullPayload: String = text,
) {
    val context = LocalContext.current
    val isDark = WorkBenchColors.isDark
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var wordWrap by remember { mutableStateOf(false) }

    val searchResult = remember(text, searchQuery) {
        JsonViewerHelper.filterMatchingLines(text, searchQuery)
    }
    val highlighted = remember(searchResult.displayText, isDark, searchQuery) {
        JsonViewerHelper.highlightJson(
            text = searchResult.displayText,
            isDark = isDark,
            highlightQuery = searchQuery,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Toolbar: Search, Word Wrap, Export .json, Share
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (searchQuery.isNotBlank()) {
                    "${searchResult.matchCount} baris cocok / ${searchResult.totalLines}"
                } else {
                    "${searchResult.totalLines} baris"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        searchVisible = !searchVisible
                        if (!searchVisible) searchQuery = ""
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = if (searchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                        contentDescription = "Cari dalam JSON",
                        tint = if (searchVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = { wordWrap = !wordWrap },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WrapText,
                        contentDescription = "Word wrap",
                        tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    enabled = exportFullPayload.isNotBlank(),
                    onClick = {
                        JsonViewerHelper.exportJsonToDownloads(context, exportFilename, exportFullPayload)
                            .onSuccess { path ->
                                Toast.makeText(context, "Disimpan ke $path", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, "Gagal ekspor: ${err.message}", Toast.LENGTH_SHORT).show()
                            }
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Ekspor .json",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    enabled = exportFullPayload.isNotBlank(),
                    onClick = {
                        JsonViewerHelper.shareJsonFile(context, exportFilename, exportFullPayload)
                            .onFailure { err ->
                                Toast.makeText(context, "Gagal berbagi: ${err.message}", Toast.LENGTH_SHORT).show()
                            }
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = "Bagikan JSON",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (searchVisible) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari kunci atau nilai di JSON...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .then(if (wordWrap) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                .padding(12.dp),
        ) {
            Text(
                text = highlighted,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                softWrap = wordWrap,
            )
        }
    }
}
