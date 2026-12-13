package com.globeiptv.core.metadata

import com.globeiptv.core.model.CastMember
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoveryCategory
import com.globeiptv.core.model.DiscoveryItem
import com.globeiptv.core.model.MetadataRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Free, keyless IMDb lookup + Cinemeta IMDb Metadata client:
 * 1. Resolves title -> real IMDb ID (tt...) via IMDb public suggestion endpoint.
 * 2. Fetches full IMDb rating, cast, director, runtime, awards, genres, and synopsis via Cinemeta.
 */
@Singleton
class ImdbCinemetaClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    var imdbSuggestBaseUrl: String = "https://v3.sg.media-imdb.com"
    var cinemetaBaseUrl: String = "https://v3-cinemeta.strem.io"
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun lookupImdbMetadata(
        cacheKey: String,
        normalizedTitle: String,
        queryTitle: String,
        year: Int?,
        contentType: ContentType,
        knownImdbId: String? = null,
    ): MetadataRecord? = withContext(Dispatchers.IO) {
        val imdbId = knownImdbId?.takeIf { it.startsWith("tt") }
            ?: findImdbId(queryTitle, year, contentType)
            ?: return@withContext null

        val typeSlug = if (contentType == ContentType.MOVIE) "movie" else "series"
        fetchCinemetaByImdbId(
            cacheKey = cacheKey,
            normalizedTitle = normalizedTitle,
            imdbId = imdbId,
            typeSlug = typeSlug,
            contentType = contentType,
            fallbackTitle = queryTitle,
            fallbackYear = year,
        ) ?: if (typeSlug == "movie") {
            fetchCinemetaByImdbId(
                cacheKey = cacheKey,
                normalizedTitle = normalizedTitle,
                imdbId = imdbId,
                typeSlug = "series",
                contentType = ContentType.SERIES_EPISODE,
                fallbackTitle = queryTitle,
                fallbackYear = year,
            )
        } else {
            fetchCinemetaByImdbId(
                cacheKey = cacheKey,
                normalizedTitle = normalizedTitle,
                imdbId = imdbId,
                typeSlug = "movie",
                contentType = ContentType.MOVIE,
                fallbackTitle = queryTitle,
                fallbackYear = year,
            )
        }
    }

    internal fun findImdbId(queryTitle: String, year: Int?, contentType: ContentType): String? {
        val cleaned = queryTitle.trim().replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").trim()
        if (cleaned.isBlank()) return null
        val encoded = URLEncoder.encode(cleaned.lowercase(), "UTF-8").replace("+", "_")
        val url = "$imdbSuggestBaseUrl/suggestion/x/$encoded.json"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "GlobeIPTV/1.0 (Free IMDb Metadata Client)")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                parseImdbSuggestionId(body, year, contentType)
            }
        }.getOrNull()
    }

    internal fun parseImdbSuggestionId(rawJson: String, year: Int?, contentType: ContentType): String? {
        return runCatching {
            val arr = json.parseToJsonElement(rawJson).jsonObject["d"]?.jsonArray ?: return null
            val candidates = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                .filter { obj -> obj["id"]?.jsonPrimitive?.content?.startsWith("tt") == true }
            if (candidates.isEmpty()) return null

            val desiredQid = if (contentType == ContentType.MOVIE) "movie" else "tvSeries"
            val best = candidates.firstOrNull { obj ->
                val qid = obj["qid"]?.jsonPrimitive?.content.orEmpty()
                val y = obj["y"]?.jsonPrimitive?.intOrNull
                qid.equals(desiredQid, ignoreCase = true) && (year == null || y == year)
            } ?: candidates.firstOrNull { obj ->
                obj["qid"]?.jsonPrimitive?.content.equals(desiredQid, ignoreCase = true)
            } ?: candidates.first()

            best["id"]?.jsonPrimitive?.content
        }.getOrNull()
    }

    private fun fetchCinemetaByImdbId(
        cacheKey: String,
        normalizedTitle: String,
        imdbId: String,
        typeSlug: String,
        contentType: ContentType,
        fallbackTitle: String,
        fallbackYear: Int?,
    ): MetadataRecord? {
        val url = "$cinemetaBaseUrl/meta/$typeSlug/$imdbId.json"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "GlobeIPTV/1.0 (Free IMDb Metadata Client)")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                parseCinemetaMeta(body, cacheKey, normalizedTitle, contentType, fallbackTitle, fallbackYear)
            }
        }.getOrNull()
    }

    internal fun parseCinemetaMeta(
        rawJson: String,
        cacheKey: String,
        normalizedTitle: String,
        contentType: ContentType,
        fallbackTitle: String,
        fallbackYear: Int?,
    ): MetadataRecord? {
        return runCatching {
            val meta = json.parseToJsonElement(rawJson).jsonObject["meta"]?.jsonObject ?: return null
            val name = meta["name"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val imdbId = meta["imdb_id"]?.jsonPrimitive?.content ?: meta["id"]?.jsonPrimitive?.content
            val imdbRating = meta["imdbRating"]?.jsonPrimitive?.content?.toDoubleOrNull()
            val poster = meta["poster"]?.jsonPrimitive?.content
            val background = meta["background"]?.jsonPrimitive?.content ?: poster
            val description = meta["description"]?.jsonPrimitive?.content?.trim()
            val runtime = meta["runtime"]?.jsonPrimitive?.content?.trim()
            val awards = meta["awards"]?.jsonPrimitive?.content?.trim()
            val tmdbId = meta["moviedb_id"]?.jsonPrimitive?.content
            val yearStr = meta["year"]?.jsonPrimitive?.content ?: meta["releaseInfo"]?.jsonPrimitive?.content
            val year = yearStr?.take(4)?.toIntOrNull() ?: fallbackYear
            val genres = (meta["genres"] ?: meta["genre"])?.jsonArray
                ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                ?.distinct()
                .orEmpty()
            val cast = meta["cast"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                ?.take(10)
                .orEmpty()
            val directors = meta["director"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                .orEmpty()
            val director = directors.joinToString(", ").takeIf { it.isNotBlank() }
            val writers = meta["writer"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                ?.take(4)
                .orEmpty()
            val trailerYoutubeId = meta["trailers"]?.jsonArray?.firstOrNull()?.jsonObject?.get("source")?.jsonPrimitive?.content
                ?: meta["trailerStreams"]?.jsonArray?.firstOrNull()?.jsonObject?.get("ytId")?.jsonPrimitive?.content

            val castMembers = buildList {
                directors.forEach { add(CastMember(name = it, role = "Director")) }
                writers.filter { w -> directors.none { it.equals(w, ignoreCase = true) } }
                    .forEach { add(CastMember(name = it, role = "Writer")) }
                cast.forEach { add(CastMember(name = it, role = "Actor")) }
            }

            val seasonEpisodeCounts = buildMap {
                meta["videos"]?.jsonArray?.forEach { el ->
                    val vObj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                    val seasonNum = vObj["season"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@forEach
                    val episodeNum = (vObj["episode"] ?: vObj["number"])?.jsonPrimitive?.content?.toIntOrNull()
                        ?: return@forEach
                    if (seasonNum > 0 && episodeNum > 0) {
                        val existing = this[seasonNum] ?: 0
                        if (episodeNum > existing) put(seasonNum, episodeNum)
                    }
                }
            }
            val totalSeasons = seasonEpisodeCounts.keys.maxOrNull()

            MetadataRecord(
                cacheKey = cacheKey,
                normalizedTitle = normalizedTitle,
                year = year,
                contentType = contentType,
                displayTitle = name,
                posterUrl = poster,
                backdropUrl = background,
                rating = imdbRating,
                imdbRating = imdbRating,
                genres = genres,
                cast = cast,
                castMembers = castMembers,
                director = director,
                writers = writers,
                runtime = runtime,
                awards = awards,
                trailerYoutubeId = trailerYoutubeId,
                synopsisEn = description,
                imdbId = imdbId,
                tmdbId = tmdbId,
                totalSeasons = totalSeasons,
                seasonEpisodeCounts = seasonEpisodeCounts,
                attribution = "IMDb Info via Cinemeta",
                fetchedAt = System.currentTimeMillis(),
            )
        }.getOrNull()
    }

    /**
     * Finds other movies/series in the same franchise/collection using IMDb's free suggestion endpoint.
     */
    suspend fun findFranchiseRelated(
        title: String,
        currentImdbId: String?,
        contentType: ContentType,
        category: DiscoveryCategory,
    ): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        val root = extractFranchiseRoot(title)
        if (root.length < 3) return@withContext emptyList()
        val encoded = URLEncoder.encode(root.lowercase(), "UTF-8").replace("+", "_")
        val url = "$imdbSuggestBaseUrl/suggestion/x/$encoded.json"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "GlobeIPTV/1.0 (Free IMDb Franchise Client)")
            .get()
            .build()
        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string() ?: return@withContext emptyList()
                parseFranchiseSuggestions(body, root, currentImdbId, contentType, category)
            }
        }.getOrDefault(emptyList())
    }

    internal fun extractFranchiseRoot(title: String): String {
        return title
            .substringBefore(":")
            .replace(Regex("\\s+(Part|Chapter|Volume|Vol\\.?|Episode)\\s+[\\w\\d]+$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(II|III|IV|V|VI|VII|VIII|IX|X|\\d+)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    internal fun parseFranchiseSuggestions(
        rawJson: String,
        franchiseRoot: String,
        currentImdbId: String?,
        contentType: ContentType,
        category: DiscoveryCategory,
    ): List<DiscoveryItem> {
        return runCatching {
            val arr = json.parseToJsonElement(rawJson).jsonObject["d"]?.jsonArray ?: return emptyList()
            val rootLower = franchiseRoot.lowercase()
            val allowedQids = if (contentType == ContentType.MOVIE) {
                setOf("movie", "tvMovie")
            } else {
                setOf("tvSeries", "tvMiniSeries", "movie")
            }
            arr.mapNotNull { elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                if (!id.startsWith("tt") || id.equals(currentImdbId, ignoreCase = true)) return@mapNotNull null
                val qid = obj["qid"]?.jsonPrimitive?.content.orEmpty()
                if (qid !in allowedQids) return@mapNotNull null
                val itemTitle = obj["l"]?.jsonPrimitive?.content?.trim() ?: return@mapNotNull null
                if (!itemTitle.lowercase().contains(rootLower)) return@mapNotNull null
                val poster = obj["i"]?.jsonObject?.get("imageUrl")?.jsonPrimitive?.content ?: return@mapNotNull null
                val year = obj["y"]?.jsonPrimitive?.intOrNull
                val itemType = if (qid == "movie" || qid == "tvMovie") ContentType.MOVIE else ContentType.SERIES_EPISODE

                DiscoveryItem(
                    id = "imdb_$id",
                    title = itemTitle,
                    posterUrl = poster,
                    backdropUrl = poster,
                    year = year,
                    contentType = itemType,
                    category = category,
                    imdbId = id,
                    attribution = "Collection via IMDb",
                )
            }.distinctBy { it.imdbId }.take(10)
        }.getOrDefault(emptyList())
    }

    /**
     * Fallback YouTube trailer videoId resolver when Cinemeta doesn't supply a trailer ID.
     */
    suspend fun searchYoutubeTrailerId(title: String, year: Int?): String? = withContext(Dispatchers.IO) {
        val query = listOfNotNull(title.trim().takeIf { it.isNotBlank() }, year?.toString(), "official trailer")
            .joinToString(" ")
        if (query.isBlank()) return@withContext null
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.youtube.com/results?search_query=$encoded"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cookie", "CONSENT=YES+cb.20210328-17-p0.en+FX+999; SOCS=CAI")
            .get()
            .build()
        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val html = resp.body?.string().orEmpty()
                Regex("\"videoId\":\"([a-zA-Z0-9_-]{11})\"").find(html)?.groupValues?.getOrNull(1)
            }
        }.getOrNull()
    }
}

