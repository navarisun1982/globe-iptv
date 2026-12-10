package com.globeiptv.core.scraper

import android.annotation.SuppressLint
import android.content.Context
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

    @SuppressLint("SetJavaScriptEnabled")
    override suspend fun sniff(
        pageUrl: String,
        headers: Map<String, String>,
        timeoutMs: Long,
    ): SniffResult = withContext(Dispatchers.Main) {
        val captured = Collections.synchronizedList(mutableListOf<SniffedStream>())
        val trace = Collections.synchronizedList(mutableListOf<String>())
        val doneSignal = CompletableDeferred<Unit>()
        val blockedReason = AtomicReference<String?>(null)
        var webView: WebView? = null

        try {
            webView = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.loadsImagesAutomatically = false
                settings.blockNetworkImage = true
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.let {
                    settings.userAgentString = it.value
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString()?.trim().orEmpty()
                        if (reqUrl.isBlank()) return null

                        if (isLikelyAdOrAsset(reqUrl)) {
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }

                        if (isSniffableMediaUrl(reqUrl)) {
                            val reqHeaders = buildMap {
                                putAll(headers)
                                request?.requestHeaders?.forEach { (k, v) ->
                                    if (k.isNotBlank() && v.isNotBlank()) put(k, v)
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
                                // Finish early as soon as we capture a master HLS playlist or 2 direct streams
                                if (reqUrl.contains(".m3u8", ignoreCase = true) || captured.size >= 2) {
                                    doneSignal.complete(Unit)
                                }
                            }
                        }
                        return null
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        trace.add("Page loaded: ${url?.take(90).orEmpty()}")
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
                    }
                }
            }

            trace.add("Opening headless WebView: ${pageUrl.take(100)}")
            if (headers.isNotEmpty()) {
                webView.loadUrl(pageUrl, headers)
            } else {
                webView.loadUrl(pageUrl)
            }

            withTimeoutOrNull(timeoutMs) {
                doneSignal.await()
            }
        } catch (t: Throwable) {
            trace.add("WebView error: ${t.message ?: t::class.simpleName}")
        } finally {
            runCatching {
                webView?.stopLoading()
                webView?.loadUrl("about:blank")
                webView?.clearHistory()
                webView?.removeAllViews()
                webView?.destroy()
            }
        }

        val unique = synchronized(captured) {
            captured
                .distinctBy { it.url }
                .sortedByDescending { if (it.url.contains(".m3u8", ignoreCase = true)) 1 else 0 }
        }
        SniffResult(
            streams = unique,
            blockedReason = blockedReason.get(),
            traceNotes = synchronized(trace) { trace.toList() },
        )
    }

    companion object {
        private val BLOCKED_AD_OR_ASSET_PATTERNS = listOf(
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico",
            ".woff", ".woff2", ".ttf", ".css",
            "doubleclick.net", "googlesyndication.com", "google-analytics.com",
            "googletagmanager.com", "facebook.net", "popads", "exoclick",
        )

        private val EXCLUDED_MEDIA_PATTERNS = listOf(
            "trailer", "teaser", "sample", "promo", "preroll", "ad_", "/ads/",
        )

        internal fun isLikelyAdOrAsset(url: String): Boolean {
            val lower = url.lowercase()
            return BLOCKED_AD_OR_ASSET_PATTERNS.any { lower.contains(it) }
        }

        internal fun isSniffableMediaUrl(url: String): Boolean {
            val lower = url.lowercase()
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
            if (EXCLUDED_MEDIA_PATTERNS.any { lower.contains(it) }) return false
            return lower.contains(".m3u8") ||
                lower.contains(".mp4") ||
                lower.contains(".mpd") ||
                lower.contains(".mkv") ||
                lower.contains(".webm") ||
                lower.contains("/hls/") ||
                lower.contains("master.txt")
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ScraperSnifferModule {
    @Binds
    @Singleton
    abstract fun bindStreamSniffer(impl: AndroidWebViewStreamSniffer): StreamSniffer
}
