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
}
