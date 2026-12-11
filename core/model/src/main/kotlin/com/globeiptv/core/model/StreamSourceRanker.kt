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
        val combined = "${candidate.qualityLabel} ${candidate.sourceName} ${candidate.streamUrl}".lowercase(Locale.US)
        val urlLower = candidate.streamUrl.lowercase(Locale.US)

        val qualityBadge = when {
            combined.contains("2160") || combined.contains("4k") || combined.contains("uhd") -> "4K"
            combined.contains("1080") || combined.contains("fhd") -> "1080p"
            combined.contains("720") || Regex("""\bhd\b""").containsMatchIn(combined) -> "720p"
            combined.contains("480") || Regex("""\bsd\b""").containsMatchIn(combined) -> "480p"
            combined.contains("360") -> "360p"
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
            ARABIC_PROVIDER_KEYWORDS.any { combined.contains(it) } ||
            Regex("""\b(ar|ara|arabic|subbed_ar)\b""").containsMatchIn(combined)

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
            .distinctBy { it.streamUrl }
            .sortedByDescending { analyze(it, preferArabic = preferArabic).score }
    }
}
