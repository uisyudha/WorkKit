package com.workkit.workbench.plugin.netvnc

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.Locale

enum class VncDestination(val label: String, val icon: ImageVector) {
    DASHBOARD("Beranda", Icons.Outlined.Dashboard),
    SCAN("Pindai", Icons.Outlined.Radar),
    DEVICES("Perangkat", Icons.Outlined.Devices),
    SETTINGS("Setelan", Icons.Outlined.Settings),
}

enum class DeviceType(val label: String) {
    DESKTOP("PC / Desktop"),
    SERVER("Server / Linux"),
    RASPBERRY_PI("Single Board / Pi"),
    ROUTER("Router / AP"),
    PHONE("Perangkat Mobile"),
    UNKNOWN("Lainnya"),
}

enum class DeviceFilter(val label: String) {
    ALL("Semua"),
    ONLINE("Online"),
    OFFLINE("Offline"),
    FAVORITE("Favorit"),
}

data class NetworkDevice(
    val id: String,
    val deviceName: String,
    val macAddress: String? = null,
    val lastKnownIp: String = "",
    val currentIp: String,
    val vncPort: Int = 5900,
    val passwordRef: String? = null,
    val deviceType: DeviceType = DeviceType.UNKNOWN,
    val manufacturer: String = "",
    val hostname: String = "",
    val lastSeen: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val isOnline: Boolean = false,
    val isSaved: Boolean = false,
    val vncBanner: String = "",
    val dhcpIpChanged: Boolean = false,
)

data class IpChangeRecord(
    val id: Long = 0L,
    val deviceId: String,
    val previousIp: String,
    val newIp: String,
    val detectedAt: Long,
    val source: String,
)

data class WifiNetworkStatus(
    val connected: Boolean = false,
    val transportLabel: String = "Tidak terhubung",
    val localIp: String = "",
    val prefixLength: Int = 24,
    val gatewayIp: String = "",
    val subnetLabel: String = "",
    val suggestedRange: String = "",
    val macAccessRestricted: Boolean = true,
    val macAccessNote: String = "Android 10+ membatasi pembacaan ARP/MAC oleh aplikasi pihak ketiga.",
)

data class ScanSettings(
    val timeoutMs: Int = 450,
    val concurrency: Int = 32,
    val altVncPorts: String = "5901, 5902, 5903",
    val useDynamicColor: Boolean = false,
    val vncOnlyScan: Boolean = true,
)

data class ScanProgressState(
    val isScanning: Boolean = false,
    val totalHosts: Int = 0,
    val scannedHosts: Int = 0,
    val foundCount: Int = 0,
    val currentRange: String = "",
    val statusMessage: String = "",
    val macRestrictedWarning: Boolean = false,
)

data class PingResult(
    val reachable: Boolean,
    val vncOpen: Boolean,
    val vncBanner: String = "",
    val latencyMs: Long = 0L,
    val message: String,
)

enum class IdentityMatchReason {
    MAC_ADDRESS,
    UNIQUE_HOSTNAME,
    FALLBACK_IP,
}

data class IdentityMatchResult(
    val device: NetworkDeviceEntity,
    val reason: IdentityMatchReason,
)

object DhcpIdentityMatcher {
    private val INVALID_MACS = setOf(
        "",
        "00:00:00:00:00:00",
        "02:00:00:00:00:00",
        "FF:FF:FF:FF:FF:FF",
    )

    private val GENERIC_HOSTNAMES = setOf(
        "",
        "localhost",
        "unknown",
        "android",
        "dhcp",
        "host",
        "device",
    )

    private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")

    fun normalizeMac(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (!MAC_REGEX.matches(trimmed)) return null
        val normalized = trimmed.replace('-', ':').uppercase(Locale.ROOT)
        return normalized.takeIf { it !in INVALID_MACS }
    }

    fun normalizeHostname(raw: String?, ip: String): String {
        val cleaned = raw?.trim()?.trimEnd('.').orEmpty()
        if (cleaned.isEmpty() || cleaned == ip) return ""
        val lower = cleaned.lowercase(Locale.ROOT)
        if (lower in GENERIC_HOSTNAMES) return ""
        return cleaned
    }

