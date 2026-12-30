package com.workkit.workbench.feature.editor

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecInfo
import android.media.MediaMetadataRetriever
import android.net.Uri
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
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.util.UUID

data class LoadedEditorClip(
    val meta: EditorClipMeta,
    val uri: Uri,
    val initialThumb: Bitmap?,
)

object VideoEditorEngine {

    fun loadClipMetadata(context: Context, uri: Uri): Result<LoadedEditorClip> = runCatching {
        val resolver = context.contentResolver
        var displayName = "clip_${UUID.randomUUID().toString().take(4)}.mp4"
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
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) {
                width = rawH
                height = rawW
            } else {
                width = rawW
                height = rawH
            }
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 1000L
            durationSec = (durMs / 1000.0).coerceAtLeast(0.5)

            thumb = runCatching {
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                frame?.let { scaleBitmap(it, maxWidth = 220) }
            }.getOrNull()
        } finally {
            runCatching { retriever.release() }
        }

        val uid = "clip_${UUID.randomUUID().toString().take(8)}"
        LoadedEditorClip(
            meta = EditorClipMeta(
                uid = uid,
                uriString = uri.toString(),
                name = displayName,
                sizeBytes = sizeBytes,
                width = width.coerceAtLeast(144),
                height = height.coerceAtLeast(144),
                durationSec = durationSec,
                startSec = 0.0,
                endSec = durationSec,
            ),
            uri = uri,
            initialThumb = thumb,
        )
    }

    fun extractFilmstripFrames(
        context: Context,
        uri: Uri,
        startSec: Double,
        endSec: Double,
        count: Int = 10,
    ): List<Bitmap> {
        val safeCount = count.coerceIn(3, 12)
        val span = (endSec - startSec).coerceAtLeast(0.1)
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Bitmap>()
        return try {
            retriever.setDataSource(context, uri)
            for (i in 0 until safeCount) {
                val ratio = if (safeCount == 1) 0.0 else i.toDouble() / (safeCount - 1).toDouble()
                val timeUs = ((startSec + span * ratio) * 1_000_000.0).toLong().coerceAtLeast(0L)
                val bmp = runCatching {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull()
                if (bmp != null) {
                    frames.add(scaleBitmap(bmp, maxWidth = 140))
                }
            }
            frames
        } catch (_: Throwable) {
            frames
        } finally {
            runCatching { retriever.release() }
        }
    }

    @OptIn(UnstableApi::class)
    fun buildComposition(
        clips: List<EditorClipMeta>,
        resolution: EditorResolution,
        targetDims: EditorDimensions,
        speedMode: EditorSpeedMode,
    ): Composition {
        val shouldApplyScale = resolution != EditorResolution.ORIGINAL || speedMode != EditorSpeedMode.COPY
        val videoEffects = mutableListOf<Effect>()
        if (shouldApplyScale && resolution != EditorResolution.ORIGINAL) {
            videoEffects.add(
                Presentation.createForWidthAndHeight(
                    targetDims.width,
                    targetDims.height,
                    Presentation.LAYOUT_SCALE_TO_FIT,
                )
            )
        }

        val items = clips.map { clip ->
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(clip.uriString))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs((clip.startSec * 1000.0).toLong().coerceAtLeast(0L))
                        .setEndPositionMs((clip.endSec * 1000.0).toLong().coerceAtLeast(200L))
                        .build()
                )
                .build()
            EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
        }

        return Composition.Builder(EditedMediaItemSequence(items)).build()
    }

    @OptIn(UnstableApi::class)
    fun createTransformer(
        context: Context,
        codec: EditorCodec,
        speedMode: EditorSpeedMode,
        bitrateMode: EditorBitrateMode,
        plan: EditorExportPlan,
        onCompleted: (ExportResult) -> Unit,
        onError: (ExportException) -> Unit,
    ): Transformer {
        val builder = Transformer.Builder(context)

        if (speedMode != EditorSpeedMode.COPY) {
            val videoMime = if (codec == EditorCodec.HEVC) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
            val encSettingsBuilder = VideoEncoderSettings.Builder()
                .setBitrate(plan.videoBitrate)
            if (speedMode == EditorSpeedMode.QUALITY || bitrateMode == EditorBitrateMode.CUSTOM_BITRATE) {
                encSettingsBuilder.setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }
            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setEnableFallback(true)
                .setRequestedVideoEncoderSettings(encSettingsBuilder.build())
                .build()

            builder
                .setVideoMimeType(videoMime)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
        }

        return builder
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

    private fun scaleBitmap(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val targetH = (src.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, maxWidth, targetH, true)
        if (scaled !== src) src.recycle()
        return scaled
    }
}
