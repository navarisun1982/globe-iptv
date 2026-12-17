package com.globeiptv.core.metadata

import com.globeiptv.core.model.CastMember
import com.globeiptv.core.model.CategorySubFilter
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoveryCategory
import com.globeiptv.core.model.DiscoveryItem
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.SeasonEpisodeInfo
import com.globeiptv.core.model.SeasonInfo
import com.globeiptv.core.model.StreamingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * TMDB metadata & Arabic catalog client supporting Method 2 (Cloudflare Worker Proxy + Edge Cache).
 *
 * - When [proxyBaseUrl] is configured (recommended for production), requests go to the Cloudflare
 *   Worker with NO API key embedded in the APK, sharing edge-cached responses across all users.
 * - When [proxyBaseUrl] is empty and [fallbackApiKey] is set in gitignored local.properties,
 *   requests fall back directly to TMDB v3 for local development/testing.
 */
@Singleton
class TmdbProxyClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    var proxyBaseUrl: String = BuildConfig.TMDB_PROXY_URL.trim().trimEnd('/')
    var directBaseUrl: String = "https://api.themoviedb.org/3"
    var fallbackApiKey: String = BuildConfig.TMDB_API_KEY.trim()

    private val json = Json { ignoreUnknownKeys = true }

    val isConfigured: Boolean
        get() = proxyBaseUrl.isNotBlank() || fallbackApiKey.isNotBlank()

    internal fun buildUrl(path: String, params: Map<String, String> = emptyMap()): String? {
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        val useProxy = proxyBaseUrl.isNotBlank()
        val base = when {
            useProxy -> proxyBaseUrl.trimEnd('/')
            fallbackApiKey.isNotBlank() -> directBaseUrl.trimEnd('/')
            else -> return null
        }
        val httpUrlBuilder = "$base$cleanPath".toHttpUrlOrNull()?.newBuilder() ?: return null
        params.forEach { (k, v) -> httpUrlBuilder.addQueryParameter(k, v) }
        if (!useProxy) {
            httpUrlBuilder.addQueryParameter("api_key", fallbackApiKey)
        }
        return httpUrlBuilder.build().toString()
    }

    private fun todayIsoDate(): String = java.time.LocalDate.now().toString()

    /**
     * Fetches popular Movies & TV Series available on a specific streaming service
     * (Netflix, Disney+, Prime Video, Apple TV+, Max, Hulu, Paramount+) via TMDB Watch Providers.
     */
    suspend fun fetchByStreamingService(
        service: StreamingService,
        page: Int = 0,
    ): List<DiscoveryItem> = coroutineScope {
        if (!isConfigured) return@coroutineScope emptyList()
        val providerIds = when (service) {
            StreamingService.NETFLIX -> "8"
            StreamingService.DISNEY_PLUS -> "337"
            StreamingService.PRIME_VIDEO -> "9|119"
            StreamingService.APPLE_TV -> "350"
            StreamingService.MAX -> "1899|384"
            StreamingService.HULU -> "15"
            StreamingService.PARAMOUNT -> "531|582"
        }
        val tmdbPage = (page.coerceAtLeast(0) + 1).toString()

        val moviesDef = async(Dispatchers.IO) {
            fetchDiscoverMovies(
                params = mapOf(
                    "with_watch_providers" to providerIds,
                    "watch_region" to "US",
                    "language" to "en-US",
                    "sort_by" to "popularity.desc",
                    "include_adult" to "false",
                    "page" to tmdbPage,
                ),
                category = DiscoveryCategory.MOVIES,
            )
        }

        val tvDef = async(Dispatchers.IO) {
            fetchDiscoverTv(
                params = mapOf(
                    "with_watch_providers" to providerIds,
                    "watch_region" to "US",
                    "without_genres" to NON_SCRIPTED_TV_GENRES,
                    "language" to "en-US",
                    "sort_by" to "popularity.desc",
                    "include_adult" to "false",
                    "page" to tmdbPage,
                ),
                category = DiscoveryCategory.TV_SERIES,
            )
        }

        interleaveLists(
            tvDef.await(),
            moviesDef.await(),
        )
    }

    /**
     * Fetches a paginated Global Movies catalog sorted strictly by newest release date first.
     */
    suspend fun fetchGlobalMoviesPage(page: Int): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext emptyList()
        val tmdbPage = (page.coerceAtLeast(0) + 1).toString()
        val today = todayIsoDate()
        fetchDiscoverMovies(
            params = mapOf(
                "language" to "en-US",
                "sort_by" to "primary_release_date.desc",
                "primary_release_date.lte" to today,
                "vote_count.gte" to "20",
                "include_adult" to "false",
                "page" to tmdbPage,
            ),
            category = DiscoveryCategory.MOVIES,
        )
    }

    /**
     * Fetches a paginated Global TV Series catalog sorted strictly by newest air date first.
     */
    suspend fun fetchGlobalSeriesPage(page: Int): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext emptyList()
        val tmdbPage = (page.coerceAtLeast(0) + 1).toString()
        val today = todayIsoDate()
        fetchDiscoverTv(
            params = mapOf(
                "without_genres" to NON_SCRIPTED_TV_GENRES,
                "language" to "en-US",
                "sort_by" to "first_air_date.desc",
                "first_air_date.lte" to today,
                "vote_count.gte" to "15",
                "include_adult" to "false",
                "page" to tmdbPage,
            ),
            category = DiscoveryCategory.TV_SERIES,
        )
    }

    /**
     * Fetches a paginated Arabic catalog supporting:
     * - ALL: Arabic Movies + Arabic Scripted Series + Arabic TV Programs (Talk, Reality, Documentary, News)
     * - MOVIES: Arabic Movies only
     * - SERIES: Arabic TV Series only (excludes Talk/Reality/News programs)
     * - PROGRAMS: Arabic TV Programs only (Talk, Reality, Documentary, News)
     */
    suspend fun fetchArabicPage(
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = coroutineScope {
        if (!isConfigured) return@coroutineScope emptyList()
        val tmdbPage = (page.coerceAtLeast(0) + 1).toString()
        val today = todayIsoDate()

        val moviesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.MOVIES) {
            async(Dispatchers.IO) {
                fetchDiscoverMovies(
                    params = mapOf(
                        "with_original_language" to "ar",
                        "language" to "ar-SA",
                        "sort_by" to "primary_release_date.desc",
                        "primary_release_date.lte" to today,
                        "vote_count.gte" to "1",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.ARABIC,
                )
            }
        } else null

        val seriesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.SERIES) {
            async(Dispatchers.IO) {
                fetchDiscoverTv(
                    params = mapOf(
                        "with_original_language" to "ar",
                        "without_genres" to NON_SCRIPTED_TV_GENRES,
                        "language" to "ar-SA",
                        "sort_by" to "first_air_date.desc",
                        "first_air_date.lte" to today,
                        "vote_count.gte" to "1",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.ARABIC,
                )
            }
        } else null

        val programsDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.PROGRAMS) {
            async(Dispatchers.IO) {
                fetchDiscoverTv(
                    params = mapOf(
                        "with_original_language" to "ar",
                        "with_genres" to ARABIC_PROGRAM_GENRES,
                        "language" to "ar-SA",
                        "sort_by" to "first_air_date.desc",
                        "first_air_date.lte" to today,
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.ARABIC,
                )
            }
        } else null

        interleaveLists(
            seriesDef?.await().orEmpty(),
            moviesDef?.await().orEmpty(),
            programsDef?.await().orEmpty(),
        )
    }

    /**
     * Fetches a paginated Korean catalog with Korean Movies + Korean Series ONLY (no talk/reality/news programs).
     */
    suspend fun fetchKoreanPage(
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = coroutineScope {
        if (!isConfigured) return@coroutineScope emptyList()
        val tmdbPage = (page.coerceAtLeast(0) + 1).toString()
        val today = todayIsoDate()

        val moviesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.MOVIES) {
            async(Dispatchers.IO) {
                fetchDiscoverMovies(
                    params = mapOf(
                        "with_original_language" to "ko",
                        "language" to "en-US",
                        "sort_by" to "primary_release_date.desc",
                        "primary_release_date.lte" to today,
                        "vote_count.gte" to "5",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.KOREAN_DRAMA,
                )
            }
        } else null

        val seriesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.SERIES) {
            async(Dispatchers.IO) {
                fetchDiscoverTv(
                    params = mapOf(
                        "with_original_language" to "ko",
                        "without_genres" to NON_SCRIPTED_TV_GENRES,
                        "language" to "en-US",
                        "sort_by" to "first_air_date.desc",
                        "first_air_date.lte" to today,
                        "vote_count.gte" to "5",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.KOREAN_DRAMA,
                )
            }
        } else null

        interleaveLists(
            seriesDef?.await().orEmpty(),
            moviesDef?.await().orEmpty(),
        )
    }

    /**
     * Fetches a paginated Animation & Kids catalog with Animation Movies + Animation Series ONLY.
     */
    suspend fun fetchAnimationPage(
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = coroutineScope {
        if (!isConfigured) return@coroutineScope emptyList()
        val tmdbPage = (page.coerceAtLeast(0) + 1).toString()
        val today = todayIsoDate()

        val moviesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.MOVIES) {
            async(Dispatchers.IO) {
                fetchDiscoverMovies(
                    params = mapOf(
                        "with_genres" to ANIMATION_GENRE_ID,
                        "language" to "en-US",
                        "sort_by" to "primary_release_date.desc",
                        "primary_release_date.lte" to today,
                        "vote_count.gte" to "10",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.KIDS_ANIMATION,
                )
            }
        } else null

        val seriesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.SERIES) {
            async(Dispatchers.IO) {
                fetchDiscoverTv(
                    params = mapOf(
                        "with_genres" to ANIMATION_GENRE_ID,
                        "without_genres" to NON_SCRIPTED_TV_GENRES,
                        "language" to "en-US",
                        "sort_by" to "first_air_date.desc",
                        "first_air_date.lte" to today,
                        "vote_count.gte" to "5",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.KIDS_ANIMATION,
                )
            }
        } else null

        interleaveLists(
            moviesDef?.await().orEmpty(),
            seriesDef?.await().orEmpty(),
        )
    }

    /**
     * Fetches a paginated Indian (Bollywood/Hindi) catalog sorted strictly by newest release date first.
     */
    suspend fun fetchIndianPage(
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = coroutineScope {
        if (!isConfigured) return@coroutineScope emptyList()
        val tmdbPage = (page.coerceAtLeast(0) + 1).toString()
        val today = todayIsoDate()

        val moviesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.MOVIES) {
            async(Dispatchers.IO) {
                fetchDiscoverMovies(
                    params = mapOf(
                        "with_original_language" to "hi",
                        "language" to "en-US",
                        "sort_by" to "primary_release_date.desc",
                        "primary_release_date.lte" to today,
                        "vote_count.gte" to "5",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.INDIAN,
                )
            }
        } else null

        val seriesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.SERIES) {
            async(Dispatchers.IO) {
                fetchDiscoverTv(
                    params = mapOf(
                        "with_original_language" to "hi",
                        "without_genres" to NON_SCRIPTED_TV_GENRES,
                        "language" to "en-US",
                        "sort_by" to "first_air_date.desc",
                        "first_air_date.lte" to today,
                        "vote_count.gte" to "3",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.INDIAN,
                )
            }
        } else null

        interleaveLists(
            moviesDef?.await().orEmpty(),
            seriesDef?.await().orEmpty(),
        )
    }

    /**
     * Fetches a paginated Turkish catalog (Turkish Dramas & Movies) sorted strictly by newest release date first.
     */
    suspend fun fetchTurkishPage(
        page: Int,
        subFilter: CategorySubFilter = CategorySubFilter.ALL,
    ): List<DiscoveryItem> = coroutineScope {
        if (!isConfigured) return@coroutineScope emptyList()
        val tmdbPage = (page.coerceAtLeast(0) + 1).toString()
        val today = todayIsoDate()

        val seriesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.SERIES) {
            async(Dispatchers.IO) {
                fetchDiscoverTv(
                    params = mapOf(
                        "with_original_language" to "tr",
                        "without_genres" to NON_SCRIPTED_TV_GENRES,
                        "language" to "en-US",
                        "sort_by" to "first_air_date.desc",
                        "first_air_date.lte" to today,
                        "vote_count.gte" to "3",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.TURKISH,
                )
            }
        } else null

        val moviesDef = if (subFilter == CategorySubFilter.ALL || subFilter == CategorySubFilter.MOVIES) {
            async(Dispatchers.IO) {
                fetchDiscoverMovies(
                    params = mapOf(
                        "with_original_language" to "tr",
                        "language" to "en-US",
                        "sort_by" to "primary_release_date.desc",
                        "primary_release_date.lte" to today,
                        "vote_count.gte" to "5",
                        "include_adult" to "false",
                        "page" to tmdbPage,
                    ),
                    category = DiscoveryCategory.TURKISH,
                )
            }
        } else null

        interleaveLists(
            seriesDef?.await().orEmpty(),
            moviesDef?.await().orEmpty(),
        )
    }

    private fun fetchDiscoverMovies(
        params: Map<String, String>,
        category: DiscoveryCategory,
    ): List<DiscoveryItem> {
        val url = buildUrl(path = "/discover/movie", params = params) ?: return emptyList()
        val body = getString(url) ?: return emptyList()
        return parseDiscoverResults(body, ContentType.MOVIE, category)
    }

    private fun fetchDiscoverTv(
        params: Map<String, String>,
        category: DiscoveryCategory,
    ): List<DiscoveryItem> {
        val url = buildUrl(path = "/discover/tv", params = params) ?: return emptyList()
        val body = getString(url) ?: return emptyList()
        return parseDiscoverResults(body, ContentType.SERIES_EPISODE, category)
    }

    private fun interleaveLists(vararg lists: List<DiscoveryItem>): List<DiscoveryItem> {
        val max = lists.maxOfOrNull { it.size } ?: 0
        return buildList {
            for (i in 0 until max) {
                for (list in lists) {
                    if (i < list.size) add(list[i])
                }
            }
        }.distinctBy { it.id }.sortedByDescending { it.year ?: 0 }
    }

    /**
     * Searches TMDB (movies, TV series, and Arabic programs) in Arabic.
     */
    suspend fun searchMulti(query: String): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        if (!isConfigured || query.isBlank()) return@withContext emptyList()
        val url = buildUrl(
            path = "/search/multi",
            params = mapOf(
                "query" to query.trim(),
                "language" to "ar-SA",
                "include_adult" to "false",
                "page" to "1",
            ),
        ) ?: return@withContext emptyList()
        val body = getString(url) ?: return@withContext emptyList()
        parseMultiSearchResults(body)
    }

    /**
     * Fetches rich metadata (Arabic synopsis, posters, cast with photos, YouTube trailer, IMDb ID)
     * for a title by TMDB ID or search query.
     */
    suspend fun lookupMetadata(
        cacheKey: String,
        normalizedTitle: String,
        queryTitle: String,
        year: Int?,
        contentType: ContentType,
        knownTmdbId: String? = null,
    ): MetadataRecord? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        val mediaType = if (contentType == ContentType.MOVIE) "movie" else "tv"

        val hasArabic = queryTitle.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' }
        val detailLanguage = if (hasArabic) "ar-SA" else "en-US"

        val tmdbId = knownTmdbId?.removePrefix("tmdb_movie_")?.removePrefix("tmdb_tv_")
            ?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
            ?: findTmdbId(queryTitle, year, mediaType, detailLanguage)
            ?: return@withContext null

        val detailUrl = buildUrl(
            path = "/$mediaType/$tmdbId",
            params = mapOf(
                "language" to detailLanguage,
                "append_to_response" to "credits,videos,external_ids",
            ),
        ) ?: return@withContext null

        val body = getString(detailUrl) ?: return@withContext null
        parseDetailMetadata(
            rawJson = body,
            cacheKey = cacheKey,
            normalizedTitle = normalizedTitle,
            contentType = contentType,
            fallbackTitle = queryTitle,
            fallbackYear = year,
            isArabicLanguage = hasArabic,
        )
    }

    private fun findTmdbId(
        queryTitle: String,
        year: Int?,
        mediaType: String,
        language: String = "ar-SA",
    ): String? {
        val params = buildMap {
            put("query", queryTitle.trim())
            put("language", language)
            put("include_adult", "false")
            if (year != null) {
                put(if (mediaType == "movie") "year" else "first_air_date_year", year.toString())
            }
        }
        val url = buildUrl("/search/$mediaType", params) ?: return null
        val body = getString(url) ?: return null
        return runCatching {
            val results = json.parseToJsonElement(body).jsonObject["results"]?.jsonArray ?: return null
            results.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
        }.getOrNull()
    }

    internal fun parseDiscoverResults(
        rawJson: String,
        contentType: ContentType,
        category: DiscoveryCategory,
    ): List<DiscoveryItem> {
        return runCatching {
            val results = json.parseToJsonElement(rawJson).jsonObject["results"]?.jsonArray ?: return emptyList()
            results.mapNotNull { elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
                parseResultObject(obj, contentType, category)
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseMultiSearchResults(rawJson: String): List<DiscoveryItem> {
        return runCatching {
            val results = json.parseToJsonElement(rawJson).jsonObject["results"]?.jsonArray ?: return emptyList()
            results.mapNotNull { elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val mediaType = obj["media_type"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val origLang = obj["original_language"]?.jsonPrimitive?.content.orEmpty()
                val contentType = when (mediaType) {
                    "movie" -> ContentType.MOVIE
                    "tv" -> ContentType.SERIES_EPISODE
                    else -> return@mapNotNull null
                }
                val category = when {
                    origLang.equals("ar", ignoreCase = true) -> DiscoveryCategory.ARABIC
                    contentType == ContentType.MOVIE -> DiscoveryCategory.MOVIES
                    else -> DiscoveryCategory.TV_SERIES
                }
                parseResultObject(obj, contentType, category)
            }
        }.getOrDefault(emptyList())
    }

    private fun parseResultObject(
        obj: JsonObject,
        contentType: ContentType,
        category: DiscoveryCategory,
    ): DiscoveryItem? {
        val rawId = obj["id"]?.jsonPrimitive?.content ?: return null
        val title = (obj["title"] ?: obj["name"] ?: obj["original_title"] ?: obj["original_name"])
            ?.jsonPrimitive?.content?.trim()
            ?.takeIf { it.isNotBlank() } ?: return null
        val posterPath = obj["poster_path"]?.jsonPrimitive?.content?.takeIf { it.startsWith("/") }
        val backdropPath = obj["backdrop_path"]?.jsonPrimitive?.content?.takeIf { it.startsWith("/") }
        val posterUrl = posterPath?.let { "$TMDB_IMAGE_W500$it" } ?: backdropPath?.let { "$TMDB_IMAGE_W780$it" }
            ?: return null
        val backdropUrl = backdropPath?.let { "$TMDB_IMAGE_W780$it" } ?: posterUrl
        val dateStr = (obj["release_date"] ?: obj["first_air_date"])?.jsonPrimitive?.content
        val year = dateStr?.take(4)?.toIntOrNull()
        val rating = obj["vote_average"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0.0 }?.let { kotlin.math.round(it * 10.0) / 10.0 }
        val overview = obj["overview"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
        val genres = obj["genre_ids"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.intOrNull }
            ?.mapNotNull { TMDB_GENRE_MAP[it] }
            ?.distinct()
            .orEmpty()

        val idPrefix = if (contentType == ContentType.MOVIE) "tmdb_movie_" else "tmdb_tv_"
        return DiscoveryItem(
            id = "$idPrefix$rawId",
            title = title,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            year = year,
            rating = rating,
            genres = genres,
            synopsis = overview,
            contentType = contentType,
            category = category,
            attribution = "Metadata via TMDB",
        )
    }

    internal fun parseDetailMetadata(
        rawJson: String,
        cacheKey: String,
        normalizedTitle: String,
        contentType: ContentType,
        fallbackTitle: String,
        fallbackYear: Int?,
        isArabicLanguage: Boolean = true,
    ): MetadataRecord? {
        return runCatching {
            val obj = json.parseToJsonElement(rawJson).jsonObject
            val tmdbId = obj["id"]?.jsonPrimitive?.content
            val title = (obj["title"] ?: obj["name"] ?: obj["original_title"] ?: obj["original_name"])
                ?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val posterPath = obj["poster_path"]?.jsonPrimitive?.content?.takeIf { it.startsWith("/") }
            val backdropPath = obj["backdrop_path"]?.jsonPrimitive?.content?.takeIf { it.startsWith("/") }
            val posterUrl = posterPath?.let { "$TMDB_IMAGE_W500$it" }
            val backdropUrl = backdropPath?.let { "$TMDB_IMAGE_W780$it" } ?: posterUrl
            val rating = obj["vote_average"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0.0 }?.let { kotlin.math.round(it * 10.0) / 10.0 }
            val dateStr = (obj["release_date"] ?: obj["first_air_date"])?.jsonPrimitive?.content
            val year = dateStr?.take(4)?.toIntOrNull() ?: fallbackYear
            val overview = obj["overview"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
            val runtimeMins = obj["runtime"]?.jsonPrimitive?.intOrNull
                ?: obj["episode_run_time"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.intOrNull
            val runtime = runtimeMins?.takeIf { it > 0 }?.let { "$it min" }
            val genres = obj["genres"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonObject["name"]?.jsonPrimitive?.content?.trim() }.getOrNull() }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val imdbId = obj["external_ids"]?.jsonObject?.get("imdb_id")?.jsonPrimitive?.content
                ?.takeIf { it.startsWith("tt") }
                ?: obj["imdb_id"]?.jsonPrimitive?.content?.takeIf { it.startsWith("tt") }

            val credits = obj["credits"]?.jsonObject
            val directors = credits?.get("crew")?.jsonArray
                ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                ?.filter { it["job"]?.jsonPrimitive?.content.equals("Director", ignoreCase = true) }
                ?.mapNotNull { it["name"]?.jsonPrimitive?.content?.trim() }
                ?.distinct()
                .orEmpty()

            val castJson = credits?.get("cast")?.jsonArray
                ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                ?.take(12)
                .orEmpty()

            val castNames = castJson.mapNotNull { it["name"]?.jsonPrimitive?.content?.trim() }
            val castMembers = buildList {
                directors.forEach { add(CastMember(name = it, role = "Director")) }
                castJson.forEach { actor ->
                    val name = actor["name"]?.jsonPrimitive?.content?.trim() ?: return@forEach
                    val role = actor["character"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() } ?: "Actor"
                    val photo = actor["profile_path"]?.jsonPrimitive?.content
                        ?.takeIf { it.startsWith("/") }
                        ?.let { "$TMDB_IMAGE_W185$it" }
                    add(CastMember(name = name, role = role, photoUrl = photo))
                }
            }

            val trailerYoutubeId = obj["videos"]?.jsonObject?.get("results")?.jsonArray
                ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                ?.firstOrNull { vid ->
                    vid["site"]?.jsonPrimitive?.content.equals("YouTube", ignoreCase = true) &&
                        vid["type"]?.jsonPrimitive?.content.equals("Trailer", ignoreCase = true)
                }?.get("key")?.jsonPrimitive?.content

            val parsedSeasons = obj["seasons"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                ?.mapNotNull { sObj ->
                    val sNum = sObj["season_number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    val epCount = sObj["episode_count"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    if (sNum < 1 || epCount <= 0) return@mapNotNull null
                    val sName = sObj["name"]?.jsonPrimitive?.content?.trim()
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        ?: "Season $sNum"
                    val sOverview = sObj["overview"]?.jsonPrimitive?.content?.trim()
                        ?.takeIf { it.isNotBlank() && it != "null" }
                    val sAirDate = sObj["air_date"]?.jsonPrimitive?.content?.trim()
                        ?.takeIf { it.isNotBlank() && it != "null" }
                    val sPoster = sObj["poster_path"]?.jsonPrimitive?.content
                        ?.takeIf { it.startsWith("/") }
                        ?.let { "$TMDB_IMAGE_W500$it" }
                    val sRating = sObj["vote_average"]?.jsonPrimitive?.doubleOrNull
                        ?.takeIf { it > 0.0 }
                        ?.let { kotlin.math.round(it * 10.0) / 10.0 }
                    SeasonInfo(
                        seasonNumber = sNum,
                        name = sName,
                        overview = sOverview,
                        airDate = sAirDate,
                        episodeCount = epCount,
                        posterUrl = sPoster,
                        rating = sRating,
                    )
                }
                ?.sortedBy { it.seasonNumber }
                .orEmpty()
            val seasonEpisodeCounts = parsedSeasons.associate { it.seasonNumber to it.episodeCount }
            val totalSeasons = obj["number_of_seasons"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
                ?: seasonEpisodeCounts.keys.maxOrNull()

            MetadataRecord(
                cacheKey = cacheKey,
                normalizedTitle = normalizedTitle,
                year = year,
                contentType = contentType,
                displayTitle = title,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                rating = rating,
                genres = genres,
                cast = castNames,
                castMembers = castMembers,
                director = directors.joinToString(", ").takeIf { it.isNotBlank() },
                runtime = runtime,
                trailerYoutubeId = trailerYoutubeId,
                synopsisAr = if (isArabicLanguage) overview else null,
                synopsisEn = if (!isArabicLanguage) overview else null,
                imdbId = imdbId,
                tmdbId = tmdbId,
                totalSeasons = totalSeasons,
                seasonEpisodeCounts = seasonEpisodeCounts,
                seasons = parsedSeasons,
                attribution = "Metadata via TMDB",
                fetchedAt = System.currentTimeMillis(),
            )
        }.getOrNull()
    }

    data class SeasonDetailsBundle(
        val seasonInfo: SeasonInfo?,
        val episodes: List<SeasonEpisodeInfo>,
    )

    /**
     * Fetches full season metadata (name, overview, air date, poster, rating) + episode list
     * via TMDB `/tv/{id}/season/{s}`.
     */
    suspend fun fetchSeasonDetails(
        tmdbId: String,
        season: Int,
        language: String = "en-US",
    ): SeasonDetailsBundle = withContext(Dispatchers.IO) {
        val cleanId = tmdbId
            .removePrefix("tmdb_tv_")
            .removePrefix("tmdb_movie_")
            .trim()
        if (cleanId.isEmpty() || !cleanId.all(Char::isDigit) || season < 1) {
            return@withContext SeasonDetailsBundle(null, emptyList())
        }
        val url = buildUrl(
            path = "/tv/$cleanId/season/$season",
            params = mapOf("language" to language),
        ) ?: return@withContext SeasonDetailsBundle(null, emptyList())
        val raw = getString(url) ?: return@withContext SeasonDetailsBundle(null, emptyList())
        parseSeasonDetails(raw, fallbackSeason = season)
    }

    /**
     * Fetches full episode details (number, title, still thumbnail, overview, runtime, air date)
     * for a TV series season via TMDB `/tv/{id}/season/{s}`.
     */
    suspend fun fetchSeasonEpisodes(
        tmdbId: String,
        season: Int,
        language: String = "en-US",
    ): List<SeasonEpisodeInfo> = fetchSeasonDetails(tmdbId, season, language).episodes

    internal fun parseSeasonDetails(
        rawJson: String,
        fallbackSeason: Int,
    ): SeasonDetailsBundle {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val seasonNum = root["season_number"]?.jsonPrimitive?.intOrNull ?: fallbackSeason
            val episodes = root["episodes"]?.jsonArray
                ?.mapNotNull { el ->
                    val epObj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                    val epNum = epObj["episode_number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    if (epNum < 1) return@mapNotNull null
                    val epSeason = epObj["season_number"]?.jsonPrimitive?.intOrNull ?: seasonNum
                    val name = epObj["name"]?.jsonPrimitive?.content?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: "Episode $epNum"
                    val overview = epObj["overview"]?.jsonPrimitive?.content?.trim()
                        ?.takeIf { it.isNotBlank() }
                    val stillPath = epObj["still_path"]?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() && it != "null" }
                    val runtime = epObj["runtime"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
                    val airDate = epObj["air_date"]?.jsonPrimitive?.content?.trim()
                        ?.takeIf { it.isNotBlank() && it != "null" }
                    val rating = epObj["vote_average"]?.jsonPrimitive?.doubleOrNull
                        ?.takeIf { it > 0.0 }
                        ?.let { kotlin.math.round(it * 10.0) / 10.0 }
                    SeasonEpisodeInfo(
                        seasonNumber = epSeason,
                        episodeNumber = epNum,
                        name = name,
                        overview = overview,
                        stillUrl = stillPath?.let { "$TMDB_IMAGE_W500$it" },
                        runtimeMinutes = runtime,
                        airDate = airDate,
                        rating = rating,
                    )
                }
                ?.sortedBy { it.episodeNumber }
                .orEmpty()

            val sName = root["name"]?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?: "Season $seasonNum"
            val sOverview = root["overview"]?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotBlank() && it != "null" }
            val sAirDate = root["air_date"]?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?: episodes.firstOrNull { !it.airDate.isNullOrBlank() }?.airDate
            val sPoster = root["poster_path"]?.jsonPrimitive?.content
                ?.takeIf { it.startsWith("/") }
                ?.let { "$TMDB_IMAGE_W500$it" }
            val sRating = root["vote_average"]?.jsonPrimitive?.doubleOrNull
                ?.takeIf { it > 0.0 }
                ?.let { kotlin.math.round(it * 10.0) / 10.0 }
            val info = SeasonInfo(
                seasonNumber = seasonNum,
                name = sName,
                overview = sOverview,
                airDate = sAirDate,
                episodeCount = episodes.size,
                posterUrl = sPoster,
                rating = sRating,
            )
            SeasonDetailsBundle(seasonInfo = info, episodes = episodes)
        }.getOrDefault(SeasonDetailsBundle(null, emptyList()))
    }

    internal fun parseSeasonEpisodes(
        rawJson: String,
        fallbackSeason: Int,
    ): List<SeasonEpisodeInfo> = parseSeasonDetails(rawJson, fallbackSeason).episodes

    private fun getString(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "GlobeIPTV/1.0 (TMDB Proxy Client)")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        }.getOrNull()
    }

    companion object {
        private const val TMDB_IMAGE_W185 = "https://image.tmdb.org/t/p/w185"
        private const val TMDB_IMAGE_W500 = "https://image.tmdb.org/t/p/w500"
        private const val TMDB_IMAGE_W780 = "https://image.tmdb.org/t/p/w780"
        private const val ANIMATION_GENRE_ID = "16"
        private const val NON_SCRIPTED_TV_GENRES = "10763,10764,10767"
        private const val ARABIC_PROGRAM_GENRES = "10767|10764|99|10763"

        private val TMDB_GENRE_MAP = mapOf(
            28 to "Action",
            12 to "Adventure",
            16 to "Animation",
            35 to "Comedy",
            80 to "Crime",
            99 to "Documentary",
            18 to "Drama",
            10751 to "Family",
            14 to "Fantasy",
            36 to "History",
            27 to "Horror",
            10402 to "Music",
            9648 to "Mystery",
            10749 to "Romance",
            878 to "Sci-Fi",
            53 to "Thriller",
            10752 to "War",
            37 to "Western",
            10759 to "Action & Adventure",
            10762 to "Kids",
            10763 to "News",
            10764 to "Reality",
            10765 to "Sci-Fi & Fantasy",
            10766 to "Soap",
            10767 to "Talk Show",
            10768 to "Politics",
        )
    }
}
