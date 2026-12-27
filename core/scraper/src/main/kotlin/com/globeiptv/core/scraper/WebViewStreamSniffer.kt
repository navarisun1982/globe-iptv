package com.globeiptv.core.scraper

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.util.Collections
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

data class SniffedStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val contentTypeHint: String? = null,
)

data class SniffResult(
    val streams: List<SniffedStream> = emptyList(),
    val blockedReason: String? = null,
    val traceNotes: List<String> = emptyList(),
)

interface StreamSniffer {
    suspend fun sniff(
        pageUrl: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 10_000L,
    ): SniffResult
}

/**
 * Headless Android WebView network sniffer for JS-rendered streaming pages and nested iframes.
 * Intercepts media network requests (.m3u8, .mp4, .mpd, etc.) with their real runtime headers
 * (Referer, Origin, User-Agent, Cookie) while blocking heavy images/ads for speed.
 * Strictly fails clean on anti-bot / CAPTCHA gates without attempting to bypass them.
 */
@Singleton
class AndroidWebViewStreamSniffer @Inject constructor(
    @ApplicationContext private val context: Context,
) : StreamSniffer {

    private val isConstrainedDevice: Boolean by lazy { detectConstrainedDevice(context) }

    // Mobile: up to 3 concurrent headless WebViews for fast multi-server extraction.
    // Android TV / low-RAM boxes: serialize to 1 WebView at a time to avoid Main-Thread freezes, OOM, and JS timeouts.
    private val webViewGate: Semaphore by lazy { Semaphore(if (isConstrainedDevice) 1 else 3) }

    @SuppressLint("SetJavaScriptEnabled")
    override suspend fun sniff(
        pageUrl: String,
        headers: Map<String, String>,
        timeoutMs: Long,
    ): SniffResult = webViewGate.withPermit {
        val effectiveTimeoutMs = if (isConstrainedDevice) maxOf(timeoutMs, 15_000L) else timeoutMs
        val viewportWidth = if (isConstrainedDevice) 320 else 1280
        val viewportHeight = if (isConstrainedDevice) 180 else 720
        withContext(Dispatchers.Main) {
        val captured = Collections.synchronizedList(mutableListOf<SniffedStream>())
        val trace = Collections.synchronizedList(mutableListOf<String>())
        val seenUrls = Collections.synchronizedList(mutableListOf<String>())
        val doneSignal = CompletableDeferred<Unit>()
        val blockedReason = AtomicReference<String?>(null)
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        if (!pageUrl.startsWith("http://", ignoreCase = true) && !pageUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext SniffResult(
                streams = emptyList(),
                blockedReason = "Blocked non-HTTP URL",
                traceNotes = listOf("Rejected non-HTTP pageUrl"),
            )
        }
        var webView: WebView? = null

        try {
            webView = WebView(context).apply {
                // Give headless WebView a real virtual layout (720p on mobile, lighter 360p on TV/low-RAM)
                // so JS players (JWPlayer/Video.js/Plyr) initialize without starving TV memory.
                measure(
                    View.MeasureSpec.makeMeasureSpec(viewportWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(viewportHeight, View.MeasureSpec.EXACTLY),
                )
                layout(0, 0, viewportWidth, viewportHeight)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = false
                settings.mediaPlaybackRequiresUserGesture = false
                settings.loadsImagesAutomatically = false
                settings.blockNetworkImage = true
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.userAgentString = headers.entries
                    .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                    ?.value
                    ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val u = request?.url?.toString()?.trim().orEmpty()
                        return !(u.startsWith("http://", ignoreCase = true) || u.startsWith("https://", ignoreCase = true))
                    }

                    override fun onReceivedHttpError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        errorResponse: WebResourceResponse?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            val code = errorResponse?.statusCode ?: 0
                            if (code == 403 || code == 429 || code == 503) {
                                blockedReason.set("HTTP $code anti-bot/access block")
                                trace.add("Main frame HTTP $code")
                                doneSignal.complete(Unit)
                            }
                        }
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString()?.trim().orEmpty()
                        if (reqUrl.isBlank()) return null

                        if (request?.isForMainFrame != true && isLikelyAdOrAsset(reqUrl)) {
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        synchronized(seenUrls) {
                            if (seenUrls.size < 15 && seenUrls.none { it == reqUrl }) {
                                seenUrls.add(reqUrl)
                            }
                        }

                        if (isSniffableMediaUrl(reqUrl)) {
                            val reqHeaders = buildMap {
                                putAll(headers)
                                request?.requestHeaders?.forEach { (k, v) ->
                                    if (k.isNotBlank() && v.isNotBlank() && !isUnsafePlaybackHeader(k)) {
                                        put(k, v)
                                    }
                                }
                                if (keys.none { it.equals("Referer", ignoreCase = true) }) {
                                    put("Referer", pageUrl)
                                }
                            }
                            synchronized(captured) {
                                if (captured.none { it.url == reqUrl }) {
                                    captured.add(SniffedStream(url = reqUrl, headers = reqHeaders))
                                    trace.add("Sniffed media: ${reqUrl.take(110)}")
                                }
                                // Finish immediately on master HLS, constrained TV, or 2+ streams; for a single MP4/MPD
                                // on mobile, wait at most 1.5s for any extra quality/HLS link.
                                if (isConstrainedDevice || reqUrl.contains("m3u8", ignoreCase = true) || captured.size >= 2) {
                                    doneSignal.complete(Unit)
                                } else if (captured.size == 1) {
                                    mainHandler.postDelayed({ doneSignal.complete(Unit) }, 1_500L)
                                }
                            }
                            // CRITICAL: Abort the media fetch inside WebView so Chromium NEVER downloads/buffers
                            // hundreds of MB of MP4/HLS video into in-process native heap (which triggers LMK SIGKILL
                            // on 1.8GB Android 8 TVs) and never triggers HTTP 429 rate-limits against ExoPlayer!
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        if (isMediaSegmentPayload(reqUrl)) {
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        return null
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        trace.add("Page loaded: ${url?.take(90).orEmpty()}")
                        // 1. Check anti-bot gate (fail clean, never bypass)
                        view?.evaluateJavascript(
                            "(function(){return (document.title + ' ' + (document.body ? document.body.innerText.slice(0,400) : '')).toLowerCase();})()",
                        ) { raw ->
                            val text = raw.orEmpty().lowercase()
                            if (text.contains("just a moment") ||
                                text.contains("cf-turnstile") ||
                                text.contains("verify you are human") ||
                                text.contains("g-recaptcha")
                            ) {
                                blockedReason.set("Anti-bot / CAPTCHA challenge detected")
                                trace.add("Blocked: Anti-bot / CAPTCHA detected")
                                doneSignal.complete(Unit)
                            }
                        }
                        // 2. Auto-trigger video play buttons / server tabs so lazy JS players start fetching HLS/MP4
                        view?.evaluateJavascript(AUTO_TRIGGER_PLAYER_JS, null)
                        mainHandler.postDelayed({
                            runCatching { webView?.evaluateJavascript(AUTO_TRIGGER_PLAYER_JS, null) }
                        }, 1800L)
                        mainHandler.postDelayed({
                            runCatching { webView?.evaluateJavascript(AUTO_TRIGGER_PLAYER_JS, null) }
                        }, 4000L)
                    }
                }
            }

            trace.add("Opening headless WebView: ${pageUrl.take(100)}")
            if (headers.isNotEmpty()) {
                webView.loadUrl(pageUrl, headers)
            } else {
                webView.loadUrl(pageUrl)
            }

            withTimeoutOrNull(effectiveTimeoutMs) {
                doneSignal.await()
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            trace.add("WebView error: ${t.message ?: t::class.simpleName}")
        } finally {
            mainHandler.removeCallbacksAndMessages(null)
            runCatching {
                webView?.onPause()
                webView?.stopLoading()
                webView?.loadUrl("about:blank")
                webView?.clearHistory()
                webView?.clearCache(true)
                webView?.removeAllViews()
                webView?.destroy()
                webView = null
            }
        }

        val unique = synchronized(captured) {
            captured
                .distinctBy { it.url }
                .sortedByDescending { if (it.url.contains("m3u8", ignoreCase = true)) 1 else 0 }
        }
        runCatching {
            val blocked = blockedReason.get()
            if (unique.isNotEmpty()) {
                android.util.Log.i("GlobeScraper", "SNIFF OK page=${pageUrl.take(80)} -> ${unique.size} streams (${unique.first().url.take(100)})")
            } else {
                val sampleSeen = synchronized(seenUrls) { seenUrls.take(6).joinToString(" | ") { it.take(75) } }
                android.util.Log.w("GlobeScraper", "SNIFF 0 page=${pageUrl.take(80)} blocked=$blocked seen=[$sampleSeen]")
            }
        }
        SniffResult(
            streams = unique,
            blockedReason = blockedReason.get(),
            traceNotes = synchronized(trace) { trace.toList() },
        )
        }
    }

    companion object {
        private const val LOW_RAM_THRESHOLD_BYTES = 2_500L * 1024L * 1024L

        internal fun detectConstrainedDevice(context: Context): Boolean {
            val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            val isTvUiMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
            val hasLeanback = runCatching {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
            }.getOrDefault(false)
            if (isTvUiMode || hasLeanback) return true
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (activityManager?.isLowRamDevice == true) return true
            val totalMem = runCatching {
                val info = ActivityManager.MemoryInfo()
                activityManager?.getMemoryInfo(info)
                info.totalMem
            }.getOrDefault(0L)
            return totalMem in 1L..LOW_RAM_THRESHOLD_BYTES
        }

        private val AUTO_TRIGGER_PLAYER_JS = """
            (function(){
              try {
                var sels = [
                  'video', '.vjs-big-play-button', '.jw-icon-display', '.jw-display-icon-container',
                  '.plyr__control--overlaid', 'button[class*="play"]', '[aria-label*="Play"]',
                  '#play', '#pl_but', '.play-btn', '.play-button', '.play_btn',
                  '[data-embed-url]', '[data-url]', '.WatchList li', '.servers li', '.servers a', '.watch-servers li'
                ];
                for (var i = 0; i < sels.length; i++) {
                  var el = document.querySelector(sels[i]);
                  if (el) {
                    if (el.tagName === 'VIDEO' && typeof el.play === 'function') { el.play().catch(function(){}); }
                    else if (typeof el.click === 'function') { el.click(); }
                  }
                }
              } catch(e) {}
            })();
        """.trimIndent()

        private val BLOCKED_AD_OR_ASSET_PATTERNS = listOf(
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico",
            ".woff", ".woff2", ".ttf", ".css",
            "doubleclick.net", "googlesyndication.com", "google-analytics.com",
            "googletagmanager.com", "facebook.net", "popads", "exoclick",
        )

        private val EXCLUDED_MEDIA_PATTERNS = listOf(
            "trailer", "teaser", "sample", "promo", "preroll", "ad_", "/ads/",
            ".js", ".json", ".vtt", ".srt", ".ass", ".ts?",
        )

        private val UNSAFE_PLAYBACK_HEADERS = setOf(
            "range", "if-range", "host", "content-length", "connection",
            "accept-encoding", "sec-fetch-dest", "sec-fetch-mode", "sec-fetch-site",
        )

        internal fun isUnsafePlaybackHeader(name: String): Boolean =
            name.trim().lowercase() in UNSAFE_PLAYBACK_HEADERS

        internal fun isLikelyAdOrAsset(url: String): Boolean {
            val lower = url.lowercase()
            return BLOCKED_AD_OR_ASSET_PATTERNS.any { lower.contains(it) }
        }

        internal fun isMediaSegmentPayload(url: String): Boolean {
            val path = url.substringBefore("?").substringBefore("#").lowercase()
            return path.endsWith(".ts") ||
                path.endsWith(".m4s") ||
                path.endsWith(".m4a") ||
                path.endsWith(".m4v") ||
                path.endsWith(".aac") ||
                path.endsWith(".mp3")
        }

        internal fun isSniffableMediaUrl(url: String): Boolean {
            val lower = url.lowercase()
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
            if (EXCLUDED_MEDIA_PATTERNS.any { lower.contains(it) }) return false
            return lower.contains(".m3u8") ||
                lower.contains("/m3u8") ||
                lower.contains("m3u8?") ||
                lower.contains(".mp4") ||
                lower.contains(".mpd") ||
                lower.contains(".mkv") ||
                lower.contains(".webm") ||
                lower.contains("/hls/") ||
                lower.contains("master.txt") ||
                lower.contains("index.txt") ||
                lower.contains("playlist.m3u")
        }
    }
}

interface ProvidersSyncStore {
    fun getLastSyncEpochMs(): Long
    fun setLastSyncEpochMs(epochMs: Long)
}

@Singleton
class SharedPreferencesProvidersSyncStore @Inject constructor(
    @ApplicationContext context: Context,
) : ProvidersSyncStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getLastSyncEpochMs(): Long = prefs.getLong(KEY_LAST_SYNC_MS, 0L)

    override fun setLastSyncEpochMs(epochMs: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_MS, epochMs).apply()
    }

    companion object {
        private const val PREFS_NAME = "globe_scraper_sync"
        private const val KEY_LAST_SYNC_MS = "last_providers_sync_ms"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ScraperSnifferModule {
    @Binds
    @Singleton
    abstract fun bindStreamSniffer(impl: AndroidWebViewStreamSniffer): StreamSniffer

    @Binds
    @Singleton
    abstract fun bindProvidersSyncStore(impl: SharedPreferencesProvidersSyncStore): ProvidersSyncStore
}
