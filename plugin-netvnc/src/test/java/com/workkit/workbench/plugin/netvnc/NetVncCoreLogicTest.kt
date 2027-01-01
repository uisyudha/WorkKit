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

    @Test
    fun vncButtonMasks_and_extendedKeySyms_matchRfc6143() {
        assertEquals(0, VncButtonMasks.NONE)
        assertEquals(1, VncButtonMasks.LEFT)
        assertEquals(2, VncButtonMasks.MIDDLE)
        assertEquals(4, VncButtonMasks.RIGHT)
        assertEquals(8, VncButtonMasks.WHEEL_UP)
        assertEquals(16, VncButtonMasks.WHEEL_DOWN)

        assertEquals(0xFF55, VncKeySyms.forSpecialKey("PgUp"))
        assertEquals(0xFF56, VncKeySyms.forSpecialKey("PgDn"))
        assertEquals(0xFF61, VncKeySyms.forSpecialKey("PrtSc"))
        assertEquals(0xFFEB, VncKeySyms.forSpecialKey("SUPER"))
        assertEquals(0xFFBE, VncKeySyms.forSpecialKey("F1"))
        assertEquals(0xFFC9, VncKeySyms.forSpecialKey("F12"))
        assertEquals(0xFFE3, VncKeySyms.forSpecialKey("CTRL"))
        assertEquals(0xFFE9, VncKeySyms.forSpecialKey("ALT"))
        assertEquals(0xFFE1, VncKeySyms.forSpecialKey("SHIFT"))
        assertNull(VncKeySyms.forSpecialKey("UNKNOWN_KEY"))
    }

    @Test
    fun modifierKeyState_togglesAndListsActiveKeySyms() {
        var mods = ModifierKeyState()
        assertFalse(mods.hasAny)
        mods = mods.toggle("CTRL").toggle("SHIFT").toggle("SUPER")
        assertTrue(mods.hasAny)
        assertTrue(mods.ctrl)
        assertTrue(mods.shift)
        assertTrue(mods.superKey)
        assertFalse(mods.alt)
        assertEquals(
            listOf(VncKeySyms.CONTROL_L, VncKeySyms.SHIFT_L, VncKeySyms.SUPER_L),
            mods.activeKeySyms(),
        )
        mods = mods.toggle("CTRL")
        assertFalse(mods.ctrl)
    }

    @Test
    fun coordinateMapper_handlesUltrawideFitZoomPanAndRoundTrip() {
        // Ultrawide 3840x1200 inside portrait 1080x2200
        val fbW = 3840
        val fbH = 1200
        val canvasW = 1080
        val canvasH = 2200

        val geo = VncCoordinateMapper.computeGeometry(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            fbWidth = fbW,
            fbHeight = fbH,
            zoom = 1f,
            panX = 0f,
            panY = 0f,
            fitToScreen = true,
        )
        assertEquals(1080f / 3840f, geo.baseScale, 0.0001f)
        assertEquals(1080f, geo.renderedWidth, 0.5f)
        assertEquals(337.5f, geo.renderedHeight, 0.5f)

        // Exact round-trip at arbitrary point on ultrawide framebuffer
        val (vx, vy) = VncCoordinateMapper.framebufferToView(
            fbX = 2500f,
            fbY = 850f,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            fbWidth = fbW,
            fbHeight = fbH,
            zoom = 2.0f,
            panX = -150f,
            panY = 0f,
            fitToScreen = true,
        )
        val mapped = VncCoordinateMapper.viewToFramebuffer(
            viewX = vx,
            viewY = vy,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            fbWidth = fbW,
            fbHeight = fbH,
            zoom = 2.0f,
            panX = -150f,
            panY = 0f,
            fitToScreen = true,
        )
        assertNotNull(mapped)
        assertEquals(2500, mapped!!.first)
        assertEquals(850, mapped.second)

        // Clamping prevents panning past edges
        val (clampedX, clampedY) = VncCoordinateMapper.clampPan(
            panX = 9999f,
            panY = -9999f,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            fbWidth = fbW,
            fbHeight = fbH,
            zoom = 1f,
            fitToScreen = true,
        )
        assertEquals(0f, clampedX, 0.01f)
        assertEquals(0f, clampedY, 0.01f)

        // Relative trackpad delta clamps cleanly within framebuffer bounds
        val (rx, ry) = VncCoordinateMapper.applyRelativeDelta(
            cursorX = 3800f,
            cursorY = 10f,
            deltaViewX = 500f,
            deltaViewY = -500f,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            fbWidth = fbW,
            fbHeight = fbH,
            zoom = 1f,
            fitToScreen = true,
        )
        assertEquals(3839f, rx, 0.01f)
        assertEquals(0f, ry, 0.01f)

        // Zooming around center keeps center stable
        val (nz, px, py) = VncCoordinateMapper.zoomAroundPoint(
            focalX = canvasW / 2f,
            focalY = canvasH / 2f,
            currentPanX = 0f,
            currentPanY = 0f,
            currentZoom = 1f,
            zoomFactor = 2f,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            fbWidth = fbW,
            fbHeight = fbH,
            fitToScreen = true,
        )
        assertEquals(2f, nz, 0.001f)
        assertEquals(0f, px, 0.01f)
        assertEquals(0f, py, 0.01f)
    }

    @Test
    fun deviceGroupingHelper_normalizesAndExtractsUniqueGroups() {
        assertEquals("Lab Utama", DeviceGroupingHelper.normalizeGroupName("  Lab   Utama  "))
        assertEquals("", DeviceGroupingHelper.normalizeGroupName("   "))
        assertEquals(32, DeviceGroupingHelper.normalizeGroupName("A".repeat(45)).length)

        val devices = listOf(
            NetworkDevice(id = "1", deviceName = "A", currentIp = "192.168.1.10", groupName = "Kantor"),
            NetworkDevice(id = "2", deviceName = "B", currentIp = "192.168.1.11", groupName = "kantor"),
            NetworkDevice(id = "3", deviceName = "C", currentIp = "10.0.0.5", groupName = "  Lab   AI "),
            NetworkDevice(id = "4", deviceName = "D", currentIp = "192.168.1.12", groupName = ""),
        )
        assertEquals(listOf("Kantor", "Lab AI"), DeviceGroupingHelper.extractGroupNames(devices))
    }

    @Test
    fun deviceGroupingHelper_groupsByCustomGroupSubnetAndFlatMode() {
        assertEquals("192.168.1.0/24", DeviceGroupingHelper.subnetLabelForIp("192.168.1.42"))
        assertEquals("Lainnya", DeviceGroupingHelper.subnetLabelForIp("invalid-ip"))

        val devices = listOf(
            NetworkDevice(id = "1", deviceName = "No Group", currentIp = "192.168.10.5", groupName = ""),
            NetworkDevice(id = "2", deviceName = "Router", currentIp = "10.0.0.1", groupName = "Server"),
            NetworkDevice(id = "3", deviceName = "Workstation", currentIp = "192.168.1.20", groupName = "Kantor"),
            NetworkDevice(id = "4", deviceName = "Bad IP", currentIp = "host.local", groupName = "server"),
        )

        val byGroup = DeviceGroupingHelper.groupDevices(devices, DeviceGroupMode.GROUP)
        assertEquals(listOf("Kantor", "Server", DeviceGroupingHelper.UNGROUPED_LABEL), byGroup.map { it.title })
        assertEquals(listOf("2", "4"), byGroup[1].devices.map { it.id })
        assertFalse(byGroup[0].isUngrouped)
        assertTrue(byGroup.last().isUngrouped)

        val bySubnet = DeviceGroupingHelper.groupDevices(devices, DeviceGroupMode.SUBNET)
        assertEquals(
            listOf("10.0.0.0/24", "192.168.1.0/24", "192.168.10.0/24", DeviceGroupingHelper.UNKNOWN_SUBNET_LABEL),
            bySubnet.map { it.title },
        )
        assertTrue(bySubnet.last().isUngrouped)

        val flat = DeviceGroupingHelper.groupDevices(devices, DeviceGroupMode.NONE)
        assertEquals(1, flat.size)
        assertEquals(listOf("1", "2", "3", "4"), flat.first().devices.map { it.id })
    }

    @Test
    fun deviceGroupingHelper_groupsByDeviceGroupEntities() {
        val groups = listOf(
            DeviceGroup(id = "g1", name = "Gedung A - Kantor", subnetHint = "10.10.1.0/24", colorHex = 0xFF2563EB),
            DeviceGroup(id = "g2", name = "Gedung B - Server", subnetHint = "10.10.20.0/24", colorHex = 0xFF0F766E),
            DeviceGroup(id = "g3", name = "Gudang Kosong", subnetHint = "10.10.30.0/24", colorHex = 0xFFB45309),
        )
        val devices = listOf(
            NetworkDevice(id = "d1", deviceName = "PC Finance", currentIp = "10.10.1.12", groupId = "g1", groupName = "Gedung A - Kantor"),
            NetworkDevice(id = "d2", deviceName = "Legacy Match", currentIp = "10.10.20.4", groupId = null, groupName = "gedung b - server"),
            NetworkDevice(id = "d3", deviceName = "Unassigned", currentIp = "10.10.99.5", groupId = null, groupName = ""),
        )

        val hideEmpty = DeviceGroupingHelper.groupDevicesByEntity(devices, groups, includeEmptyGroups = false)
        assertEquals(
            listOf("Gedung A - Kantor", "Gedung B - Server", DeviceGroupingHelper.UNGROUPED_LABEL),
            hideEmpty.map { it.title },
        )
        assertEquals(listOf("d1"), hideEmpty[0].devices.map { it.id })
        assertEquals("10.10.1.0/24", hideEmpty[0].subnetHint)
        assertEquals(0xFF2563EB, hideEmpty[0].colorHex)
        assertEquals(listOf("d2"), hideEmpty[1].devices.map { it.id })
        assertEquals(listOf("d3"), hideEmpty[2].devices.map { it.id })
        assertTrue(hideEmpty[2].isUngrouped)

        val showEmpty = DeviceGroupingHelper.groupDevicesByEntity(devices, groups, includeEmptyGroups = true)
        assertEquals(4, showEmpty.size)
        assertEquals("Gudang Kosong", showEmpty[2].title)
        assertTrue(showEmpty[2].devices.isEmpty())
    }
}
