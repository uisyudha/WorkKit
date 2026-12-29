package com.workkit.workbench.feature.downloads

import java.net.URI
import java.net.URLDecoder

data class ParsedMagnetInfo(
    val infoHash: String,
    val displayName: String,
    val trackers: List<String>,
    val webSeeds: List<String>,
    val magnetUri: String,
)

/**
 * Pure Kotlin magnet URI parser mirroring `src/utils/torrentParser.ts`.
 * Note: P2P BitTorrent piece downloading is not bundled in this build; magnet metadata
 * (infoHash, display name, trackers, web seeds) is extracted cleanly for inspection.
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

    fun isDirectHttpUrl(raw: String): Boolean {
        val scheme = runCatching { URI(raw.trim()).scheme?.lowercase() }.getOrNull()
        return scheme == "http" || scheme == "https"
    }
}
