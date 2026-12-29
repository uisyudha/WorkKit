package com.workkit.workbench.feature.browser

import com.workkit.workbench.domain.model.DohConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Singleton

data class DohTestOutcome(
    val ok: Boolean,
    val endpoint: String,
    val domain: String,
    val resolvedIps: List<String>,
    val latencyMs: Long,
    val error: String? = null,
)

/**
 * Diagnostic RFC 8484 DNS-over-HTTPS connectivity tester.
 * Actual browser traffic resolution is handled inside GeckoView via GeckoDohConfigWriter (`network.trr.*`).
 */
@Singleton
class DohDiagnosticClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    private val dnsMessageMediaType = "application/dns-message".toMediaType()

    suspend fun testConnection(
        config: DohConfig,
        domain: String = "example.com",
    ): DohTestOutcome = withContext(Dispatchers.IO) {
        val endpoint = GeckoDohConfigWriter.resolveEndpoint(config)
        val startMs = System.currentTimeMillis()
        runCatching {
            val query = buildDnsAQuery(domain)
            val request = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/dns-message")
                .post(query.toRequestBody(dnsMessageMediaType))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (!response.isSuccessful) {
                    return@withContext DohTestOutcome(
                        ok = false,
                        endpoint = endpoint,
                        domain = domain,
                        resolvedIps = emptyList(),
                        latencyMs = latency,
                        error = "HTTP ${response.code}",
                    )
                }
                val bytes = response.body?.bytes() ?: ByteArray(0)
                val ips = parseARecords(bytes)
                DohTestOutcome(
                    ok = ips.isNotEmpty(),
                    endpoint = endpoint,
                    domain = domain,
                    resolvedIps = ips,
                    latencyMs = latency,
                    error = if (ips.isEmpty()) "Respons DoH tidak berisi record A" else null,
                )
            }
        }.getOrElse { err ->
            DohTestOutcome(
                ok = false,
                endpoint = endpoint,
                domain = domain,
                resolvedIps = emptyList(),
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                error = err.message ?: "Gagal menghubungi endpoint DoH",
            )
        }
    }

    private fun buildDnsAQuery(domain: String): ByteArray {
        val out = ByteArrayOutputStream()
        // Header: ID=0x0000, Flags=0x0100 (RD=1), QDCOUNT=1, AN/NS/AR=0
        out.write(byteArrayOf(0x00, 0x00, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        domain.trim().trimEnd('.').split('.').forEach { label ->
            val labelBytes = label.toByteArray(Charsets.US_ASCII)
            out.write(labelBytes.size and 0xFF)
            out.write(labelBytes)
        }
        out.write(0x00) // terminator
        out.write(byteArrayOf(0x00, 0x01)) // QTYPE A
        out.write(byteArrayOf(0x00, 0x01)) // QCLASS IN
        return out.toByteArray()
    }

    private fun parseARecords(packet: ByteArray): List<String> {
        if (packet.size < 12) return emptyList()
        val qdCount = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        val anCount = ((packet[6].toInt() and 0xFF) shl 8) or (packet[7].toInt() and 0xFF)
        var offset = 12

        repeat(qdCount) {
            offset = skipName(packet, offset)
            offset += 4
            if (offset > packet.size) return emptyList()
        }

        val ips = mutableListOf<String>()
        repeat(anCount) {
            if (offset >= packet.size) return ips
            offset = skipName(packet, offset)
            if (offset + 10 > packet.size) return ips
            val type = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
            val rdLength = ((packet[offset + 8].toInt() and 0xFF) shl 8) or (packet[offset + 9].toInt() and 0xFF)
            offset += 10
            if (offset + rdLength > packet.size) return ips
            if (type == 1 && rdLength == 4) {
                val addr = packet.copyOfRange(offset, offset + 4)
                runCatching { InetAddress.getByAddress(addr).hostAddress }.getOrNull()?.let { ips.add(it) }
            }
            offset += rdLength
        }
        return ips
    }

    private fun skipName(packet: ByteArray, start: Int): Int {
        var i = start
        while (i < packet.size) {
            val len = packet[i].toInt() and 0xFF
            if (len == 0) return i + 1
            if ((len and 0xC0) == 0xC0) return i + 2
            i += len + 1
        }
        return packet.size
    }
}
