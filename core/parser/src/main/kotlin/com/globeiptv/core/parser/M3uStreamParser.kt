package com.globeiptv.core.parser

import com.globeiptv.core.database.MediaEntryEntity
import okio.BufferedSource
import okio.GzipSource
import okio.buffer
import java.io.InputStream
import java.io.InputStreamReader
import java.io.BufferedReader
import java.nio.charset.Charset

class HlsManifestNotPlaylistException(message: String) : IllegalArgumentException(message)

/**
 * Zero-OOM streaming M3U / M3U8 parser capable of ingesting 1,000,000+ entries
 * with constant memory footprint on 1 GB RAM Android 8 devices.
 */
class M3uStreamParser {

    fun parseStream(
        source: BufferedSource,
        playlistId: Long,
        syncGeneration: Long,
        onEntry: (MediaEntryEntity) -> Unit,
    ): Int {
        // Detect GZIP magic bytes (0x1F 0x8B)
        val effectiveSource = if (source.request(2) &&
            source.buffer[0] == 0x1f.toByte() &&
            source.buffer[1] == 0x8b.toByte()
        ) {
            GzipSource(source).buffer()
        } else {
            source
        }

        // Sniff BOM / UTF-8 vs Windows-1256 (Arabic legacy M3U encoding)
        val charset = detectCharset(effectiveSource)
        val reader = BufferedReader(InputStreamReader(effectiveSource.inputStream(), charset), 32 * 1024)

        var pendingTitle: String? = null
        var pendingGroup = "Uncategorized"
        var pendingLogo: String? = null
        var pendingTvgId: String? = null
        var pendingUserAgent: String? = null
        var pendingReferrer: String? = null
        var count = 0
        var sawExtInf = false

        reader.useLines { lines ->
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue

                if (line.startsWith("#")) {
                    // Guard against accidentally importing a single-channel HLS media manifest (.m3u8)
                    if (!sawExtInf && (
                            line.startsWith("#EXT-X-TARGETDURATION") ||
                                line.startsWith("#EXT-X-STREAM-INF") ||
                                line.startsWith("#EXT-X-MEDIA-SEQUENCE")
                            )
                    ) {
                        throw HlsManifestNotPlaylistException(
                            "This .m3u8 URL is a single-stream HLS media manifest, not a channel playlist.",
                        )
                    }

                    when {
                        line.startsWith("#EXTINF:", ignoreCase = true) -> {
                            sawExtInf = true
                            val commaIdx = findTitleComma(line)
                            val metaPart = if (commaIdx > 0) line.substring(8, commaIdx) else line.substring(8)
                            val titlePart = if (commaIdx > 0 && commaIdx + 1 < line.length) {
                                line.substring(commaIdx + 1).trim()
                            } else {
                                ""
                            }

                            pendingTvgId = extractAttr(metaPart, "tvg-id")
                            pendingLogo = extractAttr(metaPart, "tvg-logo")
                            val groupAttr = extractAttr(metaPart, "group-title")
                            pendingGroup = if (!groupAttr.isNullOrBlank()) groupAttr else "Uncategorized"
                            val tvgName = extractAttr(metaPart, "tvg-name")
                            pendingTitle = titlePart.ifBlank { tvgName ?: "Untitled" }
                        }

                        line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                            val grp = line.substring(8).trim()
                            if (grp.isNotEmpty()) pendingGroup = grp
                        }

                        line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                            val opt = line.substring(11).trim()
                            when {
                                opt.startsWith("http-user-agent=", ignoreCase = true) ->
                                    pendingUserAgent = opt.substringAfter("=").trim()

                                opt.startsWith("http-referrer=", ignoreCase = true) ->
                                    pendingReferrer = opt.substringAfter("=").trim()
                            }
                        }
                    }
                    continue
                }

