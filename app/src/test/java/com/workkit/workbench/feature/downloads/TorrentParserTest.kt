package com.workkit.workbench.feature.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentParserTest {

    @Test
    fun parseMagnet_extractsHashNameTrackersAndWebSeeds() {
        val magnet =
            "magnet:?xt=urn:btih:0123456789ABCDEF0123456789ABCDEF01234567" +
                "&dn=Sample+Video.mp4" +
                "&tr=udp%3A%2F%2Ftracker.example.com%3A6969" +
                "&ws=https%3A%2F%2Fcdn.example.com%2Ffile.mp4"

        assertTrue(TorrentParser.isMagnetUri(magnet))
        val parsed = TorrentParser.parseMagnet(magnet)
        assertNotNull(parsed)
        assertEquals("0123456789abcdef0123456789abcdef01234567", parsed!!.infoHash)
        assertEquals("Sample Video.mp4", parsed.displayName)
        assertEquals(listOf("udp://tracker.example.com:6969"), parsed.trackers)
        assertEquals(listOf("https://cdn.example.com/file.mp4"), parsed.webSeeds)
    }

    @Test
    fun parseMagnet_rejectsInvalidUri() {
        assertFalse(TorrentParser.isMagnetUri("https://example.com/file.mp4"))
        assertNull(TorrentParser.parseMagnet("magnet:?dn=NoHash"))
        assertNull(TorrentParser.parseMagnet("not-a-magnet"))
    }

    @Test
    fun isDirectHttpUrl_validatesSchemes() {
        assertTrue(TorrentParser.isDirectHttpUrl("https://example.com/video.mp4"))
        assertTrue(TorrentParser.isDirectHttpUrl("http://example.com/file.bin"))
        assertFalse(TorrentParser.isDirectHttpUrl("ftp://example.com/file.bin"))
        assertFalse(TorrentParser.isDirectHttpUrl("magnet:?xt=urn:btih:abc"))
    }

    @Test
    fun parseTorrentBytes_singleFileExtractsMetadataAndSha1Hash() {
        val infoDict = linkedMapOf<String, Any>(
            "length" to 4096L,
            "name" to "ubuntu-sample.iso",
            "piece length" to 16384L,
            "pieces" to ByteArray(20) { 0x11 },
        )
        val root = linkedMapOf<String, Any>(
            "announce" to "https://tracker.one/announce",
            "announce-list" to listOf(
                listOf("https://tracker.one/announce", "udp://tracker.two:6969")
            ),
            "url-list" to listOf("https://mirror.example.com/ubuntu-sample.iso"),
            "info" to infoDict,
        )
        val bytes = TorrentParser.bencodeEncode(root)
        val infoBytes = TorrentParser.bencodeEncode(infoDict)
        val expectedHash = java.security.MessageDigest.getInstance("SHA-1")
            .digest(infoBytes)
            .joinToString("") { "%02x".format(it) }

        val parsed = TorrentParser.parseTorrentBytes(bytes, "fallback.torrent")
        assertNotNull(parsed)
        assertEquals(expectedHash, parsed!!.infoHash)
        assertEquals("ubuntu-sample.iso", parsed.name)
        assertEquals(4096L, parsed.totalBytes)
        assertEquals(16384L, parsed.pieceLength)
        assertEquals(1, parsed.files.size)
        assertEquals(listOf("https://tracker.one/announce", "udp://tracker.two:6969"), parsed.trackers)
        assertEquals(listOf("https://mirror.example.com/ubuntu-sample.iso"), parsed.webSeeds)
    }

    @Test
    fun parseTorrentBytes_multiFileSumsTotalSize() {
        val infoDict = linkedMapOf<String, Any>(
            "name" to "bundle",
            "piece length" to 32768L,
            "pieces" to ByteArray(20) { 0x22 },
            "files" to listOf(
                linkedMapOf("length" to 1000L, "path" to listOf("docs", "readme.txt")),
                linkedMapOf("length" to 2500L, "path" to listOf("video.mp4")),
            ),
        )
        val bytes = TorrentParser.bencodeEncode(linkedMapOf("info" to infoDict))
        val parsed = TorrentParser.parseTorrentBytes(bytes)
        assertNotNull(parsed)
        assertEquals("bundle", parsed!!.name)
        assertEquals(3500L, parsed.totalBytes)
        assertEquals(2, parsed.files.size)
        assertEquals("docs/readme.txt", parsed.files[0].path)
        assertEquals("video.mp4", parsed.files[1].path)
    }

    @Test
    fun parseTorrentBytes_rejectsCorruptInput() {
        assertNull(TorrentParser.parseTorrentBytes(ByteArray(0)))
        assertNull(TorrentParser.parseTorrentBytes("not bencode".toByteArray()))
        assertNull(TorrentParser.parseTorrentBytes("d3:fooi1ee".toByteArray()))
    }
}
