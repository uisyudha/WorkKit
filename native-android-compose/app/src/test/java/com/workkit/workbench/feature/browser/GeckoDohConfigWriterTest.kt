package com.workkit.workbench.feature.browser

import com.workkit.workbench.domain.model.DohConfig
import com.workkit.workbench.domain.model.DohProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import android.content.Context
import io.mockk.every
import io.mockk.mockk

class GeckoDohConfigWriterTest {

    @Test
    fun validateCustomHttpsUrl_acceptsPublicHttpsAndRejectsUnsafeUrls() {
        assertEquals(
            "https://dns.quad9.net/dns-query",
            GeckoDohConfigWriter.validateCustomHttpsUrl("https://dns.quad9.net/dns-query"),
        )
        assertNull(GeckoDohConfigWriter.validateCustomHttpsUrl("http://dns.quad9.net/dns-query"))
        assertNull(GeckoDohConfigWriter.validateCustomHttpsUrl("https://user:pass@dns.quad9.net/dns-query"))
        assertNull(GeckoDohConfigWriter.validateCustomHttpsUrl("https://localhost/dns-query"))
        assertNull(GeckoDohConfigWriter.validateCustomHttpsUrl("https://127.0.0.1/dns-query"))
        assertNull(GeckoDohConfigWriter.validateCustomHttpsUrl("https://192.168.1.1/dns-query"))
        assertNull(GeckoDohConfigWriter.validateCustomHttpsUrl("https://example.com/dns query"))
    }

    @Test
    fun resolveEndpointAndBootstrap_usesExpectedPresetValues() {
        val cf = DohConfig(enabled = true, provider = DohProviderId.CLOUDFLARE)
        assertEquals("https://cloudflare-dns.com/dns-query", GeckoDohConfigWriter.resolveEndpoint(cf))
        assertEquals("1.1.1.1", GeckoDohConfigWriter.resolveBootstrapIp(cf))

        val adg = DohConfig(enabled = true, provider = DohProviderId.ADGUARD)
        assertEquals("https://dns.adguard-dns.com/dns-query", GeckoDohConfigWriter.resolveEndpoint(adg))
        assertEquals("94.140.14.14", GeckoDohConfigWriter.resolveBootstrapIp(adg))

        val invalidCustom = DohConfig(enabled = true, provider = DohProviderId.CUSTOM, customUrl = "http://bad.local")
        assertEquals("https://cloudflare-dns.com/dns-query", GeckoDohConfigWriter.resolveEndpoint(invalidCustom))
    }

    @Test
    fun writeRuntimeConfig_outputsCorrectTrrModeYaml() {
        val tempDir = Files.createTempDirectory("doh_test").toFile()
        val ctx = mockk<Context>(relaxed = true)
        every { ctx.filesDir } returns tempDir

        val strictFile = GeckoDohConfigWriter.writeRuntimeConfig(
            ctx,
            DohConfig(enabled = true, provider = DohProviderId.CLOUDFLARE, strictMode = true),
        )
        val strictYaml = strictFile.readText()
        assertTrue(strictYaml.contains("network.trr.mode: 3"))
        assertTrue(strictYaml.contains("network.trr.bootstrapAddr: \"1.1.1.1\""))

        val fallbackFile = GeckoDohConfigWriter.writeRuntimeConfig(
            ctx,
            DohConfig(enabled = true, provider = DohProviderId.GOOGLE, strictMode = false),
        )
        val fallbackYaml = fallbackFile.readText()
        assertTrue(fallbackYaml.contains("network.trr.mode: 2"))
        assertTrue(fallbackYaml.contains("network.trr.uri: \"https://dns.google/dns-query\""))

        val offFile = GeckoDohConfigWriter.writeRuntimeConfig(
            ctx,
            DohConfig(enabled = false, provider = DohProviderId.CLOUDFLARE),
        )
        assertNotNull(offFile)
        assertTrue(offFile.readText().contains("network.trr.mode: 0"))
        tempDir.deleteRecursively()
    }
}
