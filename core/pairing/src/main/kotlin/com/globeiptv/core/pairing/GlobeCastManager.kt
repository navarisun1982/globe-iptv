package com.globeiptv.core.pairing

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.inject.Inject
import javax.inject.Singleton

data class CastDevice(
    val name: String,
    val host: String,
    val port: Int = GlobeCastConstants.CAST_PORT,
)

data class CastPlayRequest(
    val title: String,
    val streamUrl: String,
    val isLive: Boolean = false,
    val positionMs: Long = 0L,
    val subtitleUrl: String? = null,
    val subtitleLabel: String? = null,
    val subtitleColor: String? = null,
    val subtitleSize: String? = null,
)

object GlobeCastConstants {
    const val SERVICE_TYPE = "_globeiptv._tcp."
    const val CAST_PORT = 8795
}

@Singleton
class GlobeCastReceiver @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var server: EmbeddedServer<*, *>? = null
    private var nsdManager: NsdManager? = null
    private var regListener: NsdManager.RegistrationListener? = null

    private val _incomingCast = MutableSharedFlow<CastPlayRequest>(extraBufferCapacity = 4)
    val incomingCast: SharedFlow<CastPlayRequest> = _incomingCast.asSharedFlow()

    val deviceName: String = "Globe TV (${Build.MODEL})"

    fun getLocalIpAddress(): String {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull() ?: "0.0.0.0"
    }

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
                    post("/cast/play") {
                        val raw = call.receiveText()
                        val obj = runCatching { JSONObject(raw) }.getOrNull()
                        val streamUrl = obj?.optString("streamUrl")?.trim().orEmpty()
                        if (streamUrl.isBlank()) {
                            call.respondText(
                                """{"ok":false,"error":"Missing streamUrl"}""",
                                ContentType.Application.Json,
                                HttpStatusCode.BadRequest,
                            )
                            return@post
                        }
                        val req = CastPlayRequest(
                            title = obj?.optString("title").orEmpty().ifBlank { "Casted Video" },
                            streamUrl = streamUrl,
                            isLive = obj?.optBoolean("isLive", false) ?: false,
                            positionMs = obj?.optLong("positionMs", 0L) ?: 0L,
                            subtitleUrl = obj?.optString("subtitleUrl")?.takeIf { it.isNotBlank() && it != "null" },
                            subtitleLabel = obj?.optString("subtitleLabel")?.takeIf { it.isNotBlank() && it != "null" },
                            subtitleColor = obj?.optString("subtitleColor")?.takeIf { it.isNotBlank() && it != "null" },
                            subtitleSize = obj?.optString("subtitleSize")?.takeIf { it.isNotBlank() && it != "null" },
                        )
                        _incomingCast.tryEmit(req)
                        call.respondText("""{"ok":true,"device":"$deviceName"}""", ContentType.Application.Json)
                    }
                }
            }
            srv.start(wait = false)
            server = srv
            registerNsd()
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

    fun stop() {
        runCatching { regListener?.let { nsdManager?.unregisterService(it) } }
        regListener = null
        runCatching { server?.stop(200, 500) }
        server = null
    }
}

@Singleton
class GlobeCastSender @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun startDiscovery() {
        stopDiscovery()
        _devices.value = emptyList()
        runCatching {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (!service.serviceType.contains("globeiptv", ignoreCase = true)) return
                    @Suppress("DEPRECATION")
                    runCatching {
                        mgr.resolveService(
                            service,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                                    @Suppress("DEPRECATION")
                                    val host = serviceInfo.host?.hostAddress ?: return
                                    val port = serviceInfo.port.takeIf { it > 0 } ?: GlobeCastConstants.CAST_PORT
                                    val dev = CastDevice(
                                        name = serviceInfo.serviceName.ifBlank { "Globe TV ($host)" },
                                        host = host,
                                        port = port,
                                    )
                                    _devices.update { list -> (list.filterNot { it.host == dev.host } + dev) }
                                }
                            },
                        )
                    }
                }

                override fun onServiceLost(service: NsdServiceInfo) {
                    _devices.update { list -> list.filterNot { it.name == service.serviceName } }
                }

                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { stopDiscovery() }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            discoveryListener = listener
            mgr.discoverServices(GlobeCastConstants.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stopDiscovery() {
        runCatching { discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) } }
        discoveryListener = null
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

            val payload = JSONObject()
                .put("title", request.title)
                .put("streamUrl", request.streamUrl)
                .put("isLive", request.isLive)
                .put("positionMs", request.positionMs)
                .put("subtitleUrl", request.subtitleUrl ?: "")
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
                val body = resp.body?.string().orEmpty()
                val devName = runCatching { JSONObject(body).optString("device") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: cleanedHost
                devName
            }
        }
    }
}
