package com.globeiptv.core.pairing

import android.content.Context
import android.net.wifi.WifiManager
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
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class DlnaDevice(
    val id: String,
    val name: String,
    val manufacturer: String,
    val host: String,
    val avTransportControlUrl: String,
    val renderingControlUrl: String? = null,
)

data class DlnaPlaybackState(
    val isActive: Boolean = false,
    val device: DlnaDevice? = null,
    val title: String = "",
    val artworkUrl: String? = null,
    val subtitleUrl: String? = null,
    val subtitleLabel: String? = null,
    val isPlaying: Boolean = false,
    val isLive: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val transportState: String = "STOPPED",
    val statusMessage: String? = null,
)

@Singleton
class DlnaCastManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _devices = MutableStateFlow<List<DlnaDevice>>(emptyList())
    val devices: StateFlow<List<DlnaDevice>> = _devices.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _playbackState = MutableStateFlow(DlnaPlaybackState())
    val playbackState: StateFlow<DlnaPlaybackState> = _playbackState.asStateFlow()

    private var discoveryJob: Job? = null
    private var pollJob: Job? = null

    private var proxyServer: EmbeddedServer<*, *>? = null
    private var proxyPort: Int = 8797
    @Volatile private var proxyToken: String = ""
    private val streamOkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    @Volatile private var proxyTargetUrl: String = ""
    @Volatile private var proxyHeaders: Map<String, String> = emptyMap()
    @Volatile private var proxySubtitleUrl: String? = null
    private val proxySegmentMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val proxySegmentCounter = java.util.concurrent.atomic.AtomicLong(0L)

    fun getLocalIpAddress(): String = CastNetworkUtils.findWifiLanIpv4(context)

    fun startDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = scope.launch {
            _isDiscovering.value = true
            val foundLocations = LinkedHashSet<String>()
            val lock = runCatching {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                wm?.createMulticastLock("globe_dlna_ssdp")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()

            try {
                val targets = listOf(
                    "urn:schemas-upnp-org:service:AVTransport:1",
                    "urn:schemas-upnp-org:device:MediaRenderer:1",
                    "upnp:rootdevice",
                )
                DatagramSocket().use { socket ->
                    socket.soTimeout = 700
                    val group = InetAddress.getByName("239.255.255.250")

                    fun sendSearchBurst() {
                        for (st in targets) {
                            val payload = buildString {
                                append("M-SEARCH * HTTP/1.1\r\n")
                                append("HOST: 239.255.255.250:1900\r\n")
                                append("MAN: \"ssdp:discover\"\r\n")
                                append("MX: 2\r\n")
                                append("ST: $st\r\n\r\n")
                            }.toByteArray(Charsets.UTF_8)
                            val packet = DatagramPacket(payload, payload.size, group, 1900)
                            runCatching { socket.send(packet) }
                        }
                    }

                    sendSearchBurst()
                    var sentSecondBurst = false
                    val startMs = System.currentTimeMillis()
                    val deadline = startMs + 3600L
                    val buf = ByteArray(4096)
                    while (isActive && System.currentTimeMillis() < deadline) {
                        if (!sentSecondBurst && System.currentTimeMillis() - startMs >= 800L) {
                            sentSecondBurst = true
                            sendSearchBurst()
                        }
                        val resp = DatagramPacket(buf, buf.size)
                        val received = runCatching {
                            socket.receive(resp)
                            true
                        }.getOrDefault(false)
                        if (!received) continue
                        val text = String(resp.data, 0, resp.length, Charsets.UTF_8)
                        val loc = text.lines()
                            .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                            ?.substringAfter(":")
                            ?.trim()
                        if (!loc.isNullOrBlank() && foundLocations.add(loc)) {
                            launch {
                                parseDeviceDescription(loc)?.let { dev ->
                                    _devices.update { list ->
                                        if (list.any { it.avTransportControlUrl == dev.avTransportControlUrl }) list
                                        else list + dev
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                runCatching { lock?.release() }
                _isDiscovering.value = false
            }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _isDiscovering.value = false
    }

    private fun parseDeviceDescription(locationUrl: String): DlnaDevice? {
        return runCatching {
            val req = Request.Builder().url(locationUrl).get().build()
            val xml = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string().orEmpty()
            }
            if (xml.isBlank()) return null

            val friendlyName = extractXmlTag(xml, "friendlyName")?.trim().orEmpty()
                .ifBlank { extractXmlTag(xml, "modelName")?.trim().orEmpty() }
                .ifBlank { "Smart TV" }
            val manufacturer = extractXmlTag(xml, "manufacturer")?.trim().orEmpty()

            val services = Regex("<service>(.*?)</service>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .findAll(xml)
                .map { it.groupValues[1] }
                .toList()

            val avService = services.firstOrNull {
                extractXmlTag(it, "serviceType")?.contains("AVTransport", ignoreCase = true) == true
            } ?: return null
            val avControlPath = extractXmlTag(avService, "controlURL")?.trim() ?: return null

            val rcService = services.firstOrNull {
                extractXmlTag(it, "serviceType")?.contains("RenderingControl", ignoreCase = true) == true
            }
            val rcControlPath = rcService?.let { extractXmlTag(it, "controlURL")?.trim() }

            val baseUri = URI(locationUrl)
            val avUrl = baseUri.resolve(avControlPath).toString()
            val rcUrl = rcControlPath?.let { baseUri.resolve(it).toString() }

            DlnaDevice(
                id = avUrl,
                name = friendlyName,
                manufacturer = manufacturer,
                host = baseUri.host.orEmpty(),
                avTransportControlUrl = avUrl,
                renderingControlUrl = rcUrl,
            )
        }.getOrNull()
    }

    private fun ensureLocalProxy(
        targetUrl: String,
        headers: Map<String, String>,
        subtitleUrl: String? = null,
    ): Pair<String, String?> {
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        proxyToken = token
        proxyTargetUrl = targetUrl
        proxyHeaders = CastNetworkUtils.sanitizeProxyHeaders(headers)
        proxySubtitleUrl = subtitleUrl?.takeIf { it.isNotBlank() }
        proxySegmentMap.clear()
        proxySegmentCounter.set(0L)

        if (proxyServer == null) {
            val srv = embeddedServer(CIO, port = proxyPort, host = "0.0.0.0") {
                routing {
                    head("/subtitle.srt") {
                        val reqToken = call.request.queryParameters["t"].orEmpty()
                        val subSrc = proxySubtitleUrl
                        if (reqToken != proxyToken || subSrc.isNullOrBlank()) {
                            call.respondText("Not found", status = HttpStatusCode.NotFound)
                            return@head
                        }
                        val srtText = withContext(Dispatchers.IO) { loadSubtitleAsSrt(subSrc) }
                        if (srtText.isNullOrBlank()) {
                            call.respondText("Not found", status = HttpStatusCode.NotFound)
                            return@head
                        }
                        call.response.header("transferMode.dlna.org", "Background")
                        call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                        call.response.header(HttpHeaders.ContentType, "text/srt; charset=utf-8")
                        call.response.header(HttpHeaders.ContentLength, srtText.toByteArray(Charsets.UTF_8).size.toString())
                        call.respondText("", status = HttpStatusCode.OK)
                    }
                    get("/subtitle.srt") {
                        val reqToken = call.request.queryParameters["t"].orEmpty()
                        val subSrc = proxySubtitleUrl
                        if (reqToken != proxyToken || subSrc.isNullOrBlank()) {
                            call.respondText("Not found", status = HttpStatusCode.NotFound)
                            return@get
                        }
                        val srtText = withContext(Dispatchers.IO) { loadSubtitleAsSrt(subSrc) }
                        if (srtText.isNullOrBlank()) {
                            call.respondText("Subtitle unavailable", status = HttpStatusCode.NotFound)
                            return@get
                        }
                        call.response.header("transferMode.dlna.org", "Background")
                        call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
                        call.respondText(
                            srtText,
                            ContentType.parse("text/srt; charset=utf-8"),
                            HttpStatusCode.OK,
                        )
                    }
                    head("/stream") {
                        val reqToken = call.request.queryParameters["t"].orEmpty()
                        if (reqToken != proxyToken || proxyTargetUrl.isBlank()) {
                            call.respondText("Invalid token", status = HttpStatusCode.Forbidden)
                            return@head
                        }
                        val segId = call.request.queryParameters["id"]
                        val target = if (segId != null) {
                            proxySegmentMap[segId] ?: run {
                                call.respondText("Unknown segment", status = HttpStatusCode.Forbidden)
                                return@head
                            }
                        } else {
                            proxyTargetUrl
                        }
                        call.response.header(HttpHeaders.AcceptRanges, "bytes")
                        call.response.header("transferMode.dlna.org", "Streaming")
                        if (!proxySubtitleUrl.isNullOrBlank()) {
                            val subProxy = "http://${getLocalIpAddress()}:$proxyPort/subtitle.srt?t=$reqToken"
                            call.response.header("CaptionInfo.sec", subProxy)
                        }
                        val upstreamMeta = withContext(Dispatchers.IO) {
                            runCatching {
                                val reqBuilder = Request.Builder().url(target).head()
                                proxyHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
                                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                                    Pair(resp.header("Content-Type"), resp.header("Content-Length"))
                                }
                            }.getOrNull()
                        }
                        val ct = upstreamMeta?.first?.takeIf { it.isNotBlank() }
                            ?: detectVideoMime(target, _playbackState.value.isLive)
                        call.response.header(HttpHeaders.ContentType, ct)
                        upstreamMeta?.second?.takeIf { it.isNotBlank() }?.let {
                            call.response.header(HttpHeaders.ContentLength, it)
                        }
                        call.respondText("", status = HttpStatusCode.OK)
                    }
                    get("/stream") {
                        val reqToken = call.request.queryParameters["t"].orEmpty()
                        if (reqToken != proxyToken || proxyTargetUrl.isBlank()) {
                            call.respondText("Invalid token", status = HttpStatusCode.Forbidden)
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
                        if (!hasUa) {
                            reqBuilder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                        }
                        call.request.headers[HttpHeaders.Range]?.let { range ->
                            reqBuilder.header("Range", range)
                        }

                        val ok = runCatching {
                            withContext(Dispatchers.IO) {
                                streamOkHttpClient.newCall(reqBuilder.build()).execute().use { upstream ->
                                    val finalTarget = upstream.request.url.toString()
                                    val ct = upstream.header("Content-Type").orEmpty()
                                    val isPlaylist = CastNetworkUtils.isHlsPlaylistUrl(finalTarget) ||
                                        CastNetworkUtils.isHlsPlaylistUrl(target) ||
                                        ct.contains("mpegurl", ignoreCase = true)

                                    if (!proxySubtitleUrl.isNullOrBlank()) {
                                        val subProxy = "http://${getLocalIpAddress()}:$proxyPort/subtitle.srt?t=$reqToken"
                                        call.response.header("CaptionInfo.sec", subProxy)
                                    }

                                    if (isPlaylist) {
                                        val rawText = upstream.body?.string().orEmpty()
                                        val rewritten = rewriteHlsPlaylist(rawText, finalTarget, reqToken)
                                        call.response.header("transferMode.dlna.org", "Streaming")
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
                                        call.response.header("transferMode.dlna.org", "Streaming")
                                        upstream.header("Content-Range")?.let { call.response.header(HttpHeaders.ContentRange, it) }
                                        val parsedContentLength = upstream.header("Content-Length")?.trim()?.toLongOrNull()
                                        val outCt = if (ct.isNotBlank()) {
                                            runCatching { ContentType.parse(ct.substringBefore(";").trim()) }
                                                .getOrDefault(ContentType.Video.MP4)
                                        } else {
                                            ContentType.Video.MP4
                                        }
                                        val outStatus = HttpStatusCode.fromValue(upstream.code)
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
        val extHint = if (CastNetworkUtils.isHlsPlaylistUrl(targetUrl)) "&ext=.m3u8" else "&ext=.mp4"
        val streamProxyUrl = "http://$ip:$proxyPort/stream?t=$token$extHint"
        val subProxyUrl = if (!proxySubtitleUrl.isNullOrBlank()) {
            "http://$ip:$proxyPort/subtitle.srt?t=$token"
        } else null
        return streamProxyUrl to subProxyUrl
    }

    private fun loadSubtitleAsSrt(source: String): String? = runCatching {
        val raw = when {
            source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true) -> {
                val req = Request.Builder().url(source).get().build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.string()
                }
            }
            source.startsWith("content://", ignoreCase = true) || source.startsWith("file://", ignoreCase = true) -> {
                val uri = android.net.Uri.parse(source)
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }
            else -> java.io.File(source).takeIf { it.exists() }?.readText(Charsets.UTF_8)
        }?.trimStart('\uFEFF')?.trim() ?: return@runCatching null

        if (raw.startsWith("WEBVTT", ignoreCase = true)) {
            convertVttToSrt(raw)
        } else {
            raw
        }
    }.getOrNull()

    private fun convertVttToSrt(vtt: String): String {
        val lines = vtt.replace("\r\n", "\n").lines()
        val out = StringBuilder()
        var cueIndex = 1
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("WEBVTT", ignoreCase = true) || line.startsWith("NOTE", ignoreCase = true) || line.isEmpty()) {
                i++
                continue
            }
            if (line.contains("-->")) {
                val timing = line
                    .replace(Regex("""(\d{2}:\d{2}:\d{2})\.(\d{3})"""), "$1,$2")
                    .replace(Regex("""(?<!\d:)(\d{2}:\d{2})\.(\d{3})"""), "00:$1,$2")
                    .substringBefore(" align:")
                    .substringBefore(" position:")
                    .substringBefore(" line:")
                    .trim()
                val textLines = mutableListOf<String>()
                i++
                while (i < lines.size && lines[i].isNotBlank()) {
                    textLines.add(lines[i].replace(Regex("<[^>]+>"), ""))
                    i++
                }
                if (textLines.isNotEmpty()) {
                    out.append(cueIndex++).append("\r\n")
                    out.append(timing).append("\r\n")
                    textLines.forEach { out.append(it).append("\r\n") }
                    out.append("\r\n")
                }
            } else {
                i++
            }
        }
        return out.toString()
    }

    private fun registerSegmentUrl(resolvedUrl: String): String {
        val id = proxySegmentCounter.incrementAndGet().toString(36)
        proxySegmentMap[id] = resolvedUrl
        return id
    }

    private fun rewriteHlsPlaylist(raw: String, baseUrl: String, token: String): String {
        val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return raw
        val ip = getLocalIpAddress()
        return raw.lines().joinToString("\n") { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                line
            } else if (trimmed.startsWith("#")) {
                // Rewrite URI="..." inside #EXT-X-KEY or #EXT-X-MEDIA
                Regex("""URI="([^"]+)"""").replace(line) { m ->
                    val resolved = runCatching { baseUri.resolve(m.groupValues[1]).toString() }.getOrDefault(m.groupValues[1])
                    val segId = registerSegmentUrl(resolved)
                    """URI="http://$ip:$proxyPort/stream?t=$token&id=$segId""""
                }
            } else {
                val resolved = runCatching { baseUri.resolve(trimmed).toString() }.getOrDefault(trimmed)
                val segId = registerSegmentUrl(resolved)
                "http://$ip:$proxyPort/stream?t=$token&id=$segId"
            }
        }
    }

    suspend fun castToDevice(
        device: DlnaDevice,
        title: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        isLive: Boolean = false,
        startPositionMs: Long = 0L,
        subtitleUrl: String? = null,
        subtitleLabel: String? = null,
        artworkUrl: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanSubUrl = subtitleUrl?.takeIf { it.isNotBlank() }
            val (playableUrl, localSubUrl) = if (headers.isNotEmpty() || cleanSubUrl != null) {
                ensureLocalProxy(streamUrl, headers, cleanSubUrl)
            } else {
                proxySubtitleUrl = null
                streamUrl to null
            }
            val mime = detectVideoMime(streamUrl, isLive)
            val dlnaFlags = if (isLive) "01500000000000000000000000000000" else "01700000000000000000000000000000"
            val dlnaOp = if (isLive) "00" else "01"
            val protocolInfo = "http-get:*:$mime:DLNA.ORG_OP=$dlnaOp;DLNA.ORG_FLAGS=$dlnaFlags"
            val upnpClass = if (isLive) "object.item.videoItem.videoBroadcast" else "object.item.videoItem.movie"
            val artTag = artworkUrl?.takeIf { it.startsWith("http", ignoreCase = true) }?.let {
                "<upnp:albumArtURI>${escapeXml(it)}</upnp:albumArtURI>"
            }.orEmpty()
            val subTags = localSubUrl?.let { sub ->
                val escSub = escapeXml(sub)
                """<sec:CaptionInfo sec:type="srt">$escSub</sec:CaptionInfo><sec:CaptionInfoEx sec:type="srt">$escSub</sec:CaptionInfoEx><pv:subtitleFileUri>$escSub</pv:subtitleFileUri><pv:subtitleFileType>SRT</pv:subtitleFileType><res protocolInfo="http-get:*:text/srt:*">$escSub</res>"""
            }.orEmpty()
            val didl = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/" xmlns:sec="http://www.sec.co.kr/" xmlns:pv="http://www.pv.com/pvns/"><item id="0" parentID="-1" restricted="1"><dc:title>${escapeXml(title)}</dc:title><upnp:class>$upnpClass</upnp:class>$artTag<res protocolInfo="$protocolInfo">${escapeXml(playableUrl)}</res>$subTags</item></DIDL-Lite>"""

            // Best-effort stop previous item before loading new URI
            runCatching {
                sendSoap(
                    url = device.avTransportControlUrl,
                    serviceType = AV_TRANSPORT_SERVICE,
                    action = "Stop",
                    bodyXml = "<InstanceID>0</InstanceID>",
                )
            }

            sendSoap(
                url = device.avTransportControlUrl,
                serviceType = AV_TRANSPORT_SERVICE,
                action = "SetAVTransportURI",
                bodyXml = "<InstanceID>0</InstanceID><CurrentURI>${escapeXml(playableUrl)}</CurrentURI><CurrentURIMetaData>${escapeXml(didl)}</CurrentURIMetaData>",
            )

            sendSoap(
                url = device.avTransportControlUrl,
                serviceType = AV_TRANSPORT_SERVICE,
                action = "Play",
                bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>",
            )

            _playbackState.value = DlnaPlaybackState(
                isActive = true,
                device = device,
                title = title,
                artworkUrl = artworkUrl,
                subtitleUrl = cleanSubUrl,
                subtitleLabel = if (cleanSubUrl != null) subtitleLabel else null,
                isPlaying = true,
                isLive = isLive,
                positionMs = startPositionMs,
                transportState = "PLAYING",
                statusMessage = "✓ Casting to ${device.name}",
            )

            if (!isLive && startPositionMs > 5_000L) {
                scope.launch {
                    delay(1400L)
                    seekTo(startPositionMs)
                }
            }

            startPositionPolling(device)
            device.name
        }
    }

    private fun startPositionPolling(device: DlnaDevice) {
        pollJob?.cancel()
        pollJob = scope.launch {
            // Initial volume check
            device.renderingControlUrl?.let { rcUrl ->
                runCatching {
                    val volXml = sendSoap(
                        url = rcUrl,
                        serviceType = RENDERING_CONTROL_SERVICE,
                        action = "GetVolume",
                        bodyXml = "<InstanceID>0</InstanceID><Channel>Master</Channel>",
                    )
                    val vol = extractXmlTag(volXml, "CurrentVolume")?.toIntOrNull()
                    if (vol != null) _playbackState.update { it.copy(volume = vol.coerceIn(0, 100)) }
                }
            }

            while (isActive && _playbackState.value.isActive) {
                runCatching {
                    val posXml = sendSoap(
                        url = device.avTransportControlUrl,
                        serviceType = AV_TRANSPORT_SERVICE,
                        action = "GetPositionInfo",
                        bodyXml = "<InstanceID>0</InstanceID>",
                    )
                    val relTime = extractXmlTag(posXml, "RelTime")
                    val durTime = extractXmlTag(posXml, "TrackDuration")

                    val infoXml = sendSoap(
                        url = device.avTransportControlUrl,
                        serviceType = AV_TRANSPORT_SERVICE,
                        action = "GetTransportInfo",
                        bodyXml = "<InstanceID>0</InstanceID>",
                    )
                    val tState = extractXmlTag(infoXml, "CurrentTransportState")?.uppercase().orEmpty()

                    val posMs = parseUpnpTimeMs(relTime)
                    val durMs = parseUpnpTimeMs(durTime)

                    _playbackState.update { cur ->
                        cur.copy(
                            positionMs = if (posMs >= 0L) posMs else cur.positionMs,
                            durationMs = if (durMs > 0L) durMs else cur.durationMs,
                            transportState = tState.ifBlank { cur.transportState },
                            isPlaying = tState == "PLAYING" || tState == "TRANSITIONING",
                        )
                    }
                }
                delay(2000L)
            }
        }
    }

    suspend fun togglePlayPause() = withContext(Dispatchers.IO) {
        val st = _playbackState.value
        val dev = st.device ?: return@withContext
        runCatching {
            if (st.isPlaying) {
                sendSoap(
                    url = dev.avTransportControlUrl,
                    serviceType = AV_TRANSPORT_SERVICE,
                    action = "Pause",
                    bodyXml = "<InstanceID>0</InstanceID>",
                )
                _playbackState.update { it.copy(isPlaying = false, transportState = "PAUSED_PLAYBACK") }
            } else {
                sendSoap(
                    url = dev.avTransportControlUrl,
                    serviceType = AV_TRANSPORT_SERVICE,
                    action = "Play",
                    bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>",
                )
                _playbackState.update { it.copy(isPlaying = true, transportState = "PLAYING") }
            }
        }
    }

    suspend fun seekTo(positionMs: Long) = withContext(Dispatchers.IO) {
        val st = _playbackState.value
        val dev = st.device ?: return@withContext
        val clamped = if (st.durationMs > 0L) positionMs.coerceIn(0L, st.durationMs) else positionMs.coerceAtLeast(0L)
        val target = formatUpnpTime(clamped)
        runCatching {
            sendSoap(
                url = dev.avTransportControlUrl,
                serviceType = AV_TRANSPORT_SERVICE,
                action = "Seek",
                bodyXml = "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$target</Target>",
            )
            _playbackState.update { it.copy(positionMs = clamped) }
        }
    }

    suspend fun seekBy(deltaMs: Long) {
        val st = _playbackState.value
        seekTo(st.positionMs + deltaMs)
    }

    suspend fun adjustVolume(delta: Int) = withContext(Dispatchers.IO) {
        val st = _playbackState.value
        val rcUrl = st.device?.renderingControlUrl ?: return@withContext
        val nextVol = (st.volume + delta).coerceIn(0, 100)
        runCatching {
            sendSoap(
                url = rcUrl,
                serviceType = RENDERING_CONTROL_SERVICE,
                action = "SetVolume",
                bodyXml = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$nextVol</DesiredVolume>",
            )
            _playbackState.update { it.copy(volume = nextVol, isMuted = false) }
        }
    }

    suspend fun toggleMute() = withContext(Dispatchers.IO) {
        val st = _playbackState.value
        val rcUrl = st.device?.renderingControlUrl ?: return@withContext
        val nextMute = !st.isMuted
        runCatching {
            sendSoap(
                url = rcUrl,
                serviceType = RENDERING_CONTROL_SERVICE,
                action = "SetMute",
                bodyXml = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>${if (nextMute) 1 else 0}</DesiredMute>",
            )
            _playbackState.update { it.copy(isMuted = nextMute) }
        }
    }

    suspend fun stopCasting() = withContext(Dispatchers.IO) {
        val dev = _playbackState.value.device
        pollJob?.cancel()
        pollJob = null
        proxyToken = ""
        proxyTargetUrl = ""
        proxyHeaders = emptyMap()
        proxySubtitleUrl = null
        proxySegmentMap.clear()
        runCatching { proxyServer?.stop(200, 500) }
        proxyServer = null
        if (dev != null) {
            runCatching {
                sendSoap(
                    url = dev.avTransportControlUrl,
                    serviceType = AV_TRANSPORT_SERVICE,
                    action = "Stop",
                    bodyXml = "<InstanceID>0</InstanceID>",
                )
            }
        }
        _playbackState.value = DlnaPlaybackState()
    }

    private fun sendSoap(url: String, serviceType: String, action: String, bodyXml: String): String {
        val envelope = """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:$action xmlns:u="$serviceType">$bodyXml</u:$action></s:Body></s:Envelope>"""
        val req = Request.Builder()
            .url(url)
            .header("SOAPACTION", "\"$serviceType#$action\"")
            .header("Content-Type", "text/xml; charset=\"utf-8\"")
            .post(envelope.toRequestBody("text/xml; charset=utf-8".toMediaType()))
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("TV returned HTTP ${resp.code} for $action")
            }
            body
        }
    }

    private fun extractXmlTag(xml: String, tag: String): String? {
        val regex = Regex("<(?:[a-zA-Z0-9_]+:)?$tag(?:\\s[^>]*)?>([\\s\\S]*?)</(?:[a-zA-Z0-9_]+:)?$tag>", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.getOrNull(1)
    }

    private fun detectVideoMime(url: String, isLive: Boolean): String {
        val lower = url.substringBefore("?").lowercase()
        return when {
            lower.endsWith(".m3u8") || url.contains(".m3u8", ignoreCase = true) -> "application/vnd.apple.mpegurl"
            lower.endsWith(".ts") || lower.endsWith(".m2ts") -> "video/mp2t"
            lower.endsWith(".mkv") -> "video/x-matroska"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".mp4") || lower.endsWith(".m4v") -> "video/mp4"
            isLive -> "video/mp2t"
            else -> "video/mp4"
        }
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun formatUpnpTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    private fun parseUpnpTimeMs(raw: String?): Long {
        if (raw.isNullOrBlank() || raw.equals("NOT_IMPLEMENTED", ignoreCase = true)) return -1L
        val parts = raw.trim().substringBefore(".").split(":")
        if (parts.size != 3) return -1L
        val h = parts[0].toLongOrNull() ?: return -1L
        val m = parts[1].toLongOrNull() ?: return -1L
        val s = parts[2].toLongOrNull() ?: return -1L
        return ((h * 3600L) + (m * 60L) + s) * 1000L
    }

    companion object {
        private const val AV_TRANSPORT_SERVICE = "urn:schemas-upnp-org:service:AVTransport:1"
        private const val RENDERING_CONTROL_SERVICE = "urn:schemas-upnp-org:service:RenderingControl:1"
    }
}
