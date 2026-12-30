package com.workkit.workbench.feature.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomShieldHelperTest {

    @Test
    fun isHostExempt_matchesExactAndSubdomain() {
        val exceptions = setOf("example.com", "www.trusted.org")
        assertTrue(DomShieldHelper.isHostExempt("https://example.com/page", exceptions))
        assertTrue(DomShieldHelper.isHostExempt("https://sub.example.com/page", exceptions))
        assertTrue(DomShieldHelper.isHostExempt("https://api.trusted.org", exceptions))
        assertFalse(DomShieldHelper.isHostExempt("https://notexample.com", exceptions))
    }

    @Test
    fun isTurnstileHostOrUrl_detectsCloudflareChallenge() {
        assertTrue(DomShieldHelper.isTurnstileHostOrUrl("https://challenges.cloudflare.com/turnstile/v0/api.js"))
        assertTrue(DomShieldHelper.isTurnstileHostOrUrl("https://site.example/?__cf_chl_tk=abc"))
        assertFalse(DomShieldHelper.isTurnstileHostOrUrl("https://google.com"))
    }

    @Test
    fun extractYouTubeMeta_supportsWatchShortsAndShortLink() {
        val watch = DomShieldHelper.extractYouTubeMeta("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=12")
        assertNotNull(watch)
        assertEquals("dQw4w9WgXcQ", watch!!.videoId)

        val shortUrl = DomShieldHelper.extractYouTubeMeta("https://youtu.be/dQw4w9WgXcQ")
        assertNotNull(shortUrl)
        assertEquals("dQw4w9WgXcQ", shortUrl!!.videoId)

        val shorts = DomShieldHelper.extractYouTubeMeta("https://m.youtube.com/shorts/dQw4w9WgXcQ")
        assertNotNull(shorts)
        assertEquals("dQw4w9WgXcQ", shorts!!.videoId)

        assertNull(DomShieldHelper.extractYouTubeMeta("https://example.com/watch?v=dQw4w9WgXcQ"))
    }
}
