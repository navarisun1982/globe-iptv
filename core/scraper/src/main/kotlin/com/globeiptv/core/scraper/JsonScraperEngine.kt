package com.globeiptv.core.scraper

import com.globeiptv.core.database.ScraperProviderDao
import com.globeiptv.core.database.ScraperProviderEntity
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoveryCategory
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.ProviderResult
import com.globeiptv.core.model.ScraperExtractConfig
import com.globeiptv.core.model.ScraperProviderConfig
import com.globeiptv.core.model.ScraperSearchConfig
import com.globeiptv.core.model.StreamCandidate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max

data class ProviderTraceStep(
    val step: String,
    val status: String, // "OK", "WARN", "FAIL", "INFO"
    val detail: String,
)

data class ProviderDiagnosticReport(
    val providerId: String,
    val steps: List<ProviderTraceStep>,
    val result: ProviderResult,
    val suggestedConfig: ScraperProviderConfig? = null,
)

enum class ProviderHealthStatus {
    CHECKING,
    ONLINE,
    DOMAIN_CHANGED,
    BLOCKED,
    DOWN,
}

data class ProviderHealthReport(
    val providerId: String,
    val status: ProviderHealthStatus,
    val httpCode: Int? = null,
    val detail: String,
    val redirectedHost: String? = null,
)

/**
 * Declarative JSON-driven metadata-to-stream scraper engine (v3).
 * Supports 5 provider modes inside `providers.json`:
 * 1. `stremio_addon`   — Standard Stremio Addon HTTP JSON (`/stream/movie/{imdbId}.json` & `/stream/series/{imdbId}:{season}:{episode}.json`)
 * 2. `json_api`        — Generic REST JSON APIs using dot-path extraction (e.g. `streams`, `data.sources`)
 * 3. `css`             — 1-step or 2-step HTML scraping via Jsoup CSS selectors + regex + WebView iframe fallback
 * 4. `webview_sniffer` — Headless Android WebView network sniffer for JS-rendered pages and nested embeds
 * 5. `archive_org`     — Archive.org public-domain API with strict title/year matching
 *
 * Always enforces strict timeouts, bounded concurrency, and fail-clean anti-bot / CAPTCHA reporting.
 */
