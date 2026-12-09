package com.globeiptv.core.pairing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.globeiptv.core.model.PairingPayload
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

data class PairingSessionInfo(
    val pairingUrl: String,
    val expiresAtMs: Long,
)

object QrCodeGenerator {
    fun createBitmap(content: String, sizePx: Int = 512): Bitmap {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }
}

/**
 * Ephemeral TV-hosted local HTTP server for zero-typing QR phone-to-TV onboarding.
 * Works with any stock phone camera/browser as well as Globe Mobile.
 */
@Singleton
class TvPairingServer @Inject constructor() {
    private var server: EmbeddedServer<*, *>? = null
    private var activeToken: String = ""
    private var expiresAtMs: Long = 0L

    private val _payloads = MutableSharedFlow<PairingPayload>(extraBufferCapacity = 4)
    val payloads: SharedFlow<PairingPayload> = _payloads.asSharedFlow()

    fun startSession(): PairingSessionInfo {
        stopSession()
        val ip = findLocalIpv4() ?: "127.0.0.1"
        val port = findFreePort()
        val token = generateToken()
        activeToken = token
        expiresAtMs = System.currentTimeMillis() + SESSION_TTL_MS

        server = embeddedServer(CIO, host = "0.0.0.0", port = port) {
            routing {
                get("/pair") {
                    val reqToken = call.request.queryParameters["t"]
                    if (reqToken != activeToken || System.currentTimeMillis() > expiresAtMs) {
                        call.respondText("Pairing session expired. Refresh QR on TV.", status = HttpStatusCode.Forbidden)
                        return@get
                    }
                    call.respondText(buildWebFormHtml(token), ContentType.Text.Html)
                }
                post("/submit") {
                    val params = call.receiveParameters()
                    val reqToken = params["t"]
                    if (reqToken != activeToken || System.currentTimeMillis() > expiresAtMs) {
                        call.respondText("Invalid or expired pairing token.", status = HttpStatusCode.Forbidden)
                        return@post
                    }
                    val mode = params["mode"] ?: "m3u"
                    when (mode) {
                        "providers_url" -> {
                            val jsonUrl = params["providers_url"]?.trim().orEmpty()
                            if (jsonUrl.isNotEmpty()) {
                                _payloads.tryEmit(PairingPayload.ProvidersUrl(jsonUrl))
                            }
                        }
                        "providers" -> {
                            val rawJson = params["providers_json"]?.trim().orEmpty()
                            if (rawJson.isNotEmpty()) {
                                _payloads.tryEmit(PairingPayload.ProvidersJson(rawJson))
                            }
                        }
                        else -> {
                            val name = params["name"]?.trim().takeIf { !it.isNullOrBlank() } ?: "My IPTV"
                            val url = params["url"]?.trim().orEmpty()
                            if (url.isNotEmpty()) {
                                _payloads.tryEmit(PairingPayload.PlaylistUrl(name, url))
                            }
                        }
                    }
                    call.respondText(
                        "<html><body style='background:#0A0A0F;color:#00E5FF;font-family:sans-serif;text-align:center;padding:48px;'><h2>Sent to Globe TV</h2><p style='color:#F3EFF7;'>Check your television screen for import progress.</p></body></html>",
                        ContentType.Text.Html,
                    )
                    // Single-use token: invalidate immediately after submission
                    activeToken = ""
                }
            }
        }.start(wait = false)

        return PairingSessionInfo(
            pairingUrl = "http://$ip:$port/pair?t=$token",
            expiresAtMs = expiresAtMs,
        )
    }

    fun stopSession() {
        activeToken = ""
        runCatching { server?.stop(100, 300) }
        server = null
    }

    private fun findFreePort(): Int = ServerSocket(0).use { it.localPort }

    private fun generateToken(): String {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun findLocalIpv4(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()
    }

    private fun buildWebFormHtml(token: String): String = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>Globe TV Pairing</title>
          <style>
            body{background:#0A0A0F;color:#F3EFF7;font-family:Inter,sans-serif;margin:0;padding:24px;}
            .card{max-width:460px;margin:0 auto;background:#16161F;border:1px solid #282834;border-radius:16px;padding:24px;}
            h1{color:#00E5FF;font-size:22px;margin-top:0;}
            label{display:block;font-size:13px;color:#ACAAB1;margin:14px 0 6px;}
            input,textarea{width:100%;box-sizing:border-box;background:#121218;border:1px solid #282834;color:#F3EFF7;border-radius:10px;padding:12px;font-size:15px;}
            button{margin-top:18px;width:100%;background:#00E5FF;color:#001F24;border:none;border-radius:999px;padding:14px;font-size:15px;font-weight:700;cursor:pointer;}
          </style>
        </head>
        <body>
          <div class="card">
            <h1>Globe TV — Send M3U / JSON</h1>
            <form method="post" action="/submit">
              <input type="hidden" name="t" value="$token" />
              <input type="hidden" name="mode" value="m3u" />
              <label>Playlist Name</label>
              <input name="name" placeholder="My IPTV Subscription" required />
              <label>M3U / M3U8 URL</label>
              <input name="url" placeholder="http://provider.example/playlist.m3u8" required />
              <button type="submit">Send Playlist to TV</button>
            </form>
            <hr style="border-color:#282834;margin:24px 0;" />
            <form method="post" action="/submit">
              <input type="hidden" name="t" value="$token" />
              <input type="hidden" name="mode" value="providers_url" />
              <label>providers.json URL (from Internet)</label>
              <input name="providers_url" placeholder="https://example.com/providers.json" required />
              <button type="submit">Send JSON URL to TV</button>
            </form>
            <hr style="border-color:#282834;margin:24px 0;" />
            <form method="post" action="/submit">
              <input type="hidden" name="t" value="$token" />
              <input type="hidden" name="mode" value="providers" />
              <label>Or paste providers.json (Raw JSON)</label>
              <textarea name="providers_json" rows="4" placeholder='[{"id":"src1",...}]'></textarea>
              <button type="submit">Send Raw JSON to TV</button>
            </form>
          </div>
        </body>
        </html>
    """.trimIndent()

    companion object {
        private const val SESSION_TTL_MS = 5L * 60L * 1000L
    }
}

/**
 * Used by :app-mobile to push an M3U URL to a scanned TV QR endpoint,
 * explicitly binding to the active Wi-Fi Network to avoid cellular routing failures.
 */
@Singleton
class MobilePairingClient @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun pushPlaylistToTv(
        pairingUrl: String,
        playlistName: String,
        m3uUrl: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseSubmitUrl = pairingUrl.substringBefore("/pair") + "/submit"
            val token = pairingUrl.substringAfter("t=", "")
            require(token.isNotBlank()) { "Invalid Globe TV QR code" }

            val clientBuilder = OkHttpClient.Builder()
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val wifiNetwork = cm.allNetworks.firstOrNull { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            if (wifiNetwork != null) {
                clientBuilder.socketFactory(wifiNetwork.socketFactory)
            }

            val body = FormBody.Builder()
                .add("t", token)
                .add("mode", "m3u")
                .add("name", playlistName)
                .add("url", m3uUrl)
                .build()
            val req = Request.Builder().url(baseSubmitUrl).post(body).build()
            clientBuilder.build().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException(
                        "TV rejected upload (HTTP ${resp.code}). Ensure phone and TV are on the same Wi-Fi without AP isolation.",
                    )
                }
            }
        }
    }
}
