package com.workkit.workbench.feature.browser

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AdBlockDecisionTest {

    private fun createEngine(): AdBlockEngine {
        val tempDir = Files.createTempDirectory("adblock_test").toFile()
        val ctx = mockk<Context>(relaxed = true)
        every { ctx.filesDir } returns tempDir
        return AdBlockEngine(ctx, OkHttpClient())
    }

    @Test
    fun evaluateNavigation_blocksAdsSubdomainsAndExternalIntents() {
        val engine = createEngine()

        assertEquals(
            NavigationDecision.BLOCK_AD,
            engine.evaluateNavigation("https://pagead2.googlesyndication.com/pagead/js", "https://example.com", true, false, false),
        )
        assertEquals(
            NavigationDecision.BLOCK_EXTERNAL_INTENT,
            engine.evaluateNavigation("shopee://product/123", "https://example.com", true, false, true),
        )
        assertEquals(
            NavigationDecision.ALLOW,
            engine.evaluateNavigation("https://challenges.cloudflare.com/cdn-cgi/challenge", "https://example.com", true, false, false),
        )
        assertEquals(
            NavigationDecision.ALLOW,
            engine.evaluateNavigation("https://doubleclick.net/ad", "https://example.com", false, false, false),
        )
    }

    @Test
    fun shouldBlockPopup_blocksBlankAndAdDomains() {
        val engine = createEngine()

        assertTrue(engine.shouldBlockPopup("about:blank", "https://example.com", true))
        assertTrue(engine.shouldBlockPopup("https://popads.net/pop", "https://example.com", true))
        assertFalse(engine.shouldBlockPopup("https://en.wikipedia.org/wiki/Kotlin", "https://example.com", true))
        assertFalse(engine.shouldBlockPopup("https://popads.net/pop", "https://example.com", false))
    }
}
