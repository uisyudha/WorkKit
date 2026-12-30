package com.workkit.workbench.feature.imageconverter

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ImageOutputFormat(
    val label: String,
    val ext: String,
    val mimeType: String,
    val hint: String,
    val isLossless: Boolean = false,
) {
    JPG(
        label = "JPG",
        ext = "jpg",
        mimeType = "image/jpeg",
        hint = "Kompatibilitas universal",
    ),
    PNG(
        label = "PNG",
        ext = "png",
        mimeType = "image/png",
        hint = "Lossless & transparansi",
        isLossless = true,
    ),
    WEBP(
        label = "WEBP",
        ext = "webp",
        mimeType = "image/webp",
        hint = "Ringkas untuk web & chat",
    ),
    PDF(
        label = "PDF",
        ext = "pdf",
        mimeType = "application/pdf",
        hint = "Dokumen siap cetak & kirim",
    ),
}

enum class ImageSaveFolder(val label: String, val rootDir: String) {
    PICTURES("Pictures", "Pictures"),
    DOCUMENTS("Documents", "Documents"),
    DOWNLOAD("Download", "Download"),
}

data class ImageSourceMeta(
    val id: String,
    val uriString: String,
    val name: String,
    val originalFormat: String,
    val mimeType: String,
    val originalSizeBytes: Long,
    val width: Int,
    val height: Int,
)

data class ImageConvertOptions(
    val format: ImageOutputFormat = ImageOutputFormat.JPG,
    val quality: Int = 85,
    val resizeEnabled: Boolean = false,
    val maintainAspectRatio: Boolean = true,
    val maxWidth: Int = 1280,
    val maxHeight: Int = 1280,
    val combinePdf: Boolean = true,
)

data class ImageDimensions(
    val width: Int,
    val height: Int,
)

data class ResolvedSaveTarget(
    val rootDir: String,
    val relativePath: String,
    val displayDir: String,
    val fallbackNote: String? = null,
)

data class ConvertedImageMeta(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val sourceFormat: String,
    val sourceSizeBytes: Long,
    val outputFilename: String,
    val outputFormat: ImageOutputFormat,
    val mimeType: String,
    val outputSizeBytes: Long,
    val width: Int,
    val height: Int,
    val pageCount: Int? = null,
    val stagedPath: String,
    val savedDisplayPath: String? = null,
    val savedUriString: String? = null,
)

object ImageConverterPlanner {

    const val SUB_DIR_NAME = "WorkKit"

    val QUALITY_PRESETS: List<Pair<Int, String>> = listOf(
        100 to "Asli 100%",
        90 to "Tinggi 90%",
        80 to "Ideal 80%",
        65 to "Hemat 65%",
    )

    val WIDTH_PRESETS: List<Int> = listOf(1920, 1280, 800)

    fun extractExtension(filename: String): String {
        val idx = filename.lastIndexOf('.')
        if (idx < 0 || idx + 1 >= filename.length) return ""
        return filename.substring(idx + 1).trim().lowercase()
    }

    fun stripExtension(filename: String): String {
        val idx = filename.lastIndexOf('.')
        if (idx <= 0) return filename
        return filename.substring(0, idx)
    }

    fun sanitizeFilename(name: String): String {
        val cleaned = name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
        return cleaned.ifEmpty { "image_output.bin" }
    }

    fun detectDisplayFormat(filename: String, mimeType: String?): String {
        when (val ext = extractExtension(filename)) {
            "heic", "heif", "heifz", "hif" -> return ext.uppercase()
            "jpeg", "jpg" -> return "JPG"
            "png" -> return "PNG"
            "webp" -> return "WEBP"
            "avif" -> return "AVIF"
            "gif" -> return "GIF"
            "bmp" -> return "BMP"
            "svg" -> return "SVG"
        }

        val mime = (mimeType ?: "").lowercase()
        return when {
            mime.contains("heic") -> "HEIC"
            mime.contains("heif") -> "HEIF"
            mime.contains("jpeg") -> "JPG"
            mime.contains("png") -> "PNG"
            mime.contains("webp") -> "WEBP"
            mime.contains("avif") -> "AVIF"
            mime.contains("gif") -> "GIF"
            mime.contains("bmp") -> "BMP"
            mime.contains("svg") -> "SVG"
            else -> extractExtension(filename).uppercase().ifEmpty { "IMG" }
        }
    }

