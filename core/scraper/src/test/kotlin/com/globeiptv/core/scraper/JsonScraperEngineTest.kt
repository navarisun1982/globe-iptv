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
}
