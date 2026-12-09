package com.globeiptv.core.scraper

import com.globeiptv.core.database.ScraperProviderDao
import com.globeiptv.core.database.ScraperProviderEntity
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.ProviderResult
import com.globeiptv.core.model.ScraperProviderConfig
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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Declarative JSON-driven metadata-to-stream scraper engine.
 * Consumes normalized MetadataRecord fields (title, year, imdbId, tmdbId, tvmazeId, season, episode)
 * and executes user-configured JSON provider templates with strict timeouts and fail-clean block detection.
 */
@Singleton
class JsonScraperEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val concurrencyGate = Semaphore(MAX_CONCURRENT_PROVIDERS)

    fun parseProvidersJson(rawJson: String): List<ScraperProviderConfig> {
        return json.decodeFromString<List<ScraperProviderConfig>>(rawJson)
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
            .replace("{season}", season?.toString().orEmpty())
            .replace("{episode}", episode?.toString().orEmpty())
            .replace("{seasonPadded}", season?.toString()?.padStart(2, '0').orEmpty())
            .replace("{episodePadded}", episode?.toString()?.padStart(2, '0').orEmpty())
    }

    private fun runSingleProvider(
        provider: ScraperProviderConfig,
        metadata: MetadataRecord,
        season: Int?,
        episode: Int?,
    ): ProviderResult {
        return runCatching {
            val searchUrl = renderTemplate(
                provider.search.urlTemplate,
                provider.baseUrl,
                metadata,
                season,
                episode,
            )
            val searchHtml = fetchHtml(searchUrl, provider.headers)
                ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge detected")

            // Optional 2-step search -> detail page extraction
            val targetHtml = if (provider.search.resultSelector.isNotBlank()) {
                val doc = Jsoup.parse(searchHtml, provider.baseUrl)
                val firstHref = doc.selectFirst(provider.search.resultSelector)
                    ?.absUrl(provider.search.hrefAttr)
                    ?.takeIf { it.isNotBlank() }
                    ?: return ProviderResult.Empty(provider.id)
                fetchHtml(firstHref, provider.headers)
                    ?: return ProviderResult.Blocked(provider.id, "HTTP 403/429 or anti-bot challenge on detail page")
            } else {
                searchHtml
            }

            val candidates = mutableListOf<StreamCandidate>()
            if (provider.extract.streamSelector.isNotBlank()) {
                val detailDoc = Jsoup.parse(targetHtml, provider.baseUrl)
                detailDoc.select(provider.extract.streamSelector).forEach { el ->
                    val url = el.absUrl(provider.extract.streamAttr).ifBlank { el.attr(provider.extract.streamAttr) }
                    if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                        candidates.add(
                            StreamCandidate(
                                sourceName = provider.name,
                                streamUrl = url,
                                headers = provider.headers,
                                isDirectM3u = false,
                            ),
                        )
                    }
                }
            }

            if (candidates.isEmpty() && !provider.extract.regexFallback.isNullOrBlank()) {
                val regex = Regex(provider.extract.regexFallback!!)
                regex.findAll(targetHtml).take(5).forEach { match ->
                    candidates.add(
                        StreamCandidate(
                            sourceName = provider.name,
                            streamUrl = match.value,
                            headers = provider.headers,
                            isDirectM3u = false,
                        ),
                    )
                }
            }

            if (candidates.isEmpty()) ProviderResult.Empty(provider.id)
            else ProviderResult.Success(provider.id, candidates.distinctBy { it.streamUrl })
        }.getOrElse { t ->
            ProviderResult.Error(provider.id, t.message ?: "Provider execution failed")
        }
    }

    private fun fetchHtml(url: String, headers: Map<String, String>): String? {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            reqBuilder.header("User-Agent", "GlobeIPTV/1.0 (Android)")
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
        private const val PROVIDER_TIMEOUT_MS = 6_000L
        private const val MAX_CONCURRENT_PROVIDERS = 4
    }
}

@Singleton
class ScraperRepository @Inject constructor(
    private val dao: ScraperProviderDao,
    private val engine: JsonScraperEngine,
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
