package com.globeiptv.core.scraper

import com.globeiptv.core.database.ScraperProviderDao
import com.globeiptv.core.database.ScraperProviderEntity
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.ProviderResult
import com.globeiptv.core.model.ScraperExtractConfig
import com.globeiptv.core.model.ScraperProviderConfig
import com.globeiptv.core.model.ScraperSearchConfig
import com.globeiptv.core.model.StreamCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Declarative JSON-driven metadata-to-stream scraper engine (v2).
 * Supports 3 open provider modes inside `providers.json`:
 * 1. `stremio_addon` — Standard Stremio Addon HTTP JSON (`/stream/movie/{imdbId}.json` & `/stream/series/{imdbId}:{season}:{episode}.json`)
 * 2. `json_api`      — Generic REST JSON APIs using dot-path extraction (e.g. `streams`, `data.sources`)
 * 3. `css`           — 1-step or 2-step HTML scraping via Jsoup CSS selectors + regex fallback
 *
 * Always enforces strict timeouts, bounded concurrency, and fail-clean anti-bot / CAPTCHA reporting.
 */
@Singleton
class JsonScraperEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val concurrencyGate = Semaphore(MAX_CONCURRENT_PROVIDERS)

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

    suspend fun resolveStreams(
        providers: List<ScraperProviderConfig>,
        metadata: MetadataRecord,
        season: Int? = null,
        episode: Int? = null,
    ): List<ProviderResult> = coroutineScope {
        val typeKey = when (metadata.contentType) {
            ContentType.MOVIE -> "movie"
            ContentType.SERIES_EPISODE -> "series"
            ContentType.LIVE -> "live"
        }

        providers
            .filter { it.enabled && it.supports.any { s -> s.equals(typeKey, ignoreCase = true) } }
            .sortedBy { it.priority }
            .map { provider ->
                async(Dispatchers.IO) {
                    concurrencyGate.withPermit {
                        withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                            runSingleProvider(provider, metadata, season, episode)
                        } ?: ProviderResult.Error(provider.id, "Timed out after ${PROVIDER_TIMEOUT_MS}ms")
                    }
                }
            }
            .awaitAll()
    }

    internal fun renderTemplate(
        template: String,
        baseUrl: String,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): String {
        val encodedTitle = URLEncoder.encode(metadata.displayTitle, "UTF-8")
        return template
            .replace("{baseUrl}", baseUrl.trimEnd('/'))
            .replace("{title}", metadata.displayTitle)
            .replace("{titleEncoded}", encodedTitle)
            .replace("{year}", metadata.year?.toString().orEmpty())
            .replace("{imdbId}", metadata.imdbId.orEmpty())
            .replace("{tmdbId}", metadata.tmdbId.orEmpty())
            .replace("{tvmazeId}", metadata.tvmazeId.orEmpty())
            .replace("{season}", (season ?: 1).toString())
            .replace("{episode}", (episode ?: 1).toString())
            .replace("{seasonPadded}", (season ?: 1).toString().padStart(2, '0'))
            .replace("{episodePadded}", (episode ?: 1).toString().padStart(2, '0'))
    }

    internal fun runSingleProvider(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        return runCatching {
            when (provider.extract.mode.lowercase()) {
                "stremio_addon" -> runStremioAddon(provider, metadata, season, episode)
                "archive_org" -> runArchiveOrg(provider, metadata)
                "json_api" -> runJsonApi(provider, metadata, season, episode)
                else -> runCssHtml(provider, metadata, season, episode)
            }
        }.getOrElse { t ->
            ProviderResult.Error(provider.id, t.message ?: "Provider execution failed")
        }
    }

    private fun runArchiveOrg(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
    ): ProviderResult {
        val base = provider.baseUrl.trimEnd('/').ifBlank { "https://archive.org" }
        val encodedTitle = URLEncoder.encode(metadata.displayTitle, "UTF-8")
        val searchUrl = if (provider.search.urlTemplate.isNotBlank()) {
            renderTemplate(provider.search.urlTemplate, base, metadata, null, null)
        } else {
            "$base/advancedsearch.php?q=title:($encodedTitle)+AND+mediatype:movies&fl[]=identifier,title&rows=3&output=json"
        }

        val searchBody = fetchBody(searchUrl, provider.headers)
            ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge")

        val searchRoot = json.parseToJsonElement(searchBody).jsonObject
        val docs = searchRoot["response"]?.jsonObject?.get("docs")?.jsonArray
            ?: return ProviderResult.Empty(provider.id)

        val candidates = mutableListOf<StreamCandidate>()
        for (docElem in docs.take(3)) {
            val docObj = runCatching { docElem.jsonObject }.getOrNull() ?: continue
            val identifier = docObj["identifier"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val docTitle = docObj["title"]?.jsonPrimitive?.content?.trim().orEmpty()

            val filesBody = runCatching { fetchBody("$base/metadata/$identifier/files", provider.headers) }.getOrNull()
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
                if (lower.contains(".thumbs/") || lower.contains("preview") || lower.contains("sample")) {
                    return@mapNotNull null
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

    private fun runStremioAddon(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        val imdbId = metadata.imdbId?.takeIf { it.startsWith("tt") }
            ?: return ProviderResult.Empty(provider.id)

        val base = provider.baseUrl.trimEnd('/').removeSuffix("/manifest.json")
        val template = provider.search.urlTemplate.trim()
        val useCustomTemplate = template.isNotBlank() &&
            template.contains("/stream/", ignoreCase = true) &&
            !template.contains("/catalog/", ignoreCase = true)

        val url = if (useCustomTemplate) {
            renderTemplate(template, base, metadata, season, episode)
        } else if (metadata.contentType == ContentType.MOVIE) {
            "$base/stream/movie/$imdbId.json"
        } else {
            val s = season ?: 1
            val e = episode ?: 1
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
            val quality = inferQualityLabel("$labelText $streamUrl")

            val reqHeaders = buildMap {
                putAll(provider.headers)
                obj["behaviorHints"]?.jsonObject
                    ?.get("proxyHeaders")?.jsonObject
                    ?.get("request")?.jsonObject
                    ?.forEach { (k, v) ->
                        runCatching { put(k, v.jsonPrimitive.content) }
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

    private fun runJsonApi(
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

    private fun runCssHtml(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        val searchUrl = renderTemplate(
            provider.search.urlTemplate,
            provider.baseUrl,
            metadata,
            season,
            episode,
        )
        val searchHtml = fetchBody(searchUrl, provider.headers)
            ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge detected")

        val targetHtml = if (provider.search.resultSelector.isNotBlank()) {
            val doc = Jsoup.parse(searchHtml, provider.baseUrl)
            val firstHref = doc.selectFirst(provider.search.resultSelector)
                ?.absUrl(provider.search.hrefAttr)
                ?.takeIf { it.isNotBlank() }
                ?: return ProviderResult.Empty(provider.id)
            fetchBody(firstHref, provider.headers)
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
                val iframeHtml = runCatching { fetchBody(iframeUrl, iframeHeaders) }.getOrNull() ?: continue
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

        return when {
            candidates.isNotEmpty() -> ProviderResult.Success(provider.id, candidates.distinctBy { it.streamUrl })
            iframeUrlsToInspect.isNotEmpty() -> ProviderResult.Error(
                provider.id,
                "Embed iframe only (no direct MP4/HLS stream for ExoPlayer)",
            )
            else -> ProviderResult.Empty(provider.id)
        }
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

    private fun fetchBody(url: String, headers: Map<String, String>): String? {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            reqBuilder.header("User-Agent", "GlobeIPTV/1.2 (Android)")
        }
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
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

    companion object {
        private const val PROVIDER_TIMEOUT_MS = 10_000L
        private const val MAX_CONCURRENT_PROVIDERS = 4
        private val DIRECT_MEDIA_REGEX = Regex("""https?://[^"'\s<>\\]+(?:\.m3u8|\.mp4|\.mkv|\.webm|\.mpd)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
    }
}

@Singleton
class ScraperRepository @Inject constructor(
    private val dao: ScraperProviderDao,
    private val engine: JsonScraperEngine,
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeProviders(): Flow<List<ScraperProviderConfig>> = dao.observeAll().map { entities ->
        entities.mapNotNull { entity ->
            runCatching { json.decodeFromString<ScraperProviderConfig>(entity.configJson) }.getOrNull()
                ?.copy(enabled = entity.enabled, priority = entity.priority)
        }
    }

    suspend fun importProvidersJson(rawJson: String): Int = withContext(Dispatchers.IO) {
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
        dao.upsertAll(entities)
        entities.size
    }

    suspend fun importProvidersFromUrl(url: String): Result<Int> = withContext(Dispatchers.IO) {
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
            importProvidersJson(body)
        }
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
                urlTemplate = "{baseUrl}/advancedsearch.php?q=title:({titleEncoded})+AND+mediatype:movies&fl[]=identifier,title&rows=3&output=json",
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

    suspend fun setEnabled(id: String, enabled: Boolean) = dao.setEnabled(id, enabled)

    suspend fun deleteProvider(id: String) = dao.deleteById(id)

    suspend fun resolveForMetadata(
        metadata: MetadataRecord,
        season: Int? = null,
        episode: Int? = null,
    ): List<ProviderResult> {
        val enabledConfigs = dao.getEnabled().mapNotNull { entity ->
            runCatching { json.decodeFromString<ScraperProviderConfig>(entity.configJson) }.getOrNull()
                ?.copy(enabled = true)
        }
        return engine.resolveStreams(enabledConfigs, metadata, season, episode)
    }
}