    /**
     * Strict DHCP identity matcher:
     * 1. Prefer exact normalized MAC address (strongest identity across DHCP IP changes).
     * 2. If MAC is unavailable, match only a UNIQUE non-generic hostname.
     * 3. As last resort when both lack MAC, match the exact current IP (never merge devices with conflicting MACs).
     */
    fun findMatch(
        existing: List<NetworkDeviceEntity>,
        macRaw: String?,
        hostnameRaw: String?,
        ip: String,
    ): IdentityMatchResult? {
        val normalizedMac = normalizeMac(macRaw)
        if (normalizedMac != null) {
            existing.firstOrNull { normalizeMac(it.macAddress) == normalizedMac }?.let {
                return IdentityMatchResult(it, IdentityMatchReason.MAC_ADDRESS)
            }
            // Do not merge a device with a known MAC into an unrelated device that already has a different MAC.
            val withoutMac = existing.filter { normalizeMac(it.macAddress) == null }
            val normHost = normalizeHostname(hostnameRaw, ip)
            if (normHost.isNotEmpty()) {
                val hostMatches = withoutMac.filter {
                    normalizeHostname(it.hostname, it.currentIp).equals(normHost, ignoreCase = true)
                }
                if (hostMatches.size == 1) {
                    return IdentityMatchResult(hostMatches.first(), IdentityMatchReason.UNIQUE_HOSTNAME)
                }
            }
            val ipMatches = withoutMac.filter { it.currentIp == ip }
            if (ipMatches.size == 1) {
                return IdentityMatchResult(ipMatches.first(), IdentityMatchReason.FALLBACK_IP)
            }
            return null
        }

        val normHost = normalizeHostname(hostnameRaw, ip)
        if (normHost.isNotEmpty()) {
            val hostMatches = existing.filter {
                normalizeHostname(it.hostname, it.currentIp).equals(normHost, ignoreCase = true)
            }
            if (hostMatches.size == 1) {
                return IdentityMatchResult(hostMatches.first(), IdentityMatchReason.UNIQUE_HOSTNAME)
            }
        }

        val ipOnlyMatches = existing.filter { it.currentIp == ip && normalizeMac(it.macAddress) == null }
        if (ipOnlyMatches.size == 1) {
            return IdentityMatchResult(ipOnlyMatches.first(), IdentityMatchReason.FALLBACK_IP)
        }
        return null
    }
}

object IpRangeParser {
    const val MAX_HOSTS = 1024

    fun isValidIpv4(ip: String): Boolean {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            val v = p.toIntOrNull() ?: return false
            v in 0..255 && p == v.toString()
        }
    }

    fun ipv4ToLong(ip: String): Long {
        val parts = ip.trim().split('.').map { it.toLong() }
        return (parts[0] shl 24) or (parts[1] shl 16) or (parts[2] shl 8) or parts[3]
    }

    fun longToIpv4(value: Long): String {
        val a = (value ushr 24) and 0xFF
        val b = (value ushr 16) and 0xFF
        val c = (value ushr 8) and 0xFF
        val d = value and 0xFF
        return "$a.$b.$c.$d"
    }

    /**
     * Parses:
     * - "192.168.1.1 - 192.168.1.254" (or "192.168.1.1-192.168.1.254")
     * - "192.168.1.0/24"
     * - "192.168.1.10"
     */
    fun parse(rawInput: String): Result<List<String>> = runCatching {
        val input = rawInput.trim()
        require(input.isNotEmpty()) { "Rentang IP tidak boleh kosong." }

        val (start, end) = when {
            input.contains('-') -> {
                val sides = input.split('-').map { it.trim() }
                require(sides.size == 2 && isValidIpv4(sides[0]) && isValidIpv4(sides[1])) {
                    "Format rentang tidak valid. Contoh: 192.168.1.1 - 192.168.1.254"
                }
                val s = ipv4ToLong(sides[0])
                val e = ipv4ToLong(sides[1])
                require(s <= e) { "IP awal harus lebih kecil atau sama dengan IP akhir." }
                s to e
            }
            input.contains('/') -> {
                val sides = input.split('/').map { it.trim() }
                require(sides.size == 2 && isValidIpv4(sides[0])) {
                    "Format CIDR tidak valid. Contoh: 192.168.1.0/24"
                }
                val prefix = sides[1].toIntOrNull()
                require(prefix != null && prefix in 16..32) {
                    "Prefix CIDR harus antara /16 hingga /32."
                }
                val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
                val network = ipv4ToLong(sides[0]) and mask
                val broadcast = network or (mask.inv() and 0xFFFFFFFFL)
                if (prefix <= 30) (network + 1) to (broadcast - 1) else network to broadcast
            }
            else -> {
                require(isValidIpv4(input)) {
                    "Alamat IPv4 tidak valid. Contoh: 192.168.1.1 - 192.168.1.254"
                }
                val single = ipv4ToLong(input)
                single to single
            }
        }

        val count = end - start + 1
        require(count <= MAX_HOSTS) {
            "Rentang terlalu besar ($count host). Maksimal $MAX_HOSTS host per pemindaian."
        }
        List(count.toInt()) { idx -> longToIpv4(start + idx) }
    }

    fun parsePortList(raw: String): List<Int> {
        val ports = linkedSetOf(5900)
        raw.split(',', ';', ' ')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..65535 }
            .forEach { ports.add(it) }
        return ports.toList()
    }
}

