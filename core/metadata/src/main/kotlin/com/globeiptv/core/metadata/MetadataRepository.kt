package com.globeiptv.core.metadata

import com.globeiptv.core.database.MetadataCacheDao
import com.globeiptv.core.database.MetadataCacheEntity
import com.globeiptv.core.model.CastMember
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoveryCategory
import com.globeiptv.core.model.DiscoveryItem
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.SeasonEpisodeInfo
import com.globeiptv.core.model.SeasonInfo
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lazy, series-deduplicated free metadata provider chain:
 * 1. Local Room cache (30-day TTL)
 * 2. IMDb + Cinemeta (real IMDb rating, IMDb ID, cast, director, runtime, awards, synopsis)
 * 3. TVmaze (keyless, Series/Episodes/K-Drama)
 * 4. Wikipedia / Wikidata (keyless, Arabic + English summaries)
 */
@Singleton
class MetadataRepository @Inject constructor(
    private val cacheDao: MetadataCacheDao,
    private val imdbCinemetaClient: ImdbCinemetaClient,
    private val tvMazeClient: TvMazeClient,
    private val wikidataClient: WikidataClient,
    private val tmdbProxyClient: TmdbProxyClient,
) {
    private val repoScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )
    private val json = Json { ignoreUnknownKeys = true }
    private val inflight = ConcurrentHashMap<String, Deferred<MetadataRecord?>>()
    private val seasonDetailsCache = ConcurrentHashMap<String, TmdbProxyClient.SeasonDetailsBundle>()

    suspend fun resolveMetadata(
        normalizedTitle: String,
        displayTitle: String,
        year: Int?,
        contentType: ContentType,
        knownImdbId: String? = null,
        knownTmdbId: String? = null,
    ): MetadataRecord? = coroutineScope {
        val cacheKey = "$normalizedTitle|${year ?: 0}|${contentType.name}"

        // 1. Check local Room cache (only return cached if it already has IMDb info or is fresh,
        //    and for series also has persisted real season counts)
        cacheDao.getByKey(cacheKey)?.let { cached ->
            val hasSeriesStructure = contentType != ContentType.SERIES_EPISODE ||
                (cached.totalSeasons ?: 0) > 0
            if (System.currentTimeMillis() - cached.fetchedAt < CACHE_TTL_MS &&
                (!cached.imdbId.isNullOrBlank() || cached.rating != null) &&
                hasSeriesStructure
            ) {
                return@coroutineScope cached.toDomain()
            }
        }

        // 2. Coalesce concurrent requests in an isolated repository scope so one caller cancelling never cancels another
        val deferred = inflight.computeIfAbsent(cacheKey) {
            repoScope.async {
                if (contentType == ContentType.LIVE) return@async null

                val tmdbDef = async {
                    if (tmdbProxyClient.isConfigured) {
                        tmdbProxyClient.lookupMetadata(
                            cacheKey = cacheKey,
                            normalizedTitle = normalizedTitle,
                            queryTitle = displayTitle,
                            year = year,
                            contentType = contentType,
                            knownTmdbId = knownTmdbId,
                        )
                    } else {
                        null
                    }
                }
                val imdbDef = async {
                    imdbCinemetaClient.lookupImdbMetadata(
                        cacheKey = cacheKey,
                        normalizedTitle = normalizedTitle,
                        queryTitle = displayTitle,
                        year = year,
                        contentType = contentType,
                        knownImdbId = knownImdbId,
                    )
                }
                val tvMazeDef = async {
                    if (contentType == ContentType.SERIES_EPISODE) {
                        tvMazeClient.searchShow(cacheKey, normalizedTitle, displayTitle, year)
                    } else {
                        null
                    }
                }
                val wikiDef = async {
                    wikidataClient.lookupSummary(cacheKey, normalizedTitle, displayTitle, year, contentType)
                }

                val tmdb = tmdbDef.await()
                val rawImdb = imdbDef.await()
                // When we already have an authoritative TMDB ID, ignore fuzzy IMDb text-search mismatches
                val imdb = if (knownTmdbId != null &&
                    !tmdb?.imdbId.isNullOrBlank() &&
                    !rawImdb?.imdbId.isNullOrBlank() &&
                    !rawImdb?.imdbId.equals(tmdb?.imdbId, ignoreCase = true)
                ) {
                    null
                } else {
                    rawImdb
                }
                val tvmaze = tvMazeDef.await()
                val wiki = wikiDef.await()
                val tvMazeCast = tvmaze?.tvmazeId?.let { tvMazeClient.fetchShowCast(it) }.orEmpty()
                val resolvedTrailerId = imdb?.trailerYoutubeId?.takeIf { it.isNotBlank() }
                    ?: tmdb?.trailerYoutubeId?.takeIf { it.isNotBlank() }
                    ?: imdbCinemetaClient.searchYoutubeTrailerId(
                        title = tmdb?.displayTitle ?: imdb?.displayTitle ?: tvmaze?.displayTitle ?: displayTitle,
                        year = tmdb?.year ?: imdb?.year ?: tvmaze?.year ?: year,
                    )

                val base = (if (knownTmdbId != null) tmdb ?: imdb else imdb ?: tmdb) ?: tvmaze ?: wiki ?: return@async null
                val combinedCastMembers = buildList {
                    val existingNames = mutableSetOf<String>()
                    // Put Director & Writers first
                    (imdb?.castMembers.orEmpty() + tmdb?.castMembers.orEmpty())
                        .filter { it.role == "Director" || it.role == "Writer" }
                        .forEach { m ->
                            if (existingNames.add(m.name.lowercase())) add(m)
                        }
                    // Add TMDB cast with real actor photos first (strong for Arabic & global)
                    tmdb?.castMembers
                        ?.filter { it.role != "Director" && it.role != "Writer" }
                        ?.forEach { m ->
                            if (existingNames.add(m.name.lowercase())) add(m)
                        }
                    // Add TVmaze cast with real actor photos if available
                    tvMazeCast.forEach { m ->
                        if (existingNames.add(m.name.lowercase())) add(m)
                    }
                    // Fill remaining actors from IMDb/Cinemeta
                    imdb?.castMembers
                        ?.filter { it.role != "Director" && it.role != "Writer" }
                        ?.forEach { m ->
                            if (existingNames.add(m.name.lowercase())) add(m)
                        }
                }

                val cleanKnownTmdbId = knownTmdbId
                    ?.removePrefix("tmdb_movie_")
                    ?.removePrefix("tmdb_tv_")
                    ?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
                val merged = base.copy(
                    displayTitle = (if (knownTmdbId != null) tmdb?.displayTitle ?: imdb?.displayTitle else imdb?.displayTitle ?: tmdb?.displayTitle)
                        ?: tvmaze?.displayTitle ?: wiki?.displayTitle ?: displayTitle,
                    year = imdb?.year ?: tmdb?.year ?: tvmaze?.year ?: year,
                    posterUrl = imdb?.posterUrl ?: tmdb?.posterUrl ?: tvmaze?.posterUrl ?: wiki?.posterUrl,
                    backdropUrl = imdb?.backdropUrl ?: tmdb?.backdropUrl ?: tvmaze?.backdropUrl ?: wiki?.backdropUrl,
                    rating = imdb?.imdbRating ?: imdb?.rating ?: tmdb?.rating ?: tvmaze?.rating,
                    imdbRating = imdb?.imdbRating ?: imdb?.rating,
                    genres = imdb?.genres?.ifEmpty { tmdb?.genres.orEmpty().ifEmpty { tvmaze?.genres.orEmpty() } }
                        ?: tmdb?.genres?.ifEmpty { tvmaze?.genres.orEmpty() }
                        ?: tvmaze?.genres.orEmpty(),
                    cast = imdb?.cast?.ifEmpty { tmdb?.cast.orEmpty() } ?: tmdb?.cast.orEmpty(),
                    castMembers = combinedCastMembers,
                    director = imdb?.director ?: tmdb?.director,
                    writers = imdb?.writers.orEmpty(),
                    runtime = imdb?.runtime ?: tmdb?.runtime,
                    awards = imdb?.awards,
                    trailerYoutubeId = resolvedTrailerId,
                    synopsisAr = tmdb?.synopsisAr ?: wiki?.synopsisAr,
                    synopsisEn = imdb?.synopsisEn ?: tmdb?.synopsisEn ?: tvmaze?.synopsisEn ?: wiki?.synopsisEn,
                    imdbId = knownImdbId
                        ?: (if (knownTmdbId != null) tmdb?.imdbId else null)
                        ?: imdb?.imdbId
                        ?: tmdb?.imdbId
                        ?: tvmaze?.imdbId,
                    tvmazeId = tvmaze?.tvmazeId,
                    wikidataId = wiki?.wikidataId,
                    tmdbId = tmdb?.tmdbId ?: cleanKnownTmdbId ?: imdb?.tmdbId,
                    totalSeasons = tmdb?.totalSeasons ?: imdb?.totalSeasons ?: base.totalSeasons,
                    seasonEpisodeCounts = tmdb?.seasonEpisodeCounts?.ifEmpty {
                        imdb?.seasonEpisodeCounts?.ifEmpty { base.seasonEpisodeCounts } ?: base.seasonEpisodeCounts
                    } ?: imdb?.seasonEpisodeCounts?.ifEmpty { base.seasonEpisodeCounts }
                        ?: base.seasonEpisodeCounts,
                    seasons = tmdb?.seasons?.ifEmpty { base.seasons } ?: base.seasons,
                    attribution = listOfNotNull(
                        imdb?.attribution?.takeIf { it.isNotBlank() },
                        tmdb?.attribution?.takeIf { it.isNotBlank() },
                        tvmaze?.attribution?.takeIf { it.isNotBlank() },
                        wiki?.attribution?.takeIf { it.isNotBlank() },
                    ).distinct().joinToString(" • "),
                    fetchedAt = System.currentTimeMillis(),
                )

                cacheDao.upsert(merged.toEntity())
                merged
            }
        }

        try {
            deferred.await()
        } finally {
            inflight.remove(cacheKey, deferred)
        }
    }

    suspend fun findFranchiseRelated(
        title: String,
        currentImdbId: String?,
        contentType: ContentType,
        category: DiscoveryCategory,
    ): List<DiscoveryItem> {
        return imdbCinemetaClient.findFranchiseRelated(title, currentImdbId, contentType, category)
    }

    suspend fun fetchSeasonDetails(
        tmdbId: String,
        season: Int,
        language: String = "en-US",
    ): TmdbProxyClient.SeasonDetailsBundle {
        val cleanId = tmdbId.removePrefix("tmdb_tv_").removePrefix("tmdb_movie_").trim()
        if (cleanId.isEmpty() || season < 1) return TmdbProxyClient.SeasonDetailsBundle(null, emptyList())
        val key = "$cleanId|$season|$language"
        seasonDetailsCache[key]?.let { if (it.episodes.isNotEmpty() || it.seasonInfo != null) return it }
        val fetched = tmdbProxyClient.fetchSeasonDetails(cleanId, season, language)
        if (fetched.episodes.isNotEmpty() || fetched.seasonInfo != null) {
            seasonDetailsCache[key] = fetched
        }
        return fetched
    }

    suspend fun fetchSeasonEpisodes(
        tmdbId: String,
        season: Int,
        language: String = "en-US",
    ): List<SeasonEpisodeInfo> = fetchSeasonDetails(tmdbId, season, language).episodes

    suspend fun clearCache() {
        seasonDetailsCache.clear()
        cacheDao.clearAll()
    }

    private fun MetadataCacheEntity.toDomain(): MetadataRecord {
        val castList = castCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val builtMembers = buildList {
            director?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?.forEach { add(CastMember(name = it, role = "Director")) }
            castList.forEach { add(CastMember(name = it, role = "Actor")) }
        }
        return MetadataRecord(
            cacheKey = cacheKey,
            normalizedTitle = normalizedTitle,
            year = year,
            contentType = runCatching { ContentType.valueOf(contentType) }.getOrDefault(ContentType.MOVIE),
            displayTitle = displayTitle,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            rating = rating,
            imdbRating = rating,
            genres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            cast = castList,
            castMembers = builtMembers,
            director = director,
            runtime = runtime,
            awards = awards,
            trailerYoutubeId = trailerYoutubeId,
            synopsisAr = synopsisAr,
            synopsisEn = synopsisEn,
            tvmazeId = tvmazeId,
            wikidataId = wikidataId,
            imdbId = imdbId,
            tmdbId = tmdbId,
            totalSeasons = totalSeasons,
            seasonEpisodeCounts = parseSeasonEpisodesCsv(seasonEpisodesCsv),
            seasons = parseSeasonsJson(seasonsJson),
            attribution = attribution,
            fetchedAt = fetchedAt,
        )
    }

    private fun MetadataRecord.toEntity() = MetadataCacheEntity(
        cacheKey = cacheKey,
        normalizedTitle = normalizedTitle,
        year = year,
        contentType = contentType.name,
        displayTitle = displayTitle,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        rating = imdbRating ?: rating,
        genresCsv = genres.joinToString(","),
        castCsv = cast.joinToString(","),
        director = director,
        runtime = runtime,
        awards = awards,
        trailerYoutubeId = trailerYoutubeId,
        synopsisAr = synopsisAr,
        synopsisEn = synopsisEn,
        tvmazeId = tvmazeId,
        wikidataId = wikidataId,
        imdbId = imdbId,
        tmdbId = tmdbId,
        totalSeasons = totalSeasons,
        seasonEpisodesCsv = encodeSeasonEpisodesCsv(seasonEpisodeCounts),
        seasonsJson = encodeSeasonsJson(seasons),
        attribution = attribution,
        fetchedAt = fetchedAt,
    )

    private fun encodeSeasonEpisodesCsv(counts: Map<Int, Int>): String =
        counts.entries
            .filter { it.key > 0 && it.value > 0 }
            .sortedBy { it.key }
            .joinToString(",") { "${it.key}:${it.value}" }

    private fun parseSeasonEpisodesCsv(csv: String): Map<Int, Int> {
        if (csv.isBlank()) return emptyMap()
        return buildMap {
            csv.split(",").forEach { pair ->
                val parts = pair.split(":")
                if (parts.size == 2) {
                    val s = parts[0].trim().toIntOrNull()
                    val e = parts[1].trim().toIntOrNull()
                    if (s != null && s > 0 && e != null && e > 0) {
                        put(s, e)
                    }
                }
            }
        }
    }

    private fun encodeSeasonsJson(seasons: List<SeasonInfo>): String {
        if (seasons.isEmpty()) return ""
        return runCatching { json.encodeToString(seasons) }.getOrDefault("")
    }

    private fun parseSeasonsJson(raw: String): List<SeasonInfo> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SeasonInfo>>(raw) }.getOrDefault(emptyList())
    }

    companion object {
        private const val CACHE_TTL_MS = 30L * 24L * 60L * 60L * 1000L
    }
}
