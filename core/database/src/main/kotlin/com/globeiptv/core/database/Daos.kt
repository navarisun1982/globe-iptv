package com.globeiptv.core.database

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY id DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getById(id: Long): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE playlists SET active_generation = :generation, entry_count = :count, last_synced_at = :syncedAt WHERE id = :id")
    suspend fun markSynced(id: Long, generation: Long, count: Int, syncedAt: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CatalogDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBatch(entries: List<MediaEntryEntity>)

    @Query("DELETE FROM media_entries WHERE playlist_id = :playlistId AND sync_generation != :keepGeneration")
    suspend fun deleteStaleGenerations(playlistId: Long, keepGeneration: Long)

    @Query("DELETE FROM media_entries WHERE playlist_id = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)

    @Query(
        """
        SELECT e.* FROM media_entries e
        INNER JOIN playlists p ON e.playlist_id = p.id
        WHERE p.enabled = 1
          AND e.sync_generation = p.active_generation
          AND (:playlistId IS NULL OR e.playlist_id = :playlistId)
          AND e.content_type = :contentType
          AND (:groupName IS NULL OR e.group_name = :groupName)
          AND (e.is_adult = 0 OR :isAdultUnlocked = 1)
        ORDER BY e.id ASC
        """,
    )
    fun pagingByType(
        contentType: String,
        playlistId: Long?,
        groupName: String?,
        isAdultUnlocked: Int,
    ): PagingSource<Int, MediaEntryEntity>

    @Query(
        """
        SELECT e.* FROM media_entries e
        INNER JOIN playlists p ON e.playlist_id = p.id
        WHERE p.enabled = 1
          AND e.sync_generation = p.active_generation
          AND e.content_type = :contentType
          AND (e.is_adult = 0 OR :isAdultUnlocked = 1)
        ORDER BY e.id ASC
        LIMIT :limit
        """,
    )
    fun observePreviewByType(
        contentType: String,
        isAdultUnlocked: Int,
        limit: Int = 20,
    ): Flow<List<MediaEntryEntity>>

    @Query(
        """
        SELECT DISTINCT e.group_name FROM media_entries e
        INNER JOIN playlists p ON e.playlist_id = p.id
        WHERE p.enabled = 1
          AND e.sync_generation = p.active_generation
          AND e.content_type = :contentType
          AND (e.is_adult = 0 OR :isAdultUnlocked = 1)
        ORDER BY e.group_name ASC
        """,
    )
    fun observeGroupsByType(
        contentType: String,
        isAdultUnlocked: Int,
    ): Flow<List<String>>

    @RawQuery(observedEntities = [MediaEntryEntity::class])
    fun searchFtsRaw(query: RoomRawQuery): PagingSource<Int, MediaEntryEntity>

    fun searchFts(
        ftsQuery: String,
        playlistId: Long?,
        isAdultUnlocked: Int,
    ): PagingSource<Int, MediaEntryEntity> {
        val sql = if (playlistId == null) {
            """
            SELECT e.* FROM media_entries e
            INNER JOIN playlists p ON e.playlist_id = p.id
            INNER JOIN media_entries_fts f ON e.id = f.rowid
            WHERE p.enabled = 1
              AND e.sync_generation = p.active_generation
              AND media_entries_fts MATCH ?
              AND (e.is_adult = 0 OR ? = 1)
            ORDER BY bm25(media_entries_fts) ASC
            """.trimIndent()
        } else {
            """
            SELECT e.* FROM media_entries e
            INNER JOIN playlists p ON e.playlist_id = p.id
            INNER JOIN media_entries_fts f ON e.id = f.rowid
            WHERE p.enabled = 1
              AND e.sync_generation = p.active_generation
              AND media_entries_fts MATCH ?
              AND e.playlist_id = ?
              AND (e.is_adult = 0 OR ? = 1)
            ORDER BY bm25(media_entries_fts) ASC
            """.trimIndent()
        }
        val raw = RoomRawQuery(sql) { stmt ->
            stmt.bindText(1, ftsQuery)
            if (playlistId == null) {
                stmt.bindLong(2, isAdultUnlocked.toLong())
            } else {
                stmt.bindLong(2, playlistId)
                stmt.bindLong(3, isAdultUnlocked.toLong())
            }
        }
        return searchFtsRaw(raw)
    }

    @Query(
        """
        SELECT e.* FROM media_entries e
        INNER JOIN playlists p ON e.playlist_id = p.id
        WHERE p.enabled = 1
          AND e.sync_generation = p.active_generation
          AND e.is_adult = 1
          AND :isAdultUnlocked = 1
        ORDER BY e.group_name ASC, e.title ASC
        """,
    )
    fun pagingAdultOnly(isAdultUnlocked: Int): PagingSource<Int, MediaEntryEntity>

    @Query("SELECT * FROM media_entries WHERE id = :id AND (is_adult = 0 OR :isAdultUnlocked = 1)")
    suspend fun getById(id: Long, isAdultUnlocked: Int): MediaEntryEntity?

    @Query(
        """
        SELECT * FROM media_entries
        WHERE series_key = :seriesKey
          AND (is_adult = 0 OR :isAdultUnlocked = 1)
        ORDER BY season ASC, episode ASC, id ASC
        """,
    )
    suspend fun getEpisodesForSeries(seriesKey: String, isAdultUnlocked: Int): List<MediaEntryEntity>

    @Query("SELECT COUNT(*) FROM media_entries WHERE playlist_id = :playlistId AND sync_generation = :generation")
    suspend fun countForGeneration(playlistId: Long, generation: Long): Int
}

@Dao
interface SeriesDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBatch(series: List<SeriesSummaryEntity>)

    @Query("DELETE FROM series_summary WHERE playlist_id = :playlistId AND sync_generation != :keepGeneration")
    suspend fun deleteStaleGenerations(playlistId: Long, keepGeneration: Long)

    @Query("DELETE FROM series_summary WHERE playlist_id = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)

    @Query(
        """
        SELECT s.* FROM series_summary s
        INNER JOIN playlists p ON s.playlist_id = p.id
        WHERE p.enabled = 1
          AND s.sync_generation = p.active_generation
          AND (:playlistId IS NULL OR s.playlist_id = :playlistId)
          AND (:groupName IS NULL OR s.group_name = :groupName)
          AND (s.is_adult = 0 OR :isAdultUnlocked = 1)
        ORDER BY s.display_title ASC
        """,
    )
    fun pagingSeries(
        playlistId: Long?,
        groupName: String?,
        isAdultUnlocked: Int,
    ): PagingSource<Int, SeriesSummaryEntity>

    @Query(
        """
        SELECT s.* FROM series_summary s
        INNER JOIN playlists p ON s.playlist_id = p.id
        WHERE p.enabled = 1
          AND s.sync_generation = p.active_generation
          AND (s.is_adult = 0 OR :isAdultUnlocked = 1)
        ORDER BY s.episode_count DESC
        LIMIT :limit
        """,
    )
    fun observePreviewSeries(isAdultUnlocked: Int, limit: Int = 20): Flow<List<SeriesSummaryEntity>>
}

@Dao
interface UserStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: UserMediaStateEntity)

    @Query("SELECT * FROM user_media_state WHERE content_key = :contentKey")
    suspend fun getByKey(contentKey: String): UserMediaStateEntity?

    @Query("SELECT * FROM user_media_state ORDER BY last_watched_at DESC LIMIT 200")
    suspend fun getAll(): List<UserMediaStateEntity>

    @Query("UPDATE user_media_state SET last_watched_at = 0, resume_position_ms = 0 WHERE content_key = :contentKey")
    suspend fun clearContinueWatching(contentKey: String)

    @Query(
        """
        SELECT e.* FROM media_entries e
        INNER JOIN playlists p ON e.playlist_id = p.id
        INNER JOIN user_media_state u ON e.content_key = u.content_key
        WHERE p.enabled = 1
          AND e.sync_generation = p.active_generation
          AND u.last_watched_at > 0
          AND (e.is_adult = 0 OR :isAdultUnlocked = 1)
        ORDER BY u.last_watched_at DESC
        LIMIT :limit
        """,
    )
    fun observeContinueWatching(isAdultUnlocked: Int, limit: Int = 15): Flow<List<MediaEntryEntity>>

    @Query(
        """
        SELECT e.* FROM media_entries e
        INNER JOIN playlists p ON e.playlist_id = p.id
        INNER JOIN user_media_state u ON e.content_key = u.content_key
        WHERE p.enabled = 1
          AND e.sync_generation = p.active_generation
          AND u.is_favorite = 1
          AND (e.is_adult = 0 OR :isAdultUnlocked = 1)
        ORDER BY e.title ASC
        """,
    )
    fun observeFavorites(isAdultUnlocked: Int): Flow<List<MediaEntryEntity>>
}