object OuiVendorLookup {
    private val OUI_MAP = mapOf(
        "B8:27:EB" to "Raspberry Pi Foundation",
        "DC:A6:32" to "Raspberry Pi Trading",
        "E4:5F:01" to "Raspberry Pi Trading",
        "28:CD:C1" to "Raspberry Pi Trading",
        "00:0C:29" to "VMware",
        "00:50:56" to "VMware",
        "52:54:00" to "QEMU / KVM / Proxmox",
        "08:00:27" to "Oracle VirtualBox",
        "00:15:5D" to "Microsoft Hyper-V",
        "00:11:32" to "Synology",
        "24:5E:BE" to "QNAP",
        "18:E8:29" to "Ubiquiti",
        "78:8A:20" to "Ubiquiti",
        "FC:EC:DA" to "Ubiquiti",
        "50:C7:BF" to "TP-Link",
        "C0:25:E9" to "TP-Link",
        "B0:BE:76" to "TP-Link",
        "04:D4:C4" to "ASUS",
        "2C:FD:A1" to "ASUS",
        "D4:3D:7E" to "Micro-Star (MSI)",
        "00:1A:11" to "Google",
        "F4:F5:D8" to "Google",
        "3C:22:FB" to "Apple",
        "A4:83:E7" to "Apple",
        "F0:18:98" to "Apple",
        "D0:03:4B" to "Apple",
        "AC:BC:32" to "Apple",
        "28:6C:07" to "Xiaomi",
        "64:09:80" to "Xiaomi",
        "FC:64:BA" to "Xiaomi",
        "00:16:6C" to "Samsung",
        "B4:EF:39" to "Samsung",
        "D0:22:BE" to "Samsung",
        "24:0A:C4" to "Espressif (ESP32/ESP8266)",
        "30:AE:A4" to "Espressif (ESP32/ESP8266)",
        "A4:CF:12" to "Espressif (ESP32/ESP8266)",
        "00:E0:4C" to "Realtek",
        "10:BF:48" to "ASUS",
        "00:1B:63" to "Apple",
        "00:14:22" to "Dell",
        "D4:BE:D9" to "Dell",
        "3C:D9:2B" to "HP",
        "00:1F:29" to "HP",
        "54:EE:75" to "Lenovo",
        "60:F6:77" to "Intel",
        "F8:A2:D6" to "Intel",
        "00:1E:67" to "Intel",
        "48:22:54" to "TP-Link",
        "4C:5E:0C" to "MikroTik",
        "64:D1:54" to "MikroTik",
        "CC:2D:E0" to "MikroTik",
        "E4:8D:8C" to "MikroTik",
    )

    fun lookup(macRaw: String?): String {
        val norm = DhcpIdentityMatcher.normalizeMac(macRaw) ?: return ""
        return OUI_MAP[norm.take(8)].orEmpty()
    }
}
