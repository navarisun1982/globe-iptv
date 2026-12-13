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
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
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

    private var proxyServerSocket: ServerSocket? = null
    private var proxyAcceptThread: Thread? = null
    private var proxyExecutor: ExecutorService? = null
    private val activeUpstreamCalls = java.util.concurrent.ConcurrentHashMap.newKeySet<okhttp3.Call>()
    private var proxyWifiLock: WifiManager.WifiLock? = null
    private val proxyPort = 8798
    @Volatile private var proxyToken = ""
    @Volatile private var proxyTargetUrl = ""
    @Volatile private var proxyHeaders: Map<String, String> = emptyMap()
    @Volatile private var proxySubtitleUrl: String? = null
    @Volatile private var proxySubtitleVttCache: String? = null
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
                Regex("""\bar\b""", RegexOption.IGNORE_CASE).containsMatchIn(subtitleLabel.orEmpty())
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
                } else if (tracks.isNotEmpty()) {
                    // Explicitly activate track 1L as soon as load succeeds
                    runCatching {
                        rmc.setActiveMediaTracks(longArrayOf(1L))
                        rmc.setTextTrackStyle(textStyle)
                    }
                }
            }
            // Google Cast Default Media Receiver frequently ignores activeTrackIds in MediaLoadRequestData
            // for sideloaded WebVTT tracks, or drops them if applied before the new contentId is playing.
            // Watch status updates until THIS playableUrl is active and track 1L is confirmed enabled.
            if (rmc != null && tracks.isNotEmpty()) {
                val cb = object : RemoteMediaClient.Callback() {
                    private var attempts = 0
                    private var lastAttemptAt = 0L
                    override fun onStatusUpdated() {
                        val curContentId = rmc.mediaInfo?.contentId
                        if (curContentId != playableUrl) return
                        val pState = rmc.playerState
                        if (pState != MediaStatus.PLAYER_STATE_PLAYING &&
                            pState != MediaStatus.PLAYER_STATE_PAUSED &&
                            pState != MediaStatus.PLAYER_STATE_BUFFERING
                        ) {
                            return
                        }
                        val activeIds = rmc.mediaStatus?.activeTrackIds
                        if (activeIds != null && activeIds.contains(1L)) {
                            runCatching { rmc.unregisterCallback(this) }
                            return
                        }
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (attempts < 4 && now - lastAttemptAt >= 900L) {
                            attempts++
                            lastAttemptAt = now
                            runCatching {
                                rmc.setActiveMediaTracks(longArrayOf(1L))
                                rmc.setTextTrackStyle(textStyle)
                            }
                        } else if (attempts >= 4) {
                            runCatching { rmc.unregisterCallback(this) }
                        }
                    }
                }
                rmc.registerCallback(cb)
                mainHandler.postDelayed({ runCatching { rmc.unregisterCallback(cb) } }, 20_000L)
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
            proxySubtitleVttCache = null
            proxySegmentMap.clear()
            cancelAllActiveUpstreamCalls()
            stopSocketProxy()
            releaseProxyWifiLock()
        }
        _status.value = GoogleCastStatus()
    }

    private fun cancelAllActiveUpstreamCalls() {
        val snapshot = activeUpstreamCalls.toList()
        activeUpstreamCalls.clear()
        snapshot.forEach { runCatching { it.cancel() } }
    }

    @Synchronized
    private fun stopSocketProxy() {
        runCatching { proxyServerSocket?.close() }
        proxyServerSocket = null
        runCatching { proxyAcceptThread?.interrupt() }
        proxyAcceptThread = null
        runCatching { proxyExecutor?.shutdownNow() }
        proxyExecutor = null
    }

    private fun getLocalIpAddress(): String = CastNetworkUtils.findWifiLanIpv4(context)

    private fun ensureCorsProxy(
        targetUrl: String,
        headers: Map<String, String>,
        subtitleUrl: String?,
        isHlsHint: Boolean = false,
    ): Pair<String, String?> {
        cancelAllActiveUpstreamCalls()
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        proxyToken = token
        proxyTargetUrl = targetUrl
        proxyHeaders = CastNetworkUtils.sanitizeProxyHeaders(headers)
        proxySubtitleUrl = subtitleUrl
        proxySubtitleVttCache = if (!subtitleUrl.isNullOrBlank()) loadSubtitleAsVtt(subtitleUrl) else null
        proxySegmentMap.clear()
        proxySegmentCounter.set(0L)
        acquireProxyWifiLock()

        synchronized(this) {
            if (proxyServerSocket == null || proxyServerSocket?.isClosed == true) {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress("0.0.0.0", proxyPort), 64)
                }
                val exec = Executors.newCachedThreadPool()
                proxyServerSocket = ss
                proxyExecutor = exec
                val acceptThread = Thread {
                    while (!ss.isClosed && !Thread.currentThread().isInterrupted) {
                        val client = runCatching { ss.accept() }.getOrNull() ?: break
                        exec.execute { handleProxyClient(client) }
                    }
                }.apply {
                    name = "globe-cast-proxy-accept"
                    isDaemon = true
                    start()
                }
                proxyAcceptThread = acceptThread
            }
        }

        val ip = getLocalIpAddress()
        val extHint = if (isHlsHint || CastNetworkUtils.isHlsPlaylistUrl(targetUrl)) "&ext=.m3u8" else "&ext=.mp4"
        val streamProxy = "http://$ip:$proxyPort/stream?t=$token$extHint"
        val subProxy = if (!proxySubtitleVttCache.isNullOrBlank()) "http://$ip:$proxyPort/subtitle.vtt?t=$token" else null
        return streamProxy to subProxy
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        return buildMap {
            rawQuery.split('&').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
                    val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
                    put(k, v)
                }
            }
        }
    }

    private fun writeSimpleResponse(
        out: BufferedOutputStream,
        statusLine: String,
        contentType: String = "text/plain; charset=utf-8",
        bodyBytes: ByteArray = ByteArray(0),
        extraHeaders: List<Pair<String, String>> = emptyList(),
        omitBody: Boolean = false,
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(statusLine).append("\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
        sb.append("Access-Control-Allow-Headers: *\r\n")
        sb.append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges, Content-Type\r\n")
        if (contentType.isNotBlank()) {
            sb.append("Content-Type: ").append(contentType).append("\r\n")
        }
        extraHeaders.forEach { (k, v) -> sb.append(k).append(": ").append(v).append("\r\n") }
        sb.append("Content-Length: ").append(bodyBytes.size).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        if (!omitBody && bodyBytes.isNotEmpty()) {
            out.write(bodyBytes)
        }
        out.flush()
    }

    private fun handleProxyClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.tcpNoDelay = true
                sock.soTimeout = 15_000
                runCatching { sock.sendBufferSize = 256 * 1024 }
                val reader = BufferedReader(InputStreamReader(BufferedInputStream(sock.getInputStream()), Charsets.ISO_8859_1))
                val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)

                val requestLine = reader.readLine()?.trim() ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val rawTarget = parts[1]
                val path = rawTarget.substringBefore('?')
                val query = parseQueryParams(rawTarget.substringAfter('?', ""))

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                if (method == "OPTIONS") {
                    writeSimpleResponse(out, "204 No Content", contentType = "")
                    return
                }

                val reqToken = query["t"].orEmpty()
                if (reqToken != proxyToken) {
                    writeSimpleResponse(out, "403 Forbidden", bodyBytes = "Forbidden".toByteArray())
                    return
                }

                if (path == "/subtitle.vtt") {
                    val vtt = proxySubtitleVttCache ?: proxySubtitleUrl?.let { loadSubtitleAsVtt(it) }
                    if (vtt.isNullOrBlank()) {
                        writeSimpleResponse(out, "404 Not Found", bodyBytes = "Not found".toByteArray())
                        return
                    }
                    val bytes = vtt.toByteArray(Charsets.UTF_8)
                    writeSimpleResponse(
                        out = out,
                        statusLine = "200 OK",
                        contentType = "text/vtt; charset=utf-8",
                        bodyBytes = bytes,
                        omitBody = method == "HEAD",
                    )
                    return
                }

                if (path != "/stream" || proxyTargetUrl.isBlank()) {
                    writeSimpleResponse(out, "404 Not Found", bodyBytes = "Not found".toByteArray())
                    return
                }

                val segId = query["id"]
                val target = if (segId != null) {
                    proxySegmentMap[segId] ?: run {
                        writeSimpleResponse(out, "403 Forbidden", bodyBytes = "Unknown segment".toByteArray())
                        return
                    }
                } else {
                    proxyTargetUrl
                }

                val reqBuilder = Request.Builder().url(target)
                if (method == "HEAD") reqBuilder.head() else reqBuilder.get()
                var hasUa = false
                proxyHeaders.forEach { (k, v) ->
                    if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                    if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
                }
                if (!hasUa) reqBuilder.header("User-Agent", DEFAULT_BROWSER_UA)
                if (!rangeHeader.isNullOrBlank() && method != "HEAD") {
                    reqBuilder.header("Range", rangeHeader)
                }

                val upstreamCall = streamOkHttpClient.newCall(reqBuilder.build())
                activeUpstreamCalls.add(upstreamCall)
                try {
                    upstreamCall.execute().use { upstream ->
                        val finalTarget = upstream.request.url.toString()
                        val ct = upstream.header("Content-Type").orEmpty()
                        val isPlaylist = CastNetworkUtils.isHlsPlaylistUrl(finalTarget) ||
                            CastNetworkUtils.isHlsPlaylistUrl(target) ||
                            ct.contains("mpegurl", ignoreCase = true)

                        if (method == "HEAD") {
                            val outCt = ct.takeIf { it.isNotBlank() }
                                ?: if (isPlaylist) "application/vnd.apple.mpegurl" else "video/mp4"
                            val len = upstream.header("Content-Length")?.trim()?.toLongOrNull()
                            val sb = StringBuilder()
                            sb.append("HTTP/1.1 ").append(upstream.code).append(" ").append(upstream.message.ifBlank { "OK" }).append("\r\n")
                            sb.append("Access-Control-Allow-Origin: *\r\n")
                            sb.append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges, Content-Type\r\n")
                            sb.append("Accept-Ranges: bytes\r\n")
                            sb.append("Content-Type: ").append(outCt).append("\r\n")
                            if (len != null) sb.append("Content-Length: ").append(len).append("\r\n")
                            sb.append("Connection: close\r\n\r\n")
                            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                            out.flush()
                            return
                        }

                        if (isPlaylist) {
                            val rewritten = rewriteHls(upstream.body?.string().orEmpty(), finalTarget, reqToken)
                            val bytes = rewritten.toByteArray(Charsets.UTF_8)
                            writeSimpleResponse(
                                out = out,
                                statusLine = "${upstream.code} ${upstream.message.ifBlank { "OK" }}",
                                contentType = "application/vnd.apple.mpegurl",
                                bodyBytes = bytes,
                            )
                            return
                        }

                        val body = upstream.body ?: run {
                            writeSimpleResponse(out, "502 Bad Gateway", bodyBytes = "Empty upstream".toByteArray())
                            return
                        }
                        val outCt = ct.substringBefore(";").trim().ifBlank { "video/mp4" }
                        val sb = StringBuilder()
                        sb.append("HTTP/1.1 ").append(upstream.code).append(" ").append(upstream.message.ifBlank { "OK" }).append("\r\n")
                        sb.append("Access-Control-Allow-Origin: *\r\n")
                        sb.append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges, Content-Type\r\n")
                        sb.append("Accept-Ranges: bytes\r\n")
                        sb.append("Content-Type: ").append(outCt).append("\r\n")
                        upstream.header("Content-Range")?.let { sb.append("Content-Range: ").append(it).append("\r\n") }
                        upstream.header("Content-Length")?.trim()?.toLongOrNull()?.let {
                            sb.append("Content-Length: ").append(it).append("\r\n")
                        }
                        sb.append("Connection: close\r\n\r\n")
                        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                        out.flush()

                        val buf = ByteArray(64 * 1024)
                        body.byteStream().use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                            }
                        }
                        out.flush()
                    }
                } finally {
                    activeUpstreamCalls.remove(upstreamCall)
                    runCatching { upstreamCall.cancel() }
                }
            }
        }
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
