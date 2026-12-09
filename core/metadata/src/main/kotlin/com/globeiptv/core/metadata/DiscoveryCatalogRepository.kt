package com.globeiptv.core.metadata

import com.globeiptv.core.model.ContentType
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
) {
    var tvMazeBaseUrl: String = "https://api.tvmaze.com"
    var itunesBaseUrl: String = "https://itunes.apple.com"
    var cinemetaBaseUrl: String = "https://v3-cinemeta.strem.io"
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchCategory(category: DiscoveryCategory): List<DiscoveryItem> = when (category) {
        DiscoveryCategory.MOVIES -> fetchMovies()
        DiscoveryCategory.TV_SERIES -> fetchTvSeries()
        DiscoveryCategory.KOREAN_DRAMA -> fetchKoreanDramas()
        DiscoveryCategory.KIDS_ANIMATION -> fetchKidsAndAnimation()
    }

    /**
     * Fetches real titles belonging to a specific streaming service (Netflix, Disney+, Prime Video,
     * Apple TV+, Max, Hulu, Paramount+) via TVmaze public shows + web schedule endpoints.
     */
    suspend fun fetchByService(service: StreamingService): List<DiscoveryItem> = coroutineScope {
        val pages = listOf(0, 1, 2)
        val pageDefs = pages.map { page ->
            async(Dispatchers.IO) {
                val body = getString("$tvMazeBaseUrl/shows?page=$page") ?: return@async emptyList()
                parseTvMazeShowsArray(body, DiscoveryCategory.TV_SERIES) { showObj ->
                    val webChannel = showObj["webChannel"]?.jsonObject?.get("name")?.jsonPrimitive?.content.orEmpty().lowercase()
                    val network = showObj["network"]?.jsonObject?.get("name")?.jsonPrimitive?.content.orEmpty().lowercase()
                    service.matchKeywords.any { kw -> webChannel.contains(kw) || network.contains(kw) }
                }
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

        buildList {
            addAll(webSchedDef.await())
            pageDefs.awaitAll().forEach { addAll(it) }
        }.distinctBy { it.id }.take(36)
    }

    private suspend fun fetchMovies(): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        val cinemetaBody = getString("$cinemetaBaseUrl/catalog/movie/top.json")
        val cinemetaMovies = cinemetaBody?.let {
            parseCinemetaCatalog(it, ContentType.MOVIE, DiscoveryCategory.MOVIES)
        }.orEmpty()
        if (cinemetaMovies.isNotEmpty()) return@withContext cinemetaMovies.take(40)

        val body = getString("$itunesBaseUrl/us/rss/topmovies/limit=36/json") ?: return@withContext emptyList()
        parseItunesRssMovies(body, DiscoveryCategory.MOVIES)
    }

    private suspend fun fetchTvSeries(): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        val cinemetaBody = getString("$cinemetaBaseUrl/catalog/series/top.json")
        val cinemetaSeries = cinemetaBody?.let {
            parseCinemetaCatalog(it, ContentType.SERIES_EPISODE, DiscoveryCategory.TV_SERIES)
        }.orEmpty()
        if (cinemetaSeries.isNotEmpty()) return@withContext cinemetaSeries.take(40)

        val body = getString("$tvMazeBaseUrl/shows?page=0") ?: return@withContext emptyList()
        parseTvMazeShowsArray(body, DiscoveryCategory.TV_SERIES) { showObj ->
            val type = showObj["type"]?.jsonPrimitive?.content.orEmpty()
            val lang = showObj["language"]?.jsonPrimitive?.content.orEmpty()
            type.equals("Scripted", ignoreCase = true) && !lang.equals("Korean", ignoreCase = true)
        }.take(36)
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

    private suspend fun fetchKoreanDramas(): List<DiscoveryItem> = coroutineScope {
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
        combined.distinctBy { it.id }.take(36)
    }

    private suspend fun fetchKidsAndAnimation(): List<DiscoveryItem> = coroutineScope {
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
            }.take(18)
        }

        val movies = kidsMoviesDeferred.await()
        val shows = animShowsDeferred.await()
        // Interleave movies and animated series so both appear immediately
        buildList {
            val max = maxOf(movies.size, shows.size)
            for (i in 0 until max) {
                if (i < movies.size) add(movies[i])
                if (i < shows.size) add(shows[i])
            }
        }.distinctBy { it.id }.take(36)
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
