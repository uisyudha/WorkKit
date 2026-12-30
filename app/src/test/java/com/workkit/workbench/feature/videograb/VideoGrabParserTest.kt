package com.workkit.workbench.feature.videograb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoGrabParserTest {

    @Test
    fun `isValidHttpUrl validates schemes and hosts`() {
        assertTrue(VideoGrabParser.isValidHttpUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(VideoGrabParser.isValidHttpUrl("http://example.com/video.mp4"))
        assertFalse(VideoGrabParser.isValidHttpUrl("ftp://example.com/video.mp4"))
        assertFalse(VideoGrabParser.isValidHttpUrl("not a url"))
        assertFalse(VideoGrabParser.isValidHttpUrl(""))
    }

    @Test
    fun `detectSourceType identifies major platforms and direct media`() {
        assertEquals("youtube", VideoGrabParser.detectSourceType("https://youtu.be/abc123"))
        assertEquals("youtube", VideoGrabParser.detectSourceType("https://example.com", "Youtube"))
        assertEquals("tiktok", VideoGrabParser.detectSourceType("https://www.tiktok.com/@user/video/1"))
        assertEquals("instagram", VideoGrabParser.detectSourceType("https://www.instagram.com/reel/abc/"))
        assertEquals("direct", VideoGrabParser.detectSourceType("https://cdn.example.com/clip.mp4?token=1"))
        assertEquals("hls", VideoGrabParser.detectSourceType("https://cdn.example.com/master.m3u8"))
    }

    @Test
    fun `formatDurationBadge formats minutes and hours cleanly`() {
        assertEquals("", VideoGrabParser.formatDurationBadge(null))
        assertEquals("", VideoGrabParser.formatDurationBadge(0.0))
        assertEquals("3:42", VideoGrabParser.formatDurationBadge(222.0))
        assertEquals("1:04:08", VideoGrabParser.formatDurationBadge(3848.0))
    }

    @Test
    fun `parseInspectJson parses video and audio formats from python extractor`() {
        val sampleJson = """
            {
              "ok": true,
              "title": "Sample Tech Review",
              "author": "Tech Channel",
              "duration": 225,
              "ext": "mp4",
              "contentLength": 15728640,
              "extractor": "Youtube",
              "filename": "Sample_Tech_Review",
              "formats": [
                {
                  "id": "mp4_1080",
                  "mode": "mp4",
                  "label": "1080p FHD",
                  "quality": "1080p",
                  "detail": "MP4 • H.264 • 60fps",
                  "ext": "mp4",
                  "height": 1080,
                  "sizeBytes": 26214400,
                  "sizeEstimated": true,
                  "formatId": "137"
                },
                {
                  "id": "mp4_720",
                  "mode": "mp4",
                  "label": "720p HD",
                  "quality": "720p",
                  "detail": "MP4 • H.264",
                  "ext": "mp4",
                  "height": 720,
                  "sizeBytes": 12582912,
                  "sizeEstimated": false,
                  "formatId": "22"
                },
                {
                  "id": "audio_128",
                  "mode": "mp3",
                  "label": "Audio 128 kbps",
                  "quality": "128",
                  "detail": "M4A • Original",
                  "ext": "m4a",
                  "abr": 128,
                  "sizeBytes": 3670016,
                  "sizeEstimated": false,
                  "formatId": "140"
                }
              ]
            }
        """.trimIndent()

        val result = VideoGrabParser.parseInspectJson(sampleJson, "https://www.youtube.com/watch?v=abc")
        assertTrue(result.isSuccess)
        val info = result.getOrThrow()
        assertEquals("Sample Tech Review", info.title)
        assertEquals("Tech Channel", info.author)
        assertEquals("youtube", info.sourceType)
        assertEquals(2, info.videoFormats.size)
        assertEquals(1, info.audioFormats.size)

        val defaultVideo = VideoGrabParser.pickDefaultOption(info.formats, VideoGrabMode.MP4)
        assertNotNull(defaultVideo)
        assertEquals("mp4_1080", defaultVideo?.id)
        assertEquals("~25.0 MB", VideoGrabParser.formatOptionSize(defaultVideo))

        val defaultAudio = VideoGrabParser.pickDefaultOption(info.formats, VideoGrabMode.AUDIO)
        assertNotNull(defaultAudio)
        assertEquals("m4a", defaultAudio?.ext)
        assertEquals("3.5 MB", VideoGrabParser.formatOptionSize(defaultAudio))
    }

    @Test
    fun `parseInspectJson reports needsWebView on protected failure`() {
        val errJson = """{"ok": false, "needsWebView": true, "error": "HTTP 403 Cloudflare"}"""
        val result = VideoGrabParser.parseInspectJson(errJson, "https://example.com/video")
        assertTrue(result.isFailure)
        val err = result.exceptionOrNull() as? VideoGrabInspectException
        assertNotNull(err)
        assertTrue(err!!.needsWebView)
        assertEquals("HTTP 403 Cloudflare", err.message)
    }

    @Test
    fun `parseDownloadJson handles progressive, dash_pair, and errors`() {
        val dashJson = """
            {
              "ok": true,
              "needsNativeDownload": true,
              "candidate": {
                "type": "dash_pair",
                "formatId": "137",
                "videoUrl": "https://video.example.com/v.mp4",
                "audioUrl": "https://audio.example.com/a.m4a",
                "videoHeaders": {"User-Agent": "WorkKit/2"},
                "audioHeaders": {"User-Agent": "WorkKit/2"},
                "filename": "clip_123.mp4",
                "title": "Clip",
                "mimeType": "video/mp4"
              },
              "alternateCandidates": []
            }
        """.trimIndent()

        val parsed = VideoGrabParser.parseDownloadJson(dashJson)
        assertTrue(parsed is VideoGrabDownloadResponse.NeedsNativeDownload)
        val native = parsed as VideoGrabDownloadResponse.NeedsNativeDownload
        assertEquals("dash_pair", native.candidate.type)
        assertEquals("https://video.example.com/v.mp4", native.candidate.videoUrl)
        assertEquals("WorkKit/2", native.candidate.videoHeaders["User-Agent"])

        val cancelJson = """{"ok": false, "cancelled": true, "error": "Dibatalkan oleh pengguna"}"""
        val cancelled = VideoGrabParser.parseDownloadJson(cancelJson)
        assertTrue(cancelled is VideoGrabDownloadResponse.Error)
        assertTrue((cancelled as VideoGrabDownloadResponse.Error).cancelled)
    }

    @Test
    fun `sanitizeFilename strips illegal filesystem characters`() {
        assertEquals("Video_ Judul_HD", VideoGrabParser.sanitizeFilename("Video: Judul*HD"))
        assertEquals("My_Video_2026", VideoGrabParser.sanitizeFilename("My/Video:2026*?"))
        assertEquals("WorkKit_Media", VideoGrabParser.sanitizeFilename("   ...   "))
    }

    @Test
    fun `audio quality tier, container filtering, and mime inference work accurately`() {
        assertEquals("Tinggi", VideoGrabParser.audioQualityTierLabel(160))
        assertEquals("Tinggi", VideoGrabParser.audioQualityTierLabel(128))
        assertEquals("Standar", VideoGrabParser.audioQualityTierLabel(96))
        assertEquals("Hemat", VideoGrabParser.audioQualityTierLabel(48))

        assertEquals("audio/mp4", VideoGrabParser.inferMimeType("lagu.m4a", VideoGrabMode.AUDIO))
        assertEquals("audio/webm", VideoGrabParser.inferMimeType("lagu.webm", VideoGrabMode.AUDIO))
        assertEquals("audio/ogg", VideoGrabParser.inferMimeType("lagu.opus", VideoGrabMode.AUDIO))
        assertEquals("audio/mpeg", VideoGrabParser.inferMimeType("lagu.mp3", VideoGrabMode.AUDIO))
        assertEquals("video/webm", VideoGrabParser.inferMimeType("clip.webm", VideoGrabMode.MP4))

        val formats = listOf(
            MediaFormatOption("a1", "mp3", "48 kbps • WEBM", "48kbps WEBM", "Audio Hemat • OPUS", "webm", abr = 48),
            MediaFormatOption("a2", "mp3", "160 kbps • WEBM", "160kbps WEBM", "Audio Tinggi • OPUS", "webm", abr = 160),
            MediaFormatOption("a3", "mp3", "128 kbps • M4A", "128kbps M4A", "Audio Tinggi • AAC", "m4a", abr = 128),
        )
        assertEquals(listOf("m4a", "webm"), VideoGrabParser.availableAudioContainers(formats))
        assertEquals(
            listOf("a2", "a3", "a1"),
            VideoGrabParser.filterAudioFormatsByExt(formats, "ALL").map { it.id },
        )
        assertEquals(
            listOf("a3"),
            VideoGrabParser.filterAudioFormatsByExt(formats, "m4a").map { it.id },
        )
        assertEquals(
            listOf("a2", "a1"),
            VideoGrabParser.filterAudioFormatsByExt(formats, "webm").map { it.id },
        )
    }
}
