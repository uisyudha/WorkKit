package com.workkit.workbench.feature.downloads

import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest

data class ParsedMagnetInfo(
    val infoHash: String,
    val displayName: String,
    val trackers: List<String>,
    val webSeeds: List<String>,
    val magnetUri: String,
)

data class TorrentFileEntry(
    val path: String,
    val lengthBytes: Long,
)

data class ParsedTorrentFile(
    val infoHash: String,
    val name: String,
    val totalBytes: Long,
    val pieceLength: Long,
    val files: List<TorrentFileEntry>,
    val trackers: List<String>,
    val webSeeds: List<String>,
)

/**
 * Pure Kotlin magnet URI & Bencode `.torrent` file parser mirroring `src/utils/torrentParser.ts`.
 * Note: P2P BitTorrent piece downloading is not bundled in this build; magnet and `.torrent`
 * metadata (SHA-1 infoHash, name, trackers, web seeds, file list, sizes) are parsed cleanly
 * for inspection.
 */
object TorrentParser {

    fun isMagnetUri(raw: String): Boolean =
        raw.trim().startsWith("magnet:?", ignoreCase = true)

    fun parseMagnet(raw: String): ParsedMagnetInfo? {
        val trimmed = raw.trim()
        if (!isMagnetUri(trimmed)) return null
        val query = trimmed.substringAfter('?', "")
        if (query.isEmpty()) return null

        var infoHash = ""
        var displayName = ""
        val trackers = mutableListOf<String>()
        val webSeeds = mutableListOf<String>()

        query.split('&').forEach { pair ->
            val key = pair.substringBefore('=').lowercase()
            val value = runCatching {
                URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
            }.getOrDefault(pair.substringAfter('=', ""))

            when (key) {
                "xt" -> {
                    if (value.startsWith("urn:btih:", ignoreCase = true)) {
                        infoHash = value.substringAfter("urn:btih:").trim().lowercase()
                    }
                }
                "dn" -> if (displayName.isBlank()) displayName = value.trim()
                "tr" -> if (value.isNotBlank() && value !in trackers) trackers.add(value.trim())
                "ws" -> if (value.isNotBlank() && value !in webSeeds) webSeeds.add(value.trim())
            }
        }

        if (infoHash.isEmpty()) return null
        return ParsedMagnetInfo(
            infoHash = infoHash,
            displayName = displayName.ifBlank { "Torrent ${infoHash.take(8)}" },
            trackers = trackers,
            webSeeds = webSeeds,
            magnetUri = trimmed,
        )
    }

    fun parseTorrentBytes(bytes: ByteArray, fallbackName: String = "torrent"): ParsedTorrentFile? {
        if (bytes.isEmpty()) return null
        return runCatching {
            val decoder = BencodeDecoder(bytes)
            val rootValue = decoder.decode() as? Map<*, *> ?: return null
            val infoRange = decoder.infoDictRange ?: return null
            val infoMap = rootValue["info"] as? Map<*, *> ?: return null

            val infoBytes = bytes.copyOfRange(infoRange.first, infoRange.second)
            val infoHash = sha1Hex(infoBytes)

            val name = decodeUtf8(infoMap["name"]).ifBlank { fallbackName.removeSuffix(".torrent") }
            val pieceLength = (infoMap["piece length"] as? Long) ?: 0L

            val files = buildList {
                val multiFiles = infoMap["files"] as? List<*>
                if (!multiFiles.isNullOrEmpty()) {
                    multiFiles.forEach { item ->
                        val entry = item as? Map<*, *> ?: return@forEach
                        val length = (entry["length"] as? Long) ?: 0L
                        val pathParts = (entry["path"] as? List<*>)
                            ?.mapNotNull { part -> decodeUtf8(part).takeIf { it.isNotBlank() } }
                            .orEmpty()
                        val joined = if (pathParts.isNotEmpty()) pathParts.joinToString("/") else name
                        add(TorrentFileEntry(path = joined, lengthBytes = length))
                    }
                } else {
                    val length = (infoMap["length"] as? Long) ?: 0L
                    add(TorrentFileEntry(path = name, lengthBytes = length))
                }
            }
            val totalBytes = files.sumOf { it.lengthBytes }

            val trackers = mutableListOf<String>()
            val announce = decodeUtf8(rootValue["announce"])
            if (announce.isNotBlank()) trackers.add(announce)
            (rootValue["announce-list"] as? List<*>)?.forEach { tier ->
                when (tier) {
                    is List<*> -> tier.forEach { entry ->
                        val url = decodeUtf8(entry)
                        if (url.isNotBlank() && url !in trackers) trackers.add(url)
                    }
                    else -> {
                        val url = decodeUtf8(tier)
                        if (url.isNotBlank() && url !in trackers) trackers.add(url)
                    }
                }
            }

            val webSeeds = mutableListOf<String>()
            when (val urlList = rootValue["url-list"]) {
                is ByteArray -> decodeUtf8(urlList).takeIf { it.isNotBlank() }?.let(webSeeds::add)
                is List<*> -> urlList.forEach { item ->
                    val url = decodeUtf8(item)
                    if (url.isNotBlank() && url !in webSeeds) webSeeds.add(url)
                }
            }

            ParsedTorrentFile(
                infoHash = infoHash,
                name = name,
                totalBytes = totalBytes,
                pieceLength = pieceLength,
                files = files,
                trackers = trackers,
                webSeeds = webSeeds,
            )
        }.getOrNull()
    }

