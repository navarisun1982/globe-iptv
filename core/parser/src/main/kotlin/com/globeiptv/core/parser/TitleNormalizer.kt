package com.globeiptv.core.parser

import com.globeiptv.core.model.ContentType
import java.security.MessageDigest

data class ParsedTitleInfo(
    val cleanTitle: String,
    val searchTitle: String,
    val year: Int?,
    val contentType: ContentType,
    val seriesKey: String?,
    val season: Int?,
    val episode: Int?,
    val isAdult: Boolean,
)

object TitleNormalizer {
    private val NOISE_PREFIX_REGEX = Regex("""^(\[[^\]]+]|\([^)]+\)|\|[^|]+\||[A-Z]{2,3}\s*[-:|])\s*""")
    private val QUALITY_TAG_REGEX = Regex("""\b(4K|UHD|FHD|HD|SD|HEVC|H\.?265|H\.?264|1080p|720p|480p|WEB-DL|BLURAY|MULTI|VIP|RAW)\b""", RegexOption.IGNORE_CASE)
    private val YEAR_REGEX = Regex("""[\(\[\s](19\d{2}|20\d{2})[\)\]\s]?""")
    private val SERIES_LATIN_REGEX = Regex("""(?i)\bS(\d{1,2})\s*[-._ ]?E(\d{1,3})\b|\b(\d{1,2})x(\d{1,3})\b""")
    private val SERIES_ARABIC_REGEX = Regex("""(?:الموسم|جزء|موسم)\s*(\d{1,2})\s*(?:الحلقة|حلقة|ح)\s*(\d{1,3})|(?:الحلقة|حلقة)\s*(\d{1,3})""")
    private val ARABIC_DIACRITICS_REGEX = Regex("""[\u064B-\u065F\u0670\u0640]""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    private val ADULT_GROUP_KEYWORDS = listOf(
        "adult", "xxx", "18+", "+18", "porn", "erotic", "nsfw", "for adults", "للكبار", "اباحي",
    )

    private val VOD_URL_EXTENSIONS = listOf(".mp4", ".mkv", ".avi", ".mov", ".m4v", ".webm")

    fun normalizeForSearch(raw: String): String {
        var s = raw.lowercase()
        s = ARABIC_DIACRITICS_REGEX.replace(s, "")
        s = s.replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
        s = s.replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        return MULTI_SPACE_REGEX.replace(s, " ").trim()
    }

    fun analyze(rawTitle: String, groupName: String, streamUrl: String): ParsedTitleInfo {
        var clean = rawTitle.trim()
        while (NOISE_PREFIX_REGEX.containsMatchIn(clean)) {
            val next = NOISE_PREFIX_REGEX.replaceFirst(clean, "").trim()
            if (next.isEmpty() || next == clean) break
            clean = next
        }
        clean = QUALITY_TAG_REGEX.replace(clean, " ")
        clean = MULTI_SPACE_REGEX.replace(clean, " ").trim()
        if (clean.isEmpty()) clean = rawTitle.trim()

        val year = YEAR_REGEX.find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val isAdult = isAdultGroup(groupName)

        val latinSeries = SERIES_LATIN_REGEX.find(clean)
        val arabicSeries = if (latinSeries == null) SERIES_ARABIC_REGEX.find(clean) else null

        if (latinSeries != null) {
            val season = (latinSeries.groupValues[1].ifEmpty { latinSeries.groupValues[3] }).toIntOrNull() ?: 1
            val episode = (latinSeries.groupValues[2].ifEmpty { latinSeries.groupValues[4] }).toIntOrNull() ?: 1
            val showTitle = clean.substring(0, latinSeries.range.first).trim().ifEmpty { clean }
            val seriesKey = normalizeForSearch(showTitle)
            return ParsedTitleInfo(
                cleanTitle = clean,
                searchTitle = normalizeForSearch(clean),
                year = year,
                contentType = ContentType.SERIES_EPISODE,
                seriesKey = seriesKey,
                season = season,
                episode = episode,
                isAdult = isAdult,
            )
        }

        if (arabicSeries != null) {
            val season = arabicSeries.groupValues[1].toIntOrNull() ?: 1
            val episode = (arabicSeries.groupValues[2].ifEmpty { arabicSeries.groupValues[3] }).toIntOrNull() ?: 1
            val showTitle = clean.substring(0, arabicSeries.range.first).trim().ifEmpty { clean }
            val seriesKey = normalizeForSearch(showTitle)
            return ParsedTitleInfo(
                cleanTitle = clean,
                searchTitle = normalizeForSearch(clean),
                year = year,
                contentType = ContentType.SERIES_EPISODE,
                seriesKey = seriesKey,
                season = season,
                episode = episode,
                isAdult = isAdult,
            )
        }

        val lowerUrl = streamUrl.lowercase()
        val lowerGroup = groupName.lowercase()
        val isMovie = VOD_URL_EXTENSIONS.any { lowerUrl.contains(it) } ||
            lowerUrl.contains("/movie/") ||
            lowerGroup.contains("movie") ||
            lowerGroup.contains("vod") ||
            lowerGroup.contains("افلام") ||
            lowerGroup.contains("أفلام") ||
            lowerGroup.contains("film")

        return ParsedTitleInfo(
            cleanTitle = clean,
            searchTitle = normalizeForSearch(clean),
            year = year,
            contentType = if (isMovie) ContentType.MOVIE else ContentType.LIVE,
            seriesKey = null,
            season = null,
            episode = null,
            isAdult = isAdult,
        )
    }

    fun isAdultGroup(groupName: String): Boolean {
        val lower = groupName.lowercase()
        return ADULT_GROUP_KEYWORDS.any { lower.contains(it) }
    }

    fun computeContentKey(streamUrl: String, normalizedTitle: String, contentType: ContentType): String {
        val input = if (streamUrl.isNotBlank()) streamUrl.trim() else "$normalizedTitle|${contentType.name}"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(64) {
            for (b in digest) {
                append(((b.toInt() ushr 4) and 0xF).toString(16))
                append((b.toInt() and 0xF).toString(16))
            }
        }
    }
}
