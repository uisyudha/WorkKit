package com.workkit.workbench.feature.compressor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecInfo
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class LoadedVideoSource(
    val uri: Uri,
    val meta: VideoSourceMeta,
    val thumbnail: Bitmap?,
)

data class SavedCompressedVideo(
    val displayPath: String,
    val outputUri: Uri?,
    val sizeBytes: Long,
    val filename: String,
)

object VideoCompressorEngine {

    fun loadSourceMetadata(context: Context, uri: Uri): Result<LoadedVideoSource> = runCatching {
        val resolver = context.contentResolver
        var displayName = "video_source.mp4"
        var sizeBytes = 0L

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

        val retriever = MediaMetadataRetriever()
        var width = 1280
        var height = 720
        var durationSec = 1.0
        var thumb: Bitmap? = null

        try {
            retriever.setDataSource(context, uri)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) {
                width = rawH
                height = rawW
            } else {
                width = rawW
                height = rawH
            }
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 1000L
            durationSec = (durMs / 1000.0).coerceAtLeast(1.0)

            thumb = runCatching {
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                frame?.let { scaleThumbnail(it, maxWidth = 480) }
            }.getOrNull()
        } finally {
            runCatching { retriever.release() }
        }

        LoadedVideoSource(
            uri = uri,
            meta = VideoSourceMeta(
                uriString = uri.toString(),
                name = displayName,
                sizeBytes = sizeBytes,
                width = width.coerceAtLeast(144),
                height = height.coerceAtLeast(144),
                durationSec = durationSec,
            ),
            thumbnail = thumb,
        )
    }

    @OptIn(UnstableApi::class)
    fun createTransformer(
        context: Context,
        codec: CompressorCodec,
        speedMode: CompressorSpeedMode,
        plan: CompressionPlan,
        onCompleted: (ExportResult) -> Unit,
        onError: (ExportException) -> Unit,
    ): Transformer {
        val videoMime = if (codec == CompressorCodec.HEVC) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264

        val videoEncoderSettingsBuilder = VideoEncoderSettings.Builder()
            .setBitrate(plan.videoBitrate)

        if (speedMode == CompressorSpeedMode.QUALITY) {
            videoEncoderSettingsBuilder.setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
        }

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setEnableFallback(true)
            .setRequestedVideoEncoderSettings(videoEncoderSettingsBuilder.build())
            .build()

        return Transformer.Builder(context)
            .setVideoMimeType(videoMime)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    onCompleted(exportResult)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    onError(exportException)
                }
            })
            .build()
    }

    @OptIn(UnstableApi::class)
    fun buildEditedMediaItem(
        srcUri: Uri,
        resolution: CompressorResolution,
        targetDims: TargetDimensions,
    ): EditedMediaItem {
        val videoEffects = mutableListOf<Effect>()
        if (resolution != CompressorResolution.ORIGINAL) {
            videoEffects.add(
                Presentation.createForWidthAndHeight(
                    targetDims.width,
                    targetDims.height,
                    Presentation.LAYOUT_SCALE_TO_FIT,
                )
            )
        }
        return EditedMediaItem.Builder(MediaItem.fromUri(srcUri))
            .setEffects(Effects(emptyList(), videoEffects))
            .build()
    }

    fun saveCompressedToPublicGallery(
        context: Context,
        stagedFile: File,
        displayName: String,
        targetSubDir: String,
        autoRegisterGallery: Boolean,
    ): Result<SavedCompressedVideo> = runCatching {
        val cleanSubDir = targetSubDir.trim().trimStart('/').ifBlank { "Movies/WorkKit" }
        val fileSize = stagedFile.length()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (cleanSubDir.endsWith("/")) cleanSubDir else "$cleanSubDir/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Gagal membuat entri MediaStore untuk $displayName")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(stagedFile).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: throw IllegalStateException("Tidak dapat membuka output MediaStore")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                SavedCompressedVideo(
                    displayPath = "$cleanSubDir/$displayName",
                    outputUri = uri,
                    sizeBytes = fileSize,
                    filename = displayName,
                )
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            val baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            val appSub = cleanSubDir.substringAfter('/', "WorkKit").ifBlank { "WorkKit" }
            val outDir = File(baseDir, appSub).apply { mkdirs() }
            val target = File(outDir, displayName)
            FileInputStream(stagedFile).use { input ->
                FileOutputStream(target).use { out ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            }
            if (autoRegisterGallery) {
                MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("video/mp4"), null)
            }
            SavedCompressedVideo(
                displayPath = target.absolutePath,
                outputUri = Uri.fromFile(target),
                sizeBytes = fileSize,
                filename = displayName,
            )
        }
    }

    private fun scaleThumbnail(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val targetH = (src.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, maxWidth, targetH, true)
        if (scaled !== src) src.recycle()
        return scaled
    }
}