@Dao
interface MetadataCacheDao {
    @Query("SELECT * FROM metadata_cache WHERE cache_key = :cacheKey")
    suspend fun getByKey(cacheKey: String): MetadataCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: MetadataCacheEntity)

    @Query("DELETE FROM metadata_cache")
    suspend fun clearAll()
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorite_items ORDER BY added_at DESC")
    fun observeAll(): Flow<List<FavoriteItemEntity>>

    @Query("SELECT * FROM favorite_items ORDER BY added_at DESC")
    suspend fun getAll(): List<FavoriteItemEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_items WHERE fav_key = :favKey)")
    fun observeIsFavorite(favKey: String): Flow<Boolean>

    @Query("SELECT * FROM favorite_items WHERE fav_key = :favKey LIMIT 1")
    suspend fun getByKey(favKey: String): FavoriteItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FavoriteItemEntity)

    @Query("DELETE FROM favorite_items WHERE fav_key = :favKey")
    suspend fun deleteByKey(favKey: String)
}

@Dao
interface WatchedDao {
    @Query("SELECT item_key FROM watched_items")
    fun observeWatchedKeys(): Flow<List<String>>

    @Query("SELECT * FROM watched_items ORDER BY watched_at DESC")
    fun observeAll(): Flow<List<WatchedItemEntity>>

