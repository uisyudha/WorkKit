package com.workkit.workbench.feature.imageconverter

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import kotlin.math.max

data class LoadedImageSource(
    val meta: ImageSourceMeta,
    val uri: Uri,
    val thumbnail: Bitmap?,
)

data class ConvertedImageItem(
    val meta: ConvertedImageMeta,
    val thumbnail: Bitmap?,
)

data class SavedPublicFile(
    val displayPath: String,
    val outputUri: Uri,
    val fallbackNote: String? = null,
)

object ImageConverterEngine {

    private const val STAGING_DIR_NAME = "image_converter_out"
    private const val HEIFZ_CACHE_DIR_NAME = "image_converter_heifz"

    private fun getStagingDir(context: Context): File {
        return File(context.cacheDir, STAGING_DIR_NAME).apply { mkdirs() }
    }

    private fun getHeifzCacheDir(context: Context): File {
        return File(context.cacheDir, HEIFZ_CACHE_DIR_NAME).apply { mkdirs() }
    }

    fun clearStagingCache(context: Context) {
        runCatching { getStagingDir(context).deleteRecursively() }
    }

    fun clearAllCache(context: Context) {
        runCatching { getStagingDir(context).deleteRecursively() }
        runCatching { getHeifzCacheDir(context).deleteRecursively() }
    }

