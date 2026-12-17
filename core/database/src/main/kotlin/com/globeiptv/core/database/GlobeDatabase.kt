package com.globeiptv.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Database(
    entities = [
        PlaylistEntity::class,
        MediaEntryEntity::class,
        SeriesSummaryEntity::class,
        GroupPreferenceEntity::class,
        UserMediaStateEntity::class,
        MetadataCacheEntity::class,
        FavoriteItemEntity::class,
        WatchedItemEntity::class,
        ContinueWatchingEntity::class,
        ScraperProviderEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class GlobeDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun catalogDao(): CatalogDao
    abstract fun seriesDao(): SeriesDao
    abstract fun userStateDao(): UserStateDao
    abstract fun metadataCacheDao(): MetadataCacheDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun watchedDao(): WatchedDao
    abstract fun continueWatchingDao(): ContinueWatchingDao
    abstract fun scraperProviderDao(): ScraperProviderDao

    companion object {
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE metadata_cache ADD COLUMN total_seasons INTEGER")
                connection.execSQL("ALTER TABLE metadata_cache ADD COLUMN season_episodes_csv TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS continue_watching (
                        cw_key TEXT NOT NULL PRIMARY KEY,
                        is_discovery INTEGER NOT NULL DEFAULT 1,
                        entry_id INTEGER,
                        discovery_id TEXT,
                        title TEXT NOT NULL,
                        poster_url TEXT,
                        backdrop_url TEXT,
                        year INTEGER,
                        rating REAL,
                        imdb_id TEXT,
                        content_type TEXT NOT NULL DEFAULT 'MOVIE',
                        category TEXT NOT NULL DEFAULT 'MOVIES',
                        season INTEGER,
                        episode INTEGER,
                        resume_position_ms INTEGER NOT NULL DEFAULT 0,
                        duration_ms INTEGER NOT NULL DEFAULT 0,
                        last_watched_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE metadata_cache ADD COLUMN seasons_json TEXT NOT NULL DEFAULT ''")
            }
        }

        private fun ensureFts5Schema(connection: SQLiteConnection) {
            // External-content FTS5 virtual table: avoids duplicating 1M titles on 8GB TV flash.
            connection.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS media_entries_fts USING fts5(
                    search_title,
                    group_name,
                    content='media_entries',
                    content_rowid='id',
                    tokenize='unicode61 remove_diacritics 2'
                )
                """.trimIndent(),
            )
            connection.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS media_entries_ai AFTER INSERT ON media_entries BEGIN
                    INSERT INTO media_entries_fts(rowid, search_title, group_name)
                    VALUES (new.id, new.search_title, new.group_name);
                END
                """.trimIndent(),
            )
            connection.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS media_entries_ad AFTER DELETE ON media_entries BEGIN
                    INSERT INTO media_entries_fts(media_entries_fts, rowid, search_title, group_name)
                    VALUES ('delete', old.id, old.search_title, old.group_name);
                END
                """.trimIndent(),
            )
            connection.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS media_entries_au AFTER UPDATE ON media_entries BEGIN
                    INSERT INTO media_entries_fts(media_entries_fts, rowid, search_title, group_name)
                    VALUES ('delete', old.id, old.search_title, old.group_name);
                    INSERT INTO media_entries_fts(rowid, search_title, group_name)
                    VALUES (new.id, new.search_title, new.group_name);
                END
                """.trimIndent(),
            )
        }

        val FTS5_CALLBACK = object : Callback() {
            override fun onCreate(connection: SQLiteConnection) {
                super.onCreate(connection)
                ensureFts5Schema(connection)
            }

            override fun onDestructiveMigration(connection: SQLiteConnection) {
                super.onDestructiveMigration(connection)
                ensureFts5Schema(connection)
            }

            override fun onOpen(connection: SQLiteConnection) {
                super.onOpen(connection)
                ensureFts5Schema(connection)
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideGlobeDatabase(@ApplicationContext context: Context): GlobeDatabase {
        return Room.databaseBuilder<GlobeDatabase>(
            context = context,
            name = context.getDatabasePath("globe_iptv.db").absolutePath,
        )
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .addMigrations(GlobeDatabase.MIGRATION_3_4, GlobeDatabase.MIGRATION_4_5, GlobeDatabase.MIGRATION_5_6)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .addCallback(GlobeDatabase.FTS5_CALLBACK)
            .build()
    }

    @Provides fun providePlaylistDao(db: GlobeDatabase): PlaylistDao = db.playlistDao()
    @Provides fun provideCatalogDao(db: GlobeDatabase): CatalogDao = db.catalogDao()
    @Provides fun provideSeriesDao(db: GlobeDatabase): SeriesDao = db.seriesDao()
    @Provides fun provideUserStateDao(db: GlobeDatabase): UserStateDao = db.userStateDao()
    @Provides fun provideMetadataCacheDao(db: GlobeDatabase): MetadataCacheDao = db.metadataCacheDao()
    @Provides fun provideFavoriteDao(db: GlobeDatabase): FavoriteDao = db.favoriteDao()
    @Provides fun provideWatchedDao(db: GlobeDatabase): WatchedDao = db.watchedDao()
    @Provides fun provideContinueWatchingDao(db: GlobeDatabase): ContinueWatchingDao = db.continueWatchingDao()
    @Provides fun provideScraperProviderDao(db: GlobeDatabase): ScraperProviderDao = db.scraperProviderDao()
}
