package com.globeiptv.core.pairing

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

data class CastDevice(
    val name: String,
    val host: String,
    val port: Int = GlobeCastConstants.CAST_PORT,
)

data class CastPlayRequest(
    val title: String,
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val isLive: Boolean = false,
    val positionMs: Long = 0L,
    val subtitleUrl: String? = null,
    val subtitleLabel: String? = null,
    val subtitleColor: String? = null,
    val subtitleSize: String? = null,
)

data class CastRemoteCommand(
    val action: String,
    val valueLong: Long = 0L,
    val valueInt: Int = 0,
    val valueFloat: Float = 1f,
    val string1: String? = null,
    val string2: String? = null,
)

data class CastPlaybackStatus(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isLive: Boolean = false,
    val title: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1f,
)

object GlobeCastConstants {
    const val SERVICE_TYPE = "_globeiptv._tcp."
    const val CAST_PORT = 8795
    const val DISCOVERY_UDP_PORT = 8796
    const val DISCOVERY_MAGIC = "GLOBE_CAST_DISCOVER_V1"
    const val DISCOVERY_REPLY_PREFIX = "GLOBE_CAST_HERE_V1|"
}

@Singleton
class GlobeCastReceiver @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var server: EmbeddedServer<*, *>? = null
    private var nsdManager: NsdManager? = null
    private var regListener: NsdManager.RegistrationListener? = null
    private var udpJob: Job? = null
    private var udpSocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val _incomingCast = MutableSharedFlow<CastPlayRequest>(extraBufferCapacity = 4)
    val incomingCast: SharedFlow<CastPlayRequest> = _incomingCast.asSharedFlow()

    private val _pendingCast = MutableStateFlow<CastPlayRequest?>(null)
    val pendingCast: StateFlow<CastPlayRequest?> = _pendingCast.asStateFlow()

    private val _remoteCommands = MutableSharedFlow<CastRemoteCommand>(extraBufferCapacity = 16)
    val remoteCommands: SharedFlow<CastRemoteCommand> = _remoteCommands.asSharedFlow()

    @Volatile
    private var currentStatus: CastPlaybackStatus = CastPlaybackStatus()

    @Volatile
    var onCastReceived: ((CastPlayRequest) -> Unit)? = null

    @Volatile
    var debugSnapshotProvider: (() -> String)? = null

    @Volatile
    var lanUpdateHandler: ((apkUrl: String, sha256: String?) -> String)? = null

    val deviceName: String = "Globe TV (${Build.MODEL})"

    fun updatePlaybackStatus(
        isActive: Boolean,
        isPlaying: Boolean,
        isLive: Boolean,
        title: String,
        positionMs: Long,
        durationMs: Long,
        playbackSpeed: Float = 1f,
    ) {
        val prev = currentStatus
        currentStatus = prev.copy(
            isActive = isActive,
            isPlaying = isPlaying,
            isLive = isLive,
            title = title,
            positionMs = positionMs,
            durationMs = durationMs,
            playbackSpeed = playbackSpeed,
        )
    }

    private fun readSystemVolume(): Pair<Int, Boolean> {
        return runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 50 to false
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
            val muted = am.isStreamMute(AudioManager.STREAM_MUSIC) || cur == 0
            ((cur * 100) / max) to muted
        }.getOrDefault(50 to false)
    }

    private fun applyVolumeCommand(cmd: CastRemoteCommand) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            when (cmd.action) {
                "volume_delta" -> {
                    val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    val step = if (cmd.valueInt >= 0) 1 else -1
                    val target = (cur + step).coerceIn(0, max)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                }
                "volume_set" -> {
                    val target = ((cmd.valueInt.coerceIn(0, 100) * max) / 100).coerceIn(0, max)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                }
                "mute_toggle" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                }
            }
            val (volPct, muted) = readSystemVolume()
            currentStatus = currentStatus.copy(volume = volPct, isMuted = muted)
        }
    }

    fun consumePendingCast(): CastPlayRequest? {
        val current = _pendingCast.value
        if (current != null) {
            _pendingCast.value = null
        }
        return current
    }

    fun getLocalIpAddress(): String = CastNetworkUtils.findWifiLanIpv4(context)

    @Synchronized
    fun start() {
        if (server != null) return
        runCatching {
            val srv = embeddedServer(CIO, port = GlobeCastConstants.CAST_PORT, host = "0.0.0.0") {
                routing {
                    get("/cast/info") {
                        val json = JSONObject()
                            .put("name", deviceName)
                            .put("port", GlobeCastConstants.CAST_PORT)
                            .toString()
                        call.respondText(json, ContentType.Application.Json)
                    }
                    get("/cast/debug") {
                        val json = runCatching { debugSnapshotProvider?.invoke() }.getOrNull()
                            ?: """{"ok":false,"error":"Diagnostics not attached"}"""
                        call.respondText(json, ContentType.Application.Json)
                    }
                    post("/cast/lan-update") {
                        val raw = call.receiveText()
                        val obj = runCatching { JSONObject(raw) }.getOrNull()
                        val url = obj?.optString("url")?.trim().orEmpty()
                        val sha = obj?.optString("sha256")?.trim()?.takeIf { it.isNotBlank() && it != "null" }
                        val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
                        val isPrivateLan = url.startsWith("http://", ignoreCase = true) && (
                            host.startsWith("192.168.") ||
                                host.startsWith("10.") ||
                                Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\.").containsMatchIn(host)
                            )
                        if (!isPrivateLan) {
                            call.respondText(
                                """{"ok":false,"error":"LAN update URL must be http:// on a private LAN IP"}""",
                                ContentType.Application.Json,
                                HttpStatusCode.BadRequest,
                            )
                            return@post
                        }
                        val handler = lanUpdateHandler
                        if (handler == null) {
                            call.respondText(
                                """{"ok":false,"error":"LAN updater not attached"}""",
                                ContentType.Application.Json,
                                HttpStatusCode.ServiceUnavailable,
                            )
                            return@post
                        }
                        val msg = runCatching { handler(url, sha) }.getOrElse { it.message ?: "Failed" }
                        val resp = JSONObject().put("ok", true).put("message", msg).toString()
                        call.respondText(resp, ContentType.Application.Json)
                    }
                    get("/cast/status") {
                        val (volPct, muted) = readSystemVolume()
                        val st = currentStatus.copy(volume = volPct, isMuted = muted)
                        val json = JSONObject()
                            .put("isActive", st.isActive)
                            .put("isPlaying", st.isPlaying)
                            .put("isLive", st.isLive)
                            .put("title", st.title)
                            .put("positionMs", st.positionMs)
                            .put("durationMs", st.durationMs)
                            .put("volume", st.volume)
                            .put("isMuted", st.isMuted)
                            .put("playbackSpeed", st.playbackSpeed.toDouble())
                            .toString()
                        call.respondText(json, ContentType.Application.Json)
                    }
                    post("/cast/command") {
                        val raw = call.receiveText()
                        val obj = runCatching { JSONObject(raw) }.getOrNull()
                        val action = obj?.optString("action")?.trim().orEmpty()
                        if (action.isBlank()) {
                            call.respondText("""{"ok":false}""", ContentType.Application.Json, HttpStatusCode.BadRequest)
                            return@post
                        }
                        val cmd = CastRemoteCommand(
                            action = action,
                            valueLong = obj?.optLong("valueLong", 0L) ?: 0L,
                            valueInt = obj?.optInt("valueInt", 0) ?: 0,
                            valueFloat = (obj?.optDouble("valueFloat", 1.0) ?: 1.0).toFloat(),
                            string1 = obj?.optString("string1")?.takeIf { it.isNotBlank() && it != "null" },
                            string2 = obj?.optString("string2")?.takeIf { it.isNotBlank() && it != "null" },
                        )
                        if (action == "volume_delta" || action == "volume_set" || action == "mute_toggle") {
                            applyVolumeCommand(cmd)
                        } else {
                            if (action == "stop") {
                                currentStatus = currentStatus.copy(isActive = false, isPlaying = false)
                            }
                            _remoteCommands.tryEmit(cmd)
                        }
                        val (volPct, muted) = readSystemVolume()
                        val st = currentStatus.copy(volume = volPct, isMuted = muted)
                        val json = JSONObject()
                            .put("ok", true)
                            .put("volume", st.volume)
                            .put("isMuted", st.isMuted)
                            .toString()
                        call.respondText(json, ContentType.Application.Json)
                    }
                    post("/cast/play") {
                        val raw = call.receiveText()
                        val obj = runCatching { JSONObject(raw) }.getOrNull()
                        val streamUrl = obj?.optString("streamUrl")?.trim().orEmpty()
                        if (streamUrl.isBlank() ||
                            (!streamUrl.startsWith("http://", ignoreCase = true) &&
                                !streamUrl.startsWith("https://", ignoreCase = true))
                        ) {
                            call.respondText(
                                """{"ok":false,"error":"Invalid or missing HTTP streamUrl"}""",
                                ContentType.Application.Json,
                                HttpStatusCode.BadRequest,
                            )
                            return@post
                        }
                        val parsedHeaders = buildMap {
                            val hObj = obj?.optJSONObject("headers")
                            if (hObj != null) {
                                val keys = hObj.keys()
                                while (keys.hasNext()) {
                                    val k = keys.next()?.trim().orEmpty()
                                    val v = hObj.optString(k, "").trim()
                                    if (k.isNotBlank() && v.isNotBlank() &&
                                        !k.contains('\r') && !k.contains('\n') &&
                                        !v.contains('\r') && !v.contains('\n')
                                    ) {
                                        put(k, v)
                                    }
                                }
                            }
                        }
                        val rawSubUrl = obj?.optString("subtitleUrl")
                            ?.trim()
                            ?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                        val req = CastPlayRequest(
                            title = obj?.optString("title").orEmpty().ifBlank { "Casted Video" },
                            streamUrl = streamUrl,
                            headers = parsedHeaders,
                            isLive = obj?.optBoolean("isLive", false) ?: false,
                            positionMs = obj?.optLong("positionMs", 0L) ?: 0L,
                            subtitleUrl = rawSubUrl,
                            subtitleLabel = obj?.optString("subtitleLabel")?.takeIf { it.isNotBlank() && it != "null" },
                            subtitleColor = obj?.optString("subtitleColor")?.takeIf { it.isNotBlank() && it != "null" },
                            subtitleSize = obj?.optString("subtitleSize")?.takeIf { it.isNotBlank() && it != "null" },
                        )
                        _pendingCast.value = req
                        _incomingCast.tryEmit(req)
                        runCatching { onCastReceived?.invoke(req) }
                        val respJson = JSONObject()
                            .put("ok", true)
                            .put("device", deviceName)
                            .toString()
                        call.respondText(respJson, ContentType.Application.Json)
                    }
                }
            }
            srv.start(wait = false)
            server = srv
            // NOTE: Do NOT hold WifiManager.MulticastLock 24/7 on Android TV — it disables Wi-Fi
            // hardware multicast filtering and causes packet jitter, audio crackling, and A/V desync
            // across both Globe TV playback and Chromecast. NsdManager.registerService uses system
            // mdnsd and UDP broadcast port 8796 does not require a MulticastLock.
            registerNsd()
            startUdpDiscoveryResponder()
        }
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) return
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wm?.createMulticastLock("globe_cast_receiver")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun startUdpDiscoveryResponder() {
        udpJob?.cancel()
        udpJob = scope.launch {
            runCatching {
                val sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(GlobeCastConstants.DISCOVERY_UDP_PORT))
                }
                udpSocket = sock
                val buf = ByteArray(512)
                while (isActive && !sock.isClosed) {
                    val packet = DatagramPacket(buf, buf.size)
                    val ok = runCatching {
                        sock.receive(packet)
                        true
                    }.getOrDefault(false)
                    if (!ok) continue
                    val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                    if (msg == GlobeCastConstants.DISCOVERY_MAGIC) {
                        val reply = "${GlobeCastConstants.DISCOVERY_REPLY_PREFIX}$deviceName|${GlobeCastConstants.CAST_PORT}"
                            .toByteArray(Charsets.UTF_8)
                        val respPacket = DatagramPacket(reply, reply.size, packet.address, packet.port)
                        runCatching { sock.send(respPacket) }
                    }
                }
            }
        }
    }

    private fun registerNsd() {
        runCatching {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val info = NsdServiceInfo().apply {
                serviceName = deviceName
                serviceType = GlobeCastConstants.SERVICE_TYPE
                port = GlobeCastConstants.CAST_PORT
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            regListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    @Synchronized
    fun stop() {
        udpJob?.cancel()
        udpJob = null
        runCatching { udpSocket?.close() }
        udpSocket = null
        runCatching { regListener?.let { nsdManager?.unregisterService(it) } }
        regListener = null
        runCatching { multicastLock?.release() }
        multicastLock = null
        runCatching { server?.stop(200, 500) }
        server = null
    }
}

@Singleton
class GlobeCastSender @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val resolveMutex = Mutex()
    private val prefs by lazy {
        context.getSharedPreferences("globe_cast_prefs", Context.MODE_PRIVATE)
    }
    private val probeClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .build()
    }

    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private var subtitleServer: EmbeddedServer<*, *>? = null
    private val subtitlePort = 8799
    @Volatile private var hostedSubtitleToken: String = ""
    @Volatile private var hostedSubtitleText: String? = null
    @Volatile private var hostedSubtitleIsVtt: Boolean = false

    private fun prepareSubtitleUrlForTv(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        val rawBytes = runCatching {
            when {
                trimmed.startsWith("content://", ignoreCase = true) -> {
                    context.contentResolver.openInputStream(Uri.parse(trimmed))?.use { it.readBytes() }
                }
                trimmed.startsWith("file://", ignoreCase = true) -> {
                    val path = Uri.parse(trimmed).path ?: return@runCatching null
                    java.io.File(path).takeIf { it.exists() }?.readBytes()
                }
                else -> java.io.File(trimmed).takeIf { it.exists() }?.readBytes()
            }
        }.getOrNull() ?: return null
        val text = CastNetworkUtils.decodeSubtitleBytesToUtf8(rawBytes).trim()
        if (text.isBlank()) return null
        val isVtt = text.startsWith("WEBVTT", ignoreCase = true) || trimmed.lowercase().endsWith(".vtt")
        val token = java.util.UUID.randomUUID().toString().replace("-", "").take(12)
        hostedSubtitleToken = token
        hostedSubtitleText = text
        hostedSubtitleIsVtt = isVtt

        synchronized(this) {
            if (subtitleServer == null) {
                val srv = embeddedServer(CIO, port = subtitlePort, host = "0.0.0.0") {
                    routing {
                        head("/subtitle.srt") {
                            call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                            call.respondText("", status = HttpStatusCode.OK)
                        }
                        head("/subtitle.vtt") {
                            call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                            call.respondText("", status = HttpStatusCode.OK)
                        }
                        get("/subtitle.srt") {
                            call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                            val reqToken = call.request.queryParameters["t"].orEmpty()
                            val body = hostedSubtitleText
                            if (reqToken != hostedSubtitleToken || body.isNullOrBlank()) {
                                call.respondText("Not found", status = HttpStatusCode.NotFound)
                                return@get
                            }
                            call.respondText(body, ContentType.parse("application/x-subrip; charset=utf-8"), HttpStatusCode.OK)
                        }
                        get("/subtitle.vtt") {
                            call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                            val reqToken = call.request.queryParameters["t"].orEmpty()
                            val body = hostedSubtitleText
                            if (reqToken != hostedSubtitleToken || body.isNullOrBlank()) {
                                call.respondText("Not found", status = HttpStatusCode.NotFound)
                                return@get
                            }
                            call.respondText(body, ContentType.parse("text/vtt; charset=utf-8"), HttpStatusCode.OK)
                        }
                    }
                }
                srv.start(wait = false)
                subtitleServer = srv
            }
        }
        val ip = CastNetworkUtils.findWifiLanIpv4(context)
        val ext = if (isVtt) "vtt" else "srt"
        return "http://$ip:$subtitlePort/subtitle.$ext?t=$token"
    }

    fun stopSubtitleServer() {
        hostedSubtitleToken = ""
        hostedSubtitleText = null
        synchronized(this) {
            runCatching { subtitleServer?.stop(200, 500) }
            subtitleServer = null
        }
    }

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var udpDiscoveryJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun startDiscovery() {
        stopDiscovery()
        _devices.value = emptyList()

        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wm?.createMulticastLock("globe_cast_sender")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        // 1. NSD / mDNS discovery (serialized resolve to avoid FAILURE_ALREADY_ACTIVE)
        runCatching {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return@runCatching
            nsdManager = mgr
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (!service.serviceType.contains("globeiptv", ignoreCase = true)) return
                    scope.launch {
                        resolveMutex.withLock {
                            val resolved = resolveServiceSafe(mgr, service) ?: return@withLock
                            @Suppress("DEPRECATION")
                            val host = resolved.host?.hostAddress ?: return@withLock
                            val port = resolved.port.takeIf { it > 0 } ?: GlobeCastConstants.CAST_PORT
                            val dev = CastDevice(
                                name = resolved.serviceName.ifBlank { "Globe TV ($host)" },
                                host = host,
                                port = port,
                            )
                            addOrUpdateDevice(dev)
                        }
                    }
                }

                override fun onServiceLost(service: NsdServiceInfo) {
                    _devices.update { list -> list.filterNot { it.name == service.serviceName } }
                }

                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) } }
                    discoveryListener = null
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            discoveryListener = listener
            mgr.discoverServices(GlobeCastConstants.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }

        // 2. UDP LAN broadcast discovery (fast & reliable fallback when mDNS is blocked/slow)
        udpDiscoveryJob = scope.launch {
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = 700
                    val payload = GlobeCastConstants.DISCOVERY_MAGIC.toByteArray(Charsets.UTF_8)
                    val targets = buildBroadcastAddresses()

                    suspend fun sendPing() {
                        for (addr in targets) {
                            val packet = DatagramPacket(payload, payload.size, addr, GlobeCastConstants.DISCOVERY_UDP_PORT)
                            runCatching { socket.send(packet) }
                        }
                    }

                    sendPing()
                    var sentSecond = false
                    val startMs = System.currentTimeMillis()
                    val deadline = startMs + 3500L
                    val buf = ByteArray(512)
                    while (isActive && System.currentTimeMillis() < deadline) {
                        if (!sentSecond && System.currentTimeMillis() - startMs >= 850L) {
                            sentSecond = true
                            sendPing()
                        }
                        val resp = DatagramPacket(buf, buf.size)
                        val received = runCatching {
                            socket.receive(resp)
                            true
                        }.getOrDefault(false)
                        if (!received) continue
                        val text = String(resp.data, 0, resp.length, Charsets.UTF_8).trim()
                        if (text.startsWith(GlobeCastConstants.DISCOVERY_REPLY_PREFIX)) {
                            val parts = text.removePrefix(GlobeCastConstants.DISCOVERY_REPLY_PREFIX).split("|")
                            val host = resp.address?.hostAddress ?: continue
                            val name = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: "Globe TV ($host)"
                            val port = parts.getOrNull(1)?.toIntOrNull() ?: GlobeCastConstants.CAST_PORT
                            addOrUpdateDevice(CastDevice(name = name, host = host, port = port))
                        }
                    }
                }
            }
        }

        // 3. Probe last successfully connected Globe TV IP immediately
        val lastHost = prefs.getString("last_tv_host", null)?.takeIf { it.isNotBlank() }
        if (lastHost != null) {
            probeHost(lastHost)
        }
    }

    fun probeHost(host: String, port: Int = GlobeCastConstants.CAST_PORT) {
        val cleanedHost = host.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
            .substringBefore(":")
        if (cleanedHost.isBlank()) return
        if (_devices.value.any { it.host == cleanedHost && it.port == port }) return

        scope.launch {
            runCatching {
                val req = Request.Builder()
                    .url("http://$cleanedHost:$port/cast/info")
                    .get()
                    .build()
                probeClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    val obj = runCatching { JSONObject(body) }.getOrNull() ?: return@use
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: "Globe TV ($cleanedHost)"
                    val actualPort = obj.optInt("port", port).takeIf { it > 0 } ?: port
                    addOrUpdateDevice(CastDevice(name = name, host = cleanedHost, port = actualPort))
                }
            }
        }
    }

    private fun addOrUpdateDevice(dev: CastDevice) {
        _devices.update { list ->
            (list.filterNot { it.host == dev.host } + dev)
        }
    }

    private suspend fun resolveServiceSafe(mgr: NsdManager, service: NsdServiceInfo): NsdServiceInfo? {
        return withTimeoutOrNull(2500L) {
            suspendCancellableCoroutine { cont ->
                @Suppress("DEPRECATION")
                runCatching {
                    mgr.resolveService(
                        service,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                                if (cont.isActive) cont.resume(null)
                            }

                            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                                if (cont.isActive) cont.resume(serviceInfo)
                            }
                        },
                    )
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun buildBroadcastAddresses(): List<InetAddress> {
        val result = LinkedHashSet<InetAddress>()
        runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }
                .mapNotNull { it.broadcast }
                .filterIsInstance<Inet4Address>()
                .forEach { result.add(it) }
        }
        return result.toList()
    }

    fun stopDiscovery() {
        udpDiscoveryJob?.cancel()
        udpDiscoveryJob = null
        runCatching { discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) } }
        discoveryListener = null
        runCatching { multicastLock?.release() }
        multicastLock = null
    }

    suspend fun castToDevice(
        host: String,
        port: Int = GlobeCastConstants.CAST_PORT,
        request: CastPlayRequest,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanedHost = host.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore("/")
                .substringBefore(":")
            if (cleanedHost.isBlank()) error("Enter your TV IP address")

            val headersJson = JSONObject().apply {
                request.headers.forEach { (k, v) ->
                    if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                }
            }
            val tvSubtitleUrl = prepareSubtitleUrlForTv(request.subtitleUrl)
            val payload = JSONObject()
                .put("title", request.title)
                .put("streamUrl", request.streamUrl)
                .put("headers", headersJson)
                .put("isLive", request.isLive)
                .put("positionMs", request.positionMs)
                .put("subtitleUrl", tvSubtitleUrl ?: "")
                .put("subtitleLabel", request.subtitleLabel ?: "")
                .put("subtitleColor", request.subtitleColor ?: "")
                .put("subtitleSize", request.subtitleSize ?: "")
                .toString()

            val req = Request.Builder()
                .url("http://$cleanedHost:$port/cast/play")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("TV refused cast (HTTP ${resp.code})")
                prefs.edit().putString("last_tv_host", cleanedHost).apply()
                val body = resp.body?.string().orEmpty()
                val devName = runCatching { JSONObject(body).optString("device") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: cleanedHost
                devName
            }
        }
    }

    suspend fun getStatus(
        host: String,
        port: Int = GlobeCastConstants.CAST_PORT,
    ): Result<CastPlaybackStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("http://$host:$port/cast/status")
                .get()
                .build()
            probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val obj = JSONObject(resp.body?.string().orEmpty())
                CastPlaybackStatus(
                    isActive = obj.optBoolean("isActive", false),
                    isPlaying = obj.optBoolean("isPlaying", false),
                    isLive = obj.optBoolean("isLive", false),
                    title = obj.optString("title", ""),
                    positionMs = obj.optLong("positionMs", 0L),
                    durationMs = obj.optLong("durationMs", 0L),
                    volume = obj.optInt("volume", 50).coerceIn(0, 100),
                    isMuted = obj.optBoolean("isMuted", false),
                    playbackSpeed = obj.optDouble("playbackSpeed", 1.0).toFloat(),
                )
            }
        }
    }

    suspend fun sendCommand(
        host: String,
        port: Int = GlobeCastConstants.CAST_PORT,
        command: CastRemoteCommand,
    ): Result<Pair<Int, Boolean>> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedString1 = if (command.action == "subtitle") {
                prepareSubtitleUrlForTv(command.string1) ?: ""
            } else {
                command.string1 ?: ""
            }
            if (command.action == "stop") {
                stopSubtitleServer()
            }
            val payload = JSONObject()
                .put("action", command.action)
                .put("valueLong", command.valueLong)
                .put("valueInt", command.valueInt)
                .put("valueFloat", command.valueFloat.toDouble())
                .put("string1", resolvedString1)
                .put("string2", command.string2 ?: "")
                .toString()
            val req = Request.Builder()
                .url("http://$host:$port/cast/command")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val obj = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
                val vol = obj?.optInt("volume", 50) ?: 50
                val muted = obj?.optBoolean("isMuted", false) ?: false
                vol to muted
            }
        }
    }
}