    @Query("SELECT * FROM watched_items ORDER BY watched_at DESC")
    suspend fun getAll(): List<WatchedItemEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM watched_items WHERE item_key = :itemKey)")
    suspend fun isWatched(itemKey: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM watched_items WHERE LOWER(imdb_id) = LOWER(:imdbId))")
    suspend fun isWatchedByImdbId(imdbId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markWatched(item: WatchedItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markWatchedBatch(items: List<WatchedItemEntity>)

    @Query("DELETE FROM watched_items WHERE item_key = :itemKey")
    suspend fun unmarkWatched(itemKey: String)

    @Query("DELETE FROM watched_items WHERE item_key LIKE :prefix")
    suspend fun unmarkByPrefix(prefix: String)

    @Query("DELETE FROM watched_items WHERE LOWER(imdb_id) = LOWER(:imdbId)")
    suspend fun unmarkByImdbId(imdbId: String)

    @Query("DELETE FROM watched_items")
    suspend fun clearAll()
}

@Dao
interface ContinueWatchingDao {
    @Query("SELECT * FROM continue_watching ORDER BY last_watched_at DESC LIMIT :limit")
    fun observeAll(limit: Int = 20): Flow<List<ContinueWatchingEntity>>

    @Query("SELECT * FROM continue_watching ORDER BY last_watched_at DESC LIMIT 100")
    suspend fun getAll(): List<ContinueWatchingEntity>

    @Query("SELECT * FROM continue_watching WHERE cw_key = :cwKey LIMIT 1")
    suspend fun getByKey(cwKey: String): ContinueWatchingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ContinueWatchingEntity)

    @Query("DELETE FROM continue_watching WHERE cw_key = :cwKey")
    suspend fun deleteByKey(cwKey: String)

    @Query("DELETE FROM continue_watching WHERE LOWER(imdb_id) = LOWER(:imdbId)")
    suspend fun deleteByImdbId(imdbId: String)

    @Query("DELETE FROM continue_watching")
    suspend fun clearAll()
}

@Dao
interface ScraperProviderDao {
    @Query("SELECT * FROM scraper_providers ORDER BY priority ASC, name ASC")
    fun observeAll(): Flow<List<ScraperProviderEntity>>

    @Query("SELECT COUNT(*) FROM scraper_providers")
    suspend fun countAll(): Int

    @Query("SELECT * FROM scraper_providers WHERE enabled = 1 ORDER BY priority ASC")
    suspend fun getEnabled(): List<ScraperProviderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(providers: List<ScraperProviderEntity>)

    @Query("UPDATE scraper_providers SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM scraper_providers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM scraper_providers")
    suspend fun deleteAll()
}
