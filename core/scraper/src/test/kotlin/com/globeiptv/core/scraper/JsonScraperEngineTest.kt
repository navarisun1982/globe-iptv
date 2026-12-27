package com.globeiptv.core.scraper

import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.ProviderResult
import com.globeiptv.core.model.ScraperExtractConfig
import com.globeiptv.core.model.ScraperProviderConfig
import com.globeiptv.core.model.ScraperSearchConfig
import kotlinx.coroutines.launch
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

    @Test
    fun rejectsUnrelatedArchiveOrgMoviesByTitleAndYear() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "response": {
                    "docs": [
                      {"identifier": "dune_buggy_1974", "title": "Dune Buggy Adventure", "year": "1974"},
                      {"identifier": "dune_trailer_2021", "title": "Dune Official Trailer (2021)", "year": "2021"}
                    ]
                  }
                }
                """.trimIndent(),
            ),
        )

        val provider = ScraperProviderConfig(
            id = "archive_strict",
            name = "Archive.org",
            baseUrl = server.url("/").toString().trimEnd('/'),
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/advancedsearch.php?q={titleEncoded}"),
            extract = ScraperExtractConfig(mode = "archive_org"),
        )
        val meta = MetadataRecord(
            cacheKey = "dune|2021|MOVIE",
            normalizedTitle = "dune",
            year = 2021,
            contentType = ContentType.MOVIE,
            displayTitle = "Dune",
        )

        val results = engine.resolveStreams(listOf(provider), meta)
        assertTrue(results.first() is ProviderResult.Empty)
    }

    @Test
    fun probeRejectsHtml404AndTinyFilesAndAcceptsValidHlsAndVideo() {
        // 1. 404 dead link
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(false, engine.probeStreamUrl(server.url("/dead.mp4").toString(), emptyMap()))

        // 2. HTML error page disguised as .mp4
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html")
                .setBody("<!DOCTYPE html><html><body>Not found</body></html>"),
        )
        assertEquals(false, engine.probeStreamUrl(server.url("/fake.mp4").toString(), emptyMap()))

        // 3. Tiny 500KB mp4 for a full movie (likely promo/broken)
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Type", "video/mp4")
                .setHeader("Content-Range", "bytes 0-2047/500000")
                .setBody("ftypisom"),
        )
        assertEquals(false, engine.probeStreamUrl(server.url("/tiny.mp4").toString(), emptyMap(), ContentType.MOVIE))

        // 4. Valid HLS playlist
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/vnd.apple.mpegurl")
                .setBody("#EXTM3U\n#EXT-X-VERSION:3\n#EXTINF:10.0,\nseg0.ts\n"),
        )
        assertEquals(true, engine.probeStreamUrl(server.url("/master.m3u8").toString(), emptyMap(), ContentType.MOVIE))

        // 5. Valid full-length MP4 (>= 2MB total)
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Type", "video/mp4")
                .setHeader("Content-Range", "bytes 0-2047/1500000000")
                .setBody("ftypisom"),
        )
        assertEquals(true, engine.probeStreamUrl(server.url("/movie.mp4").toString(), emptyMap(), ContentType.MOVIE))

        // 6. Picky CDN returning 416/403 on probe -> INCONCLUSIVE (kept for ExoPlayer failover, not dropped!)
        server.enqueue(MockResponse().setResponseCode(416))
        assertEquals(
            JsonScraperEngine.ProbeVerdict.INCONCLUSIVE,
            engine.probeStreamVerdict(server.url("/picky.m3u8").toString(), emptyMap(), ContentType.MOVIE),
        )
    }

    @Test
    fun cssSearchSkipsUnrelatedFirstResultAndPicksMatchingTitle() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                <html><body>
                  <div class="card"><a href="/watch/wrong" title="Totally Different Movie 2019">Totally Different Movie</a></div>
                  <div class="card"><a href="/watch/right" title="Inception (2010)">Inception</a></div>
                </body></html>
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """<html><body><video><source src="https://cdn.example/inception/master.m3u8" /></video></body></html>""",
            ),
        )

        val provider = ScraperProviderConfig(
            id = "css_match_test",
            name = "CSS Source",
            baseUrl = server.url("/").toString(),
            search = ScraperSearchConfig(
                urlTemplate = "{baseUrl}/search?q={titleEncoded}",
                resultSelector = ".card a",
                hrefAttr = "href",
            ),
            extract = ScraperExtractConfig(streamSelector = "video source", streamAttr = "src"),
        )
        val meta = MetadataRecord(
            cacheKey = "inception|2010|MOVIE",
            normalizedTitle = "inception",
            year = 2010,
            contentType = ContentType.MOVIE,
            displayTitle = "Inception",
        )

        val results = engine.resolveStreams(listOf(provider), meta)
        val success = results.first() as ProviderResult.Success
        assertEquals("https://cdn.example/inception/master.m3u8", success.candidates.first().streamUrl)
    }

    @Test
    fun webviewSnifferModeCapturesJsStreamAndHeaders() = runTest {
        val fakeSniffer = object : StreamSniffer {
            override suspend fun sniff(pageUrl: String, headers: Map<String, String>, timeoutMs: Long): SniffResult {
                return SniffResult(
                    streams = listOf(
                        SniffedStream(
                            url = "https://edge.cdn.example/hls/master.m3u8",
                            headers = mapOf("Referer" to pageUrl, "Origin" to "https://embed.example"),
                        ),
                    ),
                )
            }
        }
        val snifferEngine = JsonScraperEngine(OkHttpClient(), fakeSniffer)
        val provider = ScraperProviderConfig(
            id = "js_embed",
            name = "JS Embed",
            baseUrl = "https://embed.example",
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/movie/{imdbId}"),
            extract = ScraperExtractConfig(mode = "webview_sniffer"),
        )
        val meta = MetadataRecord(
            cacheKey = "dune|2021|MOVIE",
            normalizedTitle = "dune",
            year = 2021,
            contentType = ContentType.MOVIE,
            displayTitle = "Dune",
            imdbId = "tt1160419",
        )

        val results = snifferEngine.resolveStreams(listOf(provider), meta)
        val success = results.first() as ProviderResult.Success
        assertEquals("https://edge.cdn.example/hls/master.m3u8", success.candidates.first().streamUrl)
        assertEquals("https://embed.example/movie/tt1160419", success.candidates.first().headers["Referer"])
    }

    @Test
    fun autoDetectorBuildsConfigAndGeneratesRoundTripJson() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                <html><body>
                  <div class="film-card"><a href="/movie/dune-2021" title="Dune (2021)">Dune (2021)</a></div>
                </body></html>
                """.trimIndent(),
            ),
        )
        val fakeSniffer = object : StreamSniffer {
            override suspend fun sniff(pageUrl: String, headers: Map<String, String>, timeoutMs: Long): SniffResult {
                return SniffResult(
                    streams = listOf(SniffedStream(url = "https://cdn.example/dune_1080p.m3u8", headers = headers)),
                )
            }
        }
        val snifferEngine = JsonScraperEngine(OkHttpClient(), fakeSniffer)
        val searchUrl = server.url("/?s=Dune").toString()

        val report = snifferEngine.autoDetectProvider(
            rawUrl = searchUrl,
            sampleTitle = "Dune",
            sampleYear = 2021,
            sampleImdbId = "tt1160419",
        )
        val suggested = report.suggestedConfig!!
        assertEquals("webview_sniffer", suggested.extract.mode)
        assertTrue(suggested.search.urlTemplate.contains("{titleEncoded}"))
        assertTrue(suggested.search.resultSelector.contains("/movie"))

        val prettySingle = snifferEngine.formatProviderAsJson(suggested)
        val reparsed = snifferEngine.parseProvidersJson(prettySingle)
        assertEquals(1, reparsed.size)
        assertEquals(suggested.id, reparsed.first().id)
        assertEquals("webview_sniffer", reparsed.first().extract.mode)
    }

    @Test
    fun matchesArabicNormalizedTitlesAndExactArabicEpisodes() {
        assertTrue(
            engine.isTitleAndYearMatch(
                expectedTitle = "حرب كرموز",
                expectedYear = 2018,
                candidateTitle = "مشاهدة فيلم حرب كرموز 2018 كامل اون لاين HD",
            ),
        )
        assertTrue(
            engine.isTitleAndYearMatch(
                expectedTitle = "أبو شنب",
                expectedYear = 2016,
                candidateTitle = "فيلم ابو شنب 2016 اونلاين",
            ),
        )
        assertTrue(
            engine.matchesRequestedEpisodeIfSeries(
                contentType = ContentType.SERIES_EPISODE,
                requestedEpisode = 1,
                candidateTitle = "مسلسل جعفر العمدة الحلقة 1 الاولى HD",
            ),
        )
        assertTrue(
            !engine.matchesRequestedEpisodeIfSeries(
                contentType = ContentType.SERIES_EPISODE,
                requestedEpisode = 1,
                candidateTitle = "مسلسل جعفر العمدة الحلقة 21 الحادية والعشرون",
            ),
        )
    }

    @Test
    fun autoAdaptsTmdbMovieTemplatesForSeriesEpisodes() {
        val meta = MetadataRecord(
            cacheKey = "squid_game|2021|SERIES_EPISODE",
            normalizedTitle = "squid game",
            year = 2021,
            contentType = ContentType.SERIES_EPISODE,
            displayTitle = "Squid Game",
            tmdbId = "93405",
        )
        assertEquals(
            "https://vidlink.pro/tv/93405/1/2",
            engine.renderTemplate("{baseUrl}/movie/{tmdbId}", "https://vidlink.pro", meta, season = 1, episode = 2),
        )
        assertEquals(
            "https://vidsrc.sh/embed/tv?tmdb=93405&season=1&episode=2",
            engine.renderTemplate("{baseUrl}/embed/movie?tmdb={tmdbId}", "https://vidsrc.sh", meta, season = 1, episode = 2),
        )
        assertEquals(
            "https://www.2embed.cc/embedtv/93405&s=1&e=2",
            engine.renderTemplate("{baseUrl}/embed/{tmdbId}", "https://www.2embed.cc", meta, season = 1, episode = 2),
        )
    }

    @Test
    fun resolvesKissKhAnimeEpisodeViaApiAndSniffer() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """[{"id": 1266, "title": "One Piece", "episodesCount": 1180}]""",
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """{"id": 1266, "title": "One Piece", "episodes": [{"id": 36497, "number": 1.0}, {"id": 35982, "number": 2.0}]}""",
            ),
        )
        var sniffedUrl: String? = null
        val fakeSniffer = object : StreamSniffer {
            override suspend fun sniff(pageUrl: String, headers: Map<String, String>, timeoutMs: Long): SniffResult {
                sniffedUrl = pageUrl
                return SniffResult(
                    streams = listOf(SniffedStream(url = "https://cdn.kisskh.example/ep1/master.m3u8", headers = headers)),
                )
            }
        }
        val snifferEngine = JsonScraperEngine(OkHttpClient(), fakeSniffer)
        val provider = ScraperProviderConfig(
            id = "kisskh_korean_anime",
            name = "KissKH",
            baseUrl = server.url("/").toString().trimEnd('/'),
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/api/DramaList/Search?q={titleEncoded}"),
            extract = ScraperExtractConfig(mode = "kisskh"),
        )
        val meta = MetadataRecord(
            cacheKey = "one_piece|1999|SERIES_EPISODE",
            normalizedTitle = "one piece",
            year = 1999,
            contentType = ContentType.SERIES_EPISODE,
            displayTitle = "One Piece",
        )

        val results = snifferEngine.resolveStreams(listOf(provider), meta, season = 1, episode = 1)
        val success = results.first() as ProviderResult.Success
        assertEquals("https://cdn.kisskh.example/ep1/master.m3u8", success.candidates.first().streamUrl)
        assertTrue(sniffedUrl!!.contains("/Drama/One-Piece/Episode-1?id=1266&ep=36497"))
    }

    @Test
    fun checksProviderHealthForOnlineBlockedAndDownStates() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html><body>Welcome</body></html>"))
        server.enqueue(MockResponse().setResponseCode(403).setBody("Just a moment... cf-turnstile"))
        server.enqueue(MockResponse().setResponseCode(404).setBody("Not Found"))

        val base = server.url("/").toString().trimEnd('/')
        val p = ScraperProviderConfig(
            id = "health_test",
            name = "Health Test",
            baseUrl = base,
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/"),
            extract = ScraperExtractConfig(mode = "webview_sniffer"),
        )

        val online = engine.checkProviderHealth(p)
        assertEquals(ProviderHealthStatus.ONLINE, online.status)

        val blocked = engine.checkProviderHealth(p)
        assertEquals(ProviderHealthStatus.BLOCKED, blocked.status)

        val down = engine.checkProviderHealth(p)
        assertEquals(ProviderHealthStatus.DOWN, down.status)
    }

    @Test
    fun generalizesHardcodedImdbTmdbAndWatchUrlsInAutoDetector() {
        assertEquals(
            "{baseUrl}/movie/imdb/{imdbId}",
            engine.generalizeUrlTemplate(
                rawUrl = "https://autoembed.me/movie/imdb/tt0439572",
                baseUrl = "https://autoembed.me",
                sampleTitle = "Dune",
                sampleImdbId = "tt1160419",
                isSeries = false,
                sampleSeason = 1,
                sampleEpisode = 1,
            ),
        )
        assertEquals(
            "{baseUrl}/movie/{tmdbId}",
            engine.generalizeUrlTemplate(
                rawUrl = "https://7movies.mn/movie/98",
                baseUrl = "https://7movies.mn",
                sampleTitle = "Dune",
                sampleImdbId = "tt1160419",
                isSeries = false,
                sampleSeason = 1,
                sampleEpisode = 1,
            ),
        )
        assertEquals(
            "{baseUrl}/embed/movie/{tmdbId}",
            engine.generalizeUrlTemplate(
                rawUrl = "https://vidsrc.to/embed/movie/11211",
                baseUrl = "https://vidsrc.to",
                sampleTitle = "Dune",
                sampleImdbId = "tt1160419",
                isSeries = false,
                sampleSeason = 1,
                sampleEpisode = 1,
            ),
        )

        val larozaDoc = org.jsoup.Jsoup.parse("<html><body><iframe src='https://x.com/e'></iframe></body></html>", "https://laroza1.hair")
        val (larozaTpl, larozaSel) = engine.discoverSearchTemplateFromHtml(
            doc = larozaDoc,
            baseUrl = "https://laroza1.hair",
            originalUrl = "https://laroza1.hair/play.php?vid=Y0QefJwtd",
        )
        assertEquals("{baseUrl}/search.php?keywords={titleEncoded}", larozaTpl)
        assertTrue(larozaSel.contains("video.php?vid="))
    }

    @Test
    fun routesProvidersStrictlyByCategoryAndBlocksHardcodedUrls() = runTest {
        val arabicProvider = ScraperProviderConfig(
            id = "laroza_ar",
            name = "Laroza",
            categories = listOf("arabic"),
            baseUrl = "https://laroza1.hair",
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/search.php?keywords={titleEncoded}"),
            extract = ScraperExtractConfig(mode = "webview_sniffer"),
        )
        val tmdbProvider = ScraperProviderConfig(
            id = "vidlink_all",
            name = "VidLink",
            categories = listOf("all"),
            baseUrl = "https://vidlink.pro",
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/movie/{tmdbId}"),
            extract = ScraperExtractConfig(mode = "webview_sniffer"),
        )
        val hardcodedHindi = ScraperProviderConfig(
            id = "broken_hindi",
            name = "Broken Hindi",
            categories = listOf("all"),
            baseUrl = "https://movies123.pk",
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/maatrubhumi-2026-hindi-full-movie-watch-online-free/"),
            extract = ScraperExtractConfig(mode = "webview_sniffer"),
        )
        val animeMeta = MetadataRecord(
            cacheKey = "one_piece|1999|SERIES_EPISODE",
            normalizedTitle = "one piece",
            year = 1999,
            contentType = ContentType.SERIES_EPISODE,
            displayTitle = "One Piece",
            genres = listOf("Animation"),
        )

        assertTrue(!engine.matchesCategory(arabicProvider, com.globeiptv.core.model.DiscoveryCategory.KIDS_ANIMATION, animeMeta))
        assertTrue(engine.matchesCategory(tmdbProvider, com.globeiptv.core.model.DiscoveryCategory.KIDS_ANIMATION, animeMeta))

        val res = engine.runSingleProvider(hardcodedHindi, animeMeta, season = 1, episode = 1)
        assertTrue("Hardcoded static URL must be rejected", res is ProviderResult.Error)
    }

    @Test
    fun ranksPrimaryCategoryAheadOfSecondaryMultiTagCategory() {
        val arabicAndGlobal = ScraperProviderConfig(
            id = "laroza_multi",
            name = "Laroza",
            categories = listOf("arabic", "global"),
            baseUrl = "https://laroza1.hair",
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/search.php?keywords={titleEncoded}"),
            extract = ScraperExtractConfig(mode = "webview_sniffer"),
        )
        val kissKhMulti = ScraperProviderConfig(
            id = "kisskh_multi",
            name = "KissKH",
            categories = listOf("korean", "anime", "global"),
            baseUrl = "https://kisskh.co",
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/api/DramaList/Search?q={titleEncoded}"),
            extract = ScraperExtractConfig(mode = "kisskh"),
        )
        val hollywoodMeta = MetadataRecord(
            cacheKey = "inception|2010|MOVIE",
            normalizedTitle = "inception",
            year = 2010,
            contentType = ContentType.MOVIE,
            displayTitle = "Inception",
        )
        val arabicMeta = MetadataRecord(
            cacheKey = "el_feel|2019|MOVIE",
            normalizedTitle = "الفيل الازرق",
            year = 2019,
            contentType = ContentType.MOVIE,
            displayTitle = "الفيل الأزرق",
        )

        // Primary match = 0 offset
        assertEquals(0, engine.categoryPriorityOffset(arabicAndGlobal, com.globeiptv.core.model.DiscoveryCategory.ARABIC, arabicMeta))
        assertEquals(0, engine.categoryPriorityOffset(kissKhMulti, com.globeiptv.core.model.DiscoveryCategory.KOREAN_DRAMA, hollywoodMeta))

        // Secondary match = +50 offset (still runs, after native primary providers!)
        assertEquals(50, engine.categoryPriorityOffset(arabicAndGlobal, com.globeiptv.core.model.DiscoveryCategory.MOVIES, hollywoodMeta))
        assertEquals(50, engine.categoryPriorityOffset(kissKhMulti, com.globeiptv.core.model.DiscoveryCategory.MOVIES, hollywoodMeta))

        // Non-matching category = null (blocked)
        assertEquals(null, engine.categoryPriorityOffset(arabicAndGlobal, com.globeiptv.core.model.DiscoveryCategory.KOREAN_DRAMA, hollywoodMeta))

        // Generic "all" providers run AFTER native Arabic/Korean/Anime (+30) so native sites get WebView slots first
        val genericAll = ScraperProviderConfig(
            id = "vidsrc_all",
            name = "VidSrc",
            categories = listOf("all"),
            baseUrl = "https://vidsrc.to",
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/embed/movie/{imdbId}"),
            extract = ScraperExtractConfig(mode = "webview_sniffer"),
        )
        assertEquals(30, engine.categoryPriorityOffset(genericAll, com.globeiptv.core.model.DiscoveryCategory.ARABIC, arabicMeta))
        assertEquals(0, engine.categoryPriorityOffset(genericAll, com.globeiptv.core.model.DiscoveryCategory.MOVIES, hollywoodMeta))

        // Arabic series episode with extra season/story-arc words matches ep 1 and rejects ep 4
        assertTrue(
            engine.isTitleAndYearMatch(
                expectedTitle = "نصيبي وقسمتك",
                expectedYear = 2016,
                candidateTitle = "مسلسل نصيبي وقسمتك 4 - غرام بإنتظام الحلقة 1 الاولي",
            ),
        )
        assertTrue(
            engine.matchesRequestedEpisodeIfSeries(
                contentType = ContentType.SERIES_EPISODE,
                requestedEpisode = 1,
                candidateTitle = "مسلسل نصيبي وقسمتك 4 - غرام بإنتظام الحلقة 1 الاولي",
            ),
        )
        assertTrue(
            !engine.matchesRequestedEpisodeIfSeries(
                contentType = ContentType.SERIES_EPISODE,
                requestedEpisode = 1,
                candidateTitle = "مسلسل نصيبي وقسمتك 4 - أوضة وصالة الحلقة 4 الرابعة",
            ),
        )
    }

    @Test
    fun allowsLaterYearsForMultiSeasonSeriesAndNormalizesArabicHamza() {
        // Series first aired 2010 (Season 1), Season 6 aired 2022 -> allowed when allowLaterYear=true
        assertTrue(
            engine.isTitleAndYearMatch(
                expectedTitle = "الكبير أوي",
                expectedYear = 2010,
                candidateTitle = "مسلسل الكبير اوي 6 الحلقة 1 (2022)",
                allowLaterYear = true,
            ),
        )
        // Movie from 2010 must still reject 2022 remake/different film when allowLaterYear=false
        assertTrue(
            !engine.isTitleAndYearMatch(
                expectedTitle = "الكبير أوي",
                expectedYear = 2010,
                candidateTitle = "فيلم الكبير اوي (2022)",
                allowLaterYear = false,
            ),
        )
        // Arabic hamza normalization for fallback search queries
        assertEquals("الكبير اوي", engine.normalizeArabicSearchQuery("الكبير أوي"))
        assertEquals("الاختيار", engine.normalizeArabicSearchQuery("الإختيار"))

        // Season hint matching for multi-season series
        assertTrue(engine.matchesRequestedSeasonHint(6, "مسلسل الكبير اوي 6 الحلقة 1"))
        assertTrue(engine.matchesRequestedSeasonHint(6, "مسلسل الكبير أوي الجزء السادس الحلقة 1"))
        assertTrue(!engine.matchesRequestedSeasonHint(6, "مسلسل الكبير اوي 8 الحلقة 1"))

        // 2-hop episode link resolution (must skip unrelated sidebar shows and match الحلقة 1, NOT الحلقة 10/11)
        val seriesHtml = """
            <html><body>
              <a href="/other-show-ep-1/">مسلسل عالم سمسم الموسم الثاني الحلقة 1 الاولى</a>
              <a href="/ep-10/">الحلقة 10</a>
              <a href="/ep-11/">الحلقة 11</a>
              <a href="/ep-1/">الحلقة 1</a>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://m.myseed.tv/ep-1/",
            engine.findEpisodeLinkInPage(seriesHtml, "https://m.myseed.tv/ep-30/", targetEpisode = 1, expectedTitle = "الكبير أوي"),
        )
        assertEquals(
            "https://m.myseed.tv/ep-1/watch/",
            engine.normalizePlayerWatchUrl("https://m.myseed.tv/ep-1/"),
        )
        assertEquals(
            "https://laroza1.hair/play.php?vid=123",
            engine.normalizePlayerWatchUrl("https://laroza1.hair/video.php?vid=123"),
        )
        assertEquals(
            "https://fussshaaar.bond/play.php?vid=2da931c8e",
            engine.normalizePlayerWatchUrl("https://fussshaaar.bond/watch.php?vid=2da931c8e"),
        )

        // Multi-server embed extraction + base64 proxy decoding + ad/nav filtering
        val watchHtml = """
            <html><body>
              <iframe src="https://strmup.cc/0a6edbe2f864"></iframe>
              <iframe src="https://vidspeeds.net/e/zyyqu1wwrm2o"></iframe>
              <li data-url="https://m.myseed.pics/vid/?id=aHR0cHM6Ly92aWRtb2x5Lm5ldC9lbWJlZC1kMmlzMzJ0MHMxbHkuaHRtbA">Server 3</li>
              <li data-url="https://m.myseed.tv/selary/some-show/">Nav link</li>
              <iframe src="https://www.youtube.com/embed/abc"></iframe>
            </body></html>
        """.trimIndent()
        val embeds = engine.extractEmbedServerUrls(watchHtml, "https://m.myseed.tv/ep-1/watch/")
        assertEquals(
            listOf(
                "https://strmup.cc/0a6edbe2f864",
                "https://vidspeeds.net/e/zyyqu1wwrm2o",
                "https://vidmoly.net/embed-d2is32t0s1ly.html",
            ),
            embeds,
        )
    }

    @Test
    fun cancellingResolveStreamsFlowAbortsInFlightHttpAndReleasesGateImmediately() = kotlinx.coroutines.runBlocking {
        // Fill all 6 HTTP concurrency permits with 4-second delayed responses
        val slowProviders = (1..6).map { idx ->
            server.enqueue(
                MockResponse()
                    .setHeadersDelay(4, java.util.concurrent.TimeUnit.SECONDS)
                    .setBody("""{"streams":[]}"""),
            )
            ScraperProviderConfig(
                id = "slow_$idx",
                name = "Slow $idx",
                baseUrl = server.url("/").toString(),
                search = ScraperSearchConfig(urlTemplate = "{baseUrl}/slow/$idx/{imdbId}.json"),
                extract = ScraperExtractConfig(mode = "stremio_addon"),
            )
        }
        val meta = MetadataRecord(
            cacheKey = "dune|2021|MOVIE",
            normalizedTitle = "dune",
            year = 2021,
            contentType = ContentType.MOVIE,
            displayTitle = "Dune",
            imdbId = "tt1160419",
        )

        val firstJob = launch(kotlinx.coroutines.Dispatchers.IO) {
            engine.resolveStreamsFlow(
                providers = slowProviders,
                metadata = meta,
                validateLinks = false,
            ).collect { }
        }
        // Give all 6 slow providers time to acquire the semaphore and enter HTTP I/O
        kotlinx.coroutines.delay(250)

        val cancelStart = System.currentTimeMillis()
        firstJob.cancel()
        firstJob.join()
        val cancelElapsed = System.currentTimeMillis() - cancelStart
        assertTrue("Expected cancelled scrape to unwind immediately, took ${cancelElapsed}ms", cancelElapsed < 1_500L)

        // Immediately start a new fast scrape — it must NOT be starved by zombie permits
        val fastServer = MockWebServer().apply { start() }
        try {
            fastServer.enqueue(
                MockResponse().setBody(
                    """{"streams":[{"name":"Fast 1080p","url":"https://cdn.example/fast.m3u8"}]}""",
                ),
            )
            val fastProvider = ScraperProviderConfig(
                id = "fast_1",
                name = "Fast 1",
                baseUrl = fastServer.url("/").toString(),
                search = ScraperSearchConfig(urlTemplate = "{baseUrl}/fast/{imdbId}.json"),
                extract = ScraperExtractConfig(mode = "stremio_addon"),
            )
            val secondStart = System.currentTimeMillis()
            val results = mutableListOf<ProviderResult>()
            engine.resolveStreamsFlow(
                providers = listOf(fastProvider),
                metadata = meta,
                validateLinks = false,
            ).collect { results.add(it) }
            val secondElapsed = System.currentTimeMillis() - secondStart
            assertTrue("Expected retry scrape to finish immediately, took ${secondElapsed}ms", secondElapsed < 1_500L)
            assertEquals(1, results.size)
            assertTrue(results.first() is ProviderResult.Success)
        } finally {
            fastServer.shutdown()
        }
    }

    @Test
    fun cancellingRunSingleProviderRethrowsCancellationException() = kotlinx.coroutines.runBlocking {
        val hangingSniffer = object : StreamSniffer {
            override suspend fun sniff(
                pageUrl: String,
                headers: Map<String, String>,
                timeoutMs: Long,
            ): SniffResult {
                kotlinx.coroutines.delay(10_000L)
                return SniffResult()
            }
        }
        val snifferEngine = JsonScraperEngine(OkHttpClient(), hangingSniffer)
        val provider = ScraperProviderConfig(
            id = "sniff_cancel",
            name = "Sniff Cancel",
            baseUrl = "https://example.com",
            search = ScraperSearchConfig(urlTemplate = "{baseUrl}/embed/movie/{tmdbId}"),
            extract = ScraperExtractConfig(mode = "webview_sniffer"),
        )
        val meta = MetadataRecord(
            cacheKey = "dune|2021|MOVIE",
            normalizedTitle = "dune",
            year = 2021,
            contentType = ContentType.MOVIE,
            displayTitle = "Dune",
            tmdbId = "438631",
        )
        var returnedResult: ProviderResult? = null
        val job = launch(kotlinx.coroutines.Dispatchers.IO) {
            returnedResult = snifferEngine.runSingleProvider(provider, meta, null, null)
        }
        kotlinx.coroutines.delay(100)
        job.cancel()
        job.join()
        assertTrue("CancellationException must NOT be swallowed into ProviderResult.Error (got $returnedResult)", returnedResult == null)
    }
}
