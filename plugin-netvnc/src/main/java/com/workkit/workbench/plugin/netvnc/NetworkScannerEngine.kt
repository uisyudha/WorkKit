package com.workkit.workbench.plugin.netvnc

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

data class DiscoveredHost(
    val ip: String,
    val macAddress: String?,
    val hostname: String,
    val manufacturer: String,
    val vncPort: Int,
    val vncBanner: String,
    val latencyMs: Long,
)

class NetworkScannerEngine(private val context: Context) {

    fun inspectCurrentNetwork(): WifiNetworkStatus {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

        val transportLabel = when {
            caps == null -> "Tidak terhubung"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Seluler (LAN terbatas)"
            else -> "Jaringan Aktif"
        }

        val linkAddr = linkProps?.linkAddresses?.firstOrNull { it.address is Inet4Address }
        var localIp = (linkAddr?.address as? Inet4Address)?.hostAddress.orEmpty()
        var prefixLen = linkAddr?.prefixLength ?: 24
        val gatewayIp = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress.orEmpty()

        if (localIp.isBlank()) {
            val fallback = findLocalIpv4Fallback()
            if (fallback != null) {
                localIp = fallback.first
                prefixLen = fallback.second
            }
        }

        val arpMap = readArpNeighbourTable()
        val macRestricted = arpMap.isEmpty()

        return if (localIp.isNotBlank() && IpRangeParser.isValidIpv4(localIp)) {
            val effectivePrefix = prefixLen.coerceIn(16, 30)
            val mask = (0xFFFFFFFFL shl (32 - effectivePrefix)) and 0xFFFFFFFFL
            val net = IpRangeParser.ipv4ToLong(localIp) and mask
            val bcast = net or (mask.inv() and 0xFFFFFFFFL)
            val rangeStart = IpRangeParser.longToIpv4(net + 1)
            val rangeEnd = IpRangeParser.longToIpv4(
                if (bcast - net > 1024) net + 254 else bcast - 1
            )
            WifiNetworkStatus(
                connected = caps != null,
                transportLabel = transportLabel,
                localIp = localIp,
                prefixLength = effectivePrefix,
                gatewayIp = gatewayIp,
                subnetLabel = "${IpRangeParser.longToIpv4(net)}/$effectivePrefix",
                suggestedRange = "$rangeStart - $rangeEnd",
                macAccessRestricted = macRestricted,
                macAccessNote = if (macRestricted) {
                    "Android 10+ membatasi pembacaan ARP/MAC. Sistem memakai hostname & IP sebagai fallback identitas."
                } else {
                    "Tabel ARP/neighbour terbaca (${arpMap.size} entri MAC tersedia)."
                },
            )
        } else {
            WifiNetworkStatus(
                connected = caps != null,
                transportLabel = transportLabel,
                macAccessRestricted = macRestricted,
                macAccessNote = "Hubungkan ke Wi-Fi lokal untuk mendeteksi subnet otomatis.",
            )
        }
    }

    suspend fun pingAndProbeVnc(ip: String, vncPort: Int, timeoutMs: Int = 1200): PingResult =
        withContext(Dispatchers.IO) {
            val startNs = System.nanoTime()
            val vncProbe = if (vncPort in 1..65535) probeVncBanner(ip, vncPort, timeoutMs) else false to ""
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            if (vncProbe.first && vncProbe.second.isNotBlank()) {
                return@withContext PingResult(
                    reachable = true,
                    vncOpen = true,
                    vncBanner = vncProbe.second,
                    latencyMs = elapsedMs,
                    message = "Online · VNC aktif ($vncPort) · ${vncProbe.second} (${elapsedMs} ms)",
                )
            }
            val tcpFallback = listOf(80, 443, 22, 445).any { p ->
                isTcpOpen(ip, p, (timeoutMs / 2).coerceAtLeast(250))
            }
            val icmpReachable = tcpFallback || runCatching {
                InetAddress.getByName(ip).isReachable(timeoutMs)
            }.getOrDefault(false)
            val totalMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            if (icmpReachable) {
                PingResult(
                    reachable = true,
                    vncOpen = false,
                    latencyMs = totalMs,
                    message = if (vncPort > 0) {
                        "Host online (${totalMs} ms), namun tidak ada layanan VNC/RFB pada port $vncPort."
                    } else {
                        "Host online (${totalMs} ms), tanpa layanan VNC/RFB terdeteksi."
                    },
                )
            } else {
                PingResult(
                    reachable = false,
                    vncOpen = false,
                    latencyMs = totalMs,
                    message = "Tidak terjangkau dari jaringan lokal saat ini (timeout ${timeoutMs} ms).",
                )
            }
        }