    fun loadImageSource(context: Context, uri: Uri): Result<LoadedImageSource> = runCatching {
        val resolver = context.contentResolver
        var displayName = "image_${UUID.randomUUID().toString().take(5)}.img"
        var sizeBytes = 0L
        val mimeType = resolver.getType(uri) ?: ""

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }
        if (sizeBytes <= 0L) {
            runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length > 0L) sizeBytes = afd.length
                }
            }
        }

        val decodeFile = unwrapHeifzToTempFileIfNeeded(context, uri, displayName)
        val dims: ImageDimensions
        val thumb: Bitmap?
        try {
            dims = readImageDimensions(context, uri, decodeFile)
            thumb = decodeThumbnail(context, uri, decodeFile, maxDim = 220)
        } finally {
            deleteTempIfOwned(context, decodeFile)
        }
        val originalFormat = ImageConverterPlanner.detectDisplayFormat(displayName, mimeType)

        LoadedImageSource(
            meta = ImageSourceMeta(
                id = "img_${UUID.randomUUID().toString().take(8)}",
                uriString = uri.toString(),
                name = displayName,
                originalFormat = originalFormat,
                mimeType = mimeType,
                originalSizeBytes = sizeBytes,
                width = dims.width,
                height = dims.height,
            ),
            uri = uri,
            thumbnail = thumb,
        )
    }

    fun convertBatch(
        context: Context,
        sources: List<LoadedImageSource>,
        options: ImageConvertOptions,
        onProgress: (pct: Int, statusText: String) -> Unit,
    ): Result<List<ConvertedImageItem>> = runCatching {
        if (sources.isEmpty()) return@runCatching emptyList()
        val stagingDir = getStagingDir(context)
        val quality = options.quality.coerceIn(10, 100)
        val results = mutableListOf<ConvertedImageItem>()

        if (options.format == ImageOutputFormat.PDF && options.combinePdf && sources.size > 1) {
            val outName = ImageConverterPlanner.buildOutputFilename(
                sourceName = sources.first().meta.name,
                format = ImageOutputFormat.PDF,
                combinedCount = sources.size,
            )
            val outFile = File(stagingDir, "${System.currentTimeMillis()}_$outName")
            var totalSrcBytes = 0L
            var firstDims = ImageDimensions(sources.first().meta.width, sources.first().meta.height)

            val pdf = PdfDocument()
            try {
                sources.forEachIndexed { idx, src ->
                    totalSrcBytes += src.meta.originalSizeBytes
                    val pct = (((idx + 0.2) / sources.size) * 90.0).toInt().coerceIn(5, 92)
                    onProgress(pct, "Menyusun halaman PDF ${idx + 1} dari ${sources.size}...")

                    val decodeFile = unwrapHeifzToTempFileIfNeeded(context, src.uri, src.meta.name)
                    try {
                        val rawBmp = decodeFullBitmap(context, src.uri, decodeFile)
                        val targetDims = ImageConverterPlanner.computeTargetDimensions(rawBmp.width, rawBmp.height, options)
                        if (idx == 0) firstDims = targetDims
                        val prepared = prepareBitmapForPdf(rawBmp, targetDims, quality)
                        if (prepared !== rawBmp) rawBmp.recycle()

                        val pageInfo = PdfDocument.PageInfo.Builder(targetDims.width, targetDims.height, idx + 1).create()
                        val page = pdf.startPage(pageInfo)
                        page.canvas.drawColor(Color.WHITE)
                        page.canvas.drawBitmap(prepared, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                        pdf.finishPage(page)
                        prepared.recycle()
                    } finally {
                        deleteTempIfOwned(context, decodeFile)
                    }

                    onProgress((((idx + 1.0) / sources.size) * 92.0).toInt().coerceIn(10, 95), "Halaman ${idx + 1}/${sources.size} selesai")
                }

                FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
            } finally {
                pdf.close()
            }

            onProgress(100, "Konversi PDF gabungan selesai")
            results.add(
                ConvertedImageItem(
                    meta = ConvertedImageMeta(
                        id = "out_${UUID.randomUUID().toString().take(8)}",
                        sourceId = sources.first().meta.id,
                        sourceName = "${sources.size} gambar digabung",
                        sourceFormat = "BATCH",
                        sourceSizeBytes = totalSrcBytes,
                        outputFilename = outName,
                        outputFormat = ImageOutputFormat.PDF,
                        mimeType = ImageOutputFormat.PDF.mimeType,
                        outputSizeBytes = outFile.length(),
                        width = firstDims.width,
                        height = firstDims.height,
                        pageCount = sources.size,
                        stagedPath = outFile.absolutePath,
                    ),
                    thumbnail = sources.first().thumbnail,
                )
            )
            return@runCatching results
        }

        sources.forEachIndexed { idx, src ->
            val startPct = ((idx.toDouble() / sources.size) * 100.0).toInt().coerceIn(0, 95)
            onProgress(startPct, "Mengonversi ${idx + 1} / ${sources.size}: ${src.meta.name}")

            val outName = ImageConverterPlanner.buildOutputFilename(src.meta.name, options.format)
            val outFile = File(stagingDir, "${System.currentTimeMillis()}_${idx}_$outName")
            val passthrough = ImageConverterPlanner.shouldPassthroughOriginal(src.meta.originalFormat, options)

            var outDims = ImageDimensions(src.meta.width, src.meta.height)
            var outThumb: Bitmap? = src.thumbnail

            if (passthrough) {
                context.contentResolver.openInputStream(src.uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                } ?: throw IllegalStateException("Tidak dapat menyalin berkas asli ${src.meta.name}")
            } else {
                val decodeFile = unwrapHeifzToTempFileIfNeeded(context, src.uri, src.meta.name)
                try {
                    val rawBmp = decodeFullBitmap(context, src.uri, decodeFile)
                    outDims = ImageConverterPlanner.computeTargetDimensions(rawBmp.width, rawBmp.height, options)

                    if (options.format == ImageOutputFormat.PDF) {
                        val prepared = prepareBitmapForPdf(rawBmp, outDims, quality)
                        if (prepared !== rawBmp) rawBmp.recycle()
                        val pdf = PdfDocument()
                        try {
                            val pageInfo = PdfDocument.PageInfo.Builder(outDims.width, outDims.height, 1).create()
                            val page = pdf.startPage(pageInfo)
                            page.canvas.drawColor(Color.WHITE)
                            page.canvas.drawBitmap(prepared, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                            pdf.finishPage(page)
                            FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
                        } finally {
                            pdf.close()
                            prepared.recycle()
                        }
                    } else {
                        val needsOpaque = options.format == ImageOutputFormat.JPG
                        val rendered = renderBitmapToSize(rawBmp, outDims, needsOpaque)
                        if (rendered !== rawBmp) rawBmp.recycle()

                        val compressFmt = resolveCompressFormat(options.format, quality)
                        FileOutputStream(outFile).use { fos ->
                            val ok = rendered.compress(compressFmt, quality, fos)
                            if (!ok) {
                                throw IllegalStateException("Gagal mengenkode ke ${options.format.label}")
                            }
                        }
                        outThumb = scaleBitmapDown(rendered, maxDim = 220, recycleSource = false)
                        rendered.recycle()
                    }
                } finally {
                    deleteTempIfOwned(context, decodeFile)
                }
            }

            results.add(
                ConvertedImageItem(
                    meta = ConvertedImageMeta(
                        id = "out_${UUID.randomUUID().toString().take(8)}",
                        sourceId = src.meta.id,
                        sourceName = src.meta.name,
                        sourceFormat = src.meta.originalFormat,
                        sourceSizeBytes = src.meta.originalSizeBytes,
                        outputFilename = outName,
                        outputFormat = options.format,
                        mimeType = options.format.mimeType,
                        outputSizeBytes = outFile.length(),
                        width = outDims.width,
                        height = outDims.height,
                        pageCount = if (options.format == ImageOutputFormat.PDF) 1 else null,
                        stagedPath = outFile.absolutePath,
                    ),
                    thumbnail = outThumb,
                )
            )
            onProgress((((idx + 1.0) / sources.size) * 100.0).toInt().coerceIn(5, 100), "Selesai ${idx + 1} / ${sources.size}")
        }

        results
    }

    /**
     * Saves a staged converted file into user-accessible public storage via MediaStore (API 29+)
     * or public shared directory + MediaScanner (API < 29). Never saves into `Android/data`.
     */
    fun saveToPublicStorage(
        context: Context,
        item: ConvertedImageMeta,
        selectedFolder: ImageSaveFolder,
        autoRegisterGallery: Boolean,
    ): Result<SavedPublicFile> = runCatching {
        val stagedFile = File(item.stagedPath)
        require(stagedFile.exists() && stagedFile.length() > 0L) {
            "Berkas hasil sementara tidak ditemukan. Silakan konversi ulang."
        }
        val target = ImageConverterPlanner.resolvePublicSaveTarget(selectedFolder, item.outputFormat)
        val safeName = ImageConverterPlanner.sanitizeFilename(item.outputFilename)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = when {
                target.rootDir == "Download" -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                target.rootDir == "Pictures" && item.outputFormat != ImageOutputFormat.PDF ->
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                else -> MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, target.relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Gagal membuat entri penyimpanan publik untuk $safeName")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(stagedFile).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: throw IllegalStateException("Tidak dapat menulis ke penyimpanan publik.")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                SavedPublicFile(
                    displayPath = "${target.displayDir}/$safeName",
                    outputUri = uri,
                    fallbackNote = target.fallbackNote,
                )
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            val envDir = when (target.rootDir) {
                "Download" -> Environment.DIRECTORY_DOWNLOADS
                "Pictures" -> Environment.DIRECTORY_PICTURES
                else -> Environment.DIRECTORY_DOCUMENTS
            }
            val outDir = File(
                Environment.getExternalStoragePublicDirectory(envDir),
                ImageConverterPlanner.SUB_DIR_NAME,
            ).apply { mkdirs() }
            val dest = ensureUniqueFile(outDir, safeName)
            FileInputStream(stagedFile).use { input ->
                FileOutputStream(dest).use { out ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            }
            if (autoRegisterGallery) {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(dest.absolutePath),
                    arrayOf(item.mimeType),
                    null,
                )
            }
            val shareUri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
            }.getOrElse { Uri.fromFile(dest) }
            SavedPublicFile(
                displayPath = "${target.displayDir}/${dest.name}",
                outputUri = shareUri,
                fallbackNote = target.fallbackNote,
            )
        }
    }

    fun buildShareIntent(context: Context, item: ConvertedImageMeta): Intent {
        val shareUri: Uri = item.savedUriString
            ?.takeIf { it.isNotBlank() }
            ?.let { Uri.parse(it) }
            ?: run {
                val staged = File(item.stagedPath)
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    staged,
                )
            }
        return Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_TITLE, item.outputFilename)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun ensureUniqueFile(dir: File, filename: String): File {
        var candidate = File(dir, filename)
        if (!candidate.exists()) return candidate
        val stem = ImageConverterPlanner.stripExtension(filename)
        val ext = ImageConverterPlanner.extractExtension(filename)
        var counter = 1
        while (candidate.exists()) {
            val suffix = if (ext.isNotEmpty()) ".$ext" else ""
            candidate = File(dir, "${stem}_$counter$suffix")
            counter++
        }
        return candidate
    }

    private fun resolveCompressFormat(format: ImageOutputFormat, quality: Int): Bitmap.CompressFormat {
        return when (format) {
            ImageOutputFormat.PNG -> Bitmap.CompressFormat.PNG
            ImageOutputFormat.WEBP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (quality >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }
            else -> Bitmap.CompressFormat.JPEG
        }
    }

    /**
     * Unwraps GZIP- or ZIP-packaged `.heifz` files into a temporary file inside cacheDir so
     * Android's `ImageDecoder` / `BitmapFactory` can decode the inner HEIF/HEIC/image stream.
     * Returns null when the original Uri should be decoded directly.
     */
    private fun unwrapHeifzToTempFileIfNeeded(
        context: Context,
        uri: Uri,
        displayName: String,
    ): File? {
        val ext = ImageConverterPlanner.extractExtension(displayName)
        val head = ByteArray(16)
        val readCount = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.read(head) } ?: 0
        }.getOrDefault(0)
        if (readCount < 4) return null

        val trimmedHead = if (readCount == head.size) head else head.copyOf(readCount)
        if (ImageConverterPlanner.hasIsoHeifSignature(trimmedHead)) {
            return null
        }

        // GZIP-wrapped HEIFZ (1F 8B)
        if ((trimmedHead[0].toInt() and 0xFF) == 0x1F && (trimmedHead[1].toInt() and 0xFF) == 0x8B) {
            val temp = File(getHeifzCacheDir(context), "gz_${UUID.randomUUID().toString().take(8)}.heic")
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    GZIPInputStream(raw).use { gz ->
                        FileOutputStream(temp).use { out -> gz.copyTo(out, bufferSize = 32 * 1024) }
                    }
                }
                if (temp.length() > 0L) return temp
            }
            runCatching { temp.delete() }
            return null
        }

        // ZIP-wrapped HEIFZ (50 4B 03 04)
        if ((trimmedHead[0].toInt() and 0xFF) == 0x50 &&
            (trimmedHead[1].toInt() and 0xFF) == 0x4B &&
            (trimmedHead[2].toInt() and 0xFF) == 0x03 &&
            (trimmedHead[3].toInt() and 0xFF) == 0x04
        ) {
            val temp = File(getHeifzCacheDir(context), "zip_${UUID.randomUUID().toString().take(8)}.heic")
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    ZipInputStream(raw).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val nameLower = entry.name.lowercase()
                            val matchesImage = !entry.isDirectory &&
                                Regex("""\.(heic|heif|hif|avif|jpg|jpeg|png|webp)$""").containsMatchIn(nameLower)
                            if (matchesImage) {
                                FileOutputStream(temp).use { out -> zis.copyTo(out, bufferSize = 32 * 1024) }
                                if (temp.length() > 0L) return temp
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            }
            runCatching { temp.delete() }
            return null
        }

        if (ext == "heifz") {
            // Try decoding directly as raw stream
            return null
        }
        return null
    }

    private fun deleteTempIfOwned(context: Context, file: File?) {
        if (file == null) return
        val cacheRoot = getHeifzCacheDir(context).absolutePath
        if (file.absolutePath.startsWith(cacheRoot)) {
            runCatching { file.delete() }
        }
    }

    private fun readImageDimensions(context: Context, uri: Uri, unwrappedFile: File?): ImageDimensions {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            var w = 0
            var h = 0
            val src = if (unwrappedFile != null) {
                ImageDecoder.createSource(unwrappedFile)
            } else {
                ImageDecoder.createSource(context.contentResolver, uri)
            }
            ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                w = info.size.width
                h = info.size.height
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(max(1, info.size.width.coerceAtMost(32)), max(1, info.size.height.coerceAtMost(32)))
            }.recycle()
            if (w > 0 && h > 0) return ImageDimensions(w, h)
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (unwrappedFile != null) {
            BitmapFactory.decodeFile(unwrappedFile.absolutePath, opts)
        } else {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }
        return ImageDimensions(max(1, opts.outWidth), max(1, opts.outHeight))
    }

    private fun decodeThumbnail(context: Context, uri: Uri, unwrappedFile: File?, maxDim: Int): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = if (unwrappedFile != null) {
                    ImageDecoder.createSource(unwrappedFile)
                } else {
                    ImageDecoder.createSource(context.contentResolver, uri)
                }
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxSide = max(info.size.width, info.size.height)
                    if (maxSide > maxDim) {
                        val scale = maxDim.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            max(1, (info.size.width * scale).toInt()),
                            max(1, (info.size.height * scale).toInt()),
                        )
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                if (unwrappedFile != null) {
                    BitmapFactory.decodeFile(unwrappedFile.absolutePath, bounds)
                } else {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                }
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = if (unwrappedFile != null) {
                    BitmapFactory.decodeFile(unwrappedFile.absolutePath, opts)
                } else {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                }
                raw?.let { scaleBitmapDown(it, maxDim, recycleSource = true) }
            }
        }.getOrNull()
    }

    private fun decodeFullBitmap(context: Context, uri: Uri, unwrappedFile: File?): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = if (unwrappedFile != null) {
                ImageDecoder.createSource(unwrappedFile)
            } else {
                ImageDecoder.createSource(context.contentResolver, uri)
            }
            ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
            }
        } else {
            val bmp = if (unwrappedFile != null) {
                BitmapFactory.decodeFile(unwrappedFile.absolutePath)
            } else {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
            bmp ?: throw IllegalStateException("Tidak dapat mendekode gambar.")
        }
    }

    private fun renderBitmapToSize(
        source: Bitmap,
        dims: ImageDimensions,
        opaqueWhiteBackground: Boolean,
    ): Bitmap {
        if (!opaqueWhiteBackground && source.width == dims.width && source.height == dims.height && source.config == Bitmap.Config.ARGB_8888) {
            return source
        }
        val out = Bitmap.createBitmap(dims.width, dims.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (opaqueWhiteBackground) {
            canvas.drawColor(Color.WHITE)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, null, Rect(0, 0, dims.width, dims.height), paint)
        return out
    }

    private fun prepareBitmapForPdf(source: Bitmap, dims: ImageDimensions, quality: Int): Bitmap {
        val flattened = renderBitmapToSize(source, dims, opaqueWhiteBackground = true)
        if (quality >= 100) return flattened
        val baos = ByteArrayOutputStream()
        val ok = flattened.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 99), baos)
        if (!ok) return flattened
        val compressedBytes = baos.toByteArray()
        val decoded = BitmapFactory.decodeByteArray(compressedBytes, 0, compressedBytes.size)
        return if (decoded != null) {
            if (flattened !== source) flattened.recycle()
            decoded
        } else {
            flattened
        }
    }

    private fun scaleBitmapDown(src: Bitmap, maxDim: Int, recycleSource: Boolean): Bitmap {
        val maxSide = max(src.width, src.height)
        if (maxSide <= maxDim) return src
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val w = max(1, (src.width * ratio).toInt())
        val h = max(1, (src.height * ratio).toInt())
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        if (recycleSource && scaled !== src) src.recycle()
        return scaled
    }
}
