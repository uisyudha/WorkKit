package com.workkit.workbench.plugin.netvnc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetVncCoreLogicTest {

    @Test
    fun dhcpMatcher_matchesSameMacAfterIpChange() {
        val existing = listOf(
            NetworkDeviceEntity(
                id = "dev-1",
                deviceName = "Lab Server",
                macAddress = "AA:BB:CC:DD:EE:FF",
                lastKnownIp = "192.168.1.10",
                currentIp = "192.168.1.10",
                hostname = "lab-srv",
                isSaved = true,
            ),
        )
        val match = DhcpIdentityMatcher.findMatch(
            existing = existing,
            macRaw = "aa-bb-cc-dd-ee-ff",
            hostnameRaw = "",
            ip = "192.168.1.25",
        )
        assertNotNull(match)
        assertEquals("dev-1", match!!.device.id)
        assertEquals(IdentityMatchReason.MAC_ADDRESS, match.reason)
    }

    @Test
    fun dhcpMatcher_neverMergesDifferentMacsOnSameIp() {
        val existing = listOf(
            NetworkDeviceEntity(
                id = "dev-a",
                deviceName = "PC A",
                macAddress = "AA:BB:CC:DD:EE:01",
                currentIp = "192.168.1.20",
            ),
        )
        val match = DhcpIdentityMatcher.findMatch(
            existing = existing,
            macRaw = "AA:BB:CC:DD:EE:02",
            hostnameRaw = "pc-b",
            ip = "192.168.1.20",
        )
        assertNull(match)
    }

    @Test
    fun dhcpMatcher_fallsBackToUniqueHostnameWhenMacUnavailable() {
        val existing = listOf(
            NetworkDeviceEntity(
                id = "dev-pi",
                deviceName = "Pi Living Room",
                macAddress = null,
                currentIp = "192.168.1.12",
                hostname = "raspberrypi-office.local",
            ),
            NetworkDeviceEntity(
                id = "dev-other",
                deviceName = "Other",
                macAddress = null,
                currentIp = "192.168.1.15",
                hostname = "nas-backup",
            ),
        )
        val match = DhcpIdentityMatcher.findMatch(
            existing = existing,
            macRaw = null,
            hostnameRaw = "raspberrypi-office.local.",
            ip = "192.168.1.99",
        )
        assertNotNull(match)
        assertEquals("dev-pi", match!!.device.id)
        assertEquals(IdentityMatchReason.UNIQUE_HOSTNAME, match.reason)

        // Generic hostname must not merge blindly
        assertNull(
            DhcpIdentityMatcher.findMatch(existing, null, "localhost", "192.168.1.77")
        )
    }

    @Test
    fun dhcpMatcher_rejectsInvalidOrPlaceholderMacs() {
        assertNull(DhcpIdentityMatcher.normalizeMac("00:00:00:00:00:00"))
        assertNull(DhcpIdentityMatcher.normalizeMac("02:00:00:00:00:00"))
        assertNull(DhcpIdentityMatcher.normalizeMac("not-a-mac"))
        assertEquals("DC:A6:32:12:34:56", DhcpIdentityMatcher.normalizeMac("dc-a6-32-12-34-56"))
    }

    @Test
    fun ipRangeParser_supportsRangeCidrAndSingleHost() {
        val range = IpRangeParser.parse("192.168.1.1 - 192.168.1.254").getOrThrow()
        assertEquals(254, range.size)
        assertEquals("192.168.1.1", range.first())
        assertEquals("192.168.1.254", range.last())

        val cidr = IpRangeParser.parse("10.0.0.0/24").getOrThrow()
        assertEquals(254, cidr.size)
        assertEquals("10.0.0.1", cidr.first())
        assertEquals("10.0.0.254", cidr.last())

        val single = IpRangeParser.parse("192.168.1.50").getOrThrow()
        assertEquals(listOf("192.168.1.50"), single)

        assertTrue(IpRangeParser.parse("192.168.1.10 - 192.168.1.5").isFailure)
        assertTrue(IpRangeParser.parse("192.168.0.0/16").isFailure)
        assertEquals(listOf(5900, 5901, 5905), IpRangeParser.parsePortList("5901, 5905, 5900, bad"))
    }

    @Test
    fun ouiVendorLookup_identifiesCommonVendors() {
        assertEquals("Raspberry Pi Trading", OuiVendorLookup.lookup("dc:a6:32:aa:bb:cc"))
        assertEquals("QEMU / KVM / Proxmox", OuiVendorLookup.lookup("52:54:00:12:34:56"))
        assertEquals("", OuiVendorLookup.lookup("11:22:33:44:55:66"))
    }

    @Test
    fun vncAuthCrypto_and_keySyms_followRfc6143() {
        assertEquals(0x80, VncAuthCrypto.reverseBits(0x01))
        assertEquals(0x55, VncAuthCrypto.reverseBits(0xAA))

        val challenge = ByteArray(16) { it.toByte() }
        val enc1 = VncAuthCrypto.encryptChallenge(challenge, "secret")
        val enc2 = VncAuthCrypto.encryptChallenge(challenge, "secret")
        val encWrong = VncAuthCrypto.encryptChallenge(challenge, "wrong!")
        assertEquals(16, enc1.size)
        assertTrue(enc1.contentEquals(enc2))
        assertFalse(enc1.contentEquals(encWrong))

        assertEquals(0xFF0D, VncKeySyms.forChar('\n'))
        assertEquals(0x41, VncKeySyms.forChar('A'))
        assertNotEquals(0, VncKeySyms.forChar('é'))
    }
}
