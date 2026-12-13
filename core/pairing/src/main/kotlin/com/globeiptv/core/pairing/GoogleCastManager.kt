package com.globeiptv.core.pairing

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.MediaTrack
import com.google.android.gms.cast.TextTrackStyle
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.options
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

class GlobeCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions {
        val mediaOptions = CastMediaOptions.Builder()
            .setNotificationOptions(null)
            .build()
        return CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setCastMediaOptions(mediaOptions)
            .setStopReceiverApplicationWhenEndingSession(true)
            .build()
    }

    override fun getAdditionalSessionProviders(context: Context): List<com.google.android.gms.cast.framework.SessionProvider>? = null
}

data class GoogleCastDevice(
    val id: String,
    val name: String,
    val description: String,
)

data class GoogleCastStatus(
    val isConnected: Boolean = false,
    val deviceName: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val errorMessage: String? = null,
)

@Singleton
class GoogleCastManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streamOkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private val _devices = MutableStateFlow<List<GoogleCastDevice>>(emptyList())
    val devices: StateFlow<List<GoogleCastDevice>> = _devices.asStateFlow()

    private val _status = MutableStateFlow(GoogleCastStatus())
    val status: StateFlow<GoogleCastStatus> = _status.asStateFlow()

    private var castContext: CastContext? = null
    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    private var routerCallback: MediaRouter.Callback? = null
    private var sessionListener: SessionManagerListener<CastSession>? = null
    private var pendingSessionReady: CompletableDeferred<CastSession?>? = null
    private var pollJob: Job? = null

    private var proxyServer: EmbeddedServer<*, *>? = null
    private var proxyWifiLock: WifiManager.WifiLock? = null
    private val proxyPort = 8798
    @Volatile private var proxyToken = ""
    @Volatile private var proxyTargetUrl = ""
    @Volatile private var proxyHeaders: Map<String, String> = emptyMap()
    @Volatile private var proxySubtitleUrl: String? = null
    private val proxySegmentMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val proxySegmentCounter = java.util.concurrent.atomic.AtomicLong(0L)

    companion object {
        private const val DEFAULT_BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }

    private data class StreamProbeResult(
        val finalUrl: String,
        val contentType: String,
        val hasCors: Boolean,
        val isActuallyHls: Boolean,
        val probeOk: Boolean,
    )

    private suspend fun probeStream(url: String, headers: Map<String, String>): StreamProbeResult = withContext(Dispatchers.IO) {
        val probeClient = okHttpClient.newBuilder()
            .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
        val reqBuilder = Request.Builder().url(url).head()
        var hasUa = false
        headers.forEach { (k, v) ->
            if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }
        if (!hasUa) reqBuilder.header("User-Agent", DEFAULT_BROWSER_UA)

        val headResult = runCatching {
            probeClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) return@use null
                val finalUrl = resp.request.url.toString()
                val ct = resp.header("Content-Type").orEmpty()
                val acao = resp.header("Access-Control-Allow-Origin").orEmpty().trim()
                val isHls = CastNetworkUtils.isHlsPlaylistUrl(finalUrl) || ct.contains("mpegurl", ignoreCase = true)
                StreamProbeResult(
                    finalUrl = finalUrl,
                    contentType = ct,
                    hasCors = acao == "*" || acao.startsWith("http", ignoreCase = true),
                    isActuallyHls = isHls,
                    probeOk = true,
                )
            }
        }.getOrNull()
        if (headResult != null) return@withContext headResult

        // Fallback: tiny 1-byte Range GET for servers that reject HEAD
        val getBuilder = Request.Builder().url(url).get().header("Range", "bytes=0-0")
        hasUa = false
        headers.forEach { (k, v) ->
            if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
            if (k.isNotBlank() && v.isNotBlank()) getBuilder.header(k, v)
        }
        if (!hasUa) getBuilder.header("User-Agent", DEFAULT_BROWSER_UA)
        runCatching {
            probeClient.newCall(getBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) return@use null
                val finalUrl = resp.request.url.toString()
                val ct = resp.header("Content-Type").orEmpty()
                val acao = resp.header("Access-Control-Allow-Origin").orEmpty().trim()
                val isHls = CastNetworkUtils.isHlsPlaylistUrl(finalUrl) || ct.contains("mpegurl", ignoreCase = true)
                StreamProbeResult(
                    finalUrl = finalUrl,
                    contentType = ct,
                    hasCors = acao == "*" || acao.startsWith("http", ignoreCase = true),
                    isActuallyHls = isHls,
                    probeOk = true,
                )
            }
        }.getOrNull() ?: StreamProbeResult(
            finalUrl = url,
            contentType = "",
            hasCors = false,
            isActuallyHls = CastNetworkUtils.isHlsPlaylistUrl(url),
            probeOk = false,
        )
    }

    @Suppress("DEPRECATION")
    private fun acquireProxyWifiLock() {
        runCatching {
            if (proxyWifiLock?.isHeld == true) return
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            proxyWifiLock = wm?.createWifiLock(mode, "globe_chromecast_proxy")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseProxyWifiLock() {
        runCatching { proxyWifiLock?.release() }
        proxyWifiLock = null
    }

    private fun ensureInitializedOnMain(): Boolean {
        if (castContext != null && mediaRouter != null) return true
        return runCatching {
            val cc = CastContext.getSharedInstance(context)
            castContext = cc
            val mr = MediaRouter.getInstance(context)
            mediaRouter = mr
            routeSelector = MediaRouteSelector.Builder()
                .addControlCategory(
                    CastMediaControlIntent.categoryForCast(
                        CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID,
                    ),
                )
                .build()

            val listener = object : SessionManagerListener<CastSession> {
                override fun onSessionStarting(session: CastSession) = Unit
                override fun onSessionStarted(session: CastSession, sessionId: String) {
                    pendingSessionReady?.complete(session)
                    pendingSessionReady = null
                    startStatusPolling(session)
                }

                override fun onSessionStartFailed(session: CastSession, error: Int) {
                    pendingSessionReady?.complete(null)
                    pendingSessionReady = null
                }

                override fun onSessionEnding(session: CastSession) = Unit
                override fun onSessionEnded(session: CastSession, error: Int) {
                    pollJob?.cancel()
                    pollJob = null
                    _status.value = GoogleCastStatus()
                }

                override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
                override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
                    pendingSessionReady?.complete(session)
                    pendingSessionReady = null
                    startStatusPolling(session)
                }

                override fun onSessionResumeFailed(session: CastSession, error: Int) {
                    pendingSessionReady?.complete(null)
                    pendingSessionReady = null
                }

                override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
            }
            sessionListener = listener
            cc.sessionManager.addSessionManagerListener(listener, CastSession::class.java)
            true
        }.getOrDefault(false)
    }

    fun startDiscovery() {
        mainHandler.post {
            if (!ensureInitializedOnMain()) return@post
            val mr = mediaRouter ?: return@post
            val sel = routeSelector ?: return@post
            routerCallback?.let { runCatching { mr.removeCallback(it) } }
            val cb = object : MediaRouter.Callback() {
                override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes(router, sel)
                override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes(router, sel)
                override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes(router, sel)
            }
            routerCallback = cb
            mr.addCallback(sel, cb, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
            refreshRoutes(mr, sel)
        }
    }

    fun stopDiscovery() {
        mainHandler.post {
            routerCallback?.let { cb ->
                runCatching { mediaRouter?.removeCallback(cb) }
            }
            routerCallback = null
        }
    }

    private fun refreshRoutes(mr: MediaRouter, sel: MediaRouteSelector) {
        val list = mr.routes
            .filter { !it.isDefault && it.isEnabled && it.matchesSelector(sel) }
            .map { route ->
                GoogleCastDevice(
                    id = route.id,
                    name = route.name.orEmpty().ifBlank { "Chromecast" },
                    description = route.description.orEmpty().ifBlank { "Chromecast / Android TV" },
                )
            }
            .distinctBy { it.id }
        _devices.value = list
    }

    suspend fun castToDevice(
        deviceId: String,
        title: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        isLive: Boolean = false,
        startPositionMs: Long = 0L,
        subtitleUrl: String? = null,
        subtitleLabel: String? = null,
        artworkUrl: String? = null,
    ): Result<String> = runCatching {
        val session = connectSession(deviceId) ?: error("Could not connect to Chromecast")
        val cleanSub = subtitleUrl?.takeIf { it.isNotBlank() }
        val sanitizedHeaders = CastNetworkUtils.sanitizeProxyHeaders(headers)
        val probe = probeStream(streamUrl, sanitizedHeaders)
        val effectiveUrl = probe.finalUrl
        val effectiveIsHls = isLive || probe.isActuallyHls

        // Play directly from CDN whenever safe (eliminates double Wi-Fi hop, crackling, and phone Wi-Fi bottleneck):
        // - No custom Referer/Cookie/Auth headers needed
        // - Probe succeeded
        // - Either progressive stream with no subtitles, OR upstream explicitly sends Access-Control-Allow-Origin
        val canDirectPlay = sanitizedHeaders.isEmpty() &&
            probe.probeOk &&
            ((!effectiveIsHls && cleanSub == null) || probe.hasCors)

        val (playableUrl, vttSubUrl) = if (canDirectPlay) {
            val subOnly = if (cleanSub != null) ensureCorsProxy(effectiveUrl, emptyMap(), cleanSub, isHlsHint = effectiveIsHls).second else null
            effectiveUrl to subOnly
        } else {
            ensureCorsProxy(effectiveUrl, sanitizedHeaders, cleanSub, isHlsHint = effectiveIsHls)
        }
        val mime = if (effectiveIsHls) "application/x-mpegurl" else detectMime(effectiveUrl, isLive, probe.contentType)

        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, title.ifBlank { "Globe IPTV" })
            artworkUrl?.takeIf { it.startsWith("http", ignoreCase = true) }?.let {
                addImage(WebImage(Uri.parse(it)))
            }
        }

        val tracks = if (vttSubUrl != null) {
            val subLang = if (subtitleLabel?.contains("arab", ignoreCase = true) == true ||
                subtitleLabel?.contains("عرب") == true ||
                subtitleLabel?.contains("ar", ignoreCase = true) == true
            ) "ar" else "en"
            listOf(
                MediaTrack.Builder(1L, MediaTrack.TYPE_TEXT)
                    .setName(subtitleLabel ?: "Subtitles")
                    .setSubtype(MediaTrack.SUBTYPE_SUBTITLES)
                    .setContentId(vttSubUrl)
                    .setContentType("text/vtt")
                    .setLanguage(subLang)
                    .build(),
            )
        } else {
            emptyList()
        }

        val textStyle = TextTrackStyle().apply {
            foregroundColor = Color.WHITE
            backgroundColor = Color.argb(165, 0, 0, 0)
            edgeType = TextTrackStyle.EDGE_TYPE_DROP_SHADOW
            edgeColor = Color.BLACK
            fontScale = 1.15f
        }

        val mediaInfo = MediaInfo.Builder(playableUrl)
            .setStreamType(if (isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(mime)
            .setMetadata(metadata)
            .apply {
                if (tracks.isNotEmpty()) {
                    setMediaTracks(tracks)
                    setTextTrackStyle(textStyle)
                }
            }
            .build()

        val loadReq = MediaLoadRequestData.Builder()
            .setMediaInfo(mediaInfo)
            .setAutoplay(true)
            .setCurrentTime(if (isLive) 0L else startPositionMs.coerceAtLeast(0L))
            .apply {
                if (tracks.isNotEmpty()) setActiveTrackIds(longArrayOf(1L))
            }
            .build()

        withContext(Dispatchers.Main) {
            val rmc = session.remoteMediaClient
            rmc?.load(loadReq)?.setResultCallback { result ->
                if (!result.status.isSuccess) {
                    val code = result.status.statusCode
                    val msg = result.status.statusMessage?.takeIf { it.isNotBlank() }
                        ?: "Chromecast failed to load stream (code $code) — try Globe TV App"
                    _status.value = _status.value.copy(errorMessage = msg)
                }
            }
            // Google Cast Default Media Receiver frequently ignores activeTrackIds in MediaLoadRequestData
            // for sideloaded WebVTT tracks; explicitly activate track 1L once the receiver reports media loaded.
            if (rmc != null && tracks.isNotEmpty()) {
                val cb = object : RemoteMediaClient.Callback() {
                    private var applied = false
                    override fun onStatusUpdated() {
                        if (applied) return
                        val hasMedia = rmc.mediaInfo != null
                        val activeIds = rmc.mediaStatus?.activeTrackIds
                        if (hasMedia) {
                            applied = true
                            if (activeIds == null || !activeIds.contains(1L)) {
                                runCatching {
                                    rmc.setActiveMediaTracks(longArrayOf(1L))
                                    rmc.setTextTrackStyle(textStyle)
                                }
                            }
                            rmc.unregisterCallback(this)
                        }
                    }
                }
                rmc.registerCallback(cb)
                mainHandler.postDelayed({ runCatching { rmc.unregisterCallback(cb) } }, 15_000L)
            }
        }
        startStatusPolling(session)
        session.castDevice?.friendlyName ?: _devices.value.firstOrNull { it.id == deviceId }?.name ?: "Chromecast"
    }

    private suspend fun connectSession(deviceId: String): CastSession? {
        val deferred = CompletableDeferred<CastSession?>()
        withContext(Dispatchers.Main) {
            if (!ensureInitializedOnMain()) {
                deferred.complete(null)
                return@withContext
            }
            val cc = castContext
            val mr = mediaRouter
            val existing = cc?.sessionManager?.currentCastSession
            val targetRoute = mr?.routes?.firstOrNull { it.id == deviceId }
            if (existing != null && existing.isConnected) {
                if (targetRoute == null || mr.selectedRoute.id == targetRoute.id) {
                    deferred.complete(existing)
                    return@withContext
                }
            }
            if (targetRoute == null) {
                deferred.complete(existing?.takeIf { it.isConnected })
                return@withContext
            }
            pendingSessionReady?.cancel()
            pendingSessionReady = deferred
            mr.selectRoute(targetRoute)
        }
        return withTimeoutOrNull(12_000L) { deferred.await() }
    }

    private fun startStatusPolling(session: CastSession) {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val snapshot = withContext(Dispatchers.Main) {
                    if (!session.isConnected) return@withContext null
                    val rmc = session.remoteMediaClient
                    val pos = rmc?.approximateStreamPosition ?: 0L
                    val dur = rmc?.streamDuration?.takeIf { it > 0L } ?: 0L
                    val playing = rmc?.isPlaying == true || rmc?.isBuffering == true
                    val vol = (session.volume * 100.0).toInt().coerceIn(0, 100)
                    val muted = session.isMute
                    val idleErr = if (rmc?.playerState == MediaStatus.PLAYER_STATE_IDLE &&
                        rmc.idleReason == MediaStatus.IDLE_REASON_ERROR
                    ) {
                        "Chromecast could not play this stream/codec — try another source or Globe TV App"
                    } else {
                        null
                    }
                    GoogleCastStatus(
                        isConnected = true,
                        deviceName = session.castDevice?.friendlyName ?: "Chromecast",
                        isPlaying = playing,
                        positionMs = pos.coerceAtLeast(0L),
                        durationMs = dur,
                        volume = vol,
                        isMuted = muted,
                        errorMessage = idleErr ?: _status.value.errorMessage,
                    )
                }
                if (snapshot == null) {
                    _status.value = GoogleCastStatus()
                    break
                }
                _status.value = snapshot
                delay(1200L)
            }
        }
    }

    suspend fun togglePlayPause() = withContext(Dispatchers.Main) {
        val rmc = castContext?.sessionManager?.currentCastSession?.remoteMediaClient ?: return@withContext
        if (rmc.isPlaying) rmc.pause() else rmc.play()
    }

    suspend fun seekTo(positionMs: Long) = withContext(Dispatchers.Main) {
        val rmc = castContext?.sessionManager?.currentCastSession?.remoteMediaClient ?: return@withContext
        val opts = MediaSeekOptions.Builder().setPosition(positionMs.coerceAtLeast(0L)).build()
        rmc.seek(opts)
    }

    suspend fun seekBy(deltaMs: Long) {
        val cur = _status.value.positionMs
        seekTo((cur + deltaMs).coerceAtLeast(0L))
    }

    suspend fun adjustVolume(deltaPercent: Int) = withContext(Dispatchers.Main) {
        val session = castContext?.sessionManager?.currentCastSession ?: return@withContext
        val next = (session.volume + (deltaPercent / 100.0)).coerceIn(0.0, 1.0)
        runCatching {
            session.setVolume(next)
            session.setMute(false)
        }
    }

    suspend fun toggleMute() = withContext(Dispatchers.Main) {
        val session = castContext?.sessionManager?.currentCastSession ?: return@withContext
        runCatching { session.setMute(!session.isMute) }
    }

    suspend fun setPlaybackSpeed(speed: Float) = withContext(Dispatchers.Main) {
        val rmc = castContext?.sessionManager?.currentCastSession?.remoteMediaClient ?: return@withContext
        runCatching { rmc.setPlaybackRate(speed.toDouble().coerceIn(0.5, 2.0)) }
    }

    suspend fun stopAndDisconnect() {
        pollJob?.cancel()
        pollJob = null
        withContext(Dispatchers.Main) {
            runCatching {
                val sm = castContext?.sessionManager
                sm?.currentCastSession?.remoteMediaClient?.stop()
                sm?.endCurrentSession(true)
            }
        }
        withContext(Dispatchers.IO) {
            proxyToken = ""
            proxyTargetUrl = ""
            proxyHeaders = emptyMap()
            proxySubtitleUrl = null
            proxySegmentMap.clear()
            runCatching { proxyServer?.stop(200, 500) }
            proxyServer = null
            releaseProxyWifiLock()
        }
        _status.value = GoogleCastStatus()
    }

    private fun getLocalIpAddress(): String = CastNetworkUtils.findWifiLanIpv4(context)

    private fun ensureCorsProxy(
        targetUrl: String,
        headers: Map<String, String>,
        subtitleUrl: String?,
        isHlsHint: Boolean = false,
    ): Pair<String, String?> {
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        proxyToken = token
        proxyTargetUrl = targetUrl
        proxyHeaders = CastNetworkUtils.sanitizeProxyHeaders(headers)
        proxySubtitleUrl = subtitleUrl
        proxySegmentMap.clear()
        proxySegmentCounter.set(0L)
        acquireProxyWifiLock()

        if (proxyServer == null) {
            val srv = embeddedServer(CIO, port = proxyPort, host = "0.0.0.0") {
                routing {
                    options("{...}") {
                        call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                        call.response.header(HttpHeaders.AccessControlAllowMethods, "GET, HEAD, OPTIONS")
                        call.response.header(HttpHeaders.AccessControlAllowHeaders, "*")
                        call.response.header(HttpHeaders.AccessControlExposeHeaders, "Content-Length, Content-Range, Accept-Ranges, Content-Type")
                        call.respond(HttpStatusCode.NoContent)
                    }
                    head("/subtitle.vtt") {
                        call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                        call.response.header(HttpHeaders.AccessControlExposeHeaders, "Content-Length, Content-Type")
                        val reqToken = call.request.queryParameters["t"].orEmpty()
                        val subSrc = proxySubtitleUrl
                        if (reqToken != proxyToken || subSrc.isNullOrBlank()) {
                            call.respond(HttpStatusCode.NotFound)
                            return@head
                        }
                        call.response.header(HttpHeaders.ContentType, "text/vtt; charset=utf-8")
                        call.respond(HttpStatusCode.OK)
                    }
                    get("/subtitle.vtt") {
                        call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                        call.response.header(HttpHeaders.AccessControlExposeHeaders, "Content-Length, Content-Type")
                        val reqToken = call.request.queryParameters["t"].orEmpty()
                        val subSrc = proxySubtitleUrl
                        if (reqToken != proxyToken || subSrc.isNullOrBlank()) {
                            call.respondText("Not found", status = HttpStatusCode.NotFound)
                            return@get
                        }
                        val vtt = withContext(Dispatchers.IO) { loadSubtitleAsVtt(subSrc) }
                        if (vtt.isNullOrBlank()) {
                            call.respondText("Subtitle unavailable", status = HttpStatusCode.NotFound)
                            return@get
                        }
                        call.respondText(vtt, ContentType.parse("text/vtt; charset=utf-8"), HttpStatusCode.OK)
                    }
                    head("/stream") {
                        call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                        call.response.header(HttpHeaders.AccessControlExposeHeaders, "Content-Length, Content-Range, Accept-Ranges, Content-Type")
                        val reqToken = call.request.queryParameters["t"].orEmpty()
                        if (reqToken != proxyToken || proxyTargetUrl.isBlank()) {
                            call.respond(HttpStatusCode.Forbidden)
                            return@head
                        }
                        val segId = call.request.queryParameters["id"]
                        val target = if (segId != null) {
                            proxySegmentMap[segId] ?: run {
                                call.respond(HttpStatusCode.Forbidden)
                                return@head
                            }
                        } else {
                            proxyTargetUrl
                        }
                        val upstreamMeta = withContext(Dispatchers.IO) {
                            runCatching {
                                val reqBuilder = Request.Builder().url(target).head()
                                var hasUa = false
                                proxyHeaders.forEach { (k, v) ->
                                    if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                                    if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
                                }
                                if (!hasUa) reqBuilder.header("User-Agent", DEFAULT_BROWSER_UA)
                                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                                    Pair(resp.header("Content-Type"), resp.header("Content-Length"))
                                }
                            }.getOrNull()
                        }
                        val isHls = CastNetworkUtils.isHlsPlaylistUrl(target) ||
                            upstreamMeta?.first?.contains("mpegurl", ignoreCase = true) == true
                        call.response.header(HttpHeaders.AcceptRanges, "bytes")
                        call.response.header(
                            HttpHeaders.ContentType,
                            upstreamMeta?.first?.takeIf { it.isNotBlank() }
                                ?: if (isHls) "application/vnd.apple.mpegurl" else "video/mp4",
                        )
                        upstreamMeta?.second?.takeIf { it.isNotBlank() }?.let {
                            call.response.header(HttpHeaders.ContentLength, it)
                        }
                        call.respond(HttpStatusCode.OK)
                    }
                    get("/stream") {
                        call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                        call.response.header(HttpHeaders.AccessControlExposeHeaders, "Content-Length, Content-Range, Accept-Ranges, Content-Type")
                        val reqToken = call.request.queryParameters["t"].orEmpty()
                        if (reqToken != proxyToken || proxyTargetUrl.isBlank()) {
                            call.respondText("Forbidden", status = HttpStatusCode.Forbidden)
                            return@get
                        }
                        val segId = call.request.queryParameters["id"]
                        val target = if (segId != null) {
                            proxySegmentMap[segId] ?: run {
                                call.respondText("Unknown segment", status = HttpStatusCode.Forbidden)
                                return@get
                            }
                        } else {
                            proxyTargetUrl
                        }

                        val reqBuilder = Request.Builder().url(target).get()
                        var hasUa = false
                        proxyHeaders.forEach { (k, v) ->
                            if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
                        }
                        if (!hasUa) reqBuilder.header("User-Agent", DEFAULT_BROWSER_UA)
                        call.request.headers[HttpHeaders.Range]?.let { reqBuilder.header("Range", it) }

                        val ok = runCatching {
                            withContext(Dispatchers.IO) {
                                streamOkHttpClient.newCall(reqBuilder.build()).execute().use { upstream ->
                                    val finalTarget = upstream.request.url.toString()
                                    val ct = upstream.header("Content-Type").orEmpty()
                                    val isPlaylist = CastNetworkUtils.isHlsPlaylistUrl(finalTarget) ||
                                        CastNetworkUtils.isHlsPlaylistUrl(target) ||
                                        ct.contains("mpegurl", ignoreCase = true)
                                    if (isPlaylist) {
                                        val rewritten = rewriteHls(upstream.body?.string().orEmpty(), finalTarget, reqToken)
                                        call.respondText(
                                            rewritten,
                                            ContentType.parse("application/vnd.apple.mpegurl"),
                                            HttpStatusCode.fromValue(upstream.code),
                                        )
                                    } else {
                                        val body = upstream.body ?: run {
                                            call.respondText("Empty upstream", status = HttpStatusCode.BadGateway)
                                            return@use
                                        }
                                        call.response.header(HttpHeaders.AcceptRanges, "bytes")
                                        upstream.header("Content-Range")?.let { call.response.header(HttpHeaders.ContentRange, it) }
                                        val parsedContentLength = upstream.header("Content-Length")?.trim()?.toLongOrNull()
                                        val outCt = if (ct.isNotBlank()) {
                                            runCatching { ContentType.parse(ct.substringBefore(";").trim()) }.getOrDefault(ContentType.Video.MP4)
                                        } else ContentType.Video.MP4
                                        val outStatus = HttpStatusCode.fromValue(upstream.code)
                                        // Use OutgoingContent.WriteChannelContent with explicit contentLength so Ktor CIO
                                        // sends RFC-7230-compliant Content-Length WITHOUT duplicate Transfer-Encoding: chunked.
                                        call.respond(object : OutgoingContent.WriteChannelContent() {
                                            override val contentType: ContentType = outCt
                                            override val status: HttpStatusCode = outStatus
                                            override val contentLength: Long? = parsedContentLength
                                            override suspend fun writeTo(channel: ByteWriteChannel) {
                                                val buf = ByteArray(64 * 1024)
                                                body.byteStream().use { input ->
                                                    while (true) {
                                                        val read = input.read(buf)
                                                        if (read <= 0) break
                                                        channel.writeFully(buf, 0, read)
                                                    }
                                                }
                                            }
                                        })
                                    }
                                }
                            }
                        }
                        if (ok.isFailure) {
                            runCatching {
                                call.respondText("Upstream error", status = HttpStatusCode.BadGateway)
                            }
                        }
                    }
                }
            }
            srv.start(wait = false)
            proxyServer = srv
        }

        val ip = getLocalIpAddress()
        val extHint = if (isHlsHint || CastNetworkUtils.isHlsPlaylistUrl(targetUrl)) "&ext=.m3u8" else "&ext=.mp4"
        val streamProxy = "http://$ip:$proxyPort/stream?t=$token$extHint"
        val subProxy = if (!subtitleUrl.isNullOrBlank()) "http://$ip:$proxyPort/subtitle.vtt?t=$token" else null
        return streamProxy to subProxy
    }

    private fun registerSegmentUrl(resolvedUrl: String): String {
        val id = proxySegmentCounter.incrementAndGet().toString(36)
        proxySegmentMap[id] = resolvedUrl
        return id
    }

    private fun rewriteHls(raw: String, baseUrl: String, token: String): String {
        val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return raw
        val ip = getLocalIpAddress()
        return raw.lines().joinToString("\n") { line ->
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> line
                trimmed.startsWith("#") -> Regex("""URI="([^"]+)"""").replace(line) { m ->
                    val resolved = runCatching { baseUri.resolve(m.groupValues[1]).toString() }.getOrDefault(m.groupValues[1])
                    val segId = registerSegmentUrl(resolved)
                    """URI="http://$ip:$proxyPort/stream?t=$token&id=$segId""""
                }
                else -> {
                    val resolved = runCatching { baseUri.resolve(trimmed).toString() }.getOrDefault(trimmed)
                    val segId = registerSegmentUrl(resolved)
                    "http://$ip:$proxyPort/stream?t=$token&id=$segId"
                }
            }
        }
    }

    private fun loadSubtitleAsVtt(source: String): String? = runCatching {
        val rawBytes = when {
            source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true) -> {
                val req = Request.Builder()
                    .url(source)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                    .get()
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.bytes()
                }
            }
            source.startsWith("content://", ignoreCase = true) -> {
                context.contentResolver.openInputStream(Uri.parse(source))?.use { it.readBytes() }
            }
            source.startsWith("file://", ignoreCase = true) -> {
                val path = Uri.parse(source).path ?: return@runCatching null
                java.io.File(path).takeIf { it.exists() }?.readBytes()
            }
            else -> java.io.File(source).takeIf { it.exists() }?.readBytes()
        } ?: return@runCatching null

        val decoded = CastNetworkUtils.decodeSubtitleBytesToUtf8(rawBytes)
        if (decoded.isBlank()) return@runCatching null
        CastNetworkUtils.convertSrtToWebVtt(decoded)
    }.getOrNull()

    private fun detectMime(url: String, isLive: Boolean, probedContentType: String = ""): String {
        val ct = probedContentType.substringBefore(";").trim().lowercase()
        if (ct.contains("mpegurl")) return "application/x-mpegurl"
        if (ct == "video/mp4" || ct == "video/webm" || ct == "video/mp2t" || ct == "video/x-matroska") return ct
        val lower = url.substringBefore("?").lowercase()
        return when {
            lower.endsWith(".m3u8") || url.contains(".m3u8", ignoreCase = true) -> "application/x-mpegurl"
            lower.endsWith(".mpd") -> "application/dash+xml"
            lower.endsWith(".ts") || lower.endsWith(".m2ts") -> "video/mp2t"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".mkv") -> "video/x-matroska"
            isLive -> "application/x-mpegurl"
            else -> "video/mp4"
        }
    }
}
