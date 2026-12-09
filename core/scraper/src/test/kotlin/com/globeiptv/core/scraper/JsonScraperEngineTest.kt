package com.globeiptv.core.scraper

import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.ProviderResult
import com.globeiptv.core.model.ScraperExtractConfig
import com.globeiptv.core.model.ScraperProviderConfig
import com.globeiptv.core.model.ScraperSearchConfig
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class JsonScraperEngineTest {

    private lateinit var server: MockWebServer
    private lateinit var engine: JsonScraperEngine

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        engine = JsonScraperEngine(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun resolvesStreamFromMetadataDrivenJsonProvider() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """<html><body><div class="card"><a href="/watch/123" title="Dune">Dune</a></div></body></html>""",
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """<html><body><video><source src="https://cdn.example/dune/master.m3u8" /></video></body></html>""",
            ),
        )

        val provider = ScraperProviderConfig(
            id = "test_src",
            name = "Test Source",
            baseUrl = server.url("/").toString(),
            search = ScraperSearchConfig(
                urlTemplate = "{baseUrl}/search?q={titleEncoded}&y={year}",
                resultSelector = ".card a",
                hrefAttr = "href",
            ),
            extract = ScraperExtractConfig(
                streamSelector = "video source",
                streamAttr = "src",
            ),
        )
        val meta = MetadataRecord(
            cacheKey = "dune|2021|MOVIE",
            normalizedTitle = "dune",
            year = 2021,
            contentType = ContentType.MOVIE,
            displayTitle = "Dune",
        )

        val results = engine.resolveStreams(listOf(provider), meta)
        assertEquals(1, results.size)
        val success = results.first() as ProviderResult.Success
        assertEquals("https://cdn.example/dune/master.m3u8", success.candidates.first().streamUrl)
    }

    @Test
    fun reportsBlockedCleanlyOnAntiBotChallenge() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("Just a moment... cf-turnstile"))

        val provider = ScraperProviderConfig(
            id = "gated_src",
            name = "Gated Source",
            baseUrl = server.url("/").toString(),
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/search?q={titleEncoded}"),
            extract = ScraperExtractConfig(streamSelector = "video source", streamAttr = "src"),
        )
        val meta = MetadataRecord(
            cacheKey = "dune|2021|MOVIE",
            normalizedTitle = "dune",
            year = 2021,
            contentType = ContentType.MOVIE,
            displayTitle = "Dune",
        )

        val results = engine.resolveStreams(listOf(provider), meta)
        assertTrue(results.first() is ProviderResult.Blocked)
    }

    @Test
    fun resolvesStremioAddonJsonStreamsWithQualityAndHeaders() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "streams": [
                    {
                      "name": "OpenCDN 1080p",
                      "title": "Dune (2021) 1080p HLS",
                      "url": "https://cdn.example/dune_1080p.m3u8",
                      "behaviorHints": {
                        "proxyHeaders": {
                          "request": { "Referer": "https://cdn.example/" }
                        }
                      }
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )

        val provider = ScraperProviderConfig(
            id = "stremio_test",
            name = "OpenAddon",
            baseUrl = server.url("/").toString(),
            search = ScraperSearchConfig(urlTemplate = ""),
            extract = ScraperExtractConfig(mode = "stremio_addon"),
        )
        val meta = MetadataRecord(
            cacheKey = "dune|2021|MOVIE",
            normalizedTitle = "dune",
            year = 2021,
            contentType = ContentType.MOVIE,
            displayTitle = "Dune",
            imdbId = "tt1160419",
        )

        val results = engine.resolveStreams(listOf(provider), meta)
        val success = results.first() as ProviderResult.Success
        assertEquals(1, success.candidates.size)
        val candidate = success.candidates.first()
        assertEquals("https://cdn.example/dune_1080p.m3u8", candidate.streamUrl)
        assertEquals("1080p", candidate.qualityLabel)
        assertEquals("https://cdn.example/", candidate.headers["Referer"])
    }

    @Test
    fun resolvesGenericJsonApiWithDotPath() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "data": {
                    "sources": [
                      { "title": "Server 1", "quality": "4K", "file": "https://cdn.example/s01e02_4k.mp4" }
                    ]
                  }
                }
                """.trimIndent(),
            ),
        )

        val provider = ScraperProviderConfig(
            id = "json_api_test",
            name = "MyAPI",
            baseUrl = server.url("/").toString(),
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/streams?imdb={imdbId}&s={season}&e={episode}"),
            extract = ScraperExtractConfig(
                mode = "json_api",
                streamSelector = "data.sources",
                streamAttr = "file",
            ),
        )
        val meta = MetadataRecord(
            cacheKey = "squid|2021|SERIES_EPISODE",
            normalizedTitle = "squid game",
            year = 2021,
            contentType = ContentType.SERIES_EPISODE,
            displayTitle = "Squid Game",
            imdbId = "tt10919420",
        )

        val results = engine.resolveStreams(listOf(provider), meta, season = 1, episode = 2)
        val success = results.first() as ProviderResult.Success
        assertEquals("https://cdn.example/s01e02_4k.mp4", success.candidates.first().streamUrl)
        assertEquals("4K", success.candidates.first().qualityLabel)
    }

    @Test
    fun parsesProvidersJsonArraySingleObjectAndWrappedFormats() {
        val singleObj = """
            {
              "id": "demo_one",
              "name": "Demo One",
              "baseUrl": "https://example.com",
              "search": { "urlTemplate": "{baseUrl}/search?q={titleEncoded}" },
              "extract": { "mode": "stremio_addon" }
            }
        """.trimIndent()

        val fromSingle = engine.parseProvidersJson(singleObj)
        assertEquals(1, fromSingle.size)
        assertEquals("demo_one", fromSingle.first().id)

        val fromArray = engine.parseProvidersJson("[$singleObj]")
        assertEquals(1, fromArray.size)
        assertEquals("demo_one", fromArray.first().id)

        val wrapped = """
            {
              "schemaVersion": 1,
              "updatedAtUtc": "2026-12-09T04:50:00Z",
              "providers": [$singleObj]
            }
        """.trimIndent()
        val fromWrapped = engine.parseProvidersJson(wrapped)
        assertEquals(1, fromWrapped.size)
        assertEquals("demo_one", fromWrapped.first().id)
    }

    @Test
    fun reportsClearErrorForHtmlOrMalformedJson() {
        val htmlErr = runCatching { engine.parseProvidersJson("<!DOCTYPE html><html><body>404</body></html>") }.exceptionOrNull()
        assertTrue(htmlErr != null && htmlErr.message!!.contains("HTML", ignoreCase = true))

        val syntaxErr = runCatching { engine.parseProvidersJson("{broken json") }.exceptionOrNull()
        assertTrue(syntaxErr != null && syntaxErr.message!!.contains("Invalid JSON", ignoreCase = true))
    }

    @Test
    fun resolvesArchiveOrgPublicDomainMp4Streams() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"response":{"docs":[{"identifier":"notld_1968","title":"Night of the Living Dead"}]}}""",
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """{"result":[{"name":"notld_1968.mp4","format":"MPEG4","height":"720"}]}""",
            ),
        )

        val provider = ScraperProviderConfig(
            id = "archive_test",
            name = "Archive.org",
            baseUrl = server.url("/").toString().trimEnd('/'),
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/advancedsearch.php?q={titleEncoded}"),
            extract = ScraperExtractConfig(mode = "archive_org"),
        )
        val meta = MetadataRecord(
            cacheKey = "notld|1968|MOVIE",
            normalizedTitle = "night of the living dead",
            year = 1968,
            contentType = ContentType.MOVIE,
            displayTitle = "Night of the Living Dead",
        )

        val results = engine.resolveStreams(listOf(provider), meta)
        val success = results.first() as ProviderResult.Success
        assertEquals(1, success.candidates.size)
        assertTrue(success.candidates.first().streamUrl.endsWith("/download/notld_1968/notld_1968.mp4"))
        assertEquals("720p", success.candidates.first().qualityLabel)
    }

    @Test
    fun rejectsRawHtmlIframeInsteadOfFeedingHtmlToExoPlayer() = runTest {
        val iframeUrl = server.url("/embed/player").toString()
        server.enqueue(
            MockResponse().setBody("""<html><body><iframe src="$iframeUrl"></iframe></body></html>"""),
        )
        server.enqueue(
            MockResponse().setBody("""<html><body><div id="js-only-player">no direct mp4</div></body></html>"""),
        )

        val provider = ScraperProviderConfig(
            id = "embed_only",
            name = "Embed Only",
            baseUrl = server.url("/").toString().trimEnd('/'),
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/movie/{imdbId}"),
            extract = ScraperExtractConfig(mode = "css", streamSelector = "iframe[src]", streamAttr = "src"),
        )
        val meta = MetadataRecord(
            cacheKey = "notld|1968|MOVIE",
            normalizedTitle = "night of the living dead",
            year = 1968,
            contentType = ContentType.MOVIE,
            displayTitle = "Night of the Living Dead",
            imdbId = "tt0063350",
        )

        val results = engine.resolveStreams(listOf(provider), meta)
        val err = results.first() as ProviderResult.Error
        assertTrue(err.message.contains("iframe", ignoreCase = true))
    }
}
