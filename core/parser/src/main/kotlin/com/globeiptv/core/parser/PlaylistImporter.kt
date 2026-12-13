package com.globeiptv.core.parser

import android.content.Context
import android.os.StatFs
import com.globeiptv.core.database.CatalogDao
import com.globeiptv.core.database.GlobeDatabase
import com.globeiptv.core.database.MediaEntryEntity
import com.globeiptv.core.database.PlaylistDao
import com.globeiptv.core.database.PlaylistEntity
import com.globeiptv.core.database.SeriesDao
import com.globeiptv.core.database.SeriesSummaryEntity
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.ImportProgress
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.source
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

class InsufficientStorageException(message: String) : IllegalStateException(message)

@Singleton
class PlaylistImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GlobeDatabase,
    private val playlistDao: PlaylistDao,
    private val catalogDao: CatalogDao,
    private val seriesDao: SeriesDao,
    private val okHttpClient: OkHttpClient,
) {
    private val parser = M3uStreamParser()

    fun importPlaylist(playlist: PlaylistEntity): Flow<ImportProgress> = flow {
        val playlistId = if (playlist.id == 0L) playlistDao.upsert(playlist) else playlist.id
        emit(ImportProgress(playlistId = playlistId, parsedCount = 0, insertedCount = 0))

        // StatFs storage guard for 8 GB eMMC Android 8 TV boxes
        val availableBytes = getAvailableStorageBytes()
        if (availableBytes < MIN_REQUIRED_BYTES) {
            emit(
                ImportProgress(
                    playlistId = playlistId,
                    parsedCount = 0,
                    insertedCount = 0,
                    isComplete = true,
                    errorMessage = "Insufficient free storage (${availableBytes / (1024 * 1024)} MB free). Need at least 250 MB.",
                ),
            )
            return@flow
        }

        val newGeneration = System.currentTimeMillis()
        val batch = ArrayList<MediaEntryEntity>(BATCH_SIZE)
        val seriesMap = HashMap<String, SeriesSummaryEntity>(2048)
        var parsedTotal = 0
        var insertedTotal = 0

        try {
            val bufferedSource = openSource(playlist.sourceUri, playlist.userAgent)
            bufferedSource.use { src ->
                parser.parseStream(src, playlistId, newGeneration) { entry ->
                    batch.add(entry)
                    parsedTotal++

                    if (entry.contentType == ContentType.SERIES_EPISODE.name && !entry.seriesKey.isNullOrBlank()) {
                        val key = entry.seriesKey!!
                        val existing = seriesMap[key]
                        if (existing == null) {
                            seriesMap[key] = SeriesSummaryEntity(
                                playlistId = playlistId,
                                seriesKey = key,
                                displayTitle = entry.title.substringBefore(" S0").substringBefore(" S1").trim().ifEmpty { entry.title },
                                groupName = entry.groupName,
                                posterUrl = entry.logoUrl,
                                year = entry.year,
                                episodeCount = 1,
                                isAdult = entry.isAdult,
                                syncGeneration = newGeneration,
                            )
                        } else {
                            seriesMap[key] = existing.copy(episodeCount = existing.episodeCount + 1)
                        }
                    }

                    if (batch.size >= BATCH_SIZE) {
                        val toFlush = ArrayList(batch)
                        batch.clear()
                        kotlinx.coroutines.runBlocking {
                            catalogDao.insertBatch(toFlush)
                        }
                        insertedTotal += toFlush.size
                    }
                }
            }

            if (batch.isNotEmpty()) {
                catalogDao.insertBatch(batch)
                insertedTotal += batch.size
                batch.clear()
            }

            if (seriesMap.isNotEmpty()) {
                seriesMap.values.chunked(BATCH_SIZE).forEach { chunk ->
                    seriesDao.upsertBatch(chunk)
                }
            }

            // Atomic generation swap: activate new generation first, then delete stale rows
            playlistDao.markSynced(
                id = playlistId,
                generation = newGeneration,
                count = insertedTotal,
                syncedAt = System.currentTimeMillis(),
            )
            catalogDao.deleteStaleGenerations(playlistId, newGeneration)
            seriesDao.deleteStaleGenerations(playlistId, newGeneration)

            emit(
                ImportProgress(
                    playlistId = playlistId,
                    parsedCount = parsedTotal,
                    insertedCount = insertedTotal,
                    isComplete = true,
                ),
            )
        } catch (ce: kotlinx.coroutines.CancellationException) {
            runCatching {
                val active = playlistDao.getById(playlistId)?.activeGeneration ?: 0L
                catalogDao.deleteStaleGenerations(playlistId, active)
                seriesDao.deleteStaleGenerations(playlistId, active)
                if (playlist.id == 0L && active == 0L) {
                    playlistDao.deleteById(playlistId)
                }
            }
            throw ce
        } catch (t: Throwable) {
            // Roll back partial generation without touching the user's previous active catalog
            runCatching {
                val active = playlistDao.getById(playlistId)?.activeGeneration ?: 0L
                catalogDao.deleteStaleGenerations(playlistId, active)
                seriesDao.deleteStaleGenerations(playlistId, active)
                if (playlist.id == 0L && active == 0L) {
                    playlistDao.deleteById(playlistId)
                }
            }
            emit(
                ImportProgress(
                    playlistId = playlistId,
                    parsedCount = parsedTotal,
                    insertedCount = insertedTotal,
                    isComplete = true,
                    errorMessage = t.message ?: "Playlist import failed",
                ),
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun openSource(sourceUri: String, userAgent: String?) = when {
        sourceUri.startsWith("http://", ignoreCase = true) || sourceUri.startsWith("https://", ignoreCase = true) -> {
            val req = Request.Builder()
                .url(sourceUri)
                .header("User-Agent", userAgent ?: "GlobeIPTV/1.0 (Android)")
                .build()
            val response = okHttpClient.newCall(req).execute()
            if (!response.isSuccessful) {
                response.close()
                throw IllegalStateException("HTTP ${response.code} fetching playlist")
            }
            response.body!!.source()
        }
        else -> {
            val file = File(sourceUri)
            if (!file.exists()) throw IllegalArgumentException("Playlist file not found: $sourceUri")
            file.source().buffer()
        }
    }

    private fun getAvailableStorageBytes(): Long {
        val stat = StatFs(context.filesDir.absolutePath)
        return stat.availableBytes
    }

    companion object {
        private const val BATCH_SIZE = 3_000
        private const val MIN_REQUIRED_BYTES = 250L * 1024L * 1024L
    }
}
