package com.globeiptv.core.model

import java.util.Locale

data class SourceBadgeInfo(
    val qualityBadge: String,
    val protocolBadge: String,
    val languageBadge: String,
    val isArabicSubbed: Boolean,
    val score: Int,
)

/**
 * Classifies and ranks stream candidates so the highest-quality, fastest-starting,
 * and best language-matched sources always appear at the top of Sources screens.
 */
object StreamSourceRanker {

    private val ARABIC_PROVIDER_KEYWORDS = listOf(
        "wecima",
        "wemycima",
        "cimalight",
        "esheeq",
        "3sk",
        "ahwak",
        "topcenima",
        "topcinema",
        "akwam",
        "myseed",
        "fushaar",
        "fussshaaar",
        "tuktuk",
        "laroza",
        "asia2tv",
        "aradrama",
        "arabseed",
        "fasel",
        "cima",
        "egybest",
        "shahid",
        "مترجم",
        "عربي",
    )

    fun analyze(candidate: StreamCandidate, preferArabic: Boolean = false): SourceBadgeInfo {
        val metaLower = "${candidate.qualityLabel} ${candidate.sourceName}".lowercase(Locale.US)
        val combined = "$metaLower ${candidate.streamUrl}".lowercase(Locale.US)
        val urlLower = candidate.streamUrl.lowercase(Locale.US)

        val qualityBadge = when {
            Regex("""\b(2160p?|4k|uhd)\b""").containsMatchIn(combined) -> "4K"
            Regex("""\b(1080p?|fhd)\b""").containsMatchIn(combined) -> "1080p"
            Regex("""\b(720p?|hd)\b""").containsMatchIn(combined) -> "720p"
            Regex("""\b(480p?|sd)\b""").containsMatchIn(combined) -> "480p"
            Regex("""\b360p?\b""").containsMatchIn(combined) -> "360p"
            urlLower.contains(".m3u8") || urlLower.contains("/hls/") -> "HLS"
            urlLower.contains(".mpd") -> "DASH"
            urlLower.contains(".mp4") -> "MP4"
            else -> candidate.qualityLabel.takeIf { it.isNotBlank() && it.length <= 10 } ?: "Auto"
        }

        val protocolBadge = when {
            candidate.isDirectM3u -> "M3U Direct"
            urlLower.contains(".m3u8") || urlLower.contains("/hls/") || urlLower.contains("m3u8?") -> "HLS"
            urlLower.contains(".mpd") -> "DASH"
            urlLower.contains(".mp4") -> "MP4"
            urlLower.contains(".mkv") -> "MKV"
            else -> "Direct Stream"
        }

        val hasArabicChars = candidate.sourceName.any { it in '\u0600'..'\u06FF' }
        val isArabicSubbed = hasArabicChars ||
            ARABIC_PROVIDER_KEYWORDS.any { metaLower.contains(it) || urlLower.contains(it) } ||
            Regex("""\b(ar|ara|arabic|subbed_ar)\b""").containsMatchIn(metaLower)

        val languageBadge = if (isArabicSubbed) "مترجم عربي" else "Original"

        var score = when (qualityBadge) {
            "4K" -> 420
            "1080p" -> 340
            "720p" -> 260
            "HLS" -> 230
            "DASH" -> 220
            "MP4" -> 200
            "480p" -> 150
            "360p" -> 100
            else -> 180
        }
        if (candidate.isDirectM3u) score += 150
        when (protocolBadge) {
            "HLS" -> score += 60
            "DASH" -> score += 50
            "MP4" -> score += 40
        }
        if (preferArabic && isArabicSubbed) {
            score += 35
        }

        return SourceBadgeInfo(
            qualityBadge = qualityBadge,
            protocolBadge = protocolBadge,
            languageBadge = languageBadge,
            isArabicSubbed = isArabicSubbed,
            score = score,
        )
    }

    fun rankCandidates(
        candidates: List<StreamCandidate>,
        preferArabic: Boolean = false,
    ): List<StreamCandidate> {
        return candidates
            .distinctBy { it.streamUrl to it.headers }
            .sortedByDescending { analyze(it, preferArabic = preferArabic).score }
    }
}
