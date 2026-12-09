package com.globeiptv.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ContentType {
    LIVE,
    MOVIE,
    SERIES_EPISODE,
}

@Serializable
enum class DiscoveryCategory {
    MOVIES,
    TV_SERIES,
    KOREAN_DRAMA,
    KIDS_ANIMATION,
}

@Serializable
data class DiscoveryItem(
    val id: String,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    val genres: List<String> = emptyList(),
    val synopsis: String? = null,
    val contentType: ContentType,
    val category: DiscoveryCategory,
    val imdbId: String? = null,
    val tvmazeId: String? = null,
    val attribution: String = "",
)

data class Playlist(
    val id: Long = 0L,
    val name: String,
    val sourceUri: String,
    val enabled: Boolean = true,
    val activeGeneration: Long = 0L,
    val entryCount: Int = 0,
    val lastSyncedAt: Long = 0L,
    val userAgent: String? = null,
)

data class MediaItem(
    val id: Long = 0L,
    val playlistId: Long,
    val contentKey: String,
    val title: String,
    val searchTitle: String,
    val groupName: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val contentType: ContentType,
    val isAdult: Boolean = false,
    val seriesKey: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    val httpUserAgent: String? = null,
    val httpReferrer: String? = null,
    val tvgId: String? = null,
    val syncGeneration: Long = 0L,
)

data class SeriesGroup(
    val playlistId: Long,
    val seriesKey: String,
    val displayTitle: String,
    val groupName: String,
    val posterUrl: String? = null,
    val year: Int? = null,
    val episodeCount: Int = 0,
    val isAdult: Boolean = false,
)

data class GroupPreference(
    val playlistId: Long,
    val groupName: String,
    val isHidden: Boolean = false,
    val isPinned: Boolean = false,
    val forcedContentType: ContentType? = null,
    val isAdultOverride: Boolean? = null,
)

data class UserMediaState(
    val contentKey: String,
    val isFavorite: Boolean = false,
    val lastWatchedAt: Long = 0L,
    val resumePositionMs: Long = 0L,
    val durationMs: Long = 0L,
)

@Serializable
data class CastMember(
    val name: String,
    val role: String = "Cast",
    val photoUrl: String? = null,
)

@Serializable
data class MetadataRecord(
    val cacheKey: String,
    val normalizedTitle: String,
    val year: Int? = null,
    val contentType: ContentType,
    val displayTitle: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val rating: Double? = null,
    val imdbRating: Double? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val castMembers: List<CastMember> = emptyList(),
    val director: String? = null,
    val writers: List<String> = emptyList(),
    val runtime: String? = null,
    val awards: String? = null,
    val trailerYoutubeId: String? = null,
    val synopsisAr: String? = null,
    val synopsisEn: String? = null,
    val tvmazeId: String? = null,
    val wikidataId: String? = null,
    val imdbId: String? = null,
    val tmdbId: String? = null,
    val attribution: String = "",
    val fetchedAt: Long = 0L,
)

@Serializable
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ARABIC("ar"),
    ENGLISH("en"),
}

@Serializable
data class AppSettings(
    val language: AppLanguage = AppLanguage.SYSTEM,
    val imdbEnrichmentEnabled: Boolean = true,
    val autoResumePlayback: Boolean = true,
    val lowRamBufferMode: Boolean = true,
    val hideWatchedItems: Boolean = false,
    val signedInUserName: String = "",
    val optionalTmdbApiKey: String = "",
    val optionalOmdbApiKey: String = "",
    val updateManifestUrl: String = "",
)

@Serializable
data class ScraperSearchConfig(
    val urlTemplate: String,
    val method: String = "GET",
    val resultSelector: String = "",
    val titleAttr: String = "title",
    val hrefAttr: String = "href",
)

@Serializable
data class ScraperExtractConfig(
    val mode: String = "css",
    val streamSelector: String = "",
    val streamAttr: String = "src",
    val regexFallback: String? = null,
)

@Serializable
data class ScraperProviderConfig(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val priority: Int = 100,
    val supports: List<String> = listOf("movie", "series"),
    val baseUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val search: ScraperSearchConfig,
    val extract: ScraperExtractConfig,
)

data class StreamCandidate(
    val sourceName: String,
    val streamUrl: String,
    val qualityLabel: String = "Auto",
    val headers: Map<String, String> = emptyMap(),
    val isDirectM3u: Boolean = false,
)

sealed interface ProviderResult {
    data class Success(val providerId: String, val candidates: List<StreamCandidate>) : ProviderResult
    data class Empty(val providerId: String) : ProviderResult
    data class Blocked(val providerId: String, val reason: String) : ProviderResult
    data class Error(val providerId: String, val message: String) : ProviderResult
}

data class ImportProgress(
    val playlistId: Long,
    val parsedCount: Int,
    val insertedCount: Int,
    val isComplete: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface PairingPayload {
    data class PlaylistUrl(val name: String, val url: String) : PairingPayload
    data class PlaylistFile(val name: String, val filePath: String) : PairingPayload
    data class ProvidersJson(val rawJson: String) : PairingPayload
}