    suspend fun scanRange(
        hosts: List<String>,
        vncPorts: List<Int>,
        timeoutMs: Int,
        concurrency: Int,
        vncOnly: Boolean = true,
        onProgress: (scanned: Int, total: Int, found: Int) -> Unit,
        onHostFound: suspend (DiscoveredHost) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val semaphore = Semaphore(concurrency.coerceIn(4, 64))
        val scanned = AtomicInteger(0)
        val found = AtomicInteger(0)
        val total = hosts.size
        val commonPorts = listOf(80, 443, 22, 445, 8080)

        coroutineScope {
            val jobs = hosts.map { ip ->
                launch {
                    semaphore.withPermit {
                        val hostStart = System.nanoTime()
                        var detectedVncPort = 0
                        var detectedBanner = ""
                        var anyReachable = false

                        // Check VNC ports and strictly verify an RFB handshake banner
                        for (port in vncPorts) {
                            val (isVnc, banner) = probeVncBanner(ip, port, timeoutMs)
                            if (isVnc && banner.isNotBlank()) {
                                detectedVncPort = port
                                detectedBanner = banner
                                anyReachable = true
                                break
                            }
                        }

                        if (!anyReachable && !vncOnly) {
                            for (p in commonPorts) {
                                if (isTcpOpen(ip, p, (timeoutMs / 2).coerceAtLeast(180))) {
                                    anyReachable = true
                                    break
                                }
                            }
                        }

                        if (!anyReachable && !vncOnly) {
                            anyReachable = runCatching {
                                InetAddress.getByName(ip).isReachable((timeoutMs / 2).coerceAtLeast(220))
                            }.getOrDefault(false)
                        }

                        if (anyReachable) {
                            val arpTable = readArpNeighbourTable()
                            val mac = arpTable[ip]
                            val host = runCatching {
                                DhcpIdentityMatcher.normalizeHostname(
                                    InetAddress.getByName(ip).canonicalHostName,
                                    ip,
                                )
                            }.getOrDefault("")
                            val latency = ((System.nanoTime() - hostStart) / 1_000_000L).coerceAtLeast(1L)
                            val discovered = DiscoveredHost(
                                ip = ip,
                                macAddress = mac,
                                hostname = host,
                                manufacturer = OuiVendorLookup.lookup(mac),
                                vncPort = detectedVncPort,
                                vncBanner = detectedBanner,
                                latencyMs = latency,
                            )
                            val count = found.incrementAndGet()
                            onHostFound(discovered)
                            onProgress(scanned.incrementAndGet(), total, count)
                        } else {
                            onProgress(scanned.incrementAndGet(), total, found.get())
                        }
                    }
                }
            }
            jobs.joinAll()
        }
    }

    fun readArpNeighbourTable(): Map<String, String> {
        val result = mutableMapOf<String, String>()
        // 1. Classic /proc/net/arp (often restricted on Android 10+ SELinux)
        runCatching {
            val arpFile = File("/proc/net/arp")
            if (arpFile.canRead()) {
                arpFile.useLines { lines ->
                    lines.drop(1).forEach { line ->
                        val cols = line.trim().split(Regex("\\s+"))
                        if (cols.size >= 4) {
                            val ip = cols[0]
                            val mac = DhcpIdentityMatcher.normalizeMac(cols[3])
                            if (IpRangeParser.isValidIpv4(ip) && mac != null) {
                                result[ip] = mac
                            }
                        }
                    }
                }
            }
        }
        // 2. Fallback: `ip neigh` if permitted
        if (result.isEmpty()) {
            runCatching {
                val proc = ProcessBuilder("ip", "neigh").redirectErrorStream(true).start()
                BufferedReader(InputStreamReader(proc.inputStream)).useLines { lines ->
                    lines.forEach { line ->
                        val tokens = line.trim().split(Regex("\\s+"))
                        if (tokens.isNotEmpty() && IpRangeParser.isValidIpv4(tokens[0])) {
                            val llIdx = tokens.indexOf("lladdr")
                            if (llIdx >= 0 && llIdx + 1 < tokens.size) {
                                val mac = DhcpIdentityMatcher.normalizeMac(tokens[llIdx + 1])
                                if (mac != null) result[tokens[0]] = mac
                            }
                        }
                    }
                }
                proc.waitFor()
            }
        }
        return result
    }

    private fun isTcpOpen(ip: String, port: Int, timeoutMs: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(ip, port), timeoutMs)
            true
        }
    }.getOrDefault(false)

    private fun probeVncBanner(ip: String, port: Int, timeoutMs: Int): Pair<Boolean, String> = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(ip, port), timeoutMs)
            socket.soTimeout = maxOf(timeoutMs, 800)
            val input = socket.getInputStream()
            val buf = ByteArray(12)
            val read = runCatching { input.read(buf) }.getOrDefault(0)
            val text = if (read > 0) String(buf, 0, read, Charsets.US_ASCII).trim() else ""
            if (text.startsWith("RFB ")) true to text else false to ""
        }
    }.getOrDefault(false to "")

    private fun findLocalIpv4Fallback(): Pair<String, Int>? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
        while (interfaces.hasMoreElements()) {
            val nif = interfaces.nextElement()
            if (!nif.isUp || nif.isLoopback) continue
            for (ia in nif.interfaceAddresses) {
                val addr = ia.address
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val host = addr.hostAddress.orEmpty()
                    if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                        return@runCatching host to ia.networkPrefixLength.toInt().coerceIn(16, 30)
                    }
                }
            }
        }
        null
    }.getOrNull()
}