    fun isDirectHttpUrl(raw: String): Boolean {
        val scheme = runCatching { URI(raw.trim()).scheme?.lowercase() }.getOrNull()
        return scheme == "http" || scheme == "https"
    }

    private fun decodeUtf8(value: Any?): String = when (value) {
        is ByteArray -> value.toString(Charsets.UTF_8).trim()
        is String -> value.trim()
        else -> ""
    }

    private fun sha1Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(data)
        return buildString(digest.size * 2) {
            digest.forEach { b ->
                val v = b.toInt() and 0xFF
                append(HEX_CHARS[v ushr 4])
                append(HEX_CHARS[v and 0x0F])
            }
        }
    }

    private const val HEX_CHARS = "0123456789abcdef"

    /**
     * Minimal RFC-compliant Bencode decoder that records the exact byte slice `[start, end)`
     * of the top-level `info` dictionary so SHA-1 hashing matches BitTorrent v1 infoHash.
     */
    private class BencodeDecoder(private val data: ByteArray) {
        private var pos = 0
        private var depth = 0
        var infoDictRange: Pair<Int, Int>? = null
            private set

        fun decode(): Any {
            if (pos >= data.size) throw IllegalArgumentException("Unexpected end of bencode data")
            return when (data[pos].toInt().toChar()) {
                'i' -> decodeInt()
                'l' -> decodeList()
                'd' -> decodeDict()
                in '0'..'9' -> decodeBytes()
                else -> throw IllegalArgumentException("Invalid bencode token at offset $pos")
            }
        }

        private fun decodeInt(): Long {
            pos++ // skip 'i'
            val end = indexOfByte('e'.code.toByte(), pos)
            val str = String(data, pos, end - pos, Charsets.US_ASCII)
            pos = end + 1
            return str.toLong()
        }

        private fun decodeBytes(): ByteArray {
            val colon = indexOfByte(':'.code.toByte(), pos)
            val lenStr = String(data, pos, colon - pos, Charsets.US_ASCII)
            val length = lenStr.toInt()
            if (length < 0 || colon + 1 + length > data.size) {
                throw IllegalArgumentException("Invalid bencode string length: $length")
            }
            val start = colon + 1
            val out = data.copyOfRange(start, start + length)
            pos = start + length
            return out
        }

        private fun decodeList(): List<Any> {
            pos++ // skip 'l'
            depth++
            val list = ArrayList<Any>()
            while (pos < data.size && data[pos] != 'e'.code.toByte()) {
                list.add(decode())
            }
            if (pos >= data.size) throw IllegalArgumentException("Unterminated bencode list")
            pos++ // skip 'e'
            depth--
            return list
        }

        private fun decodeDict(): Map<String, Any> {
            val isRoot = depth == 0
            pos++ // skip 'd'
            depth++
            val map = LinkedHashMap<String, Any>()
            while (pos < data.size && data[pos] != 'e'.code.toByte()) {
                val key = decodeBytes().toString(Charsets.UTF_8)
                val valueStart = pos
                val value = decode()
                val valueEnd = pos
                if (isRoot && key == "info") {
                    infoDictRange = valueStart to valueEnd
                }
                map[key] = value
            }
            if (pos >= data.size) throw IllegalArgumentException("Unterminated bencode dict")
            pos++ // skip 'e'
            depth--
            return map
        }

        private fun indexOfByte(target: Byte, from: Int): Int {
            for (i in from until data.size) {
                if (data[i] == target) return i
            }
            throw IllegalArgumentException("Delimiter not found in bencode stream")
        }
    }

    /** Utility used by tests to encode minimal Bencode payloads without external deps. */
    internal fun bencodeEncode(value: Any): ByteArray {
        val out = ByteArrayOutputStream()
        writeBencode(value, out)
        return out.toByteArray()
    }

    private fun writeBencode(value: Any, out: ByteArrayOutputStream) {
        when (value) {
            is Long -> {
                out.write("i${value}e".toByteArray(Charsets.US_ASCII))
            }
            is Int -> {
                out.write("i${value}e".toByteArray(Charsets.US_ASCII))
            }
            is String -> {
                val b = value.toByteArray(Charsets.UTF_8)
                out.write("${b.size}:".toByteArray(Charsets.US_ASCII))
                out.write(b)
            }
            is ByteArray -> {
                out.write("${value.size}:".toByteArray(Charsets.US_ASCII))
                out.write(value)
            }
            is List<*> -> {
                out.write('l'.code)
                value.forEach { if (it != null) writeBencode(it, out) }
                out.write('e'.code)
            }
            is Map<*, *> -> {
                out.write('d'.code)
                value.entries
                    .map { it.key.toString() to it.value }
                    .sortedBy { it.first }
                    .forEach { (k, v) ->
                        if (v != null) {
                            writeBencode(k, out)
                            writeBencode(v, out)
                        }
                    }
                out.write('e'.code)
            }
        }
    }
}
