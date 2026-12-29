package com.workkit.workbench.feature.videograb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

data class InspectedMediaInfo(
    val url: String,
    val title: String,
    val sourceType: String, // "youtube" | "social" | "direct"
    val mimeType: String,
    val contentLength: Long,
    val canDirectDownload: Boolean,
    val note: String? = null,
)

/**
 * Pure Kotlin media inspector using OkHttp HEAD probing & YouTube oEmbed metadata.
 *
 * Honest scope: Does NOT fake DRM/YouTube stream extraction. Direct HTTP/HTTPS media
 * links hand off cleanly to WorkManager DownloadManagerController; full `yt-dlp` social
 * extraction requires integrating Chaquopy or an external extraction service.
 */
@Singleton
class VideoGrabInspector @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    suspend fun inspect(rawUrl: String): Result<InspectedMediaInfo> = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        val uri = runCatching { URI(url) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        if (uri == null || (scheme != "http" && scheme != "https")) {
            return@withContext Result.failure(IllegalArgumentException("Masukkan URL http:// atau https:// yang valid."))
        }
        val host = uri.host?.lowercase().orEmpty()

        if (host.contains("youtube.com") || host.contains("youtu.be")) {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val oembedTitle = runCatching {
                val req = Request.Builder()
                    .url("https://www.youtube.com/oembed?url=$encoded&format=json")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    json.parseToJsonElement(body).jsonObject["title"]?.jsonPrimitive?.content
                }
            }.getOrNull() ?: "Video YouTube"

            return@withContext Result.success(
                InspectedMediaInfo(
                    url = url,
                    title = oembedTitle,
                    sourceType = "youtube",
                    mimeType = "text/html",
                    contentLength = 0L,
                    canDirectDownload = false,
                    note = "Metadata YouTube terbaca. Pengunduhan stream YouTube penuh membutuhkan modul extractor yt-dlp/Chaquopy (tidak dibundel di alpha native ini).",
                )
            )
        }

        // Probe direct media URL via HEAD
        runCatching {
            val headReq = Request.Builder().url(url).head().build()
            okHttpClient.newCall(headReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} ${resp.message}")
                }
                val ct = resp.header("Content-Type").orEmpty()
                val len = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                val isDirectMedia = ct.startsWith("video/") || ct.startsWith("audio/") ||
                    url.lowercase().substringBefore('?').let {
                        it.endsWith(".mp4") || it.endsWith(".webm") || it.endsWith(".mp3") || it.endsWith(".m4a") || it.endsWith(".m3u8")
                    }
                InspectedMediaInfo(
                    url = url,
                    title = url.substringBefore('?').substringAfterLast('/').ifBlank { "media_download" },
                    sourceType = if (isDirectMedia) "direct" else "social",
                    mimeType = ct.ifBlank { "application/octet-stream" },
                    contentLength = len,
                    canDirectDownload = isDirectMedia,
                    note = if (!isDirectMedia) "Tautan bukan berkas media langsung; tetap dapat dikirim ke Download Manager." else null,
                )
            }
        }
    }
}
