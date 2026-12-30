package com.workkit.workbench.feature.health

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.core.content.FileProvider
import java.io.File

data class JsonLineSearchResult(
    val displayText: String,
    val matchCount: Int,
    val totalLines: Int,
)

/**
 * Pure-Kotlin JSON viewer helpers for line search, match counting, syntax highlighting,
 * and exporting JSON responses to `Download/WorkKit/` (plus FileProvider sharing).
 */
object JsonViewerHelper {
    private val TOKEN_REGEX = Regex(
        """("(?:\\.|[^"\\])*")\s*:|("(?:\\.|[^"\\])*")|(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)|\b(true|false|null)\b"""
    )

    fun filterMatchingLines(text: String, query: String): JsonLineSearchResult {
        val lines = text.lines()
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return JsonLineSearchResult(
                displayText = text,
                matchCount = 0,
                totalLines = lines.size,
            )
        }
        val matched = lines.mapIndexedNotNull { idx, line ->
            if (line.contains(trimmedQuery, ignoreCase = true)) {
                "${idx + 1}: $line"
            } else {
                null
            }
        }
        return JsonLineSearchResult(
            displayText = if (matched.isNotEmpty()) matched.joinToString("\n") else "Tidak ada baris yang cocok dengan \"$trimmedQuery\".",
            matchCount = matched.size,
            totalLines = lines.size,
        )
    }

    fun highlightJson(
        text: String,
        isDark: Boolean,
        highlightQuery: String = "",
    ): AnnotatedString {
        val keyColor = if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
        val stringColor = if (isDark) Color(0xFF86EFAC) else Color(0xFF15803D)
        val numberColor = if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309)
        val boolNullColor = if (isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9)
        val matchBg = if (isDark) Color(0xFF78350F) else Color(0xFFFEF08A)

        return buildAnnotatedString {
            append(text)
            TOKEN_REGEX.findAll(text).forEach { match ->
                val keyGroup = match.groups[1]
                val strGroup = match.groups[2]
                val numGroup = match.groups[3]
                val boolGroup = match.groups[4]
                when {
                    keyGroup != null -> addStyle(SpanStyle(color = keyColor), keyGroup.range.first, keyGroup.range.last + 1)
                    strGroup != null -> addStyle(SpanStyle(color = stringColor), strGroup.range.first, strGroup.range.last + 1)
                    numGroup != null -> addStyle(SpanStyle(color = numberColor), numGroup.range.first, numGroup.range.last + 1)
                    boolGroup != null -> addStyle(SpanStyle(color = boolNullColor), boolGroup.range.first, boolGroup.range.last + 1)
                }
            }

            val q = highlightQuery.trim()
            if (q.isNotEmpty()) {
                var fromIndex = 0
                while (fromIndex < text.length) {
                    val found = text.indexOf(q, startIndex = fromIndex, ignoreCase = true)
                    if (found < 0) break
                    addStyle(SpanStyle(background = matchBg), found, found + q.length)
                    fromIndex = found + q.length
                }
            }
        }
    }

    fun exportJsonToDownloads(
        context: Context,
        filename: String,
        content: String,
    ): Result<String> = runCatching {
        val safeName = filename.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
            if (it.endsWith(".json", ignoreCase = true)) it else "$it.json"
        }
        val bytes = content.toByteArray(Charsets.UTF_8)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/WorkKit")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Gagal membuat berkas di Download/WorkKit")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("Gagal menulis isi berkas JSON")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Download/WorkKit/$safeName"
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "WorkKit",
            ).apply { mkdirs() }
            val outFile = File(dir, safeName)
            outFile.writeBytes(bytes)
            outFile.absolutePath
        }
    }

    fun shareJsonFile(
        context: Context,
        filename: String,
        content: String,
    ): Result<Unit> = runCatching {
        val safeName = filename.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
            if (it.endsWith(".json", ignoreCase = true)) it else "$it.json"
        }
        val shareDir = File(context.cacheDir, "shared_json").apply { mkdirs() }
        val file = File(shareDir, safeName)
        file.writeText(content, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Bagikan JSON"))
    }
}
