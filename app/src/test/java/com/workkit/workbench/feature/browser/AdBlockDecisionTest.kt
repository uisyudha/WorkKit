package com.workkit.workbench.feature.browser

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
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

    @Test
    fun parseRemoteRuleSets_ignoresPathAndModifierRulesAndProtectsRootDomains() {
        val engine = createEngine()
        val raw = """
            ! EasyList / AdGuard sample
            ||google.com/pagead/
            ||google.com/recaptcha/api.js
            ||google.com^${'$'}third-party,script
            ||youtube.com/api/stats/ads
            ||youtube.com^${'$'}domain=example.com
            ||google.com^
            ||pure-adserver.example^
            ||allowed-tracker.example^
            @@||allowed-tracker.example^
            0.0.0.0 host-ad.example
            127.0.0.1 host-tracker.example # comment
            0.0.0.0 localhost
            ||*.wildcard.example^
            ||example.com##.ad-box
        """.trimIndent()

        val (blocked, allowed) = engine.parseRemoteRuleSets(raw)
        val effective = blocked - allowed

        assertFalse("google.com" in effective)
        assertFalse("youtube.com" in effective)
        assertFalse("allowed-tracker.example" in effective)
        assertFalse("localhost" in effective)
        assertFalse("example.com" in effective)
        assertTrue("pure-adserver.example" in effective)
        assertTrue("host-ad.example" in effective)
        assertTrue("host-tracker.example" in effective)
        assertTrue("allowed-tracker.example" in allowed)
    }

    @Test
    fun ensureInitialized_deletesLegacyPoisonedCacheAndAllowsGoogle() = runBlocking {
        val tempDir = Files.createTempDirectory("adblock_legacy_test").toFile()
        val adblockDir = File(tempDir, "adblock").apply { mkdirs() }
        val legacyFile = File(adblockDir, "blocked_domains.txt").apply {
            writeText("google.com\nyoutube.com\ndoubleclick.net\n")
        }
        val ctx = mockk<Context>(relaxed = true)
        every { ctx.filesDir } returns tempDir

        val engine = AdBlockEngine(ctx, OkHttpClient())
        engine.ensureInitialized()

        assertFalse(legacyFile.exists())
        assertEquals(
            NavigationDecision.ALLOW,
            engine.evaluateNavigation("https://www.google.com/search?q=workbench", null, true, false, true),
        )
        assertEquals(
            NavigationDecision.ALLOW,
            engine.evaluateNavigation("https://m.youtube.com/watch?v=dQw4w9WgXcQ", null, true, false, true),
        )
        assertEquals(
            NavigationDecision.BLOCK_AD,
            engine.evaluateNavigation("https://doubleclick.net/ad", "https://example.com", true, false, false),
        )
    }

    @Test
    fun shouldBlockPopupAndRedirects_blocksShopeeAffiliateHijacksButAllowsDirectVisit() {
        val engine = createEngine()

        assertTrue(engine.shouldBlockPopup("https://s.shopee.co.id/abc123", "https://streaming.example", true))
        assertTrue(engine.shouldBlockPopup("https://shopee.co.id/promo", "https://streaming.example", true))
        assertTrue(engine.shouldBlockPopup("https://shope.ee/xyz", "https://streaming.example", true))
        assertTrue(engine.shouldCloseHijackedPopup("intent://home#Intent;scheme=shopeeid;package=com.shopee.id;end", "https://streaming.example", true))
        assertTrue(engine.shouldCloseHijackedPopup("https://shopee.co.id/product", "https://streaming.example", true))
        assertEquals(
            NavigationDecision.BLOCK_REDIRECT,
            engine.evaluateNavigation("https://s.shopee.co.id/abc123", "https://streaming.example", true, false, true),
        )
        assertEquals(
            NavigationDecision.BLOCK_EXTERNAL_INTENT,
            engine.evaluateNavigation("shopeeid://home", "https://streaming.example", true, false, true),
        )
        // Direct navigation / same-site browsing remains allowed
        assertEquals(
            NavigationDecision.ALLOW,
            engine.evaluateNavigation("https://shopee.co.id/", null, true, false, true),
        )
        assertFalse(engine.shouldBlockPopup("https://shopee.co.id/cart", "https://shopee.co.id/product", true))
    }
}
