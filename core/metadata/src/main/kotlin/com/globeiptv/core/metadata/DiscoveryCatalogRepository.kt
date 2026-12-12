package com.globeiptv.core.metadata

import com.globeiptv.core.model.CategorySubFilter
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoverFilterState
import com.globeiptv.core.model.DiscoverSortOption
import com.globeiptv.core.model.DiscoverTypeFilter
import com.globeiptv.core.model.DiscoveryCategory
import com.globeiptv.core.model.DiscoveryItem
import com.globeiptv.core.model.StreamingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Free, keyless live catalog discovery client powered by:
 * - Apple iTunes Top RSS Feeds (Movies + Kids & Family Movies)
 * - TVmaze Public API (Popular TV Series, Live Korean Dramas, Animation Series)
 */
@Singleton
class FreeDiscoveryClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val tmdbProxyClient: TmdbProxyClient,
) {
    constructor(okHttpClient: OkHttpClient) : this(okHttpClient, TmdbProxyClient(okHttpClient))
    var tvMazeBaseUrl: String = "https://api.tvmaze.com"
    var itunesBaseUrl: String = "https://itunes.apple.com"
    var cinemetaBaseUrl: String = "https://v3-cinemeta.strem.io"
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Infinite-scroll Discover catalog supporting Type (All/Movies/Series), Genre, Year,
     * Streaming Network (Netflix, Disney+, Prime, Apple TV+, Max, Hulu, Paramount+),
     * and Sort (Popularity, Release Date, Top Rated) using keyless Cinemeta + TVmaze pagination.
     */
    suspend fun fetchDiscoverPage(
        filter: DiscoverFilterState,
        page: Int,
    ): List<DiscoveryItem> = coroutineScope {
        val safePage = page.coerceAtLeast(0)

        // 1. Network filter (Streaming Service): page 0 uses flagship + web schedule; page 1+ paginates TVmaze shows
        val selectedNetwork = filter.network
        if (selectedNetwork != null) {
            val rawNetworkItems = if (safePage == 0) {
                fetchByService(selectedNetwork)
            } else {
                val tvMazePage = safePage - 1
                val body = withContext(Dispatchers.IO) { getString("$tvMazeBaseUrl/shows?page=$tvMazePage") }
                    ?: return@coroutineScope emptyList()
                parseTvMazeShowsArray(body, DiscoveryCategory.TV_SERIES) { showObj ->
                    val webChannel = showObj["webChannel"]?.jsonObject?.get("name")?.jsonPrimitive?.content.orEmpty().lowercase()
                    val network = showObj["network"]?.jsonObject?.get("name")?.jsonPrimitive?.content.orEmpty().lowercase()
                    selectedNetwork.matchKeywords.any { kw -> webChannel.contains(kw) || network.contains(kw) }
                }
            }
            return@coroutineScope applyLocalFiltersAndSort(rawNetworkItems, filter)
        }

        val skip = safePage * 40
        val catalogId = when {
            filter.year != null && filter.genre == null -> "year"
            filter.sort == DiscoverSortOption.TOP_RATED -> "imdbRating"
            else -> "top"
        }

        fun buildCinemetaUrl(typeSlug: String): String {
            val extraParts = mutableListOf<String>()
            when {
                filter.year != null && filter.genre == null -> extraParts.add("genre=${filter.year}")
                filter.genre != null -> extraParts.add("genre=${URLEncoder.encode(filter.genre, "UTF-8").replace("+", "%20")}")
            }
            if (skip > 0) extraParts.add("skip=$skip")
            return if (extraParts.isEmpty()) {
                "$cinemetaBaseUrl/catalog/$typeSlug/$catalogId.json"
            } else {
                "$cinemetaBaseUrl/catalog/$typeSlug/$catalogId/${extraParts.joinToString("&")}.json"
            }
        }

        val moviesDef = if (filter.type == DiscoverTypeFilter.ALL || filter.type == DiscoverTypeFilter.MOVIES) {
            async<List<DiscoveryItem>>(Dispatchers.IO) {
                val body = getString(buildCinemetaUrl("movie")) ?: return@async emptyList()
                parseCinemetaCatalog(body, ContentType.MOVIE, DiscoveryCategory.MOVIES)
            }
        } else {
            null
        }

        val seriesDef = if (filter.type == DiscoverTypeFilter.ALL || filter.type == DiscoverTypeFilter.SERIES) {
            async<List<DiscoveryItem>>(Dispatchers.IO) {
                val body = getString(buildCinemetaUrl("series")) ?: return@async emptyList()
                parseCinemetaCatalog(body, ContentType.SERIES_EPISODE, DiscoveryCategory.TV_SERIES)
            }
        } else {
            null
        }

        val movies = moviesDef?.await().orEmpty()
        val series = seriesDef?.await().orEmpty()

        val combined = if (filter.type == DiscoverTypeFilter.ALL) {
            buildList {
                val max = maxOf(movies.size, series.size)
                for (i in 0 until max) {
                    if (i < movies.size) add(movies[i])
                    if (i < series.size) add(series[i])
                }
            }
        } else {
            movies + series
        }

        applyLocalFiltersAndSort(combined, filter)
    }

    private fun applyLocalFiltersAndSort(
        items: List<DiscoveryItem>,
        filter: DiscoverFilterState,
    ): List<DiscoveryItem> {
        val filtered = items.asSequence()
            .filter { item ->
                when (filter.type) {
                    DiscoverTypeFilter.ALL -> true
                    DiscoverTypeFilter.MOVIES -> item.contentType == ContentType.MOVIE
                    DiscoverTypeFilter.SERIES -> item.contentType == ContentType.SERIES_EPISODE
                }
            }
            .filter { item ->
                filter.genre == null || item.genres.any { it.equals(filter.genre, ignoreCase = true) }
            }
            .filter { item ->
                filter.year == null || item.year == filter.year
            }
            .distinctBy { it.imdbId ?: it.id }
            .toList()

        return when (filter.sort) {
            DiscoverSortOption.POPULARITY -> filtered
            DiscoverSortOption.RELEASE_DATE -> filtered.sortedByDescending { it.year ?: 0 }
            DiscoverSortOption.TOP_RATED -> filtered.sortedByDescending { it.rating ?: 0.0 }
        }
    }

    suspend fun fetchCategory(
        category: DiscoveryCategory,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> =
        fetchCategoryPage(category, page = 0, subFilter = subFilter)

    /**
     * Infinite-scroll category pagination so Movies, TV Series, Arabic, Korean, and Kids & Animation
     * tabs act as full directories instead of capping at 20–40 cards.
     */
    suspend fun fetchCategoryPage(
        category: DiscoveryCategory,
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = when (category) {
        DiscoveryCategory.MOVIES -> fetchMoviesPage(page)
        DiscoveryCategory.TV_SERIES -> fetchTvSeriesPage(page)
        DiscoveryCategory.ARABIC -> fetchArabicPage(page, subFilter)
        DiscoveryCategory.KOREAN_DRAMA -> fetchKoreanDramasPage(page, subFilter)
        DiscoveryCategory.INDIAN -> tmdbProxyClient.fetchIndianPage(page, subFilter)
        DiscoveryCategory.TURKISH -> tmdbProxyClient.fetchTurkishPage(page, subFilter)
        DiscoveryCategory.KIDS_ANIMATION -> fetchKidsAndAnimationPage(page, subFilter)
    }

    private suspend fun fetchArabicPage(
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        val tmdbItems = tmdbProxyClient.fetchArabicPage(page, subFilter)
        if (tmdbItems.isNotEmpty()) return@withContext tmdbItems

        // Keyless fallback if TMDB proxy/key is not configured yet
        val body = getString("$tvMazeBaseUrl/shows?page=${page.coerceAtLeast(0)}") ?: return@withContext emptyList()
        parseTvMazeShowsArray(body, DiscoveryCategory.ARABIC) { showObj ->
            val lang = showObj["language"]?.jsonPrimitive?.content.orEmpty()
            lang.equals("Arabic", ignoreCase = true)
        }
    }

    /**
     * Fetches real titles belonging to a specific streaming service (Netflix, Disney+, Prime Video,
     * Apple TV+, Max, Hulu, Paramount+) via TMDB Watch Providers first, with a throttled TVmaze fallback.
     */
    suspend fun fetchByService(service: StreamingService): List<DiscoveryItem> = coroutineScope {
        if (tmdbProxyClient.isConfigured) {
            val tmdbItems = runCatching { tmdbProxyClient.fetchByStreamingService(service, page = 0) }
                .getOrDefault(emptyList())
            if (tmdbItems.isNotEmpty()) {
                return@coroutineScope tmdbItems.distinctBy { it.id }.take(36)
            }
        }

        val webSchedDef = async(Dispatchers.IO) {
            val body = getString("$tvMazeBaseUrl/schedule/web") ?: return@async emptyList()
            val arr = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return@async emptyList()
            val matchedShows = arr.mapNotNull { elem ->
                val embeddedShow = runCatching { elem.jsonObject["_embedded"]?.jsonObject?.get("show")?.jsonObject }.getOrNull()
                    ?: return@mapNotNull null
                val webChannel = embeddedShow["webChannel"]?.jsonObject?.get("name")?.jsonPrimitive?.content.orEmpty().lowercase()
                val network = embeddedShow["network"]?.jsonObject?.get("name")?.jsonPrimitive?.content.orEmpty().lowercase()
                if (service.matchKeywords.any { kw -> webChannel.contains(kw) || network.contains(kw) }) embeddedShow else null
            }
            parseShowObjects(matchedShows, DiscoveryCategory.TV_SERIES) { true }
        }

        val flagshipQueries = when (service) {
            StreamingService.NETFLIX -> listOf(
                "Stranger Things", "Wednesday", "Squid Game", "Black Mirror", "The Witcher",
                "Money Heist", "Dark", "Bridgerton", "Arcane", "One Piece", "Ozark", "Narcos",
            )
            StreamingService.DISNEY_PLUS -> listOf(
                "The Mandalorian", "Loki", "Andor", "WandaVision", "Ahsoka",
                "Percy Jackson", "Moon Knight", "Hawkeye", "Daredevil", "X-Men 97", "What If", "Obi-Wan Kenobi",
            )
            StreamingService.PRIME_VIDEO -> listOf(
                "The Boys", "Fallout", "Reacher", "Rings of Power", "Invincible",
                "Jack Ryan", "Gen V", "Upload", "Citadel", "The Expanse", "Good Omens", "The Terminal List",
            )
            StreamingService.APPLE_TV -> listOf(
                "Severance", "Ted Lasso", "Silo", "Slow Horses", "Foundation",
                "The Morning Show", "For All Mankind", "Dark Matter", "Monarch Legacy of Monsters", "Pachinko", "Shrinking", "See",
            )
            StreamingService.MAX -> listOf(
                "House of the Dragon", "The Last of Us", "The White Lotus", "Euphoria", "Succession",
                "The Penguin", "True Detective", "Chernobyl", "Game of Thrones", "The Sopranos", "The Wire", "Westworld",
            )
            StreamingService.HULU -> listOf(
                "Only Murders in the Building", "The Bear", "Shogun", "The Handmaid's Tale", "Fargo",
                "Abbott Elementary", "Solar Opposites", "Nine Perfect Strangers", "Dopesick", "Reservation Dogs",
            )
            StreamingService.PARAMOUNT -> listOf(
                "Yellowstone", "Tulsa King", "1923", "Lioness", "Mayor of Kingstown",
                "Halo", "Strange New Worlds", "Landman", "1883", "Evil", "Seal Team", "Tracker",
            )
        }

        // Throttle fallback queries in small chunks of 3 to avoid TVmaze HTTP 429 burst rate-limiting
        val searchResults = mutableListOf<DiscoveryItem>()
        for (chunk in flagshipQueries.chunked(3)) {
            val batch = chunk.map { title ->
                async(Dispatchers.IO) {
                    val url = "$tvMazeBaseUrl/singlesearch/shows".toHttpUrl().newBuilder()
                        .addQueryParameter("q", title)
                        .build()
                    val body = getString(url.toString()) ?: return@async null
                    val showObj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@async null
                    parseShowObjects(listOf(showObj), DiscoveryCategory.TV_SERIES) { true }.firstOrNull()
                }
            }.awaitAll().filterNotNull()
            searchResults.addAll(batch)
        }

        buildList {
            addAll(searchResults)
            addAll(webSchedDef.await())
        }.distinctBy { it.id }.sortedByDescending { it.year ?: 0 }.take(36)
    }

    /**
     * Live free online search across IMDb public suggestions (Movies + Series) and TVmaze (Series + K-Drama + Anime).
     */
    suspend fun searchOnline(query: String): List<DiscoveryItem> = coroutineScope {
        val cleaned = query.trim()
        if (cleaned.length < 2) return@coroutineScope emptyList()

        val hasArabicChars = cleaned.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' }
        val tmdbDef = async(Dispatchers.IO) {
            if (tmdbProxyClient.isConfigured) tmdbProxyClient.searchMulti(cleaned) else emptyList()
        }

        val imdbDef = async(Dispatchers.IO) {
            val slug = URLEncoder.encode(cleaned.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").trim(), "UTF-8")
                .replace("+", "_")
            if (slug.isBlank()) return@async emptyList()
            val body = getString("https://v3.sg.media-imdb.com/suggestion/x/$slug.json") ?: return@async emptyList()
            parseImdbSearchItems(body)
        }

        val tvMazeDef = async(Dispatchers.IO) {
            val url = "$tvMazeBaseUrl/search/shows".toHttpUrl().newBuilder()
                .addQueryParameter("q", cleaned)
                .build()
            val body = getString(url.toString()) ?: return@async emptyList()
            parseTvMazeSearchResults(body, DiscoveryCategory.TV_SERIES) { true }
        }

        buildList {
            if (hasArabicChars) {
                addAll(tmdbDef.await())
                addAll(imdbDef.await())
                addAll(tvMazeDef.await())
            } else {
                addAll(imdbDef.await())
                addAll(tmdbDef.await())
                addAll(tvMazeDef.await())
            }
        }.distinctBy { it.imdbId ?: it.id }.take(30)
    }

    private fun parseImdbSearchItems(rawJson: String): List<DiscoveryItem> {
        return runCatching {
            val arr = json.parseToJsonElement(rawJson).jsonObject["d"]?.jsonArray ?: return emptyList()
            arr.mapNotNull { elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                if (!id.startsWith("tt")) return@mapNotNull null
                val qid = obj["qid"]?.jsonPrimitive?.content.orEmpty()
                if (qid !in setOf("movie", "tvSeries", "tvMiniSeries", "tvMovie")) return@mapNotNull null
                val title = obj["l"]?.jsonPrimitive?.content?.trim() ?: return@mapNotNull null
                val poster = obj["i"]?.jsonObject?.get("imageUrl")?.jsonPrimitive?.content
                val year = obj["y"]?.jsonPrimitive?.intOrNull
                val isMovie = qid == "movie" || qid == "tvMovie"
                DiscoveryItem(
                    id = "imdb_$id",
                    title = title,
                    posterUrl = poster,
                    backdropUrl = poster,
                    year = year,
                    contentType = if (isMovie) ContentType.MOVIE else ContentType.SERIES_EPISODE,
                    category = if (isMovie) DiscoveryCategory.MOVIES else DiscoveryCategory.TV_SERIES,
                    imdbId = id,
                    attribution = "Search via IMDb",
                )
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchMoviesPage(page: Int): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        val tmdbMovies = tmdbProxyClient.fetchGlobalMoviesPage(page)
        if (tmdbMovies.isNotEmpty()) return@withContext tmdbMovies

        val skip = page.coerceAtLeast(0) * 40
        val url = if (skip == 0) "$cinemetaBaseUrl/catalog/movie/top.json"
        else "$cinemetaBaseUrl/catalog/movie/top/skip=$skip.json"
        val cinemetaBody = getString(url)
        val cinemetaMovies = cinemetaBody?.let {
            parseCinemetaCatalog(it, ContentType.MOVIE, DiscoveryCategory.MOVIES)
        }.orEmpty()
        if (cinemetaMovies.isNotEmpty()) return@withContext cinemetaMovies.sortedByDescending { it.year ?: 0 }

        if (page > 0) return@withContext emptyList()
        val body = getString("$itunesBaseUrl/us/rss/topmovies/limit=36/json") ?: return@withContext emptyList()
        parseItunesRssMovies(body, DiscoveryCategory.MOVIES).sortedByDescending { it.year ?: 0 }
    }

    private suspend fun fetchTvSeriesPage(page: Int): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        val tmdbSeries = tmdbProxyClient.fetchGlobalSeriesPage(page)
        if (tmdbSeries.isNotEmpty()) return@withContext tmdbSeries

        val skip = page.coerceAtLeast(0) * 40
        val url = if (skip == 0) "$cinemetaBaseUrl/catalog/series/top.json"
        else "$cinemetaBaseUrl/catalog/series/top/skip=$skip.json"
        val cinemetaBody = getString(url)
        val cinemetaSeries = cinemetaBody?.let {
            parseCinemetaCatalog(it, ContentType.SERIES_EPISODE, DiscoveryCategory.TV_SERIES)
        }.orEmpty()
        if (cinemetaSeries.isNotEmpty()) return@withContext cinemetaSeries.sortedByDescending { it.year ?: 0 }

        val body = getString("$tvMazeBaseUrl/shows?page=${page.coerceAtLeast(0)}") ?: return@withContext emptyList()
        parseTvMazeShowsArray(body, DiscoveryCategory.TV_SERIES) { showObj ->
            val type = showObj["type"]?.jsonPrimitive?.content.orEmpty()
            val lang = showObj["language"]?.jsonPrimitive?.content.orEmpty()
            type.equals("Scripted", ignoreCase = true) && !lang.equals("Korean", ignoreCase = true)
        }.sortedByDescending { it.year ?: 0 }
    }

    internal fun parseCinemetaCatalog(
        rawJson: String,
        contentType: ContentType,
        category: DiscoveryCategory,
    ): List<DiscoveryItem> {
        return runCatching {
            val metas = json.parseToJsonElement(rawJson).jsonObject["metas"]?.jsonArray ?: return emptyList()
            metas.mapNotNull { elem ->
                val obj = elem.jsonObject
                val imdbId = obj["imdb_id"]?.jsonPrimitive?.content
                    ?: obj["id"]?.jsonPrimitive?.content
                    ?: return@mapNotNull null
                val title = obj["name"]?.jsonPrimitive?.content?.trim() ?: return@mapNotNull null
                val poster = obj["poster"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val backdrop = obj["background"]?.jsonPrimitive?.content ?: poster
                val rating = obj["imdbRating"]?.jsonPrimitive?.content?.toDoubleOrNull()
                val year = (obj["releaseInfo"]?.jsonPrimitive?.content ?: obj["year"]?.jsonPrimitive?.content)
                    ?.take(4)?.toIntOrNull()
                val genres = (obj["genres"] ?: obj["genre"])?.jsonArray
                    ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                    .orEmpty()
                val synopsis = obj["description"]?.jsonPrimitive?.content?.trim()

                DiscoveryItem(
                    id = "imdb_$imdbId",
                    title = title,
                    posterUrl = poster,
                    backdropUrl = backdrop,
                    year = year,
                    rating = rating,
                    genres = genres,
                    synopsis = synopsis,
                    contentType = contentType,
                    category = category,
                    imdbId = imdbId,
                    attribution = "IMDb Catalog via Cinemeta",
                )
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchKoreanDramasPage(
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = coroutineScope {
        val tmdbItems = tmdbProxyClient.fetchKoreanPage(page, subFilter)
        if (tmdbItems.isNotEmpty()) return@coroutineScope tmdbItems

        if (subFilter == CategorySubFilter.MOVIES) return@coroutineScope emptyList()
        if (page > 0) {
            val tvMazePage = (page - 1).coerceAtLeast(0)
            val body = withContext(Dispatchers.IO) { getString("$tvMazeBaseUrl/shows?page=$tvMazePage") }
                ?: return@coroutineScope emptyList()
            return@coroutineScope parseTvMazeShowsArray(body, DiscoveryCategory.KOREAN_DRAMA) { showObj ->
                showObj["language"]?.jsonPrimitive?.content.equals("Korean", ignoreCase = true)
            }
        }
        val scheduleDeferred = async(Dispatchers.IO) {
            val tvSched = getString("$tvMazeBaseUrl/schedule?country=KR")
            val webSched = getString("$tvMazeBaseUrl/schedule/web?country=KR")
            buildList {
                tvSched?.let { addAll(parseTvMazeScheduleShows(it, DiscoveryCategory.KOREAN_DRAMA)) }
                webSched?.let { addAll(parseTvMazeScheduleShows(it, DiscoveryCategory.KOREAN_DRAMA)) }
            }
        }

        val curatedQueries = listOf("squid game", "crash landing", "vincenzo", "the glory", "kingdom", "sweet home", "goblin", "moving")
        val searchDeferreds = curatedQueries.map { q ->
            async(Dispatchers.IO) {
                val url = "$tvMazeBaseUrl/search/shows".toHttpUrl().newBuilder()
                    .addQueryParameter("q", q)
                    .build()
                val body = getString(url.toString()) ?: return@async emptyList()
                parseTvMazeSearchResults(body, DiscoveryCategory.KOREAN_DRAMA) { showObj ->
                    showObj["language"]?.jsonPrimitive?.content.equals("Korean", ignoreCase = true)
                }
            }
        }

        val combined = buildList {
            addAll(scheduleDeferred.await())
            searchDeferreds.awaitAll().forEach { addAll(it) }
        }
        combined.distinctBy { it.id }.sortedByDescending { it.year ?: 0 }
    }

    private suspend fun fetchKidsAndAnimationPage(
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = coroutineScope {
        val tmdbItems = tmdbProxyClient.fetchAnimationPage(page, subFilter)
        if (tmdbItems.isNotEmpty()) return@coroutineScope tmdbItems

        val skip = page.coerceAtLeast(0) * 40
        val movieUrl = if (skip == 0) "$cinemetaBaseUrl/catalog/movie/top/genre=Animation.json"
        else "$cinemetaBaseUrl/catalog/movie/top/genre=Animation&skip=$skip.json"
        val seriesUrl = if (skip == 0) "$cinemetaBaseUrl/catalog/series/top/genre=Animation.json"
        else "$cinemetaBaseUrl/catalog/series/top/genre=Animation&skip=$skip.json"

        val animMoviesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.MOVIES) {
            async<List<DiscoveryItem>>(Dispatchers.IO) {
                val body = getString(movieUrl) ?: return@async emptyList()
                parseCinemetaCatalog(body, ContentType.MOVIE, DiscoveryCategory.KIDS_ANIMATION)
            }
        } else null
        val animSeriesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.SERIES) {
            async<List<DiscoveryItem>>(Dispatchers.IO) {
                val body = getString(seriesUrl) ?: return@async emptyList()
                parseCinemetaCatalog(body, ContentType.SERIES_EPISODE, DiscoveryCategory.KIDS_ANIMATION)
            }
        } else null

        val movies = animMoviesDef?.await().orEmpty()
        val shows = animSeriesDef?.await().orEmpty()
        val combined = buildList {
            val max = maxOf(movies.size, shows.size)
            for (i in 0 until max) {
                if (i < movies.size) add(movies[i])
                if (i < shows.size) add(shows[i])
            }
        }.distinctBy { it.id }

        if (combined.isNotEmpty() || page > 0) return@coroutineScope combined

        // Fallback to iTunes Kids + TVmaze Animation on page 0 if Cinemeta is unreachable
        val kidsMoviesDeferred = async(Dispatchers.IO) {
            val body = getString("$itunesBaseUrl/us/rss/topmovies/limit=24/genre=4404/json")
                ?: return@async emptyList()
            parseItunesRssMovies(body, DiscoveryCategory.KIDS_ANIMATION)
        }
        val animShowsDeferred = async(Dispatchers.IO) {
            val body = getString("$tvMazeBaseUrl/shows?page=0") ?: return@async emptyList()
            parseTvMazeShowsArray(body, DiscoveryCategory.KIDS_ANIMATION) { showObj ->
                val type = showObj["type"]?.jsonPrimitive?.content.orEmpty()
                val genres = showObj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
                type.equals("Animation", ignoreCase = true) ||
                    genres.any { it.equals("Children", ignoreCase = true) || it.equals("Anime", ignoreCase = true) || it.equals("Family", ignoreCase = true) }
            }
        }
        (kidsMoviesDeferred.await() + animShowsDeferred.await()).distinctBy { it.id }
    }

    private fun getString(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "GlobeIPTV/1.0 (Free Open Discovery Client)")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        }.getOrNull()
    }

    internal fun parseItunesRssMovies(rawJson: String, category: DiscoveryCategory): List<DiscoveryItem> {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val entries = root["feed"]?.jsonObject?.get("entry")?.jsonArray ?: return emptyList()
            entries.mapNotNull { elem ->
                val obj = elem.jsonObject
                val title = obj["im:name"]?.jsonObject?.get("label")?.jsonPrimitive?.content?.trim()
                    ?: return@mapNotNull null
                val rawId = obj["id"]?.jsonObject?.get("attributes")?.jsonObject?.get("im:id")?.jsonPrimitive?.content
                    ?: title.lowercase().hashCode().toString()
                val images = obj["im:image"]?.jsonArray
                val rawPoster = images?.lastOrNull()?.jsonObject?.get("label")?.jsonPrimitive?.content
                val highResPoster = rawPoster?.replace(Regex("\\d+x\\d+bb"), "600x600bb")
                val summary = obj["summary"]?.jsonObject?.get("label")?.jsonPrimitive?.content?.trim()
                val genre = obj["category"]?.jsonObject?.get("attributes")?.jsonObject?.get("label")?.jsonPrimitive?.content
                val releaseDate = obj["im:releaseDate"]?.jsonObject?.get("label")?.jsonPrimitive?.content
                val year = releaseDate?.take(4)?.toIntOrNull()

                DiscoveryItem(
                    id = "itunes_$rawId",
                    title = title,
                    posterUrl = highResPoster,
                    backdropUrl = highResPoster,
                    year = year,
                    rating = null,
                    genres = listOfNotNull(genre),
                    synopsis = summary,
                    contentType = ContentType.MOVIE,
                    category = category,
                    attribution = "Catalog via Apple iTunes Public Feed",
                )
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseTvMazeShowsArray(
        rawJson: String,
        category: DiscoveryCategory,
        predicate: (JsonObject) -> Boolean,
    ): List<DiscoveryItem> {
        return runCatching {
            val arr = json.parseToJsonElement(rawJson).jsonArray
            parseShowObjects(arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }, category, predicate)
        }.getOrDefault(emptyList())
    }

    internal fun parseTvMazeScheduleShows(
        rawJson: String,
        category: DiscoveryCategory,
    ): List<DiscoveryItem> {
        return runCatching {
            val arr = json.parseToJsonElement(rawJson).jsonArray
            val shows = arr.mapNotNull { elem ->
                runCatching { elem.jsonObject["show"]?.jsonObject }.getOrNull()
            }
            parseShowObjects(shows, category) { true }
        }.getOrDefault(emptyList())
    }

    internal fun parseTvMazeSearchResults(
        rawJson: String,
        category: DiscoveryCategory,
        predicate: (JsonObject) -> Boolean,
    ): List<DiscoveryItem> {
        return runCatching {
            val arr = json.parseToJsonElement(rawJson).jsonArray
            val shows = arr.mapNotNull { elem ->
                runCatching { elem.jsonObject["show"]?.jsonObject }.getOrNull()
            }
            parseShowObjects(shows, category, predicate)
        }.getOrDefault(emptyList())
    }

    private fun parseShowObjects(
        shows: List<JsonObject>,
        category: DiscoveryCategory,
        predicate: (JsonObject) -> Boolean,
    ): List<DiscoveryItem> {
        return shows.asSequence()
            .filter(predicate)
            .mapNotNull { show ->
                val id = show["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val name = show["name"]?.jsonPrimitive?.content?.trim() ?: return@mapNotNull null
                val imageObj = show["image"]?.jsonObject
                val medium = imageObj?.get("medium")?.jsonPrimitive?.content
                val original = imageObj?.get("original")?.jsonPrimitive?.content
                val poster = medium ?: original ?: return@mapNotNull null
                val rating = show["rating"]?.jsonObject?.get("average")?.jsonPrimitive?.doubleOrNull
                val weight = show["weight"]?.jsonPrimitive?.intOrNull ?: 0
                val premiered = show["premiered"]?.jsonPrimitive?.content
                val year = premiered?.take(4)?.toIntOrNull()
                val genres = show["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
                val summary = show["summary"]?.jsonPrimitive?.content
                    ?.replace(Regex("<[^>]*>"), "")
                    ?.replace("&nbsp;", " ")
                    ?.trim()
                val imdbId = show["externals"]?.jsonObject?.get("imdb")?.jsonPrimitive?.content

                weight to DiscoveryItem(
                    id = "tvmaze_$id",
                    title = name,
                    posterUrl = poster,
                    backdropUrl = original ?: poster,
                    year = year,
                    rating = rating,
                    genres = genres,
                    synopsis = summary,
                    contentType = ContentType.SERIES_EPISODE,
                    category = category,
                    imdbId = imdbId,
                    tvmazeId = id,
                    attribution = "Catalog via TVmaze (CC BY-SA)",
                )
            }
            .sortedWith(compareByDescending<Pair<Int, DiscoveryItem>> { it.first }.thenByDescending { it.second.rating ?: 0.0 })
            .map { it.second }
            .distinctBy { it.id }
            .toList()
    }
}

@Singleton
class DiscoveryCatalogRepository @Inject constructor(
    private val client: FreeDiscoveryClient,
) {
    private val cache = ConcurrentHashMap<DiscoveryCategory, List<DiscoveryItem>>()
    private val serviceCache = ConcurrentHashMap<StreamingService, List<DiscoveryItem>>()
    private val itemsById = ConcurrentHashMap<String, DiscoveryItem>()

    suspend fun getDiscoverPage(filter: DiscoverFilterState, page: Int): List<DiscoveryItem> {
        val fetched = client.fetchDiscoverPage(filter, page)
        fetched.forEach { itemsById[it.id] = it }
        return fetched
    }

    suspend fun getCategoryPage(
        category: DiscoveryCategory,
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> {
        val fetched = client.fetchCategoryPage(category, page, subFilter)
        fetched.forEach { itemsById[it.id] = it }
        return fetched
    }

    suspend fun getCategory(category: DiscoveryCategory, forceRefresh: Boolean = false): List<DiscoveryItem> {
        if (!forceRefresh) {
            cache[category]?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        val fetched = client.fetchCategory(category)
        if (fetched.isNotEmpty()) {
            cache[category] = fetched
            fetched.forEach { itemsById[it.id] = it }
        }
        return cache[category].orEmpty()
    }

    suspend fun getByService(service: StreamingService, forceRefresh: Boolean = false): List<DiscoveryItem> {
        if (!forceRefresh) {
            serviceCache[service]?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        val fetched = client.fetchByService(service)
        if (fetched.isNotEmpty()) {
            serviceCache[service] = fetched
            fetched.forEach { itemsById[it.id] = it }
        }
        return serviceCache[service].orEmpty()
    }

    suspend fun searchOnline(query: String): List<DiscoveryItem> {
        val found = client.searchOnline(query)
        found.forEach { itemsById[it.id] = it }
        return found
    }

    fun getItemById(id: String): DiscoveryItem? = itemsById[id]

    fun registerItem(item: DiscoveryItem) {
        itemsById[item.id] = item
    }

    fun registerAll(items: List<DiscoveryItem>) {
        items.forEach { itemsById[it.id] = it }
    }

    /**
     * Returns "More Like This" recommendations matching the same genres/category.
     */
    fun findSimilarItems(
        currentId: String,
        currentImdbId: String?,
        category: DiscoveryCategory,
        genres: List<String>,
        excludeIds: Set<String> = emptySet(),
        limit: Int = 12,
    ): List<DiscoveryItem> {
        val targetGenres = genres.map { it.lowercase() }.toSet()
        val pool = (cache[category].orEmpty() + itemsById.values).distinctBy { it.id }
        return pool.asSequence()
            .filter { item ->
                item.id != currentId &&
                    item.id !in excludeIds &&
                    (currentImdbId == null || !item.imdbId.equals(currentImdbId, ignoreCase = true))
            }
            .map { item ->
                val itemGenres = item.genres.map { it.lowercase() }.toSet()
                val sharedGenres = if (targetGenres.isEmpty()) 0 else targetGenres.intersect(itemGenres).size
                val sameCategoryBonus = if (item.category == category) 2 else 0
                val score = (sharedGenres * 10) + sameCategoryBonus
                score to item
            }
            .filter { (score, _) -> score > 0 }
            .sortedWith(compareByDescending<Pair<Int, DiscoveryItem>> { it.first }.thenByDescending { it.second.rating ?: 0.0 })
            .map { it.second }
            .take(limit)
            .toList()
    }
}
