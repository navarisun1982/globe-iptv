package com.globeiptv.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.globeiptv.core.model.ContentType

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    @ColumnInfo(name = "source_uri") val sourceUri: String,
    val enabled: Boolean = true,
    @ColumnInfo(name = "active_generation") val activeGeneration: Long = 0L,
    @ColumnInfo(name = "entry_count") val entryCount: Int = 0,
    @ColumnInfo(name = "last_synced_at") val lastSyncedAt: Long = 0L,
    @ColumnInfo(name = "user_agent") val userAgent: String? = null,
)

@Entity(
    tableName = "media_entries",
    indices = [
        Index(value = ["playlist_id", "sync_generation"]),
        Index(value = ["content_type", "is_adult", "group_name"]),
        Index(value = ["series_key", "season", "episode"]),
        Index(value = ["content_key"]),
    ],
)
data class MediaEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "content_key") val contentKey: String,
    val title: String,
    @ColumnInfo(name = "search_title") val searchTitle: String,
    @ColumnInfo(name = "group_name") val groupName: String,
    @ColumnInfo(name = "stream_url") val streamUrl: String,
    @ColumnInfo(name = "logo_url") val logoUrl: String? = null,
    @ColumnInfo(name = "content_type") val contentType: String = ContentType.LIVE.name,
    @ColumnInfo(name = "is_adult") val isAdult: Int = 0,
    @ColumnInfo(name = "series_key") val seriesKey: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    @ColumnInfo(name = "http_user_agent") val httpUserAgent: String? = null,
    @ColumnInfo(name = "http_referrer") val httpReferrer: String? = null,
    @ColumnInfo(name = "tvg_id") val tvgId: String? = null,
    @ColumnInfo(name = "sync_generation") val syncGeneration: Long = 0L,
)

@Entity(
    tableName = "series_summary",
    primaryKeys = ["playlist_id", "series_key"],
    indices = [Index(value = ["is_adult", "group_name"])],
)
data class SeriesSummaryEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "series_key") val seriesKey: String,
    @ColumnInfo(name = "display_title") val displayTitle: String,
    @ColumnInfo(name = "group_name") val groupName: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String? = null,
    val year: Int? = null,
    @ColumnInfo(name = "episode_count") val episodeCount: Int = 0,
    @ColumnInfo(name = "is_adult") val isAdult: Int = 0,
    @ColumnInfo(name = "sync_generation") val syncGeneration: Long = 0L,
)

@Entity(
    tableName = "group_preferences",
    primaryKeys = ["playlist_id", "group_name"],
)
data class GroupPreferenceEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "group_name") val groupName: String,
    @ColumnInfo(name = "is_hidden") val isHidden: Boolean = false,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean = false,
    @ColumnInfo(name = "forced_content_type") val forcedContentType: String? = null,
    @ColumnInfo(name = "is_adult_override") val isAdultOverride: Boolean? = null,
)

@Entity(tableName = "user_media_state")
data class UserMediaStateEntity(
    @PrimaryKey @ColumnInfo(name = "content_key") val contentKey: String,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean = false,
    @ColumnInfo(name = "last_watched_at") val lastWatchedAt: Long = 0L,
    @ColumnInfo(name = "resume_position_ms") val resumePositionMs: Long = 0L,
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0L,
)

@Entity(tableName = "metadata_cache")
data class MetadataCacheEntity(
    @PrimaryKey @ColumnInfo(name = "cache_key") val cacheKey: String,
    @ColumnInfo(name = "normalized_title") val normalizedTitle: String,
    val year: Int? = null,
    @ColumnInfo(name = "content_type") val contentType: String,
    @ColumnInfo(name = "display_title") val displayTitle: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String? = null,
    @ColumnInfo(name = "backdrop_url") val backdropUrl: String? = null,
    val rating: Double? = null,
    @ColumnInfo(name = "genres_csv") val genresCsv: String = "",
    @ColumnInfo(name = "cast_csv") val castCsv: String = "",
    val director: String? = null,
    val runtime: String? = null,
    val awards: String? = null,
    @ColumnInfo(name = "trailer_youtube_id") val trailerYoutubeId: String? = null,
    @ColumnInfo(name = "synopsis_ar") val synopsisAr: String? = null,
    @ColumnInfo(name = "synopsis_en") val synopsisEn: String? = null,
    @ColumnInfo(name = "tvmaze_id") val tvmazeId: String? = null,
    @ColumnInfo(name = "wikidata_id") val wikidataId: String? = null,
    @ColumnInfo(name = "imdb_id") val imdbId: String? = null,
    @ColumnInfo(name = "tmdb_id") val tmdbId: String? = null,
    @ColumnInfo(name = "total_seasons") val totalSeasons: Int? = null,
    @ColumnInfo(name = "season_episodes_csv") val seasonEpisodesCsv: String = "",
    @ColumnInfo(name = "seasons_json") val seasonsJson: String = "",
    val attribution: String = "",
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long = 0L,
)

@Entity(tableName = "favorite_items")
data class FavoriteItemEntity(
    @PrimaryKey @ColumnInfo(name = "fav_key") val favKey: String,
    @ColumnInfo(name = "is_discovery") val isDiscovery: Boolean = false,
    @ColumnInfo(name = "entry_id") val entryId: Long? = null,
    @ColumnInfo(name = "discovery_id") val discoveryId: String? = null,
    val title: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String? = null,
    @ColumnInfo(name = "backdrop_url") val backdropUrl: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    @ColumnInfo(name = "imdb_id") val imdbId: String? = null,
    @ColumnInfo(name = "content_type") val contentType: String = ContentType.MOVIE.name,
    val category: String = "MOVIES",
    val synopsis: String? = null,
    @ColumnInfo(name = "added_at") val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "watched_items")
data class WatchedItemEntity(
    @PrimaryKey @ColumnInfo(name = "item_key") val itemKey: String,
    val title: String,
    @ColumnInfo(name = "imdb_id") val imdbId: String? = null,
    @ColumnInfo(name = "user_name") val userName: String = "",
    @ColumnInfo(name = "watched_at") val watchedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "continue_watching")
data class ContinueWatchingEntity(
    @PrimaryKey @ColumnInfo(name = "cw_key") val cwKey: String,
    @ColumnInfo(name = "is_discovery") val isDiscovery: Boolean = true,
    @ColumnInfo(name = "entry_id") val entryId: Long? = null,
    @ColumnInfo(name = "discovery_id") val discoveryId: String? = null,
    val title: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String? = null,
    @ColumnInfo(name = "backdrop_url") val backdropUrl: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    @ColumnInfo(name = "imdb_id") val imdbId: String? = null,
    @ColumnInfo(name = "content_type") val contentType: String = ContentType.MOVIE.name,
    val category: String = "MOVIES",
    val season: Int? = null,
    val episode: Int? = null,
    @ColumnInfo(name = "resume_position_ms") val resumePositionMs: Long = 0L,
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0L,
    @ColumnInfo(name = "last_watched_at") val lastWatchedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "scraper_providers")
data class ScraperProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val enabled: Boolean = true,
    val priority: Int = 100,
    @ColumnInfo(name = "config_json") val configJson: String,
)