    fun hasIsoHeifSignature(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val boxType = String(bytes, 4, 4, Charsets.US_ASCII)
        if (boxType != "ftyp") return false
        val brand = String(bytes, 8, 4, Charsets.US_ASCII).lowercase()
        return brand in setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1", "avif", "avis")
    }

    fun isSameImageFormat(sourceFormat: String, targetFormat: ImageOutputFormat): Boolean {
        val src = sourceFormat.lowercase()
        return when (targetFormat) {
            ImageOutputFormat.JPG -> src == "jpg" || src == "jpeg"
            ImageOutputFormat.PNG -> src == "png"
            ImageOutputFormat.WEBP -> src == "webp"
            ImageOutputFormat.PDF -> false
        }
    }

    fun shouldPassthroughOriginal(
        sourceFormat: String,
        options: ImageConvertOptions,
    ): Boolean {
        return !options.resizeEnabled &&
            options.quality >= 100 &&
            isSameImageFormat(sourceFormat, options.format)
    }

    fun computeTargetDimensions(
        origWidth: Int,
        origHeight: Int,
        options: ImageConvertOptions,
    ): ImageDimensions {
        val safeOrigW = max(1, origWidth)
        val safeOrigH = max(1, origHeight)
        if (!options.resizeEnabled) {
            return ImageDimensions(safeOrigW, safeOrigH)
        }
        val safeMaxW = min(8192, max(16, if (options.maxWidth > 0) options.maxWidth else safeOrigW))
        val safeMaxH = min(8192, max(16, if (options.maxHeight > 0) options.maxHeight else safeOrigH))

        return if (options.maintainAspectRatio) {
            if (safeOrigW <= safeMaxW) {
                ImageDimensions(safeOrigW, safeOrigH)
            } else {
                val scale = safeMaxW.toDouble() / safeOrigW.toDouble()
                ImageDimensions(
                    width = max(1, (safeOrigW * scale).roundToInt()),
                    height = max(1, (safeOrigH * scale).roundToInt()),
                )
            }
        } else {
            ImageDimensions(width = safeMaxW, height = safeMaxH)
        }
    }

    fun computeSavingsPercent(sourceBytes: Long, outputBytes: Long): Int {
        if (sourceBytes <= 0L) return 0
        val ratio = 1.0 - (outputBytes.toDouble() / sourceBytes.toDouble())
        return (ratio * 100.0).roundToInt()
    }

    fun buildOutputFilename(
        sourceName: String,
        format: ImageOutputFormat,
        combinedCount: Int? = null,
    ): String {
        val base = if (combinedCount != null && combinedCount > 1 && format == ImageOutputFormat.PDF) {
            "WorkBench_Gabungan_${combinedCount}_Gambar"
        } else {
            stripExtension(sourceName).ifBlank { "image_output" }
        }
        return sanitizeFilename("$base.${format.ext}")
    }

    /**
     * Resolves public MediaStore relative directory so outputs are always saved in user-accessible
     * storage (`Pictures/WorkKit`, `Documents/WorkKit`, `Download/WorkKit`), never `Android/data`.
     * PDFs cannot be stored inside Android's `MediaStore.Images` / `Pictures` collection on API 29+,
     * so they automatically map to `Documents/WorkKit`.
     */
    fun resolvePublicSaveTarget(
        selectedFolder: ImageSaveFolder,
        outputFormat: ImageOutputFormat,
    ): ResolvedSaveTarget {
        if (outputFormat == ImageOutputFormat.PDF && selectedFolder == ImageSaveFolder.PICTURES) {
            val rel = "Documents/$SUB_DIR_NAME/"
            return ResolvedSaveTarget(
                rootDir = "Documents",
                relativePath = rel,
                displayDir = "Documents/$SUB_DIR_NAME",
                fallbackNote = "PDF disimpan ke Documents/$SUB_DIR_NAME agar kompatibel dengan MediaStore.",
            )
        }
        val root = selectedFolder.rootDir
        return ResolvedSaveTarget(
            rootDir = root,
            relativePath = "$root/$SUB_DIR_NAME/",
            displayDir = "$root/$SUB_DIR_NAME",
        )
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1_048_576L -> String.format(java.util.Locale.US, "%.1f KB", bytes / kb)
            else -> String.format(java.util.Locale.US, "%.2f MB", bytes / mb)
        }
    }
}