                // Stream URL line
                if (pendingTitle != null || line.startsWith("http://", true) || line.startsWith("https://", true) || line.startsWith("rtmp://", true)) {
                    val rawTitle = pendingTitle ?: line.substringAfterLast('/').ifBlank { "Channel ${count + 1}" }
                    val analyzed = TitleNormalizer.analyze(rawTitle, pendingGroup, line)
                    val contentKey = TitleNormalizer.computeContentKey(line, analyzed.searchTitle, analyzed.contentType)

                    onEntry(
                        MediaEntryEntity(
                            playlistId = playlistId,
                            contentKey = contentKey,
                            title = analyzed.cleanTitle,
                            searchTitle = analyzed.searchTitle,
                            groupName = pendingGroup,
                            streamUrl = line,
                            logoUrl = pendingLogo,
                            contentType = analyzed.contentType.name,
                            isAdult = if (analyzed.isAdult) 1 else 0,
                            seriesKey = analyzed.seriesKey,
                            season = analyzed.season,
                            episode = analyzed.episode,
                            year = analyzed.year,
                            httpUserAgent = pendingUserAgent,
                            httpReferrer = pendingReferrer,
                            tvgId = pendingTvgId,
                            syncGeneration = syncGeneration,
                        ),
                    )
                    count++

                    // Reset per-entry state
                    pendingTitle = null
                    pendingGroup = "Uncategorized"
                    pendingLogo = null
                    pendingTvgId = null
                    pendingUserAgent = null
                    pendingReferrer = null
                }
            }
        }
        return count
    }

    private fun detectCharset(source: BufferedSource): Charset {
        val peek = source.peek()
        val sampleBytes = ByteArray(4096)
        var readTotal = 0
        while (readTotal < sampleBytes.size) {
            val n = peek.read(sampleBytes, readTotal, sampleBytes.size - readTotal)
            if (n <= 0) break
            readTotal += n
        }
        if (readTotal >= 3 &&
            sampleBytes[0] == 0xEF.toByte() &&
            sampleBytes[1] == 0xBB.toByte() &&
            sampleBytes[2] == 0xBF.toByte()
        ) {
            source.skip(3)
            return Charsets.UTF_8
        }
        return if (isValidUtf8(sampleBytes, readTotal)) {
            Charsets.UTF_8
        } else {
            runCatching { Charset.forName("windows-1256") }.getOrDefault(Charsets.ISO_8859_1)
        }
    }

    private fun isValidUtf8(bytes: ByteArray, length: Int): Boolean {
        var i = 0
        while (i < length) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b <= 0x7F -> i++
                b in 0xC2..0xDF -> {
                    if (i + 1 >= length) return true
                    if ((bytes[i + 1].toInt() and 0xC0) != 0x80) return false
                    i += 2
                }
                b in 0xE0..0xEF -> {
                    if (i + 2 >= length) return true
                    if ((bytes[i + 1].toInt() and 0xC0) != 0x80 || (bytes[i + 2].toInt() and 0xC0) != 0x80) return false
                    i += 3
                }
                b in 0xF0..0xF4 -> {
                    if (i + 3 >= length) return true
                    if ((bytes[i + 1].toInt() and 0xC0) != 0x80 || (bytes[i + 2].toInt() and 0xC0) != 0x80 || (bytes[i + 3].toInt() and 0xC0) != 0x80) return false
                    i += 4
                }
                else -> return false
            }
        }
        return true
    }

    private fun findTitleComma(line: String): Int {
        var inQuotes = false
        for (i in 8 until line.length) {
            val c = line[i]
            if (c == '"') inQuotes = !inQuotes
            else if (c == ',' && !inQuotes) return i
        }
        return -1
    }

    private fun extractAttr(meta: String, key: String): String? {
        val idx = meta.indexOf("$key=\"", ignoreCase = true)
        if (idx < 0) return null
        val start = idx + key.length + 2
        val end = meta.indexOf('"', start)
        if (end < 0) return null
        return meta.substring(start, end).trim().takeIf { it.isNotEmpty() }
    }
}