/**
 * Free, keyless TVmaze API client (CC BY-SA 4.0, >= 20 req/10s per IP).
 */
@Singleton
class TvMazeClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    var baseUrl: String = "https://api.tvmaze.com"
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun searchShow(
        cacheKey: String,
        normalizedTitle: String,
        queryTitle: String,
        year: Int?,
    ): MetadataRecord? = withContext(Dispatchers.IO) {
        if (queryTitle.isBlank()) return@withContext null
        runCatching {
            val url = "$baseUrl/singlesearch/shows".toHttpUrl().newBuilder()
                .addQueryParameter("q", queryTitle)
                .build()
            val req = Request.Builder().url(url).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val root = json.parseToJsonElement(body) as? JsonObject ?: return@use null
                val id = root["id"]?.jsonPrimitive?.contentOrNull
                val name = root["name"]?.jsonPrimitive?.contentOrNull ?: queryTitle
                val rating = (root["rating"] as? JsonObject)?.get("average")?.jsonPrimitive?.doubleOrNull
                val summary = root["summary"]?.jsonPrimitive?.contentOrNull?.replace(Regex("<[^>]*>"), "")?.trim()
                val imageObj = root["image"] as? JsonObject
                val poster = imageObj?.get("original")?.jsonPrimitive?.contentOrNull
                    ?: imageObj?.get("medium")?.jsonPrimitive?.contentOrNull
                val externals = root["externals"] as? JsonObject
                val imdbId = externals?.get("imdb")?.jsonPrimitive?.contentOrNull
                val genres = (root["genres"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()

                MetadataRecord(
                    cacheKey = cacheKey,
                    normalizedTitle = normalizedTitle,
                    year = year,
                    contentType = ContentType.SERIES_EPISODE,
                    displayTitle = name,
                    posterUrl = poster,
                    backdropUrl = poster,
                    rating = rating,
                    genres = genres,
                    synopsisEn = summary,
                    tvmazeId = id,
                    imdbId = imdbId,
                    attribution = "Data provided by TVmaze (CC BY-SA)",
                    fetchedAt = System.currentTimeMillis(),
                )
            }
        }.getOrNull()
    }

    suspend fun fetchShowCast(tvmazeId: String): List<CastMember> = withContext(Dispatchers.IO) {
        val url = "$baseUrl/shows/$tvmazeId/cast"
        val req = Request.Builder().url(url).get().build()
        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string() ?: return@withContext emptyList()
                val arr = json.parseToJsonElement(body).jsonArray
                arr.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val person = obj["person"]?.jsonObject ?: return@mapNotNull null
                    val name = person["name"]?.jsonPrimitive?.content?.trim() ?: return@mapNotNull null
                    val photo = person["image"]?.jsonObject?.get("medium")?.jsonPrimitive?.content
                    val character = obj["character"]?.jsonObject?.get("name")?.jsonPrimitive?.content?.trim()
                    CastMember(
                        name = name,
                        role = character?.takeIf { it.isNotBlank() } ?: "Actor",
                        photoUrl = photo,
                    )
                }.distinctBy { it.name }.take(12)
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * Free, keyless Wikipedia / Wikidata REST client (CC0) for movies and Arabic/English summaries.
 */
@Singleton
class WikidataClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    var wikipediaEnBaseUrl: String = "https://en.wikipedia.org/api/rest_v1"
    var wikipediaArBaseUrl: String = "https://ar.wikipedia.org/api/rest_v1"
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun lookupSummary(
        cacheKey: String,
        normalizedTitle: String,
        queryTitle: String,
        year: Int?,
        contentType: ContentType,
    ): MetadataRecord? = withContext(Dispatchers.IO) {
        val enSummary = fetchWikiSummary(wikipediaEnBaseUrl, queryTitle)
        val arSummary = fetchWikiSummary(wikipediaArBaseUrl, queryTitle)
        if (enSummary == null && arSummary == null) return@withContext null

        MetadataRecord(
            cacheKey = cacheKey,
            normalizedTitle = normalizedTitle,
            year = year,
            contentType = contentType,
            displayTitle = enSummary?.title ?: arSummary?.title ?: queryTitle,
            posterUrl = enSummary?.thumbnail ?: arSummary?.thumbnail,
            backdropUrl = enSummary?.thumbnail ?: arSummary?.thumbnail,
            synopsisEn = enSummary?.extract,
            synopsisAr = arSummary?.extract,
            wikidataId = enSummary?.wikibaseId ?: arSummary?.wikibaseId,
            attribution = "Summaries via Wikipedia / Wikidata (CC0)",
            fetchedAt = System.currentTimeMillis(),
        )
    }

    private data class WikiSummary(
        val title: String,
        val extract: String?,
        val thumbnail: String?,
        val wikibaseId: String?,
    )

    private fun fetchWikiSummary(baseUrl: String, queryTitle: String): WikiSummary? {
        val clean = queryTitle.trim()
        if (clean.isBlank()) return null
        val slug = java.net.URLEncoder.encode(clean.replace(' ', '_'), "UTF-8").replace("+", "%20")
        val url = "$baseUrl/page/summary/$slug"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "GlobeIPTV/1.0 (Personal Open Metadata Client)")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = json.parseToJsonElement(body) as? JsonObject ?: return null
                WikiSummary(
                    title = root["title"]?.jsonPrimitive?.contentOrNull ?: queryTitle,
                    extract = root["extract"]?.jsonPrimitive?.contentOrNull,
                    thumbnail = (root["thumbnail"] as? JsonObject)?.get("source")?.jsonPrimitive?.contentOrNull,
                    wikibaseId = root["wikibase_item"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }.getOrNull()
    }
}