@Singleton
class JsonScraperEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val streamSniffer: StreamSniffer?,
) {
    constructor(okHttpClient: OkHttpClient) : this(okHttpClient, null)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    private val httpConcurrencyGate = Semaphore(MAX_CONCURRENT_HTTP_PROVIDERS)
    private val snifferConcurrencyGate = Semaphore(MAX_CONCURRENT_SNIFFER_PROVIDERS)
    private val probeClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun parseProvidersJson(rawJson: String): List<ScraperProviderConfig> {
        val cleaned = rawJson.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            throw IllegalArgumentException("Empty JSON content")
        }
        if (cleaned.startsWith("<")) {
            throw IllegalArgumentException("Content is HTML, not JSON (use a direct raw JSON URL)")
        }

        val root = try {
            json.parseToJsonElement(cleaned)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON syntax: ${conciseReason(e)}", e)
        }

        return try {
            when (root) {
                is JsonArray -> json.decodeFromJsonElement<List<ScraperProviderConfig>>(root)
                is JsonObject -> {
                    val wrapped = root["providers"]
                    when (wrapped) {
                        is JsonArray -> json.decodeFromJsonElement<List<ScraperProviderConfig>>(wrapped)
                        is JsonObject -> listOf(json.decodeFromJsonElement<ScraperProviderConfig>(wrapped))
                        null -> listOf(json.decodeFromJsonElement<ScraperProviderConfig>(root))
                        else -> throw IllegalArgumentException("\"providers\" must be a JSON array or provider object")
                    }
                }
                else -> throw IllegalArgumentException(
                    "Expected a JSON array [...], a single provider object {...}, or {\"providers\": [...]}",
                )
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid provider schema: ${conciseReason(e)}", e)
        }
    }

    private fun conciseReason(error: Throwable): String {
        val msg = error.message?.lineSequence()?.firstOrNull()?.trim().orEmpty()
        return if (msg.length > 140) msg.take(137) + "..." else msg.ifBlank { error::class.simpleName ?: "Parse error" }
    }

    internal fun matchesCategory(
        provider: ScraperProviderConfig,
        category: DiscoveryCategory?,
        metadata: MetadataRecord,
    ): Boolean = categoryPriorityOffset(provider, category, metadata) != null

    /**
     * Returns `null` if [provider] does not serve [category], `0` if [category] matches the
     * provider's primary specialization (first tag or `"all"`), or `+50` if it matches as a
     * secondary specialization (e.g., an Arabic site tagged `["arabic", "global"]` running on
     * a Hollywood movie so native global providers run first while Arabic-subbed mirrors still appear).
     */
    internal fun categoryPriorityOffset(
        provider: ScraperProviderConfig,
        category: DiscoveryCategory?,
        metadata: MetadataRecord,
    ): Int? {
        val cats = provider.categories.map { it.trim().lowercase() }.filter { it.isNotBlank() }

        val effectiveCategory = category ?: when {
            metadata.displayTitle.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' } ->
                DiscoveryCategory.ARABIC
            metadata.genres.any { g ->
                g.equals("Animation", ignoreCase = true) ||
                    g.equals("Anime", ignoreCase = true) ||
                    g.equals("Kids", ignoreCase = true)
            } -> DiscoveryCategory.KIDS_ANIMATION
            metadata.contentType == ContentType.SERIES_EPISODE -> DiscoveryCategory.TV_SERIES
            else -> DiscoveryCategory.MOVIES
        }

        // Generic catch-all providers ("all") run at priority 0 for Movies/TV Series,
        // but after native specialized providers (+30) on Arabic, Korean, and Anime/Kids
        // so native Arabic/Korean/Anime scrapers get the WebView slots at second 0!
        if (cats.isEmpty() || "all" in cats) {
            return when (effectiveCategory) {
                DiscoveryCategory.ARABIC,
                DiscoveryCategory.KOREAN_DRAMA,
                DiscoveryCategory.KIDS_ANIMATION,
                -> 30
                DiscoveryCategory.MOVIES,
                DiscoveryCategory.TV_SERIES,
                DiscoveryCategory.INDIAN,
                DiscoveryCategory.TURKISH,
                -> 0
            }
        }

        val acceptedTags = when (effectiveCategory) {
            DiscoveryCategory.ARABIC -> setOf("arabic")
            DiscoveryCategory.KOREAN_DRAMA -> setOf("korean")
            DiscoveryCategory.INDIAN -> setOf("indian", "bollywood", "global", "arabic")
            DiscoveryCategory.TURKISH -> setOf("turkish", "arabic", "global")
            DiscoveryCategory.KIDS_ANIMATION -> setOf("anime", "kids")
            DiscoveryCategory.MOVIES -> setOf("global", "movies")
            DiscoveryCategory.TV_SERIES -> setOf("global", "series")
        }

        val matchIndex = cats.indexOfFirst { it in acceptedTags }
        if (matchIndex < 0) return null
        return if (matchIndex == 0) 0 else 50
    }

    suspend fun resolveStreams(
        providers: List<ScraperProviderConfig>,
        metadata: MetadataRecord,
        season: Int? = null,
        episode: Int? = null,
        category: DiscoveryCategory? = null,
        maxProviders: Int = -1,
    ): List<ProviderResult> = coroutineScope {
        if (maxProviders == 0) return@coroutineScope emptyList()
        val typeKey = when (metadata.contentType) {
            ContentType.MOVIE -> "movie"
            ContentType.SERIES_EPISODE -> "series"
            ContentType.LIVE -> "live"
        }

        val sorted = providers
            .mapNotNull { provider ->
                if (!provider.enabled || provider.supports.none { s -> s.equals(typeKey, ignoreCase = true) }) {
                    return@mapNotNull null
                }
                val offset = categoryPriorityOffset(provider, category, metadata) ?: return@mapNotNull null
                provider to (provider.priority + offset)
            }
            .sortedWith(compareBy({ it.second }, { it.first.priority }, { it.first.id }))
        val capped = if (maxProviders > 0) sorted.take(maxProviders) else sorted
        capped
            .map { (provider, _) ->
                async(Dispatchers.IO) {
                    val gate = if (isWebViewMode(provider)) snifferConcurrencyGate else httpConcurrencyGate
                    gate.withPermit {
                        withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                            runSingleProvider(provider, metadata, season, episode)
                        } ?: ProviderResult.Error(provider.id, "Timed out after ${PROVIDER_TIMEOUT_MS}ms")
                    }
                }
            }
            .awaitAll()
    }

    /**
     * Streams provider results as soon as each provider completes (no waiting for the slowest provider),
     * optionally probing candidate URLs to filter out dead links, HTML error pages, and tiny trailers.
     */
    fun resolveStreamsFlow(
        providers: List<ScraperProviderConfig>,
        metadata: MetadataRecord,
        season: Int? = null,
        episode: Int? = null,
        validateLinks: Boolean = true,
        category: DiscoveryCategory? = null,
        maxProviders: Int = -1,
    ): Flow<ProviderResult> = channelFlow {
        if (maxProviders == 0) return@channelFlow
        val typeKey = when (metadata.contentType) {
            ContentType.MOVIE -> "movie"
            ContentType.SERIES_EPISODE -> "series"
            ContentType.LIVE -> "live"
        }

        val sorted = providers
            .mapNotNull { provider ->
                if (!provider.enabled || provider.supports.none { s -> s.equals(typeKey, ignoreCase = true) }) {
                    return@mapNotNull null
                }
                val offset = categoryPriorityOffset(provider, category, metadata) ?: return@mapNotNull null
                provider to (provider.priority + offset)
            }
            .sortedWith(compareBy({ it.second }, { it.first.priority }, { it.first.id }))
            .map { it.first }
        val matching = if (maxProviders > 0) sorted.take(maxProviders) else sorted

        for (provider in matching) {
            launch(Dispatchers.IO) {
                val gate = if (isWebViewMode(provider)) snifferConcurrencyGate else httpConcurrencyGate
                val rawResult = gate.withPermit {
                    withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                        runSingleProvider(provider, metadata, season, episode)
                    } ?: ProviderResult.Error(provider.id, "Timed out after ${PROVIDER_TIMEOUT_MS}ms")
                }

                val finalResult = if (validateLinks && rawResult is ProviderResult.Success) {
                    val checked = filterWorkingCandidates(rawResult.candidates, metadata.contentType)
                    if (checked.isNotEmpty()) {
                        ProviderResult.Success(rawResult.providerId, checked)
                    } else {
                        ProviderResult.Error(rawResult.providerId, "Found links failed playback check")
                    }
                } else {
                    rawResult
                }
                send(finalResult)
            }
        }
    }

    internal enum class ProbeVerdict {
        VERIFIED,
        INCONCLUSIVE,
        DEAD,
    }

    internal suspend fun filterWorkingCandidates(
        candidates: List<StreamCandidate>,
        contentType: ContentType,
    ): List<StreamCandidate> = coroutineScope {
        val toProbe = candidates.take(MAX_PROBES_PER_PROVIDER)
        val remaining = candidates.drop(MAX_PROBES_PER_PROVIDER)
        val probed = toProbe.map { candidate ->
            async(Dispatchers.IO) {
                val verdict = withTimeoutOrNull(PROBE_TIMEOUT_MS + 1_000L) {
                    probeStreamVerdictSuspend(candidate.streamUrl, candidate.headers, contentType)
                } ?: ProbeVerdict.INCONCLUSIVE
                candidate to verdict
            }
        }.awaitAll()

        val verified = probed.filter { it.second == ProbeVerdict.VERIFIED }.map { it.first }
        val inconclusive = probed.filter { it.second == ProbeVerdict.INCONCLUSIVE }.map { it.first }
        // Verified playable streams go first; inconclusive streams (timeouts/picky CDNs) stay as
        // fallback for ExoPlayer Auto-Failover; only confirmed DEAD links (404/5xx/HTML/tiny) are dropped.
        verified + inconclusive + remaining
    }

    internal fun probeStreamUrl(
        url: String,
        headers: Map<String, String>,
        contentType: ContentType = ContentType.MOVIE,
    ): Boolean = probeStreamVerdict(url, headers, contentType) != ProbeVerdict.DEAD

    /**
     * Lightweight 3-state probe:
     * - DEAD: HTTP 404/410/5xx, HTML error/ad page, or tiny < 2MB movie file -> strictly dropped.
     * - VERIFIED: HTTP 2xx with valid HLS (#EXTM3U) or video/binary stream -> sorted to top.
     * - INCONCLUSIVE: timeout, 403/416/405 picky CDN quirk -> kept below verified links for ExoPlayer failover.
     */
    internal fun probeStreamVerdict(
        url: String,
        headers: Map<String, String>,
        contentType: ContentType = ContentType.MOVIE,
    ): ProbeVerdict {
        val (req, looksLikeHls) = buildProbeRequest(url, headers)
        return runCatching {
            probeClient.newCall(req).execute().use { resp ->
                evaluateProbeResponse(resp, looksLikeHls, contentType)
            }
        }.getOrDefault(ProbeVerdict.INCONCLUSIVE)
    }

    internal suspend fun probeStreamVerdictSuspend(
        url: String,
        headers: Map<String, String>,
        contentType: ContentType = ContentType.MOVIE,
    ): ProbeVerdict {
        val (req, looksLikeHls) = buildProbeRequest(url, headers)
        return try {
            executeCancellable(probeClient, req).use { resp ->
                evaluateProbeResponse(resp, looksLikeHls, contentType)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            ProbeVerdict.INCONCLUSIVE
        }
    }

    private fun buildProbeRequest(url: String, headers: Map<String, String>): Pair<Request, Boolean> {
        val lowerUrl = url.lowercase()
        val looksLikeHls = lowerUrl.contains(".m3u8") || lowerUrl.contains("/hls/")

        val reqBuilder = Request.Builder().url(url).get()
        // Never send Range on HLS playlists (.m3u8) — many CDNs return 416/403/400 on ranged m3u8 requests
        if (!looksLikeHls) {
            reqBuilder.header("Range", "bytes=0-2047")
        }
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            reqBuilder.header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) GlobeIPTV/1.3")
        }
        return reqBuilder.build() to looksLikeHls
    }

    private fun evaluateProbeResponse(
        resp: Response,
        looksLikeHls: Boolean,
        contentType: ContentType,
    ): ProbeVerdict {
        when {
            resp.code == 404 || resp.code == 410 || resp.code in 500..599 -> return ProbeVerdict.DEAD
            resp.code !in 200..299 -> return ProbeVerdict.INCONCLUSIVE
        }

        val mime = resp.header("Content-Type")?.lowercase().orEmpty()
        val isHls = looksLikeHls || mime.contains("mpegurl") || mime.contains("x-mpegurl")

        val source = resp.body?.source()
        val peekBytes = runCatching {
            if (source != null) {
                source.request(2048)
                val buf = source.buffer.clone()
                val count = minOf(buf.size, 2048L)
                buf.readUtf8(count)
            } else {
                ""
            }
        }.getOrDefault("")

        // Reject HTML or JSON error pages disguised as stream URLs
        val trimmedStart = peekBytes.trimStart().lowercase()
        if (mime.contains("text/html") ||
            mime.contains("application/json") ||
            trimmedStart.startsWith("<!doctype html") ||
            trimmedStart.startsWith("<html") ||
            trimmedStart.startsWith("{\"error\"")
        ) {
            return ProbeVerdict.DEAD
        }

        // Always verify valid HLS manifests even when proxied without .m3u8 extension or with text/plain MIME
        if (peekBytes.contains("#EXTM3U", ignoreCase = true)) {
            return ProbeVerdict.VERIFIED
        }

        if (isHls) {
            return ProbeVerdict.INCONCLUSIVE
        }

        // Reject tiny files (< 2 MB) for full movies when total size is known
        if (contentType == ContentType.MOVIE) {
            val totalSize = parseTotalBytes(resp.header("Content-Range"), resp.header("Content-Length"))
            if (totalSize != null && totalSize in 1 until MIN_MOVIE_BYTES) {
                return ProbeVerdict.DEAD
            }
        }

        return ProbeVerdict.VERIFIED
    }

    private fun parseTotalBytes(contentRange: String?, contentLength: String?): Long? {
        if (!contentRange.isNullOrBlank()) {
            val slashIdx = contentRange.lastIndexOf('/')
            if (slashIdx != -1) {
                val tail = contentRange.substring(slashIdx + 1).trim()
                // Wildcard /* means total length is unknown — do NOT fall back to the 2KB range Content-Length!
                if (tail == "*") return null
                val total = tail.toLongOrNull()
                if (total != null) return total
            }
        }
        return contentLength?.trim()?.toLongOrNull()
    }

    internal fun isSuspiciousNonFeatureLabel(text: String): Boolean {
        val lower = text.lowercase()
        return SUSPICIOUS_KEYWORDS.any { kw ->
            Regex("""\b${Regex.escape(kw)}\b""").containsMatchIn(lower)
        }
    }

    /**
     * Strict title + year matcher to prevent text-search scrapers (like Archive.org or CSS search)
     * from returning unrelated movies or trailers.
     */
    internal fun isTitleAndYearMatch(
        expectedTitle: String,
        expectedYear: Int?,
        candidateTitle: String,
        candidateYear: Int? = null,
        allowLaterYear: Boolean = false,
    ): Boolean {
        if (candidateTitle.isBlank()) return false
        if (isSuspiciousNonFeatureLabel(candidateTitle)) return false

        val detectedYear = candidateYear ?: extractYearFromText(candidateTitle)
        if (expectedYear != null && detectedYear != null) {
            if (allowLaterYear) {
                // TV series carry Season 1's first-air year on TMDB, while later seasons air years later
                if (detectedYear < expectedYear - 1) return false
            } else if (abs(expectedYear - detectedYear) > 1) {
                return false
            }
        }

        val expectedTokens = normalizeMatchTokens(expectedTitle)
        val candidateTokens = normalizeMatchTokens(candidateTitle)
        if (expectedTokens.isEmpty() || candidateTokens.isEmpty()) return false

        if (expectedTokens == candidateTokens) return true

        val expectedSet = expectedTokens.toSet()
        val candidateSet = candidateTokens.toSet()
        val intersection = expectedSet.intersect(candidateSet).size

        // For 1-word titles (e.g. "Dune" or "الاختيار"), require exact word match and no extra unrelated words,
        // except when matching a series episode whose title starts with that exact word (e.g. "مسلسل الاختيار الحلقة 1").
        if (expectedSet.size == 1) {
            if (intersection != 1) return false
            if (candidateSet.size <= 2) return true
            return EPISODE_NUMBER_REGEX.containsMatchIn(candidateTitle) &&
                candidateTokens.firstOrNull() == expectedTokens.firstOrNull()
        }

        val expectedCoverage = intersection.toDouble() / expectedSet.size.toDouble()
        // If 100% of the expected title's words appear in the candidate AND it's either a prefix match
        // or carries an explicit episode/season marker (e.g. "مسلسل نصيبي وقسمتك 4 - غرام بإنتظام الحلقة 1 الاولي"),
        // accept it even when episode/story-arc words make the candidate title longer.
        if (intersection == expectedSet.size) {
            val expectedPhrase = expectedTokens.joinToString(" ")
            val candidatePhrase = candidateTokens.joinToString(" ")
            if (candidatePhrase.startsWith(expectedPhrase) || EPISODE_NUMBER_REGEX.containsMatchIn(candidateTitle)) {
                return true
            }
        }
        val overallSimilarity = intersection.toDouble() / max(expectedSet.size, candidateSet.size).toDouble()
        return expectedCoverage >= 0.75 && overallSimilarity >= 0.60
    }

    internal fun normalizeArabicSearchQuery(raw: String): String {
        return raw
            .replace(Regex("""[\u064B-\u065F\u0670\u0640]"""), "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .trim()
    }

    internal fun matchesRequestedSeasonHint(season: Int?, candidateTitle: String): Boolean {
        val s = season ?: return false
        if (s <= 1) return false
        val lower = candidateTitle.lowercase()
        val arabicOrdinals = mapOf(
            2 to listOf("الثاني", "الثانى", "2"),
            3 to listOf("الثالث", "3"),
            4 to listOf("الرابع", "4"),
            5 to listOf("الخامس", "5"),
            6 to listOf("السادس", "6"),
            7 to listOf("السابع", "7"),
            8 to listOf("الثامن", "8"),
            9 to listOf("التاسع", "9"),
            10 to listOf("العاشر", "10"),
        )
        if (Regex("""(?i)\b(?:season|s)\s*0?$s\b""").containsMatchIn(lower)) return true
        if (Regex("""(?:الموسم|الجزء)\s*$s\b""").containsMatchIn(lower)) return true
        if (Regex("""\s$s\s""").containsMatchIn(" $lower ")) return true
        return arabicOrdinals[s]?.any { ord -> ord.length > 1 && lower.contains(ord) } == true
    }

    private fun extractYearFromText(text: String): Int? {
        return YEAR_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun normalizeMatchTokens(raw: String): List<String> {
        val arabicNormalized = raw.lowercase()
            .replace(Regex("""[\u064B-\u065F\u0670\u0640]"""), "") // strip Arabic tashkeel & tatweel
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
        val cleaned = arabicNormalized
            .replace(YEAR_REGEX, " ")
            .replace(QUALITY_NOISE_REGEX, " ")
            .replace(Regex("""[^a-z0-9\u0600-\u06FF\uAC00-\uD7AF\u3040-\u30FF\u4E00-\u9FFF\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val tokens = cleaned.split(" ").filter { it.isNotBlank() }
        val withoutStop = tokens.filterNot { it in TITLE_STOP_WORDS }
        return withoutStop.ifEmpty { tokens }
    }

    internal fun renderTemplate(
        template: String,
        baseUrl: String,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): String {
        val s = (season ?: 1).coerceAtLeast(1)
        val e = (episode ?: 1).coerceAtLeast(1)
        var effectiveTemplate = template
        // Automatically adapt movie-only embed URL templates when resolving a TV Series episode
        if (metadata.contentType == ContentType.SERIES_EPISODE &&
            !effectiveTemplate.contains("{season}", ignoreCase = true) &&
            !effectiveTemplate.contains("{episode}", ignoreCase = true)
        ) {
            effectiveTemplate = when {
                effectiveTemplate.contains("/v3/embed/movie/{tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/v3/embed/movie/{tmdbId}", "/v3/embed/tv/{tmdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("/v2/embed/movie/{tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/v2/embed/movie/{tmdbId}", "/v2/embed/tv/{tmdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("/embed/movie/{tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/embed/movie/{tmdbId}", "/embed/tv/{tmdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("/embed/movie?tmdb={tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/embed/movie?tmdb={tmdbId}", "/embed/tv?tmdb={tmdbId}&season={season}&episode={episode}", ignoreCase = true)
                effectiveTemplate.contains("/movie/tmdb/{tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/movie/tmdb/{tmdbId}", "/tv/tmdb/{tmdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("/watch/movie/{tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/watch/movie/{tmdbId}", "/watch/tv/{tmdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("/api/1/movie/?id={tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/api/1/movie/?id={tmdbId}", "/api/1/tv/?id={tmdbId}&s={season}&e={episode}", ignoreCase = true)
                effectiveTemplate.contains("/1/movie/{tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/1/movie/{tmdbId}", "/1/tv/{tmdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("?video_id={tmdbId}&tmdb=1", ignoreCase = true) ->
                    effectiveTemplate.replace("?video_id={tmdbId}&tmdb=1", "?video_id={tmdbId}&tmdb=1&s={season}&e={episode}", ignoreCase = true)
                effectiveTemplate.contains("/embed/{tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/embed/{tmdbId}", "/embedtv/{tmdbId}&s={season}&e={episode}", ignoreCase = true)
                effectiveTemplate.contains("/movie/{tmdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/movie/{tmdbId}", "/tv/{tmdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("/embed/movie/{imdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/embed/movie/{imdbId}", "/embed/tv/{imdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("/embed/movie?imdb={imdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/embed/movie?imdb={imdbId}", "/embed/tv?imdb={imdbId}&season={season}&episode={episode}", ignoreCase = true)
                effectiveTemplate.contains("/movie/imdb/{imdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/movie/imdb/{imdbId}", "/tv/imdb/{imdbId}/{season}/{episode}", ignoreCase = true)
                effectiveTemplate.contains("/stream/movie/{imdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/stream/movie/{imdbId}", "/stream/series/{imdbId}:{season}:{episode}", ignoreCase = true)
                effectiveTemplate.contains("/movie/{imdbId}", ignoreCase = true) ->
                    effectiveTemplate.replace("/movie/{imdbId}", "/tv/{imdbId}/{season}/{episode}", ignoreCase = true)
                else -> effectiveTemplate
            }
        }
        val encodedTitle = URLEncoder.encode(metadata.displayTitle, "UTF-8")
        return effectiveTemplate
            .replace("{baseUrl}", baseUrl.trimEnd('/'))
            .replace("{title}", metadata.displayTitle)
            .replace("{titleEncoded}", encodedTitle)
            .replace("{year}", metadata.year?.toString().orEmpty())
            .replace("{imdbId}", metadata.imdbId.orEmpty())
            .replace("{tmdbId}", metadata.tmdbId.orEmpty())
            .replace("{tvmazeId}", metadata.tvmazeId.orEmpty())
            .replace("{season}", s.toString())
            .replace("{episode}", e.toString())
            .replace("{seasonPadded}", s.toString().padStart(2, '0'))
            .replace("{episodePadded}", e.toString().padStart(2, '0'))
    }

    internal suspend fun runSingleProvider(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        return runCatching {
            val mode = provider.extract.mode.lowercase()
            // Hardcoded URL Guard: reject static single-movie/episode URLs that would hijack unrelated titles
            if (mode in setOf("css", "webview_sniffer", "json_api") &&
                !hasDynamicPlaceholder(provider.search.urlTemplate)
            ) {
                return ProviderResult.Error(
                    provider.id,
                    "Skipped hardcoded URL (needs {tmdbId}, {imdbId}, or {titleEncoded})",
                )
            }
            when (mode) {
                "stremio_addon" -> runStremioAddon(provider, metadata, season, episode)
                "archive_org" -> runArchiveOrg(provider, metadata)
                "kisskh" -> runKissKh(provider, metadata, season, episode)
                "json_api" -> runJsonApi(provider, metadata, season, episode)
                "webview_sniffer" -> runWebViewSniffer(provider, metadata, season, episode)
                else -> runCssHtml(provider, metadata, season, episode)
            }
        }.getOrElse { t ->
            if (t is CancellationException) throw t
            ProviderResult.Error(provider.id, t.message ?: "Provider execution failed")
        }
    }

    private suspend fun runWebViewSniffer(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        val sniffer = streamSniffer
            ?: return ProviderResult.Error(provider.id, "WebView sniffer unavailable in this environment")

        val template = provider.search.urlTemplate.trim()
        if (template.contains("{imdbId}", ignoreCase = true) && metadata.imdbId.isNullOrBlank()) {
            return ProviderResult.Empty(provider.id)
        }
        if (template.contains("{tmdbId}", ignoreCase = true) && metadata.tmdbId.isNullOrBlank()) {
            return ProviderResult.Empty(provider.id)
        }
        val renderedUrl = renderTemplate(template, provider.baseUrl, metadata, season, episode)
        if (!renderedUrl.startsWith("http://", true) && !renderedUrl.startsWith("https://", true)) {
            return ProviderResult.Error(provider.id, "Invalid rendered URL: $renderedUrl")
        }

        val isSearchBasedSite = provider.search.resultSelector.isNotBlank() &&
            !provider.search.resultSelector.contains("iframe", ignoreCase = true)

        // If a non-iframe resultSelector is configured, resolve the detail page via HTML search first
        val pageToSniff = if (isSearchBasedSite) {
            val isSeries = metadata.contentType == ContentType.SERIES_EPISODE
            val targetEp = (episode ?: 1).coerceAtLeast(1)

            fun pickFromSearchHtml(html: String): Pair<String, Boolean>? {
                val doc = Jsoup.parse(html, provider.baseUrl)
                val titleMatched = doc.select(provider.search.resultSelector)
                    .take(60)
                    .mapNotNull { el ->
                        val href = el.absUrl(provider.search.hrefAttr).ifBlank { el.attr(provider.search.hrefAttr) }
                        if (href.isBlank()) return@mapNotNull null
                        val candidateTitle = el.attr(provider.search.titleAttr).ifBlank { el.text() }.trim()
                        if (isTitleAndYearMatch(
                                expectedTitle = metadata.displayTitle,
                                expectedYear = metadata.year,
                                candidateTitle = candidateTitle,
                                allowLaterYear = isSeries,
                            )
                        ) {
                            href to candidateTitle
                        } else {
                            null
                        }
                    }
                if (titleMatched.isEmpty()) return null

                // 1. Prefer candidates that already match the exact requested episode (e.g. Laroza / Fussshaaar)
                val exactEpMatches = titleMatched.filter { (_, title) ->
                    if (!isSeries) {
                        true
                    } else {
                        EPISODE_NUMBER_REGEX.containsMatchIn(title) &&
                            matchesRequestedEpisodeIfSeries(metadata.contentType, targetEp, title)
                    }
                }
                if (exactEpMatches.isNotEmpty()) {
                    if (isSeries && (season ?: 1) > 1) {
                        exactEpMatches.firstOrNull { (_, title) -> matchesRequestedSeasonHint(season, title) }
                            ?.let { return it.first to true }
                    }
                    return exactEpMatches.first().first to true
                }

                // 2. For series sites (MySeed / Asia2TV / AraDramaTV / GogoAnime), search returns the series page
                // or newest episode page — return it with exactEpisodeMatched=false so Hop 2 resolves the exact episode!
                if (isSeries) {
                    if ((season ?: 1) > 1) {
                        titleMatched.firstOrNull { (_, title) -> matchesRequestedSeasonHint(season, title) }
                            ?.let { return it.first to false }
                    }
                    return titleMatched.first().first to false
                }
                return null
            }

            val searchHtml = fetchBody(renderedUrl, provider.headers)
                ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge on search")
            var searchPick = pickFromSearchHtml(searchHtml)

            // Arabic hamza fallback: many Arabic sites index "اوي" without hamza while TMDB uses "أوي"
            if (searchPick == null && template.contains("{titleEncoded}", ignoreCase = true)) {
                val normalizedQuery = normalizeArabicSearchQuery(metadata.displayTitle)
                if (normalizedQuery.isNotBlank() && normalizedQuery != metadata.displayTitle) {
                    val fallbackMeta = metadata.copy(displayTitle = normalizedQuery)
                    val fallbackUrl = renderTemplate(template, provider.baseUrl, fallbackMeta, season, episode)
                    val fallbackHtml = fetchBodyOrNull(fallbackUrl, provider.headers)
                    if (!fallbackHtml.isNullOrBlank()) {
                        searchPick = pickFromSearchHtml(fallbackHtml)
                    }
                }
            }

            val (initialDetailUrl, exactEpisodeMatched) = searchPick ?: return ProviderResult.Empty(provider.id)

            // Hop 2: If this is a series and Hop 1 landed on a series page or sibling episode (e.g. ep 30),
            // fetch that page and pick the exact episode link (e.g. "الحلقة 1" / "Episode 1").
            val resolvedDetailUrl = if (isSeries && !exactEpisodeMatched) {
                val detailHtml = fetchBodyOrNull(initialDetailUrl, provider.headers)
                if (!detailHtml.isNullOrBlank()) {
                    findEpisodeLinkInPage(detailHtml, initialDetailUrl, targetEp, metadata.displayTitle) ?: initialDetailUrl
                } else {
                    initialDetailUrl
                }
            } else {
                initialDetailUrl
            }

            normalizePlayerWatchUrl(resolvedDetailUrl)
        } else {
            renderedUrl
        }

        // For multi-server sites (MySeed / Fussshaaar / Laroza / TukTuk / Asia2TV), extract up to 3
        // additional embed server URLs from the watch page HTML and sniff them in parallel with the main page!
        val extraEmbedUrls = if (isSearchBasedSite) {
            val watchHtml = fetchBodyOrNull(pageToSniff, provider.headers)
            if (!watchHtml.isNullOrBlank()) {
                extractEmbedServerUrls(watchHtml, pageToSniff).take(3)
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        val allSniffTasks = coroutineScope {
            val mainTask = async(Dispatchers.IO) {
                "" to sniffer.sniff(pageToSniff, provider.headers, SNIFFER_TIMEOUT_MS)
            }
            val embedTasks = extraEmbedUrls.map { embedUrl ->
                async(Dispatchers.IO) {
                    val embedHeaders = provider.headers + ("Referer" to pageToSniff)
                    val hostTag = extractShortHostLabel(embedUrl)
                    hostTag to sniffer.sniff(embedUrl, embedHeaders, MULTI_SERVER_SNIFFER_TIMEOUT_MS)
                }
            }
            listOf(mainTask) + embedTasks
        }.awaitAll()

        val allCandidates = mutableListOf<StreamCandidate>()
        var firstBlockedReason: String? = null
        for ((hostTag, sniffed) in allSniffTasks) {
            if (sniffed.blockedReason != null && firstBlockedReason == null) {
                firstBlockedReason = sniffed.blockedReason
            }
            sniffed.streams.forEach { s ->
                val label = if (hostTag.isNotBlank()) "${provider.name} • $hostTag" else "${provider.name} (Sniffed)"
                allCandidates.add(
                    StreamCandidate(
                        sourceName = label,
                        streamUrl = s.url,
                        qualityLabel = inferQualityLabel(s.url),
                        headers = s.headers,
                        isDirectM3u = false,
                    ),
                )
            }
        }
        val candidates = allCandidates.distinctBy { it.streamUrl }

        return when {
            candidates.isNotEmpty() -> ProviderResult.Success(provider.id, candidates)
            firstBlockedReason != null -> ProviderResult.Blocked(provider.id, firstBlockedReason)
            else -> ProviderResult.Empty(provider.id)
        }
    }

    internal fun extractEmbedServerUrls(html: String, pageUrl: String): List<String> {
        val doc = Jsoup.parse(html, pageUrl)
        val rawUrls = mutableListOf<String>()
        doc.select("iframe[src]").forEach { el ->
            val u = el.absUrl("src").ifBlank { el.attr("src") }.trim()
            if (u.isNotBlank()) rawUrls.add(u)
        }
        for (attr in listOf("data-embed-url", "data-url", "data-src")) {
            doc.select("[$attr]").forEach { el ->
                val u = el.absUrl(attr).ifBlank { el.attr(attr) }.trim()
                if (u.isNotBlank()) rawUrls.add(u)
            }
        }

        val pageHost = runCatching { java.net.URI(pageUrl).host.orEmpty().lowercase() }.getOrDefault("")
        return rawUrls.mapNotNull { raw ->
            val decoded = decodeEmbeddedProxyUrl(raw)
            if (!decoded.startsWith("http://", true) && !decoded.startsWith("https://", true)) {
                return@mapNotNull null
            }
            val lower = decoded.lowercase()
            if (decoded == pageUrl) return@mapNotNull null
            if (NON_EMBED_URL_PATTERNS.any { lower.contains(it) }) return@mapNotNull null
            val host = runCatching { java.net.URI(decoded).host.orEmpty().lowercase() }.getOrDefault("")
            // Skip same-host navigation links (e.g. /selary/, /category/) while keeping /vids.php or external embeds
            if (host == pageHost && !lower.contains("vid") && !lower.contains("embed") && !lower.contains("player")) {
                return@mapNotNull null
            }
            decoded
        }.distinct()
    }

    internal fun decodeEmbeddedProxyUrl(url: String): String {
        val idMatch = Regex("""[?&]id=([A-Za-z0-9+/=_-]{16,})""").find(url) ?: return url
        val b64 = idMatch.groupValues[1]
        val padded = when (b64.length % 4) {
            2 -> "$b64=="
            3 -> "$b64="
            else -> b64
        }
        val decoded = runCatching {
            String(java.util.Base64.getUrlDecoder().decode(padded), Charsets.UTF_8)
        }.getOrElse {
            runCatching {
                String(java.util.Base64.getDecoder().decode(padded), Charsets.UTF_8)
            }.getOrNull()
        }?.trim().orEmpty()
        return if (decoded.startsWith("http://", true) || decoded.startsWith("https://", true)) {
            decoded
        } else {
            url
        }
    }

    private fun extractShortHostLabel(url: String): String {
        val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
            .removePrefix("www.")
            .removePrefix("m.")
        val base = host.substringBefore('.').trim()
        return base.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    internal fun findEpisodeLinkInPage(
        html: String,
        baseUrl: String,
        targetEpisode: Int,
        expectedTitle: String = "",
    ): String? {
        val doc = Jsoup.parse(html, baseUrl)
        val epRegex = Regex(
            """(?:^|[^\d])(?:الحلقة|حلقة|episode|ep\.?|e)\s*0*$targetEpisode(?:[^\d]|$)""",
            RegexOption.IGNORE_CASE,
        )
        val expectedTokens = normalizeMatchTokens(expectedTitle).toSet()
        val candidates = doc.select("a[href]").mapNotNull { el ->
            val href = el.absUrl("href").ifBlank { el.attr("href") }.trim()
            if (!href.startsWith("http://", true) && !href.startsWith("https://", true)) {
                return@mapNotNull null
            }
            val label = listOf(el.text(), el.attr("title"), el.attr("aria-label"))
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
            if (label.isBlank() || !epRegex.containsMatchIn(label)) return@mapNotNull null

            val labelTokens = normalizeMatchTokens(label)
            val matchesExpectedTitle = expectedTokens.isNotEmpty() &&
                expectedTokens.any { it in labelTokens }
            val isShortEpisodeButton = label.split(Regex("""\s+""")).size <= 3

            // Reject sidebar recommendations for unrelated shows (e.g. "مسلسل عالم ... الحلقة 5")
            if (!matchesExpectedTitle && !isShortEpisodeButton) {
                return@mapNotNull null
            }
            val score = if (matchesExpectedTitle) 2 else 1
            score to href
        }
        return candidates.maxByOrNull { it.first }?.second
    }

    internal fun normalizePlayerWatchUrl(url: String): String {
        // Arabic PHP-video sites (Laroza / Prstej / Fussshaaar): video.php?vid= or watch.php?vid= -> play.php?vid=
        if (url.contains("/video.php?vid=", ignoreCase = true)) {
            return url.replace("/video.php?vid=", "/play.php?vid=", ignoreCase = true)
        }
        if (url.contains("/watch.php?vid=", ignoreCase = true)) {
            return url.replace("/watch.php?vid=", "/play.php?vid=", ignoreCase = true)
        }
        // MySeed.tv hosts the actual video iframe on <detail-url>/watch/
        if (url.contains("myseed.", ignoreCase = true) &&
            !url.trimEnd('/').endsWith("/watch", ignoreCase = true)
        ) {
            return url.trimEnd('/') + "/watch/"
        }
        return url
    }

    internal fun matchesRequestedEpisodeIfSeries(
        contentType: ContentType,
        requestedEpisode: Int?,
        candidateTitle: String,
    ): Boolean {
        if (contentType != ContentType.SERIES_EPISODE) return true
        val targetEp = (requestedEpisode ?: 1).coerceAtLeast(1)
        val match = EPISODE_NUMBER_REGEX.find(candidateTitle) ?: return true
        val foundEp = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.toIntOrNull() ?: return true
        return foundEp == targetEp
    }

    private suspend fun runKissKh(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        val sniffer = streamSniffer
            ?: return ProviderResult.Error(provider.id, "WebView sniffer unavailable in this environment")

        val base = provider.baseUrl.trimEnd('/').ifBlank { "https://kisskh.co" }
        val encodedTitle = URLEncoder.encode(metadata.displayTitle, "UTF-8").replace("+", "%20")
        val searchUrl = "$base/api/DramaList/Search?q=$encodedTitle"
        val searchBody = fetchBody(searchUrl, provider.headers)
            ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge")

        val results = runCatching { json.parseToJsonElement(searchBody).jsonArray }.getOrNull()
            ?: return ProviderResult.Empty(provider.id)

        val targetSeason = (season ?: 1).coerceAtLeast(1)
        val targetEpisode = if (metadata.contentType == ContentType.SERIES_EPISODE) {
            (episode ?: 1).coerceAtLeast(1)
        } else {
            1
        }

        val isSeries = metadata.contentType == ContentType.SERIES_EPISODE
        val matchedDrama = results.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            .firstOrNull { obj ->
                val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
                val seasonHintMatch = if (targetSeason > 1) {
                    title.contains("season $targetSeason", ignoreCase = true) ||
                        title.contains("s$targetSeason", ignoreCase = true)
                } else {
                    !Regex("""\bseason\s+[2-9]\b""", RegexOption.IGNORE_CASE).containsMatchIn(title)
                }
                seasonHintMatch && isTitleAndYearMatch(metadata.displayTitle, metadata.year, title, allowLaterYear = isSeries)
            }
            ?: results.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                .firstOrNull { obj ->
                    val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
                    isTitleAndYearMatch(metadata.displayTitle, metadata.year, title, allowLaterYear = isSeries)
                }
            ?: return ProviderResult.Empty(provider.id)

        val dramaId = matchedDrama["id"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
            ?: return ProviderResult.Empty(provider.id)
        val dramaTitle = matchedDrama["title"]?.jsonPrimitive?.content?.trim().orEmpty()
            .replace(Regex("""[^A-Za-z0-9]+"""), "-")
            .trim('-')
            .ifBlank { "Drama" }

        val detailBody = fetchBody("$base/api/DramaList/Drama/$dramaId?isq=false", provider.headers)
            ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge on drama detail")

        val episodes = runCatching {
            json.parseToJsonElement(detailBody).jsonObject["episodes"]?.jsonArray
        }.getOrNull() ?: return ProviderResult.Empty(provider.id)

        val matchedEp = episodes.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            .firstOrNull { epObj ->
                val num = epObj["number"]?.jsonPrimitive?.content?.toDoubleOrNull()?.toInt()
                num == targetEpisode
            }
            ?: if (metadata.contentType == ContentType.MOVIE) {
                episodes.firstOrNull()?.let { runCatching { it.jsonObject }.getOrNull() }
            } else {
                null
            }
            ?: return ProviderResult.Empty(provider.id)

        val epId = matchedEp["id"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
            ?: return ProviderResult.Empty(provider.id)

        val watchUrl = "$base/Drama/$dramaTitle/Episode-$targetEpisode?id=$dramaId&ep=$epId"
        val sniffed = sniffer.sniff(watchUrl, provider.headers, SNIFFER_TIMEOUT_MS)
        if (sniffed.blockedReason != null) {
            return ProviderResult.Blocked(provider.id, sniffed.blockedReason)
        }
        val candidates = sniffed.streams.map { s ->
            StreamCandidate(
                sourceName = "${provider.name} (Sniffed)",
                streamUrl = s.url,
                qualityLabel = inferQualityLabel(s.url),
                headers = s.headers,
                isDirectM3u = false,
            )
        }.distinctBy { it.streamUrl }

        return if (candidates.isNotEmpty()) {
            ProviderResult.Success(provider.id, candidates)
        } else {
            ProviderResult.Empty(provider.id)
        }
    }

    private suspend fun runArchiveOrg(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
    ): ProviderResult {
        val base = provider.baseUrl.trimEnd('/').ifBlank { "https://archive.org" }
        val encodedTitle = URLEncoder.encode(metadata.displayTitle, "UTF-8")
        val searchUrl = if (provider.search.urlTemplate.isNotBlank()) {
            renderTemplate(provider.search.urlTemplate, base, metadata, null, null)
        } else {
            "$base/advancedsearch.php?q=title:($encodedTitle)+AND+mediatype:movies&fl[]=identifier,title,year&rows=5&output=json"
        }

        val searchBody = fetchBody(searchUrl, provider.headers)
            ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge")

        val searchRoot = json.parseToJsonElement(searchBody).jsonObject
        val docs = searchRoot["response"]?.jsonObject?.get("docs")?.jsonArray
            ?: return ProviderResult.Empty(provider.id)

        val candidates = mutableListOf<StreamCandidate>()
        for (docElem in docs.take(5)) {
            val docObj = runCatching { docElem.jsonObject }.getOrNull() ?: continue
            val identifier = docObj["identifier"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val docTitle = docObj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
            val docYear = docObj["year"]?.jsonPrimitive?.content?.trim()?.toIntOrNull()
                ?: extractYearFromText(docTitle)
                ?: extractYearFromText(identifier)

            // Reject unrelated Archive.org items (wrong movie title or wrong year)
            if (!isTitleAndYearMatch(metadata.displayTitle, metadata.year, docTitle.ifBlank { identifier }, docYear)) {
                continue
            }

            val filesBody = fetchBodyOrNull("$base/metadata/$identifier/files", provider.headers)
                ?: continue
            val files = runCatching { json.parseToJsonElement(filesBody).jsonObject["result"]?.jsonArray }.getOrNull()
                ?: continue

            val videoFiles = files.mapNotNull { fElem ->
                val fObj = runCatching { fElem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val fileName = fObj["name"]?.jsonPrimitive?.content?.trim() ?: return@mapNotNull null
                val lower = fileName.lowercase()
                if (!lower.endsWith(".mp4") && !lower.endsWith(".m3u8") && !lower.endsWith(".mkv") && !lower.endsWith(".webm")) {
                    return@mapNotNull null
                }
                if (lower.contains(".thumbs/") || isSuspiciousNonFeatureLabel(lower)) {
                    return@mapNotNull null
                }
                // For full movies, skip short clips (< 10 min) or tiny files (< 15 MB) when metadata reports them
                if (metadata.contentType == ContentType.MOVIE) {
                    val lengthSec = fObj["length"]?.jsonPrimitive?.content?.toDoubleOrNull()
                    if (lengthSec != null && lengthSec in 1.0..599.0) return@mapNotNull null
                    val sizeBytes = fObj["size"]?.jsonPrimitive?.content?.toLongOrNull()
                    if (sizeBytes != null && sizeBytes in 1L until 15_000_000L) return@mapNotNull null
                }
                val height = fObj["height"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                val quality = when {
                    height >= 2160 -> "4K"
                    height >= 1080 -> "1080p"
                    height >= 720 -> "720p"
                    height >= 480 -> "480p"
                    lower.endsWith(".m3u8") -> "HLS"
                    else -> "MP4"
                }
                val encodedPath = fileName.split("/").joinToString("/") { seg ->
                    URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
                }
                val streamUrl = "$base/download/$identifier/$encodedPath"
                Triple(height, quality, StreamCandidate(
                    sourceName = if (docTitle.isNotBlank()) "${provider.name} • ${docTitle.take(36)}" else provider.name,
                    streamUrl = streamUrl,
                    qualityLabel = quality,
                    headers = provider.headers,
                    isDirectM3u = false,
                ))
            }.sortedByDescending { it.first }

            videoFiles.take(2).forEach { candidates.add(it.third) }
            if (candidates.size >= 4) break
        }

        val unique = candidates.distinctBy { it.streamUrl }
        return if (unique.isEmpty()) ProviderResult.Empty(provider.id)
        else ProviderResult.Success(provider.id, unique)
    }

    private suspend fun runStremioAddon(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        val imdbId = metadata.imdbId?.takeIf { it.startsWith("tt") }
            ?: return ProviderResult.Empty(provider.id)

        val base = provider.baseUrl.trimEnd('/').removeSuffix("/manifest.json")
        val template = provider.search.urlTemplate.trim()
        val isSeries = metadata.contentType == ContentType.SERIES_EPISODE
        val useCustomTemplate = template.isNotBlank() &&
            template.contains("/stream/", ignoreCase = true) &&
            !template.contains("/catalog/", ignoreCase = true) &&
            (!isSeries || template.contains("{season}", ignoreCase = true) || template.contains("/series/", ignoreCase = true))

        val url = if (useCustomTemplate) {
            renderTemplate(template, base, metadata, season, episode)
        } else if (!isSeries) {
            "$base/stream/movie/$imdbId.json"
        } else {
            val s = (season ?: 1).coerceAtLeast(1)
            val e = (episode ?: 1).coerceAtLeast(1)
            "$base/stream/series/$imdbId:$s:$e.json"
        }

        val body = fetchBody(url, provider.headers)
            ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge")

        val root = json.parseToJsonElement(body).jsonObject
        val streams = root["streams"]?.jsonArray ?: return ProviderResult.Empty(provider.id)

        var skippedTorrentOnly = 0
        val candidates = streams.mapNotNull { elem ->
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
            val streamUrl = obj["url"]?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            if (streamUrl == null) {
                if (obj["infoHash"] != null) skippedTorrentOnly++
                return@mapNotNull null
            }
            val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty()
            val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
            val labelText = listOf(name, title).filter { it.isNotBlank() }.joinToString(" • ")
            if (isSuspiciousNonFeatureLabel("$labelText $streamUrl")) return@mapNotNull null
            val quality = inferQualityLabel("$labelText $streamUrl")

            val reqHeaders = buildMap {
                putAll(provider.headers)
                obj["behaviorHints"]?.jsonObject
                    ?.get("proxyHeaders")?.jsonObject
                    ?.get("request")?.jsonObject
                    ?.forEach { (k, v) ->
                        runCatching { put(k, v.jsonPrimitive.content) }
                    }
                // Match player User-Agent required by Stremio redirect workers (e.g. NoTorrent MPV/VLC streams)
                if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    val lowerLabel = labelText.lowercase()
                    when {
                        lowerLabel.contains("vlc") -> put("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
                        lowerLabel.contains("mpv") -> put("User-Agent", "mpv 0.37.0")
                        else -> put("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
                    }
                }
            }

            StreamCandidate(
                sourceName = if (labelText.isNotBlank()) "${provider.name} ($labelText)" else provider.name,
                streamUrl = streamUrl,
                qualityLabel = quality,
                headers = reqHeaders,
                isDirectM3u = false,
            )
        }.distinctBy { it.streamUrl }

        return when {
            candidates.isNotEmpty() -> ProviderResult.Success(provider.id, candidates)
            skippedTorrentOnly > 0 -> ProviderResult.Error(
                provider.id,
                "Addon returned $skippedTorrentOnly torrent/infoHash stream(s) only (no direct HTTP URL)",
            )
            else -> ProviderResult.Empty(provider.id)
        }
    }

    private suspend fun runJsonApi(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        val url = renderTemplate(provider.search.urlTemplate, provider.baseUrl, metadata, season, episode)
        val body = fetchBody(url, provider.headers)
            ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge")

        val root = json.parseToJsonElement(body)
        val targetElement = if (provider.extract.streamSelector.isBlank()) {
            root
        } else {
            traverseJsonPath(root, provider.extract.streamSelector)
        } ?: return ProviderResult.Empty(provider.id)

        val urlField = provider.extract.streamAttr.ifBlank { "url" }
        val candidates = mutableListOf<StreamCandidate>()

        fun extractFromObject(obj: JsonObject) {
            val streamUrl = obj[urlField]?.jsonPrimitive?.content?.trim() ?: return
            if (!streamUrl.startsWith("http://", true) && !streamUrl.startsWith("https://", true)) return
            val titleHint = obj["title"]?.jsonPrimitive?.content
                ?: obj["name"]?.jsonPrimitive?.content
                ?: obj["label"]?.jsonPrimitive?.content
                ?: ""
            val qualityHint = obj["quality"]?.jsonPrimitive?.content ?: ""
            val quality = qualityHint.ifBlank { inferQualityLabel("$titleHint $streamUrl") }
            candidates.add(
                StreamCandidate(
                    sourceName = if (titleHint.isNotBlank()) "${provider.name} • $titleHint" else provider.name,
                    streamUrl = streamUrl,
                    qualityLabel = quality,
                    headers = provider.headers,
                    isDirectM3u = false,
                ),
            )
        }

        when (targetElement) {
            is JsonArray -> targetElement.forEach { elem ->
                runCatching { elem.jsonObject }.getOrNull()?.let(::extractFromObject)
            }
            is JsonObject -> extractFromObject(targetElement)
            else -> Unit
        }

        if (candidates.isEmpty() && !provider.extract.regexFallback.isNullOrBlank()) {
            val regex = Regex(provider.extract.regexFallback!!)
            regex.findAll(body).take(6).forEach { match ->
                candidates.add(
                    StreamCandidate(
                        sourceName = provider.name,
                        streamUrl = match.value,
                        qualityLabel = inferQualityLabel(match.value),
                        headers = provider.headers,
                        isDirectM3u = false,
                    ),
                )
            }
        }

        return if (candidates.isEmpty()) ProviderResult.Empty(provider.id)
        else ProviderResult.Success(provider.id, candidates.distinctBy { it.streamUrl })
    }

    private suspend fun runCssHtml(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        val template = provider.search.urlTemplate.trim()
        if (template.contains("{imdbId}", ignoreCase = true) && metadata.imdbId.isNullOrBlank()) {
            return ProviderResult.Empty(provider.id)
        }
        if (template.contains("{tmdbId}", ignoreCase = true) && metadata.tmdbId.isNullOrBlank()) {
            return ProviderResult.Empty(provider.id)
        }
        val searchUrl = renderTemplate(
            template,
            provider.baseUrl,
            metadata,
            season,
            episode,
        )
        val searchHtml = fetchBody(searchUrl, provider.headers)
            ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge detected")

        val targetHtml = if (provider.search.resultSelector.isNotBlank()) {
            val doc = Jsoup.parse(searchHtml, provider.baseUrl)
            val isIdBasedLookup = provider.search.urlTemplate.contains("{imdbId}", ignoreCase = true) ||
                provider.search.urlTemplate.contains("{tmdbId}", ignoreCase = true) ||
                provider.search.resultSelector.contains("iframe", ignoreCase = true)

            val matchedHref = if (isIdBasedLookup) {
                doc.selectFirst(provider.search.resultSelector)
                    ?.absUrl(provider.search.hrefAttr)
                    ?.takeIf { it.isNotBlank() }
            } else {
                doc.select(provider.search.resultSelector)
                    .take(60)
                    .firstNotNullOfOrNull { el ->
                        val href = el.absUrl(provider.search.hrefAttr).ifBlank { el.attr(provider.search.hrefAttr) }
                        if (href.isBlank()) return@firstNotNullOfOrNull null
                        val candidateTitle = el.attr(provider.search.titleAttr).ifBlank { el.text() }.trim()
                        if (isTitleAndYearMatch(metadata.displayTitle, metadata.year, candidateTitle) &&
                            matchesRequestedEpisodeIfSeries(metadata.contentType, episode, candidateTitle)
                        ) {
                            href
                        } else {
                            null
                        }
                    }
            } ?: return ProviderResult.Empty(provider.id)

            val resolvedDetailHref = if (matchedHref.contains("/video.php?vid=", ignoreCase = true)) {
                matchedHref.replace("/video.php?vid=", "/play.php?vid=", ignoreCase = true)
            } else {
                matchedHref
            }

            fetchBody(resolvedDetailHref, provider.headers)
                ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge on detail page")
        } else {
            searchHtml
        }

        val candidates = mutableListOf<StreamCandidate>()
        val iframeUrlsToInspect = mutableListOf<String>()
        if (provider.extract.streamSelector.isNotBlank()) {
            val detailDoc = Jsoup.parse(targetHtml, provider.baseUrl)
            detailDoc.select(provider.extract.streamSelector).forEach { el ->
                val url = el.absUrl(provider.extract.streamAttr).ifBlank { el.attr(provider.extract.streamAttr) }
                if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                    val isIframe = el.tagName().equals("iframe", ignoreCase = true)
                    if (isIframe && !isLikelyDirectMediaUrl(url)) {
                        iframeUrlsToInspect.add(url)
                    } else {
                        candidates.add(
                            StreamCandidate(
                                sourceName = provider.name,
                                streamUrl = url,
                                qualityLabel = inferQualityLabel("${el.text()} $url"),
                                headers = provider.headers,
                                isDirectM3u = false,
                            ),
                        )
                    }
                }
            }
        }

        val fallbackRegex = provider.extract.regexFallback?.takeIf { it.isNotBlank() }?.let { Regex(it) }
        if (candidates.isEmpty() && fallbackRegex != null) {
            fallbackRegex.findAll(targetHtml).take(6).forEach { match ->
                val matchedUrl = match.groupValues.getOrNull(1)?.takeIf { it.startsWith("http", true) } ?: match.value
                if (isLikelyDirectMediaUrl(matchedUrl)) {
                    candidates.add(
                        StreamCandidate(
                            sourceName = provider.name,
                            streamUrl = matchedUrl,
                            qualityLabel = inferQualityLabel(matchedUrl),
                            headers = provider.headers,
                            isDirectM3u = false,
                        ),
                    )
                }
            }
        }

        // If the page only exposed an <iframe> embed, inspect it cleanly (never feed raw HTML to ExoPlayer)
        if (candidates.isEmpty() && iframeUrlsToInspect.isNotEmpty()) {
            val mediaRegex = fallbackRegex ?: DIRECT_MEDIA_REGEX
            for (iframeUrl in iframeUrlsToInspect.distinct().take(2)) {
                val iframeHeaders = provider.headers + ("Referer" to provider.baseUrl)
                val iframeHtml = fetchBodyOrNull(iframeUrl, iframeHeaders) ?: continue
                val iframeDoc = Jsoup.parse(iframeHtml, iframeUrl)
                iframeDoc.select("video source[src], video[src]").forEach { el ->
                    val src = el.absUrl("src").ifBlank { el.attr("src") }
                    if (src.startsWith("http://", true) || src.startsWith("https://", true)) {
                        candidates.add(
                            StreamCandidate(
                                sourceName = provider.name,
                                streamUrl = src,
                                qualityLabel = inferQualityLabel(src),
                                headers = iframeHeaders,
                                isDirectM3u = false,
                            ),
                        )
                    }
                }
                if (candidates.isEmpty()) {
                    mediaRegex.findAll(iframeHtml).take(4).forEach { match ->
                        val matchedUrl = match.groupValues.getOrNull(1)?.takeIf { it.startsWith("http", true) } ?: match.value
                        if (isLikelyDirectMediaUrl(matchedUrl)) {
                            candidates.add(
                                StreamCandidate(
                                    sourceName = provider.name,
                                    streamUrl = matchedUrl,
                                    qualityLabel = inferQualityLabel(matchedUrl),
                                    headers = iframeHeaders,
                                    isDirectM3u = false,
                                ),
                            )
                        }
                    }
                }
                if (candidates.isNotEmpty()) break
            }
        }

        // If static iframe HTML exposed no direct stream, fall back to headless WebView Sniffer for JS players
        if (candidates.isEmpty() && iframeUrlsToInspect.isNotEmpty() && streamSniffer != null) {
            for (iframeUrl in iframeUrlsToInspect.distinct().take(2)) {
                val iframeHeaders = provider.headers + ("Referer" to provider.baseUrl)
                val sniffed = streamSniffer.sniff(iframeUrl, iframeHeaders, SNIFFER_TIMEOUT_MS)
                if (sniffed.blockedReason != null) {
                    return ProviderResult.Blocked(provider.id, sniffed.blockedReason)
                }
                sniffed.streams.forEach { s ->
                    candidates.add(
                        StreamCandidate(
                            sourceName = "${provider.name} (Sniffed)",
                            streamUrl = s.url,
                            qualityLabel = inferQualityLabel(s.url),
                            headers = s.headers,
                            isDirectM3u = false,
                        ),
                    )
                }
                if (candidates.isNotEmpty()) break
            }
        }

        return when {
            candidates.isNotEmpty() -> ProviderResult.Success(provider.id, candidates.distinctBy { it.streamUrl })
            iframeUrlsToInspect.isNotEmpty() -> ProviderResult.Error(
                provider.id,
                "Embed iframe only (no direct MP4/HLS stream for ExoPlayer)",
            )
            else -> ProviderResult.Empty(provider.id)
        }
    }

    /**
     * Step-by-step diagnostic trace for the Admin Provider Lab so you can see exactly where
     * a provider succeeded or failed (URL template, HTTP status, CSS selector, Regex, Sniffer, Link Probe).
     */
    suspend fun diagnoseProvider(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int = 1,
        episode: Int = 1,
        runProbe: Boolean = true,
    ): ProviderDiagnosticReport = withContext(Dispatchers.IO) {
        val steps = mutableListOf<ProviderTraceStep>()
        val mode = provider.extract.mode.lowercase()
        steps.add(ProviderTraceStep("1. Config", "INFO", "Mode=$mode • Base=${provider.baseUrl}"))

        val renderedUrl = if (mode == "stremio_addon") {
            val imdb = metadata.imdbId?.takeIf { it.startsWith("tt") }
            if (imdb == null) {
                steps.add(ProviderTraceStep("2. Template", "FAIL", "Missing IMDb ID (tt...) required for stremio_addon"))
                return@withContext ProviderDiagnosticReport(provider.id, steps, ProviderResult.Empty(provider.id))
            }
            val base = provider.baseUrl.trimEnd('/').removeSuffix("/manifest.json")
            if (metadata.contentType == ContentType.MOVIE) "$base/stream/movie/$imdb.json"
            else "$base/stream/series/$imdb:$season:$episode.json"
        } else {
            renderTemplate(provider.search.urlTemplate, provider.baseUrl, metadata, season, episode)
        }
        steps.add(ProviderTraceStep("2. Rendered URL", "OK", renderedUrl))

        // Quick HTTP inspection for non-webview modes
        if (mode != "webview_sniffer") {
            val httpDiag = runCatching {
                val reqBuilder = Request.Builder().url(renderedUrl).get()
                provider.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                if (provider.headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    reqBuilder.header("User-Agent", "GlobeIPTV/1.3 (Android)")
                }
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    val mime = resp.header("Content-Type").orEmpty()
                    Triple(resp.code, mime, body)
                }
            }
            httpDiag.onFailure { err ->
                steps.add(ProviderTraceStep("3. HTTP Fetch", "FAIL", err.message ?: "Network error"))
            }.onSuccess { (code, mime, body) ->
                val lower = body.lowercase()
                val blocked = code == 403 || code == 429 || code == 503 ||
                    lower.contains("cf-turnstile") || lower.contains("just a moment...") || lower.contains("g-recaptcha")
                val status = when {
                    blocked -> "FAIL"
                    code in 200..299 -> "OK"
                    else -> "FAIL"
                }
                steps.add(
                    ProviderTraceStep(
                        "3. HTTP Fetch",
                        status,
                        "HTTP $code • ${mime.substringBefore(';')} • ${body.length} chars" +
                            if (blocked) " (Anti-bot / Blocked)" else "",
                    ),
                )
                if (mode == "css" && code in 200..299 && !blocked && provider.search.resultSelector.isNotBlank()) {
                    val doc = Jsoup.parse(body, provider.baseUrl)
                    val elems = doc.select(provider.search.resultSelector)
                    if (elems.isEmpty()) {
                        steps.add(
                            ProviderTraceStep(
                                "4. Search Selector",
                                "FAIL",
                                "Selector '${provider.search.resultSelector}' matched 0 elements",
                            ),
                        )
                    } else {
                        val sampleTitles = elems.take(3).map {
                            it.attr(provider.search.titleAttr).ifBlank { it.text() }.trim().take(35)
                        }
                        steps.add(
                            ProviderTraceStep(
                                "4. Search Selector",
                                "OK",
                                "Matched ${elems.size} element(s). Top: ${sampleTitles.joinToString(" | ")}",
                            ),
                        )
                    }
                }
            }
        }

        val rawResult = withTimeoutOrNull(PROVIDER_TIMEOUT_MS + SNIFFER_TIMEOUT_MS) {
            runSingleProvider(provider, metadata, season, episode)
        } ?: ProviderResult.Error(provider.id, "Timed out")

        when (rawResult) {
            is ProviderResult.Success -> {
                steps.add(
                    ProviderTraceStep(
                        "5. Extraction",
                        "OK",
                        "Found ${rawResult.candidates.size} candidate(s): ${rawResult.candidates.first().streamUrl.take(90)}",
                    ),
                )
                if (runProbe) {
                    val working = mutableListOf<StreamCandidate>()
                    rawResult.candidates.take(MAX_PROBES_PER_PROVIDER).forEachIndexed { idx, c ->
                        val verdict = probeStreamVerdict(c.streamUrl, c.headers, metadata.contentType)
                        val (st, label) = when (verdict) {
                            ProbeVerdict.VERIFIED -> "OK" to "Playable ✓ "
                            ProbeVerdict.INCONCLUSIVE -> "WARN" to "Unverified (kept for ExoPlayer) "
                            ProbeVerdict.DEAD -> "FAIL" to "Dead/Rejected ✗ "
                        }
                        steps.add(
                            ProviderTraceStep(
                                "6. Probe #${idx + 1}",
                                st,
                                label + c.streamUrl.take(85),
                            ),
                        )
                        if (verdict != ProbeVerdict.DEAD) working.add(c)
                    }
                    val finalRes = if (working.isNotEmpty()) {
                        ProviderResult.Success(provider.id, working)
                    } else {
                        ProviderResult.Error(provider.id, "All extracted links are dead (404/HTML/broken)")
                    }
                    return@withContext ProviderDiagnosticReport(provider.id, steps, finalRes)
                }
                return@withContext ProviderDiagnosticReport(provider.id, steps, rawResult)
            }
            is ProviderResult.Blocked -> {
                steps.add(ProviderTraceStep("5. Extraction", "FAIL", "Blocked: ${rawResult.reason}"))
            }
            is ProviderResult.Empty -> {
                val hint = if (mode == "css") " — Try switching mode to 'webview_sniffer' or adjusting resultSelector/streamSelector" else ""
                steps.add(ProviderTraceStep("5. Extraction", "WARN", "No streams extracted$hint"))
            }
            is ProviderResult.Error -> {
                steps.add(ProviderTraceStep("5. Extraction", "FAIL", rawResult.message))
            }
        }
        ProviderDiagnosticReport(provider.id, steps, rawResult)
    }

    /**
     * Auto-Detector for the Admin Provider Lab:
     * Inspects a site/search/embed URL (for either Movies or TV Series), detects its format
     * (Stremio / JSON API / CSS HTML / JS WebView), derives working selectors & regex,
     * and builds a ready-to-save ScraperProviderConfig + JSON.
     */
    suspend fun autoDetectProvider(
        rawUrl: String,
        sampleTitle: String = "Dune",
        sampleYear: Int? = 2021,
        sampleImdbId: String? = "tt1160419",
        isSeries: Boolean = false,
        sampleSeason: Int = 1,
        sampleEpisode: Int = 1,
    ): ProviderDiagnosticReport = withContext(Dispatchers.IO) {
        val steps = mutableListOf<ProviderTraceStep>()
        val trimmed = rawUrl.trim()
        val parsed = trimmed.toHttpUrlOrNull()
        if (parsed == null) {
            steps.add(ProviderTraceStep("1. URL Check", "FAIL", "Invalid URL: must start with http:// or https://"))
            return@withContext ProviderDiagnosticReport("auto", steps, ProviderResult.Error("auto", "Invalid URL"))
        }

        val baseUrl = "${parsed.scheme}://${parsed.host}" + if (parsed.port != 80 && parsed.port != 443) ":${parsed.port}" else ""
        val cleanId = parsed.host.removePrefix("www.").replace(Regex("[^a-zA-Z0-9]+"), "_").lowercase().trim('_')
        val displayName = parsed.host.removePrefix("www.").replaceFirstChar { it.uppercase() }
        val defaultHeaders = mapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36",
            "Accept-Language" to "en-US,en;q=0.9",
        )

        val meta = MetadataRecord(
            cacheKey = "autodetect|$cleanId|${if (isSeries) "SERIES" else "MOVIE"}",
            normalizedTitle = sampleTitle.lowercase(),
            year = sampleYear,
            contentType = if (isSeries) ContentType.SERIES_EPISODE else ContentType.MOVIE,
            displayTitle = sampleTitle,
            imdbId = sampleImdbId,
        )

        // Build dynamic template: generalize ANY IMDb ID, numeric TMDB ID, season/episode, or sample title
        var urlTemplate = generalizeUrlTemplate(
            rawUrl = trimmed,
            baseUrl = baseUrl,
            sampleTitle = sampleTitle,
            sampleImdbId = sampleImdbId,
            isSeries = isSeries,
            sampleSeason = sampleSeason,
            sampleEpisode = sampleEpisode,
        )

        // Case 1: Stremio Addon URL (/manifest.json or /stream/)
        if (trimmed.endsWith("/manifest.json", ignoreCase = true) || trimmed.contains("/stream/", ignoreCase = true)) {
            steps.add(ProviderTraceStep("1. Format", "OK", "Detected Stremio Addon endpoint (${if (isSeries) "Series S${sampleSeason}E${sampleEpisode}" else "Movie"})"))
            val suggested = ScraperProviderConfig(
                id = "${cleanId}_stremio",
                name = "$displayName (Stremio)",
                enabled = true,
                priority = 10,
                supports = listOf("movie", "series"),
                baseUrl = trimmed.substringBefore("/manifest.json").substringBefore("/stream/").trimEnd('/'),
                headers = mapOf("Accept" to "application/json"),
                search = ScraperSearchConfig(urlTemplate = ""),
                extract = ScraperExtractConfig(mode = "stremio_addon"),
            )
            val diag = diagnoseProvider(suggested, meta, season = sampleSeason, episode = sampleEpisode, runProbe = false)
            return@withContext diag.copy(steps = steps + diag.steps, suggestedConfig = suggested)
        }

        // Fetch the page with OkHttp first
        val fetched = runCatching {
            val req = Request.Builder().url(trimmed).header("User-Agent", defaultHeaders["User-Agent"]!!).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                Triple(resp.code, resp.header("Content-Type").orEmpty(), resp.body?.string().orEmpty())
            }
        }.getOrNull()

        if (fetched == null) {
            steps.add(ProviderTraceStep("1. Fetch", "FAIL", "Could not connect to $trimmed"))
            return@withContext ProviderDiagnosticReport(cleanId, steps, ProviderResult.Error(cleanId, "Connection failed"))
        }

        val (code, mime, body) = fetched
        steps.add(ProviderTraceStep("1. Fetch", if (code in 200..299) "OK" else "FAIL", "HTTP $code • ${mime.substringBefore(';')} • ${body.length} chars"))

        if (code == 403 || code == 429 || code == 503 || body.lowercase().contains("cf-turnstile")) {
            steps.add(ProviderTraceStep("2. Protection", "FAIL", "Site returned HTTP $code / anti-bot challenge"))
            return@withContext ProviderDiagnosticReport(cleanId, steps, ProviderResult.Blocked(cleanId, "HTTP $code / anti-bot"))
        }

        // Case 2: JSON API response
        val trimmedBody = body.trimStart()
        if (trimmedBody.startsWith("{") || trimmedBody.startsWith("[")) {
            steps.add(ProviderTraceStep("2. Format", "OK", "Detected JSON API response"))
            val rootEl = runCatching { json.parseToJsonElement(trimmedBody) }.getOrNull()
            val detectedArrayKey = (rootEl as? JsonObject)?.entries?.firstOrNull { it.value is JsonArray }?.key.orEmpty()
            val suggested = ScraperProviderConfig(
                id = "${cleanId}_api",
                name = "$displayName (JSON API)",
                enabled = true,
                priority = 10,
                supports = listOf("movie", "series"),
                baseUrl = baseUrl,
                headers = mapOf("Accept" to "application/json"),
                search = ScraperSearchConfig(urlTemplate = urlTemplate),
                extract = ScraperExtractConfig(
                    mode = "json_api",
                    streamSelector = detectedArrayKey,
                    streamAttr = "url",
                    regexFallback = DEFAULT_REGEX_FALLBACK,
                ),
            )
            val diag = diagnoseProvider(suggested, meta, runProbe = false)
            return@withContext diag.copy(steps = steps + diag.steps, suggestedConfig = suggested)
        }

        // Case 3: HTML page — inspect DOM for direct video, media regex, iframes, or search result links
        val doc = Jsoup.parse(body, baseUrl)
        val hasDirectVideoTag = doc.select("video source[src], video[src]").isNotEmpty()
        val hasDirectRegexMatch = DIRECT_MEDIA_REGEX.containsMatchIn(body)
        val iframes = doc.select("iframe[src]")

        // NEVER emit a hardcoded single-movie watch URL as urlTemplate: synthesize the site's real search template!
        var synthesizedSearchSelector = ""
        if (!hasDynamicPlaceholder(urlTemplate)) {
            val (searchTpl, searchSel) = discoverSearchTemplateFromHtml(doc, baseUrl, trimmed)
            urlTemplate = searchTpl
            synthesizedSearchSelector = searchSel
            steps.add(
                ProviderTraceStep(
                    "1b. Template Generalized",
                    "OK",
                    "Converted watch page into dynamic search template: $urlTemplate (selector: $searchSel)",
                ),
            )
        }

        if (hasDirectVideoTag || hasDirectRegexMatch) {
            steps.add(ProviderTraceStep("2. Direct Media", "OK", "Found direct media in static HTML (no JS needed)"))
            val suggested = ScraperProviderConfig(
                id = cleanId,
                name = displayName,
                enabled = true,
                priority = 10,
                supports = listOf("movie", "series"),
                baseUrl = baseUrl,
                headers = defaultHeaders,
                search = ScraperSearchConfig(
                    urlTemplate = urlTemplate,
                    resultSelector = synthesizedSearchSelector,
                    hrefAttr = "href",
                ),
                extract = ScraperExtractConfig(
                    mode = "css",
                    streamSelector = if (hasDirectVideoTag) "video source[src], video[src]" else "",
                    streamAttr = "src",
                    regexFallback = DEFAULT_REGEX_FALLBACK,
                ),
            )
            val diag = diagnoseProvider(suggested, meta, runProbe = false)
            return@withContext diag.copy(steps = steps + diag.steps, suggestedConfig = suggested)
        }

        // Check if this looks like a Search Results page with links matching sampleTitle
        val matchingAnchor = doc.select("a[href]").firstOrNull { el ->
            val t = el.attr("title").ifBlank { el.text() }.trim()
            isTitleAndYearMatch(sampleTitle, sampleYear, t)
        }
        val detectedResultSelector = if (matchingAnchor != null) {
            val href = matchingAnchor.attr("href")
            val parentTag = matchingAnchor.parent()?.tagName().orEmpty()
            val parentClass = matchingAnchor.parent()?.className()?.split(" ")?.firstOrNull { it.isNotBlank() }
            when {
                href.contains("video.php?vid=", true) -> "a[href*='video.php?vid=']"
                href.contains("/movie", true) -> "a[href*='/movie']"
                href.contains("/watch", true) -> "a[href*='/watch']"
                href.contains("/film", true) -> "a[href*='/film']"
                !parentClass.isNullOrBlank() -> ".$parentClass a[href]"
                parentTag == "article" -> "article a[href]"
                else -> "article a[href], .card a[href]"
            }
        } else {
            synthesizedSearchSelector
        }

        if (detectedResultSelector.isNotBlank()) {
            steps.add(ProviderTraceStep("2. Search Selector", "OK", "Detected search link selector: '$detectedResultSelector'"))
        }

        val targetUrlForSniff = matchingAnchor?.absUrl("href")?.takeIf { it.isNotBlank() } ?: trimmed
        val useSnifferMode = iframes.isNotEmpty() || streamSniffer != null

        if (useSnifferMode && streamSniffer != null) {
            steps.add(ProviderTraceStep("3. JS Sniffer Probe", "INFO", "Testing headless WebView sniffer on $targetUrlForSniff"))
            val sniffed = streamSniffer.sniff(targetUrlForSniff, defaultHeaders, SNIFFER_TIMEOUT_MS)
            if (sniffed.streams.isNotEmpty()) {
                steps.add(ProviderTraceStep("4. Sniffer Result", "OK", "Captured ${sniffed.streams.size} live stream(s) via JS! Recommend mode='webview_sniffer'"))
                val suggested = ScraperProviderConfig(
                    id = "${cleanId}_sniffer",
                    name = "$displayName (WebView)",
                    enabled = true,
                    priority = 10,
                    supports = listOf("movie", "series"),
                    baseUrl = baseUrl,
                    headers = defaultHeaders,
                    search = ScraperSearchConfig(
                        urlTemplate = urlTemplate,
                        resultSelector = detectedResultSelector,
                        hrefAttr = "href",
                    ),
                    extract = ScraperExtractConfig(
                        mode = "webview_sniffer",
                        streamSelector = if (iframes.isNotEmpty()) "iframe[src]" else "",
                        streamAttr = "src",
                        regexFallback = DEFAULT_REGEX_FALLBACK,
                    ),
                )
                return@withContext ProviderDiagnosticReport(
                    providerId = suggested.id,
                    steps = steps,
                    result = ProviderResult.Success(
                        suggested.id,
                        sniffed.streams.map {
                            StreamCandidate(suggested.name, it.url, inferQualityLabel(it.url), it.headers)
                        },
                    ),
                    suggestedConfig = suggested,
                )
            } else if (sniffed.blockedReason != null) {
                steps.add(ProviderTraceStep("4. Sniffer Result", "FAIL", "Blocked: ${sniffed.blockedReason}"))
            } else {
                steps.add(ProviderTraceStep("4. Sniffer Result", "WARN", "No direct media intercepted within timeout"))
            }
        }

        // Fallback suggestion: CSS with iframe + regex
        val suggested = ScraperProviderConfig(
            id = cleanId,
            name = displayName,
            enabled = true,
            priority = 10,
            supports = listOf("movie", "series"),
            baseUrl = baseUrl,
            headers = defaultHeaders,
            search = ScraperSearchConfig(
                urlTemplate = urlTemplate,
                resultSelector = detectedResultSelector,
                hrefAttr = "href",
            ),
            extract = ScraperExtractConfig(
                mode = if (iframes.isNotEmpty()) "webview_sniffer" else "css",
                streamSelector = if (iframes.isNotEmpty()) "iframe[src]" else "video source[src], iframe[src]",
                streamAttr = "src",
                regexFallback = DEFAULT_REGEX_FALLBACK,
            ),
        )
        ProviderDiagnosticReport(cleanId, steps, ProviderResult.Empty(cleanId), suggestedConfig = suggested)
    }

    internal fun hasDynamicPlaceholder(urlTemplate: String): Boolean {
        return urlTemplate.contains("{titleEncoded}", ignoreCase = true) ||
            urlTemplate.contains("{title}", ignoreCase = true) ||
            urlTemplate.contains("{imdbId}", ignoreCase = true) ||
            urlTemplate.contains("{tmdbId}", ignoreCase = true) ||
            urlTemplate.contains("{tvmazeId}", ignoreCase = true)
    }

    internal fun generalizeUrlTemplate(
        rawUrl: String,
        baseUrl: String,
        sampleTitle: String,
        sampleImdbId: String?,
        isSeries: Boolean,
        sampleSeason: Int,
        sampleEpisode: Int,
    ): String {
        var tpl = rawUrl.trim()
        val encodedSample = URLEncoder.encode(sampleTitle, "UTF-8")

        // 1. Replace ANY IMDb ID (tt1234567), not just sampleImdbId
        tpl = IMDB_ID_REGEX.replace(tpl, "{imdbId}")
        if (!sampleImdbId.isNullOrBlank() && tpl.contains(sampleImdbId, ignoreCase = true)) {
            tpl = tpl.replace(sampleImdbId, "{imdbId}", ignoreCase = true)
        }

        // 2. Replace numeric TMDB IDs in common embed/movie/tv paths & query params
        tpl = TMDB_TV_PATH_REGEX.replace(tpl) { m ->
            "${m.groupValues[1]}{tmdbId}/{season}/{episode}"
        }
        tpl = TMDB_MOVIE_PATH_REGEX.replace(tpl) { m ->
            "${m.groupValues[1]}{tmdbId}"
        }
        tpl = TMDB_QUERY_REGEX.replace(tpl) { m ->
            "${m.groupValues[1]}{tmdbId}"
        }

        // 3. Replace season/episode & sample title if present
        if (isSeries) {
            tpl = tpl
                .replace(":$sampleSeason:$sampleEpisode", ":{season}:{episode}")
                .replace("/$sampleSeason/$sampleEpisode", "/{season}/{episode}")
        }
        if (tpl.contains(encodedSample, ignoreCase = true)) {
            tpl = tpl.replace(encodedSample, "{titleEncoded}", ignoreCase = true)
        } else if (tpl.contains(sampleTitle, ignoreCase = true)) {
            tpl = tpl.replace(sampleTitle, "{titleEncoded}", ignoreCase = true)
        }

        if (tpl.startsWith(baseUrl, ignoreCase = true)) {
            tpl = "{baseUrl}" + tpl.substring(baseUrl.length)
        }
        return tpl
    }

    internal fun discoverSearchTemplateFromHtml(
        doc: org.jsoup.nodes.Document,
        baseUrl: String,
        originalUrl: String,
    ): Pair<String, String> {
        val lowerUrl = originalUrl.lowercase()
        // Arabic PHP-video pattern (Laroza, Prstej, Fussshaaar, CimaWBas)
        if (lowerUrl.contains("play.php?vid=") || lowerUrl.contains("video.php?vid=")) {
            return "{baseUrl}/search.php?keywords={titleEncoded}" to "a[href*='video.php?vid=']"
        }

        val knownSearchInputs = listOf("s", "keywords", "keyword", "word", "q", "query", "story", "search", "find")
        for (form in doc.select("form")) {
            val input = form.select("input[name]").firstOrNull { inp ->
                val name = inp.attr("name").lowercase()
                val type = inp.attr("type").lowercase()
                (type.isBlank() || type == "text" || type == "search") && name in knownSearchInputs
            } ?: continue

            val paramName = input.attr("name").trim()
            val rawAction = form.attr("action").trim()
            val actionPath = when {
                rawAction.isBlank() || rawAction == "/" -> "/"
                rawAction.startsWith(baseUrl, ignoreCase = true) -> rawAction.substring(baseUrl.length).ifBlank { "/" }
                rawAction.startsWith("/") -> rawAction
                !rawAction.startsWith("http", ignoreCase = true) -> "/$rawAction"
                else -> "/"
            }
            val sep = if (actionPath.contains("?")) "&" else "?"
            val template = "{baseUrl}$actionPath$sep$paramName={titleEncoded}"
            val selector = when {
                actionPath.contains("search.php", true) -> "a[href*='video.php?vid='], article a[href]"
                lowerUrl.contains("/movies/", true) -> "a[href*='/movies/']"
                lowerUrl.contains("/movie/", true) -> "a[href*='/movie/']"
                else -> "article a[href], .card a[href], .movie-card a[href]"
            }
            return template to selector
        }

        return "{baseUrl}/?s={titleEncoded}" to "article a[href], .card a[href], a[href*='/movie'], a[href*='/watch']"
    }

    fun formatProviderAsJson(config: ScraperProviderConfig): String {
        return prettyJson.encodeToString(config)
    }

    fun formatProvidersFileJson(configs: List<ScraperProviderConfig>): String {
        val wrapper = buildJsonObject {
            put("schemaVersion", 1)
            put("updatedAtUtc", Instant.now().toString())
            put("providers", prettyJson.encodeToJsonElement(configs))
        }
        return prettyJson.encodeToString(JsonObject.serializer(), wrapper)
    }

    internal fun isLikelyDirectMediaUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") ||
            lower.contains(".mp4") ||
            lower.contains(".mkv") ||
            lower.contains(".webm") ||
            lower.contains(".mpd") ||
            lower.contains(".ts") ||
            lower.contains("/hls/") ||
            lower.contains("master.txt")
    }

    private fun traverseJsonPath(root: JsonElement, dotPath: String): JsonElement? {
        var current: JsonElement = root
        for (segment in dotPath.split(".").filter { it.isNotBlank() }) {
            current = (current as? JsonObject)?.get(segment) ?: return null
        }
        return current
    }

    internal fun inferQualityLabel(hint: String): String {
        val lower = hint.lowercase()
        return when {
            lower.contains("2160") || lower.contains("4k") || lower.contains("uhd") -> "4K"
            lower.contains("1080") || lower.contains("fhd") -> "1080p"
            lower.contains("720") || lower.contains("hd") -> "720p"
            lower.contains("480") || lower.contains("sd") -> "480p"
            lower.contains(".m3u8") -> "HLS"
            lower.contains(".mp4") -> "MP4"
            else -> "Auto"
        }
    }

    /**
     * Checks whether a provider's website is ONLINE, DOMAIN_CHANGED (redirected to a new domain),
     * BLOCKED (HTTP 403/429/503 or anti-bot/CAPTCHA), or DOWN (unreachable, DNS failure, 404/5xx, seized).
     */
    suspend fun checkProviderHealth(provider: ScraperProviderConfig): ProviderHealthReport = withContext(Dispatchers.IO) {
        val base = provider.baseUrl.trim().trimEnd('/')
        val probeUrl = if (provider.extract.mode.equals("stremio_addon", ignoreCase = true)) {
            "${base.removeSuffix("/manifest.json")}/manifest.json"
        } else {
            "$base/"
        }
        val originalHost = probeUrl.toHttpUrlOrNull()?.host?.lowercase()?.removePrefix("www.")
            ?: return@withContext ProviderHealthReport(
                providerId = provider.id,
                status = ProviderHealthStatus.DOWN,
                detail = "Invalid base URL",
            )

        val reqBuilder = Request.Builder().url(probeUrl).get()
        provider.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (provider.headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            reqBuilder.header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            )
        }

        runCatching {
            probeClient.newCall(reqBuilder.build()).execute().use { resp ->
                val code = resp.code
                val finalHost = resp.request.url.host.lowercase().removePrefix("www.")
                val source = resp.body?.source()
                val peek = runCatching {
                    if (source != null) {
                        source.request(3072)
                        val buf = source.buffer.clone()
                        buf.readUtf8(minOf(buf.size, 3072L))
                    } else {
                        ""
                    }
                }.getOrDefault("")
                val lower = peek.lowercase()

                if (SINKHOLE_HOSTS.any { finalHost.contains(it) }) {
                    return@use ProviderHealthReport(
                        providerId = provider.id,
                        status = ProviderHealthStatus.DOWN,
                        httpCode = code,
                        detail = "Site closed / deprecated ($finalHost)",
                        redirectedHost = finalHost,
                    )
                }

                if (code == 404 || code == 410 || code in 500..599) {
                    return@use ProviderHealthReport(
                        providerId = provider.id,
                        status = ProviderHealthStatus.DOWN,
                        httpCode = code,
                        detail = "Site down (HTTP $code)",
                    )
                }

                if (code == 403 || code == 429 || code == 503 ||
                    lower.contains("cf-turnstile") ||
                    lower.contains("just a moment...") ||
                    lower.contains("g-recaptcha") ||
                    lower.contains("verify you are human")
                ) {
                    return@use ProviderHealthReport(
                        providerId = provider.id,
                        status = ProviderHealthStatus.BLOCKED,
                        httpCode = code,
                        detail = "Blocked / Anti-Bot (HTTP $code)",
                    )
                }

                if (code in 200..399) {
                    val sameRootDomain = finalHost == originalHost ||
                        finalHost.endsWith(".$originalHost") ||
                        originalHost.endsWith(".$finalHost")
                    if (!sameRootDomain) {
                        return@use ProviderHealthReport(
                            providerId = provider.id,
                            status = ProviderHealthStatus.DOMAIN_CHANGED,
                            httpCode = code,
                            detail = "Domain changed -> $finalHost",
                            redirectedHost = finalHost,
                        )
                    }
                    return@use ProviderHealthReport(
                        providerId = provider.id,
                        status = ProviderHealthStatus.ONLINE,
                        httpCode = code,
                        detail = "Online (HTTP $code)",
                    )
                }

                ProviderHealthReport(
                    providerId = provider.id,
                    status = ProviderHealthStatus.DOWN,
                    httpCode = code,
                    detail = "HTTP $code",
                )
            }
        }.getOrElse { err ->
            val reason = when {
                err is java.net.UnknownHostException -> "Domain unreachable (DNS)"
                err is java.net.SocketTimeoutException -> "Timed out"
                err is javax.net.ssl.SSLException -> "SSL error"
                else -> conciseReason(err)
            }
            ProviderHealthReport(
                providerId = provider.id,
                status = ProviderHealthStatus.DOWN,
                detail = "Down: $reason",
            )
        }
    }

    fun checkAllProvidersHealthFlow(providers: List<ScraperProviderConfig>): Flow<ProviderHealthReport> = channelFlow {
        val healthGate = Semaphore(8)
        for (provider in providers) {
            launch(Dispatchers.IO) {
                val report = healthGate.withPermit {
                    withTimeoutOrNull(PROBE_TIMEOUT_MS + 2_000L) {
                        checkProviderHealth(provider)
                    } ?: ProviderHealthReport(
                        providerId = provider.id,
                        status = ProviderHealthStatus.DOWN,
                        detail = "Down: Timed out",
                    )
                }
                send(report)
            }
        }
    }

    private suspend fun executeCancellable(client: OkHttpClient, request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) {
                            cont.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response)
                        } else {
                            response.close()
                        }
                    }
                },
            )
        }

    private suspend fun fetchBodyOrNull(url: String, headers: Map<String, String>): String? = try {
        fetchBody(url, headers)
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    private suspend fun fetchBody(url: String, headers: Map<String, String>): String? {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            reqBuilder.header("User-Agent", "GlobeIPTV/1.2 (Android)")
        }
        executeCancellable(okHttpClient, reqBuilder.build()).use { resp ->
            if (resp.code == 403 || resp.code == 429 || resp.code == 503) return null
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            // Fail cleanly on anti-bot / CAPTCHA gates without bypassing
            val lower = body.lowercase()
            if (lower.contains("cf-turnstile") || lower.contains("just a moment...") || lower.contains("g-recaptcha")) {
                return null
            }
            return body
        }
    }

    private fun isWebViewMode(provider: ScraperProviderConfig): Boolean {
        val m = provider.extract.mode.lowercase()
        return m == "webview_sniffer" || m == "kisskh"
    }

    companion object {
        private const val PROVIDER_TIMEOUT_MS = 22_000L
        private const val SNIFFER_TIMEOUT_MS = 12_000L
        private const val MULTI_SERVER_SNIFFER_TIMEOUT_MS = 9_000L
        private const val PROBE_TIMEOUT_MS = 6_000L
        private const val MAX_CONCURRENT_HTTP_PROVIDERS = 6
        private const val MAX_CONCURRENT_SNIFFER_PROVIDERS = 3
        private const val MAX_PROBES_PER_PROVIDER = 6
        private val NON_EMBED_URL_PATTERNS = listOf(
            ".js", ".css", ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".ico",
            "facebook.com", "twitter.com", "instagram.com", "t.me/", "whatsapp.com",
            "google-analytics", "googletagmanager", "googlesyndication", "doubleclick",
            "histats.com", "cloudflareinsights", "youtube.com/embed", "youtu.be",
            "/selary/", "/category/", "/actor/", "/tag/", "/author/",
        )
        private const val MIN_MOVIE_BYTES = 2_000_000L
        private const val DEFAULT_REGEX_FALLBACK = """(https?://[^"'\s]+(?:\.m3u8|\.mp4)[^"'\s]*)"""
        private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
        private val IMDB_ID_REGEX = Regex("""\btt\d{6,9}\b""", RegexOption.IGNORE_CASE)
        private val TMDB_TV_PATH_REGEX = Regex(
            """(/(?:v[23]/)?(?:embed|watch)?/?(?:tv|series)/(?:tmdb/)?)(\d{2,9})/(\d{1,3})/(\d{1,4})""",
            RegexOption.IGNORE_CASE,
        )
        private val TMDB_MOVIE_PATH_REGEX = Regex(
            """(/(?:v[23]/)?(?:embed|watch|1)?/?(?:movie|movies|embed)/(?:tmdb/)?)(\d{2,9})(?=$|[/?#])""",
            RegexOption.IGNORE_CASE,
        )
        private val TMDB_QUERY_REGEX = Regex(
            """([?&](?:tmdb|video_id|id)=)(\d{2,9})(?=$|&)""",
            RegexOption.IGNORE_CASE,
        )
        private val EPISODE_NUMBER_REGEX = Regex(
            """(?:الحلقة|حلقة|episode|ep\.?)\s*(\d{1,4})\b|\bS\d{1,2}E(\d{1,4})\b""",
            RegexOption.IGNORE_CASE,
        )
        private val QUALITY_NOISE_REGEX = Regex("""\b(4k|2160p|1080p|720p|480p|hd|fhd|uhd|bluray|webrip|web-dl|x264|x265|hevc|mp4|mkv|full|movie|watch|online|free)\b""", RegexOption.IGNORE_CASE)
        private val TITLE_STOP_WORDS = setOf(
            "the", "a", "an", "of", "and", "in", "on", "at", "to", "for",
            // Common Arabic streaming-site noise words (normalized forms)
            "فيلم", "مسلسل", "مترجم", "مدبلج", "اون", "لاين", "اونلاين",
            "مشاهده", "تحميل", "كامل", "كامله", "حلقه", "الحلقه", "الموسم", "الجزء", "جوده", "عاليه",
        )
        private val SUSPICIOUS_KEYWORDS = listOf(
            "trailer",
            "teaser",
            "sample",
            "preview",
            "promo",
            "behind the scenes",
            "making of",
            "soundtrack",
            "ost",
            "review",
            "reaction",
        )
        private val SINKHOLE_HOSTS = listOf(
            "alliance4creativity.com",
            "dns.google",
            "deprecated",
            "sedoparking.com",
            "dan.com",
            "hugedomains.com",
            "afternic.com",
        )
        private val DIRECT_MEDIA_REGEX = Regex("""https?://[^"'\s<>\\]+(?:\.m3u8|\.mp4|\.mkv|\.webm|\.mpd)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
    }
}

enum class AutoSyncOutcome {
    SYNCED,
    SKIPPED_FRESH,
    FAILED,
}

data class AutoSyncResult(
    val outcome: AutoSyncOutcome,
    val importedCount: Int = 0,
    val errorMessage: String? = null,
)

@Singleton
class ScraperRepository(
    private val dao: ScraperProviderDao,
    private val engine: JsonScraperEngine,
    private val okHttpClient: OkHttpClient,
    private val syncStore: ProvidersSyncStore,
    private val clock: () -> Long,
) {
    @Inject
    constructor(
        dao: ScraperProviderDao,
        engine: JsonScraperEngine,
        okHttpClient: OkHttpClient,
        syncStore: ProvidersSyncStore,
    ) : this(
        dao = dao,
        engine = engine,
        okHttpClient = okHttpClient,
        syncStore = syncStore,
        clock = { System.currentTimeMillis() },
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val syncMutex = Mutex()

    fun observeProviders(): Flow<List<ScraperProviderConfig>> = dao.observeAll().map { entities ->
        entities.mapNotNull { entity ->
            runCatching { json.decodeFromString<ScraperProviderConfig>(entity.configJson) }.getOrNull()
                ?.copy(enabled = entity.enabled, priority = entity.priority)
        }
    }

    suspend fun importProvidersJson(rawJson: String, replaceExisting: Boolean = false): Int = withContext(Dispatchers.IO) {
        val parsed = engine.parseProvidersJson(rawJson)
        if (parsed.isEmpty()) {
            throw IllegalArgumentException("No providers found in JSON")
        }
        val entities = parsed.map { cfg ->
            ScraperProviderEntity(
                id = cfg.id,
                name = cfg.name,
                enabled = cfg.enabled,
                priority = cfg.priority,
                configJson = json.encodeToString(cfg),
            )
        }
        // Clean-replace when importing a full providers.json bundle so stale/hardcoded providers cannot linger
        if (replaceExisting && entities.size >= 3) {
            dao.deleteAll()
        }
        dao.upsertAll(entities)
        entities.size
    }

    suspend fun importProvidersFromUrl(url: String, replaceExisting: Boolean = true): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) {
                throw IllegalArgumentException("Please enter a providers.json URL")
            }
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                throw IllegalArgumentException("URL must start with http:// or https://")
            }
            val parsedUrl = trimmed.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("Malformed URL: check spelling and protocol")

            val req = Request.Builder()
                .url(parsedUrl)
                .header("User-Agent", "GlobeIPTV/1.3 (Android)")
                .header("Accept", "application/json, text/plain, */*")
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val reason = resp.message.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                    throw IllegalStateException("HTTP ${resp.code}$reason")
                }
                resp.body?.string().orEmpty()
            }
            if (body.isBlank()) {
                throw IllegalStateException("Server returned an empty response")
            }
            val imported = importProvidersJson(body, replaceExisting = replaceExisting)
            if (replaceExisting && imported > 0) {
                syncStore.setLastSyncEpochMs(clock())
            }
            imported
        }
    }

    /**
     * Automatically syncs providers.json in the background on first launch (when DB is empty
     * or never synced) and whenever at least 12 hours have elapsed since the last successful sync.
     */
    suspend fun autoSyncProvidersIfNeeded(
        url: String = DEFAULT_PROVIDERS_URL,
        force: Boolean = false,
    ): AutoSyncResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val existingCount = dao.countAll()
            val lastSyncMs = syncStore.getLastSyncEpochMs()
            val now = clock()
            val isFirstRunOrEmpty = existingCount == 0 || lastSyncMs <= 0L
            val isStale = (now - lastSyncMs) >= AUTO_SYNC_INTERVAL_MS

            if (!force && !isFirstRunOrEmpty && !isStale) {
                return@withLock AutoSyncResult(
                    outcome = AutoSyncOutcome.SKIPPED_FRESH,
                    importedCount = existingCount,
                )
            }

            importProvidersFromUrl(url = url, replaceExisting = true).fold(
                onSuccess = { count ->
                    AutoSyncResult(
                        outcome = AutoSyncOutcome.SYNCED,
                        importedCount = count,
                    )
                },
                onFailure = { err ->
                    AutoSyncResult(
                        outcome = AutoSyncOutcome.FAILED,
                        importedCount = existingCount,
                        errorMessage = err.message ?: "Auto-sync failed",
                    )
                },
            )
        }
    }

    companion object {
        const val DEFAULT_PROVIDERS_URL =
            "https://globe-iptv-feeds.vercel.app/providers.json"
        const val AUTO_SYNC_INTERVAL_MS = 12L * 60L * 60L * 1000L
    }

    /**
     * Installs a built-in open Public-Domain demo provider (Archive.org Open Movies)
     * so users can test end-to-end JSON scraping and playback immediately.
     */
    suspend fun installPublicDomainDemoProvider(): Int {
        val demo = ScraperProviderConfig(
            id = "archive_public_domain",
            name = "Archive.org (Public Domain)",
            enabled = true,
            priority = 1,
            supports = listOf("movie", "series"),
            baseUrl = "https://archive.org",
            search = ScraperSearchConfig(
                urlTemplate = "{baseUrl}/advancedsearch.php?q=title:({titleEncoded})+AND+mediatype:movies&fl[]=identifier,title,year&rows=5&output=json",
            ),
            extract = ScraperExtractConfig(
                mode = "archive_org",
            ),
        )
        return importProvidersJson(json.encodeToString(listOf(demo)))
    }

    suspend fun testProvider(provider: ScraperProviderConfig): ProviderResult = withContext(Dispatchers.IO) {
        val sampleMeta = MetadataRecord(
            cacheKey = "sample_test",
            normalizedTitle = "night of the living dead",
            year = 1968,
            contentType = ContentType.MOVIE,
            displayTitle = "Night of the Living Dead",
            imdbId = "tt0063350",
        )
        engine.resolveStreams(listOf(provider.copy(enabled = true)), sampleMeta, season = 1, episode = 1)
            .firstOrNull()
            ?: ProviderResult.Empty(provider.id)
    }

    suspend fun checkProviderHealth(provider: ScraperProviderConfig): ProviderHealthReport =
        engine.checkProviderHealth(provider)

    fun checkAllProvidersHealthFlow(providers: List<ScraperProviderConfig>): Flow<ProviderHealthReport> =
        engine.checkAllProvidersHealthFlow(providers)

    suspend fun setEnabled(id: String, enabled: Boolean) = dao.setEnabled(id, enabled)

    suspend fun deleteProvider(id: String) = dao.deleteById(id)

    suspend fun saveProvider(config: ScraperProviderConfig) = withContext(Dispatchers.IO) {
        val entity = ScraperProviderEntity(
            id = config.id.trim().ifBlank { "custom_${System.currentTimeMillis()}" },
            name = config.name.trim().ifBlank { config.id },
            enabled = config.enabled,
            priority = config.priority,
            configJson = json.encodeToString(config),
        )
        dao.upsertAll(listOf(entity))
    }

    suspend fun diagnoseProvider(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int = 1,
        episode: Int = 1,
        runProbe: Boolean = true,
    ): ProviderDiagnosticReport = engine.diagnoseProvider(provider, metadata, season, episode, runProbe)

    suspend fun autoDetectProvider(
        rawUrl: String,
        sampleTitle: String = "Dune",
        sampleYear: Int? = 2021,
        sampleImdbId: String? = "tt1160419",
        isSeries: Boolean = false,
        sampleSeason: Int = 1,
        sampleEpisode: Int = 1,
    ): ProviderDiagnosticReport = engine.autoDetectProvider(
        rawUrl = rawUrl,
        sampleTitle = sampleTitle,
        sampleYear = sampleYear,
        sampleImdbId = sampleImdbId,
        isSeries = isSeries,
        sampleSeason = sampleSeason,
        sampleEpisode = sampleEpisode,
    )

    fun formatProviderAsJson(config: ScraperProviderConfig): String = engine.formatProviderAsJson(config)

    suspend fun exportAllProvidersJson(): String = withContext(Dispatchers.IO) {
        val all = dao.getEnabled().ifEmpty { emptyList() }
        // Observe or fetch all configured providers by reading from engine formatter
        val configs = all.mapNotNull { entity ->
            runCatching { json.decodeFromString<ScraperProviderConfig>(entity.configJson) }.getOrNull()
                ?.copy(enabled = entity.enabled, priority = entity.priority)
        }
        engine.formatProvidersFileJson(configs)
    }

    fun formatProvidersFileJson(configs: List<ScraperProviderConfig>): String =
        engine.formatProvidersFileJson(configs)

    suspend fun resolveForMetadata(
        metadata: MetadataRecord,
        season: Int? = null,
        episode: Int? = null,
        category: DiscoveryCategory? = null,
        maxProviders: Int = -1,
    ): List<ProviderResult> {
        if (maxProviders == 0) return emptyList()
        val allEnabled = dao.getEnabled().mapNotNull { entity ->
            runCatching { json.decodeFromString<ScraperProviderConfig>(entity.configJson) }.getOrNull()
                ?.copy(enabled = true, priority = entity.priority)
        }
        return engine.resolveStreams(allEnabled, metadata, season, episode, category = category, maxProviders = maxProviders)
    }

    fun resolveForMetadataFlow(
        metadata: MetadataRecord,
        season: Int? = null,
        episode: Int? = null,
        validateLinks: Boolean = true,
        category: DiscoveryCategory? = null,
        maxProviders: Int = -1,
    ): Flow<ProviderResult> = flow {
        if (maxProviders == 0) return@flow
        val allEnabled = dao.getEnabled().mapNotNull { entity ->
            runCatching { json.decodeFromString<ScraperProviderConfig>(entity.configJson) }.getOrNull()
                ?.copy(enabled = true, priority = entity.priority)
        }
        if (allEnabled.isEmpty()) return@flow
        engine.resolveStreamsFlow(
            providers = allEnabled,
            metadata = metadata,
            season = season,
            episode = episode,
            validateLinks = validateLinks,
            category = category,
            maxProviders = maxProviders,
        ).collect { emit(it) }
    }
}
