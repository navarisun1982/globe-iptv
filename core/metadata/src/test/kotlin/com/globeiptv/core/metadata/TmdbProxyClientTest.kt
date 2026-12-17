package com.globeiptv.core.metadata

import com.globeiptv.core.model.CategorySubFilter
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoveryCategory
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbProxyClientTest {

    @Test
    fun proxyModeOmitsApiKeyFromClientRequest() {
        val client = TmdbProxyClient(OkHttpClient()).apply {
            proxyBaseUrl = "https://globe-iptv-tmdb-proxy.example.workers.dev"
            fallbackApiKey = "secret_should_not_appear"
        }

        val url = client.buildUrl(
            path = "/discover/tv",
            params = mapOf("with_original_language" to "ar", "language" to "ar-SA"),
        )

        assertNotNull(url)
        assertTrue(url!!.startsWith("https://globe-iptv-tmdb-proxy.example.workers.dev/discover/tv?"))
        assertTrue(url.contains("with_original_language=ar"))
        assertFalse(url.contains("api_key="))
        assertFalse(url.contains("secret_should_not_appear"))
    }

    @Test
    fun parsesArabicMoviesSeriesAndProgramsFromTmdbDiscover() {
        val client = TmdbProxyClient(OkHttpClient())
        val sampleTvJson = """
            {
              "page": 1,
              "results": [
                {
                  "id": 90210,
                  "name": "الحشاشين",
                  "original_language": "ar",
                  "poster_path": "/hashashin.jpg",
                  "backdrop_path": "/hashashin_bg.jpg",
                  "first_air_date": "2024-03-11",
                  "vote_average": 8.1,
                  "genre_ids": [18, 36],
                  "overview": "مسلسل تاريخي مصري يدور في القرن الحادي عشر."
                },
                {
                  "id": 90211,
                  "name": "صاحبة السعادة",
                  "original_language": "ar",
                  "poster_path": "/sahiba.jpg",
                  "first_air_date": "2014-04-01",
                  "vote_average": 7.8,
                  "genre_ids": [10767],
                  "overview": "برنامج حواري مصري تقدمه إسعاد يونس."
                }
              ]
            }
        """.trimIndent()

        val items = client.parseDiscoverResults(sampleTvJson, ContentType.SERIES_EPISODE, DiscoveryCategory.ARABIC)
        assertEquals(2, items.size)

        val series = items[0]
        assertEquals("tmdb_tv_90210", series.id)
        assertEquals("الحشاشين", series.title)
        assertEquals(2024, series.year)
        assertEquals("https://image.tmdb.org/t/p/w500/hashashin.jpg", series.posterUrl)
        assertEquals(DiscoveryCategory.ARABIC, series.category)
        assertEquals(listOf("Drama", "History"), series.genres)

        val talkShow = items[1]
        assertEquals("tmdb_tv_90211", talkShow.id)
        assertEquals("صاحبة السعادة", talkShow.title)
        assertEquals(listOf("Talk Show"), talkShow.genres)
    }

    @Test
    fun parsesDetailMetadataWithArabicSynopsisCastAndImdbId() {
        val client = TmdbProxyClient(OkHttpClient())
        val detailJson = """
            {
              "id": 55501,
              "title": "الفيل الأزرق",
              "poster_path": "/blue_elephant.jpg",
              "backdrop_path": "/blue_elephant_bg.jpg",
              "release_date": "2014-07-28",
              "vote_average": 7.9,
              "runtime": 170,
              "overview": "طبيب نفسي يعود للعمل بعد غياب خمس سنوات.",
              "genres": [{ "id": 18, "name": "دراما" }, { "id": 9648, "name": "غموض" }],
              "external_ids": { "imdb_id": "tt3461252" },
              "credits": {
                "crew": [{ "name": "مروان حامد", "job": "Director" }],
                "cast": [{ "name": "كريم عبد العزيز", "character": "يحيى راشد", "profile_path": "/karim.jpg" }]
              },
              "videos": {
                "results": [{ "site": "YouTube", "type": "Trailer", "key": "abc123XYZ" }]
              }
            }
        """.trimIndent()

        val meta = client.parseDetailMetadata(
            rawJson = detailJson,
            cacheKey = "الفيل الأزرق|2014|MOVIE",
            normalizedTitle = "الفيل الأزرق",
            contentType = ContentType.MOVIE,
            fallbackTitle = "الفيل الأزرق",
            fallbackYear = 2014,
        )

        assertNotNull(meta)
        assertEquals("55501", meta!!.tmdbId)
        assertEquals("tt3461252", meta.imdbId)
        assertEquals("170 min", meta.runtime)
        assertEquals("مروان حامد", meta.director)
        assertEquals("abc123XYZ", meta.trailerYoutubeId)
        assertEquals("طبيب نفسي يعود للعمل بعد غياب خمس سنوات.", meta.synopsisAr)
        assertTrue(meta.castMembers.any { it.name == "كريم عبد العزيز" && it.photoUrl == "https://image.tmdb.org/t/p/w185/karim.jpg" })
    }

    @Test
    fun fetchesPaginatedKoreanMoviesAndSeriesExcludingPrograms() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/discover/movie") && path.contains("with_original_language=ko") && path.contains("page=2") ->
                        MockResponse().setBody(
                            """{"page":2,"results":[{"id":1001,"title":"Parasite","poster_path":"/p.jpg","release_date":"2019-05-30","vote_average":8.5,"genre_ids":[18,53]}]}""",
                        )
                    path.startsWith("/discover/tv") && path.contains("with_original_language=ko") && path.contains("without_genres=10763%2C10764%2C10767") && path.contains("page=2") ->
                        MockResponse().setBody(
                            """{"page":2,"results":[{"id":2001,"name":"Moving","poster_path":"/m.jpg","first_air_date":"2023-08-09","vote_average":8.4,"genre_ids":[18,10759]}]}""",
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val client = TmdbProxyClient(OkHttpClient()).apply {
                proxyBaseUrl = server.url("").toString().trimEnd('/')
                fallbackApiKey = ""
            }
            val page2 = client.fetchKoreanPage(page = 1, subFilter = CategorySubFilter.ALL)
            assertEquals(2, page2.size)
            assertTrue(page2.any { it.contentType == ContentType.MOVIE && it.title == "Parasite" })
            assertTrue(page2.any { it.contentType == ContentType.SERIES_EPISODE && it.title == "Moving" })
            assertTrue(page2.all { it.category == DiscoveryCategory.KOREAN_DRAMA })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun fetchesArabicProgramsOnlyWhenSubFilterIsPrograms() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return if (path.startsWith("/discover/tv") && path.contains("with_original_language=ar") && path.contains("with_genres=")) {
                    MockResponse().setBody(
                        """{"page":1,"results":[{"id":3001,"name":"معكم منى الشاذلي","poster_path":"/mona.jpg","first_air_date":"2014-01-01","vote_average":8.0,"genre_ids":[10767]}]}""",
                    )
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val client = TmdbProxyClient(OkHttpClient()).apply {
                proxyBaseUrl = server.url("").toString().trimEnd('/')
                fallbackApiKey = ""
            }
            val programs = client.fetchArabicPage(page = 0, subFilter = CategorySubFilter.PROGRAMS)
            assertEquals(1, programs.size)
            assertEquals("معكم منى الشاذلي", programs.first().title)
            assertEquals(listOf("Talk Show"), programs.first().genres)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun fetchesAndParsesSeasonEpisodesFromProxy() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return if (path.startsWith("/tv/1396/season/1") && path.contains("language=ar-SA")) {
                    MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "season_number": 1,
                          "episodes": [
                            {
                              "season_number": 1,
                              "episode_number": 2,
                              "name": "الحلقة الثانية",
                              "overview": "ملخص الحلقة الثانية",
                              "still_path": "/ep2.jpg",
                              "runtime": 48,
                              "air_date": "2008-01-27",
                              "vote_average": 8.24
                            },
                            {
                              "season_number": 1,
                              "episode_number": 1,
                              "name": "البداية",
                              "overview": "ملخص الحلقة الأولى",
                              "still_path": "/ep1.jpg",
                              "runtime": 58,
                              "air_date": "2008-01-20",
                              "vote_average": 8.76
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val client = TmdbProxyClient(OkHttpClient()).apply {
                proxyBaseUrl = server.url("").toString().trimEnd('/')
                fallbackApiKey = ""
            }
            val episodes = client.fetchSeasonEpisodes(tmdbId = "tmdb_tv_1396", season = 1, language = "ar-SA")
            assertEquals(2, episodes.size)
            assertEquals(1, episodes[0].episodeNumber)
            assertEquals("البداية", episodes[0].name)
            assertEquals("https://image.tmdb.org/t/p/w500/ep1.jpg", episodes[0].stillUrl)
            assertEquals(58, episodes[0].runtimeMinutes)
            assertEquals(8.8, episodes[0].rating!!, 0.01)
            assertEquals(2, episodes[1].episodeNumber)
            assertEquals("الحلقة الثانية", episodes[1].name)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun parsesPerSeasonInfoFromTvDetailAndSeasonBundle() {
        val client = TmdbProxyClient(OkHttpClient())
        val detailJson = """
            {
              "id": 1396,
              "name": "Breaking Bad",
              "first_air_date": "2008-01-20",
              "number_of_seasons": 2,
              "seasons": [
                {
                  "season_number": 0,
                  "name": "Specials",
                  "episode_count": 3
                },
                {
                  "season_number": 1,
                  "name": "Season 1",
                  "overview": "Walter White begins his transformation.",
                  "air_date": "2008-01-20",
                  "episode_count": 7,
                  "poster_path": "/s1.jpg",
                  "vote_average": 8.34
                },
                {
                  "season_number": 2,
                  "name": "Season 2",
                  "overview": "Walt and Jesse face bigger dangers.",
                  "air_date": "2009-03-08",
                  "episode_count": 13,
                  "poster_path": "/s2.jpg",
                  "vote_average": 8.66
                }
              ]
            }
        """.trimIndent()

        val meta = client.parseDetailMetadata(
            rawJson = detailJson,
            cacheKey = "breaking bad|2008|SERIES_EPISODE",
            normalizedTitle = "breaking bad",
            contentType = ContentType.SERIES_EPISODE,
            fallbackTitle = "Breaking Bad",
            fallbackYear = 2008,
            isArabicLanguage = false,
        )

        assertNotNull(meta)
        assertEquals(2, meta!!.seasons.size)
        assertEquals(1, meta.seasons[0].seasonNumber)
        assertEquals("Season 1", meta.seasons[0].name)
        assertEquals("Walter White begins his transformation.", meta.seasons[0].overview)
        assertEquals("2008-01-20", meta.seasons[0].airDate)
        assertEquals(7, meta.seasons[0].episodeCount)
        assertEquals("https://image.tmdb.org/t/p/w500/s1.jpg", meta.seasons[0].posterUrl)
        assertEquals(8.3, meta.seasons[0].rating!!, 0.01)

        val seasonBundle = client.parseSeasonDetails(
            rawJson = """
                {
                  "season_number": 2,
                  "name": "Season 2: Escalation",
                  "overview": "Detailed season 2 synopsis.",
                  "air_date": "2009-03-08",
                  "poster_path": "/s2_full.jpg",
                  "vote_average": 8.74,
                  "episodes": [
                    { "season_number": 2, "episode_number": 1, "name": "Seven Thirty-Seven", "air_date": "2009-03-08" }
                  ]
                }
            """.trimIndent(),
            fallbackSeason = 2,
        )
        assertNotNull(seasonBundle.seasonInfo)
        assertEquals("Season 2: Escalation", seasonBundle.seasonInfo!!.name)
        assertEquals("Detailed season 2 synopsis.", seasonBundle.seasonInfo!!.overview)
        assertEquals("2009-03-08", seasonBundle.seasonInfo!!.airDate)
        assertEquals("https://image.tmdb.org/t/p/w500/s2_full.jpg", seasonBundle.seasonInfo!!.posterUrl)
        assertEquals(8.7, seasonBundle.seasonInfo!!.rating!!, 0.01)
        assertEquals(1, seasonBundle.episodes.size)
    }
}
