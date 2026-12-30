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

    @Test
    fun normalizeExceptionHost_cleansUrlAndRejectsInvalidInput() {
        assertEquals("example.com", AdBlockEngine.normalizeExceptionHost("https://www.Example.com/article?id=1"))
        assertEquals("sub.domain.co.id", AdBlockEngine.normalizeExceptionHost("sub.domain.co.id"))
        assertEquals(null, AdBlockEngine.normalizeExceptionHost("not a host"))
        assertEquals(null, AdBlockEngine.normalizeExceptionHost(""))
    }

    @Test
    fun evaluateNavigationAndPopup_respectPerSiteWhitelistExceptions() {
        val engine = createEngine()
        val whitelist = setOf("trusted-site.org")

        assertEquals(
            NavigationDecision.ALLOW,
            engine.evaluateNavigation(
                targetUrl = "https://doubleclick.net/ad",
                currentPageUrl = "https://www.trusted-site.org/page",
                adShieldEnabled = true,
                isRedirect = false,
                hasUserGesture = false,
                exceptions = whitelist,
            ),
        )
        assertEquals(
            NavigationDecision.BLOCK_EXTERNAL_INTENT,
            engine.evaluateNavigation(
                targetUrl = "shopee://open",
                currentPageUrl = "https://trusted-site.org/page",
                adShieldEnabled = true,
                isRedirect = false,
                hasUserGesture = true,
                exceptions = whitelist,
            ),
        )
        assertFalse(
            engine.shouldBlockPopup(
                targetUrl = "https://popads.net/pop",
                openerUrl = "https://trusted-site.org/home",
                adShieldEnabled = true,
                exceptions = whitelist,
            ),
        )
    }
}
