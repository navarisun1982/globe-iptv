package com.globeiptv.core.player

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.abs

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

data class SubtitleCueTiming(
    val cueCount: Int,
    val firstCueStartMs: Long,
    val lastCueEndMs: Long,
)

data class ScoredSubtitle(
    val subtitle: OnlineSubtitle,
    val score: Int,
    val syncReason: String,
    val rawUtf8Text: String? = null,
)

/**
 * Smart subtitle decoding, release-aware sync scoring, duration-alignment verification,
 * and millisecond-accurate SRT/VTT timestamp shifting.
 */
object SubtitleSyncEngine {

    private val SRT_TIMESTAMP_LINE = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""",
    )

    private val VTT_SHORT_TIMESTAMP_LINE = Regex(
        """(?<!\d:)(\d{2}):(\d{2})\.(\d{1,3})\s*-->\s*(\d{2}):(\d{2})\.(\d{1,3})""",
    )

    private val ASS_TAG_REGEX = Regex("""\{\\[^}]*\}""")
    private val HTML_TAG_REGEX = Regex("""</?(?:i|b|u|s|font|c|v|ruby|rt|span|div)[^>]*>""", RegexOption.IGNORE_CASE)

    /**
     * Parses any SRT or WebVTT text into a sorted list of clean [SubtitleCue]s for instant,
     * zero-rebuffer rendering across HLS, DASH, MP4, and MKV streams.
     */
    fun parseCues(rawText: String): List<SubtitleCue> {
        if (rawText.isBlank()) return emptyList()
        val normalized = rawText
            .trimStart('\uFEFF')
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        val lines = normalized.split('\n')
        val cues = ArrayList<SubtitleCue>(512)
        var i = 0
        val n = lines.size
        while (i < n) {
            val line = lines[i].trim()
            if (line.isEmpty() || line.startsWith("WEBVTT", ignoreCase = true) ||
                line.startsWith("NOTE", ignoreCase = true) ||
                line.startsWith("STYLE", ignoreCase = true) ||
                line.startsWith("REGION", ignoreCase = true)
            ) {
                i++
                continue
            }
            val fullMatch = SRT_TIMESTAMP_LINE.find(line)
            val shortMatch = if (fullMatch == null) VTT_SHORT_TIMESTAMP_LINE.find(line) else null
            if (fullMatch != null || shortMatch != null) {
                val startMs: Long
                val endMs: Long
                if (fullMatch != null) {
                    startMs = toMs(
                        fullMatch.groupValues[1],
                        fullMatch.groupValues[2],
                        fullMatch.groupValues[3],
                        fullMatch.groupValues[4],
                    )
                    endMs = toMs(
                        fullMatch.groupValues[5],
                        fullMatch.groupValues[6],
                        fullMatch.groupValues[7],
                        fullMatch.groupValues[8],
                    )
                } else {
                    val m = shortMatch!!
                    startMs = toMs("0", m.groupValues[1], m.groupValues[2], m.groupValues[3])
                    endMs = toMs("0", m.groupValues[4], m.groupValues[5], m.groupValues[6])
                }
                i++
                val textBuilder = StringBuilder()
                while (i < n) {
                    val textLine = lines[i]
                    if (textLine.isBlank()) {
                        i++
                        break
                    }
                    // Guard against missing blank line between cues
                    if (SRT_TIMESTAMP_LINE.containsMatchIn(textLine) || VTT_SHORT_TIMESTAMP_LINE.containsMatchIn(textLine)) {
                        break
                    }
                    val cleanedLine = cleanCueLine(textLine)
                    if (cleanedLine.isNotEmpty()) {
                        if (textBuilder.isNotEmpty()) textBuilder.append('\n')
                        textBuilder.append(cleanedLine)
                    }
                    i++
                }
                val finalText = textBuilder.toString().trim()
                if (finalText.isNotEmpty() && endMs > startMs) {
                    cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = finalText))
                }
            } else {
                i++
            }
        }
        if (cues.size > 1) {
            cues.sortBy { it.startMs }
        }
        return cues
    }

    private fun cleanCueLine(raw: String): String {
        return raw
            .replace(ASS_TAG_REGEX, "")
            .replace(HTML_TAG_REGEX, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .trim()
    }

    /**
     * Binary-searches a sorted cue list to return all subtitle lines active at [positionMs],
     * or null when no cue is active. Handles overlapping cues cleanly.
     */
    fun findActiveText(cues: List<SubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty() || positionMs < 0L) return null
        // Find rightmost cue whose startMs <= positionMs
        var lo = 0
        var hi = cues.lastIndex
        var idx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].startMs <= positionMs) {
                idx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if (idx < 0) return null
        // Scan backwards slightly to catch any overlapping cues that started earlier and haven't ended yet
        var firstActive = idx
        var probe = idx - 1
        while (probe >= 0 && (idx - probe) <= 6) {
            if (positionMs < cues[probe].endMs) {
                firstActive = probe
            }
            probe--
        }
        var active: StringBuilder? = null
        for (k in firstActive..idx) {
            val c = cues[k]
            if (positionMs in c.startMs until c.endMs) {
                if (active == null) {
                    active = StringBuilder(c.text)
                } else {
                    active.append('\n').append(c.text)
                }
            }
        }
        return active?.toString()
    }

    /**
     * Decodes raw subtitle bytes cleanly to UTF-8, automatically handling UTF-8 BOM
     * and legacy Windows-1256 (CP1256) Arabic subtitle files so Arabic never renders as mojibake.
     */
    fun decodeToUtf8(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // Strip UTF-8 BOM if present
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        val utf8 = String(bytes, StandardCharsets.UTF_8)
        // If UTF-8 decoding produces replacement chars (U+FFFD), fall back to Windows-1256 (Arabic)
        val replacementCount = utf8.count { it == '\uFFFD' }
        if (replacementCount >= 3) {
            val cp1256 = runCatching {
                String(bytes, Charset.forName("windows-1256"))
            }.getOrNull()
            if (cp1256 != null && cp1256.any { it in '\u0600'..'\u06FF' }) {
                return cp1256
            }
        }
        return utf8
    }

    /**
     * Scores a subtitle candidate by release quality & compatibility with streaming sources
     * (WEB-DL / WEBRip / 1080p / 720p match almost all modern HLS/MP4 streams; CAM/TS/Extended
     * cuts frequently drift out of sync).
     */
    fun scoreReleaseMatch(
        fileNameOrLabel: String,
        streamHint: String = "",
    ): Int {
        val lower = fileNameOrLabel.lowercase(Locale.US)
        val hintLower = streamHint.lowercase(Locale.US)
        var score = 50

        // Prefer standard streaming rips (WEB-DL / WEBRip / NF / AMZN / DSNP / BluRay)
        if (lower.contains("web-dl") || lower.contains("webdl") || lower.contains("webrip") || lower.contains("web.")) {
            score += 22
        }
        if (lower.contains("nf.") || lower.contains("netflix") || lower.contains("amzn") || lower.contains("dsnp") || lower.contains("atvp")) {
            score += 12
        }
        if (lower.contains("bluray") || lower.contains("brrip") || lower.contains("bdrip")) {
            score += 10
        }
        if (lower.contains("1080p") || lower.contains("720p") || lower.contains("2160p") || lower.contains("4k")) {
            score += 6
        }
        if (lower.contains("x264") || lower.contains("h264") || lower.contains("x265") || lower.contains("hevc")) {
            score += 4
        }

        // Strongly penalize CAM / Telesync / Screener / Alternate Cuts unless stream also matches
        val badKeywords = listOf("cam", "hdcam", "telesync", "hdts", "dvdscr", "workprint", "telecine")
        if (badKeywords.any { Regex("""\b$it\b""").containsMatchIn(lower) }) {
            score -= 40
        }
        val altCutKeywords = listOf("extended", "director", "unrated", "imax", "remastered")
        for (kw in altCutKeywords) {
            if (lower.contains(kw) && !hintLower.contains(kw)) {
                score -= 18
            }
        }
        // Penalize 25fps PAL subtitles when playing standard 23.976fps streams
        if (lower.contains("25fps") || lower.contains("pal")) {
            score -= 15
        }
        // Penalize hearing-impaired (HI) slightly when non-HI exists
        if (lower.contains(".hi.") || lower.contains("[hi]") || lower.contains("(hi)")) {
            score -= 4
        }
        // Bonus if stream hint shares tokens (e.g. both say WEB-DL or BluRay)
        if (hintLower.contains("bluray") && lower.contains("bluray")) score += 15
        if (hintLower.contains("web") && lower.contains("web")) score += 10

        return score
    }

    /**
     * Parses SRT/VTT cue timestamps to inspect first cue, last cue, and cue count.
     */
    fun inspectTiming(rawSubtitleText: String): SubtitleCueTiming? {
        var count = 0
        var firstStart = Long.MAX_VALUE
        var lastEnd = 0L

        for (match in SRT_TIMESTAMP_LINE.findAll(rawSubtitleText)) {
            val startMs = toMs(
                match.groupValues[1],
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4],
            )
            val endMs = toMs(
                match.groupValues[5],
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8],
            )
            if (startMs < firstStart) firstStart = startMs
            if (endMs > lastEnd) lastEnd = endMs
            count++
        }

        if (count == 0) {
            for (match in VTT_SHORT_TIMESTAMP_LINE.findAll(rawSubtitleText)) {
                val startMs = toMs("0", match.groupValues[1], match.groupValues[2], match.groupValues[3])
                val endMs = toMs("0", match.groupValues[4], match.groupValues[5], match.groupValues[6])
                if (startMs < firstStart) firstStart = startMs
                if (endMs > lastEnd) lastEnd = endMs
                count++
            }
        }

        if (count == 0) return null
        return SubtitleCueTiming(
            cueCount = count,
            firstCueStartMs = firstStart,
            lastCueEndMs = lastEnd,
        )
    }

    /**
     * Scores how well a parsed subtitle's duration aligns with the playing video's real duration.
     * Detects Extended/Theatrical cut mismatches and 25fps vs 23.976fps drift automatically!
     */
    fun scoreDurationAlignment(
        timing: SubtitleCueTiming?,
        videoDurationMs: Long,
    ): Pair<Int, String> {
        if (timing == null || timing.cueCount < 10) {
            return -50 to "Incomplete/empty subtitle"
        }
        if (videoDurationMs <= 60_000L) {
            return 10 to "Parsed ${timing.cueCount} cues"
        }

        val ratio = timing.lastCueEndMs.toDouble() / videoDurationMs.toDouble()
        val diffMinutes = abs(videoDurationMs - timing.lastCueEndMs) / 60_000.0

        return when {
            // Subtitle ends past the video -> definitely wrong cut or wrong episode!
            ratio > 1.03 -> -45 to "Out of sync (sub longer than video)"
            // Ideal: last dialogue cue lands at 84%..101% of video duration (before end credits)
            ratio in 0.84..1.01 -> {
                val closenessBonus = (30 - (abs(0.93 - ratio) * 120).toInt()).coerceIn(12, 30)
                closenessBonus to "Synced (${(ratio * 100).toInt()}% match)"
            }
            // Close to 25fps vs 23.976fps ratio (~0.96 -> 0.80..0.84 with long credits)
            ratio in 0.75..0.84 -> 6 to "Possible slight offset (${diffMinutes.toInt()}m)"
            // Way too short -> wrong episode, trailer, or truncated subtitle
            else -> -35 to "Duration mismatch (${(ratio * 100).toInt()}%)"
        }
    }

    /**
     * Shifts every timestamp in an SRT or VTT file by [offsetMs] (positive delays subtitles,
     * negative advances them). Never produces negative timestamps (clamped at 00:00:00,000).
     */
    fun shiftTimestamps(rawText: String, offsetMs: Long): String {
        if (offsetMs == 0L) return rawText
        val isVtt = rawText.trimStart().startsWith("WEBVTT", ignoreCase = true)
        val sep = if (isVtt) '.' else ','

        val shiftedFull = SRT_TIMESTAMP_LINE.replace(rawText) { m ->
            val start = (toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4]) + offsetMs)
                .coerceAtLeast(0L)
            val end = (toMs(m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8]) + offsetMs)
                .coerceAtLeast(start + 100L)
            "${formatMs(start, sep)} --> ${formatMs(end, sep)}"
        }

        return if (isVtt) {
            VTT_SHORT_TIMESTAMP_LINE.replace(shiftedFull) { m ->
                val start = (toMs("0", m.groupValues[1], m.groupValues[2], m.groupValues[3]) + offsetMs)
                    .coerceAtLeast(0L)
                val end = (toMs("0", m.groupValues[4], m.groupValues[5], m.groupValues[6]) + offsetMs)
                    .coerceAtLeast(start + 100L)
                "${formatMs(start, '.')} --> ${formatMs(end, '.')}"
            }
        } else {
            shiftedFull
        }
    }

    private fun toMs(h: String, m: String, s: String, ms: String): Long {
        val hours = h.toLongOrNull() ?: 0L
        val mins = m.toLongOrNull() ?: 0L
        val secs = s.toLongOrNull() ?: 0L
        val millis = ms.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((hours * 3600L) + (mins * 60L) + secs) * 1000L + millis
    }

    private fun formatMs(totalMs: Long, decimalSep: Char): String {
        val clamped = totalMs.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val mins = (clamped % 3_600_000L) / 60_000L
        val secs = (clamped % 60_000L) / 1_000L
        val ms = clamped % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d%c%03d", hours, mins, secs, decimalSep, ms)
    }
}
