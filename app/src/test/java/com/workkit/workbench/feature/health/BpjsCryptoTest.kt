package com.workkit.workbench.feature.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BpjsCryptoTest {

    @Test
    fun generateTimestampSeconds_returnsNumericUtcEpoch() {
        val ts = BpjsCrypto.generateTimestampSeconds()
        val parsed = ts.toLongOrNull()
        assertTrue(parsed != null && parsed > 1_700_000_000L)
    }

    @Test
    fun decompressFromEncodedUriComponent_handlesEmptyAndNull() {
        assertEquals("", BpjsCrypto.decompressFromEncodedUriComponent(null))
        assertNull(BpjsCrypto.decompressFromEncodedUriComponent(""))
    }
}
