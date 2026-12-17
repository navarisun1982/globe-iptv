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
    ARABIC,
    KOREAN_DRAMA,
    INDIAN,
    TURKISH,
    KIDS_ANIMATION,
}

@Serializable
enum class CategorySubFilter {
    ALL,
    MOVIES,
    SERIES,
    PROGRAMS,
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
    val totalSeasons: Int? = null,
    val seasonEpisodeCounts: Map<Int, Int> = emptyMap(),
    val seasons: List<SeasonInfo> = emptyList(),
    val attribution: String = "",
    val fetchedAt: Long = 0L,
)

@Serializable
data class SeasonInfo(
    val seasonNumber: Int,
    val name: String,
    val overview: String? = null,
    val airDate: String? = null,
    val episodeCount: Int = 0,
    val posterUrl: String? = null,
    val rating: Double? = null,
)

@Serializable
data class SeasonEpisodeInfo(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String? = null,
    val stillUrl: String? = null,
    val runtimeMinutes: Int? = null,
    val airDate: String? = null,
    val rating: Double? = null,
)

@Serializable
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ARABIC("ar"),
    ENGLISH("en"),
}

@Serializable
enum class StreamingService(val displayName: String, val matchKeywords: List<String>) {
    NETFLIX("Netflix", listOf("netflix")),
    DISNEY_PLUS("Disney+", listOf("disney+", "disney plus", "disney")),
    PRIME_VIDEO("Prime Video", listOf("amazon", "prime video")),
    APPLE_TV("Apple TV+", listOf("apple tv+", "apple tv")),
    MAX("Max", listOf("hbo", "max")),
    HULU("Hulu", listOf("hulu")),
    PARAMOUNT("Paramount+", listOf("paramount+", "paramount")),
}

@Serializable
enum class DiscoverTypeFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("TV Series"),
}

@Serializable
enum class DiscoverSortOption(val label: String) {
    POPULARITY("Popularity"),
    RELEASE_DATE("Release Date"),
    TOP_RATED("Top Rated"),
}

data class DiscoverFilterState(
    val type: DiscoverTypeFilter = DiscoverTypeFilter.ALL,
    val genre: String? = null,
    val year: Int? = null,
    val network: StreamingService? = null,
    val sort: DiscoverSortOption = DiscoverSortOption.RELEASE_DATE,
)

@Serializable
enum class DefaultPlayerOption(val label: String) {
    INTERNAL_EXOPLAYER("Internal ExoPlayer"),
    EXTERNAL_PLAYER("External Player (VLC / MX)"),
}

@Serializable
enum class SubtitleSizeOption(val label: String, val sp: Float) {
    SMALL("Small", 14f),
    MEDIUM("Medium", 18f),
    LARGE("Large", 22f),
    EXTRA_LARGE("Extra Large", 26f),
}

@Serializable
enum class SubtitleColorOption(val label: String, val argb: Int) {
    WHITE("White", 0xFFFFFFFF.toInt()),
    YELLOW("Yellow", 0xFFFFEB3B.toInt()),
    CYAN("Cyan", 0xFF00E5FF.toInt()),
}

@Serializable
enum class SubscriptionPlan(
    val label: String,
    val maxProviders: Int,
    val canCast: Boolean,
    val canDownload: Boolean,
    val canLiveTv: Boolean,
) {
    GUEST("Guest (Posters Only)", maxProviders = 0, canCast = false, canDownload = false, canLiveTv = false),
    FREE("Free", maxProviders = 2, canCast = false, canDownload = false, canLiveTv = false),
    PRO("Pro", maxProviders = 15, canCast = true, canDownload = false, canLiveTv = false),
    ULTRA("Ultra", maxProviders = -1, canCast = true, canDownload = true, canLiveTv = true);

    companion object {
        fun fromRemote(raw: String?): SubscriptionPlan = when (raw?.trim()?.lowercase()) {
            "ultra" -> ULTRA
            "pro" -> PRO
            "free" -> FREE
            else -> FREE
        }
    }
}

@Serializable
data class AppSettings(
    val language: AppLanguage = AppLanguage.SYSTEM,
    val hdPostersOnly: Boolean = true,
    val imdbEnrichmentEnabled: Boolean = true,
    val autoResumePlayback: Boolean = true,
    val autoPlayNextEpisode: Boolean = true,
    val lowRamBufferMode: Boolean = true,
    val hideWatchedItems: Boolean = true,
    val hideWatchedEpisodes: Boolean = false,
    val showAdultZoneInMenu: Boolean = true,
    val defaultPlayer: DefaultPlayerOption = DefaultPlayerOption.INTERNAL_EXOPLAYER,
    val seekStepSeconds: Int = 10,
    val preferredAspectMode: Int = 0, // 0=Fit, 1=Fill, 2=Zoom
    val autoEnableSubtitles: Boolean = true,
    val subtitleLanguage: String = "Arabic",
    val subtitleSize: SubtitleSizeOption = SubtitleSizeOption.MEDIUM,
    val subtitleColor: SubtitleColorOption = SubtitleColorOption.WHITE,
    val subtitleEncoding: String = "UTF-8",
    val signedInUserName: String = "",
    val isAdminSignedIn: Boolean = false,
    val authToken: String = "",
    val subscriptionPlan: SubscriptionPlan = SubscriptionPlan.GUEST,
    val planExpiresAt: Long = 0L,
    val hasSeenAuthGate: Boolean = false,
    val optionalTmdbApiKey: String = "",
    val optionalOmdbApiKey: String = "",
    val updateManifestUrl: String = "",
    val traktClientId: String = "",
    val traktClientSecret: String = "",
    val traktAccessToken: String = "",
    val traktRefreshToken: String = "",
    val traktTokenExpiresAt: Long = 0L,
    val traktUsername: String = "",
    val traktLastSyncedAt: Long = 0L,
    val traktPinnedListsCsv: String = "",
) {
    val isTraktConnected: Boolean
        get() = traktAccessToken.isNotBlank()

    val isSignedIn: Boolean
        get() = authToken.isNotBlank()

    val effectivePlan: SubscriptionPlan
        get() {
            if (!isSignedIn) return SubscriptionPlan.GUEST
            if (isAdminSignedIn) return SubscriptionPlan.ULTRA
            val base = if (subscriptionPlan == SubscriptionPlan.GUEST) SubscriptionPlan.FREE else subscriptionPlan
            if (base != SubscriptionPlan.FREE && planExpiresAt > 0L && System.currentTimeMillis() > planExpiresAt) {
                return SubscriptionPlan.FREE
            }
            return base
        }

    val canWatchStreams: Boolean get() = isSignedIn
    val maxAllowedProviders: Int get() = effectivePlan.maxProviders
    val canUseCast: Boolean get() = effectivePlan.canCast
    val canUseDownloads: Boolean get() = effectivePlan.canDownload
    val canUseLiveTv: Boolean get() = effectivePlan.canLiveTv
}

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
    val categories: List<String> = listOf("all"),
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
    data class ProvidersUrl(val url: String) : PairingPayload
}
