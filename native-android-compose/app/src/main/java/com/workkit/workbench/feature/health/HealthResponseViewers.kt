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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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

private enum class ResponseViewMode(val label: String) {
    SUMMARY("Ringkasan"),
    PRETTY("JSON Cantik"),
    RAW("Mentah"),
}

@Composable
fun HealthResponseViewer(
    response: HealthApiResponse,
    platform: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val semantic = WorkBenchColors

    var mode by remember(response.url, response.statusCode, response.latencyMs) {
        mutableStateOf(
            if (response.error.isNullOrBlank() && response.body.trim().startsWith("{")) {
                ResponseViewMode.SUMMARY
            } else {
                ResponseViewMode.RAW
            },
        )
    }

    val prettyText = remember(response.body) {
        HealthResponseParser.prettyPrintJson(response.body)
    }
    val fhirSummary = remember(response.body, platform) {
        if (platform == "SATUSEHAT") HealthResponseParser.parseFhirSummary(response.body) else null
    }
    val bpjsSummary = remember(response.body, platform) {
        if (platform == "BPJS") HealthResponseParser.parseBpjsSummary(response.body) else null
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                if (response.decrypted) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "AES+LZ",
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
                else -> response.error ?: response.body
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
            return
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResponseViewMode.entries.forEach { tab ->
                FilterChip(
                    selected = mode == tab,
                    onClick = { mode = tab },
                    label = { Text(tab.label) },
                )
            }
        }

        when (mode) {
            ResponseViewMode.SUMMARY -> {
                when {
                    fhirSummary != null -> FhirSummaryView(fhirSummary)
                    bpjsSummary != null -> BpjsSummaryView(bpjsSummary)
                    else -> CodeBlock(
                        text = prettyText.ifBlank { "(body kosong)" },
                    )
                }
            }
            ResponseViewMode.PRETTY -> CodeBlock(
                text = prettyText.take(12_000).ifBlank { "(body kosong)" },
            )
            ResponseViewMode.RAW -> CodeBlock(
                text = response.body.take(12_000).ifBlank { "(body kosong)" },
            )
        }
    }
}

@Composable
private fun FhirSummaryView(summary: FhirSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (summary.isBundle) "FHIR Bundle · ${summary.total ?: summary.entryCount} entri" else "FHIR ${summary.resourceType}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                FieldList(summary.headlineFields)
            }
        }
        summary.records.forEach { record ->
            SummaryRecordCard(record)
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
            SummaryRecordCard(record)
        }
        if (summary.listCount != null && summary.listCount > summary.records.size) {
            Text(
                text = "Menampilkan ${summary.records.size} dari ${summary.listCount} item. Lihat tab JSON Cantik untuk data lengkap.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryRecordCard(record: SummaryRecord) {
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
private fun CodeBlock(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
