package com.globeiptv.core.pairing

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

internal object CastNetworkUtils {

    private val FORBIDDEN_PROXY_HEADERS = setOf(
        "host",
        "range",
        "content-length",
        "accept-encoding",
        "connection",
        "transfer-encoding",
        "keep-alive",
        "proxy-connection",
        "upgrade",
    )

    fun findWifiLanIpv4(context: Context): String {
        // 1. Prefer active Wi-Fi or Ethernet LinkProperties IPv4 (avoids cellular rmnet* and VPN tun*)
        runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                val networks = cm.allNetworks
                val preferred = networks.firstOrNull { net ->
                    val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
                        !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                } ?: cm.activeNetwork
                val lp = preferred?.let { cm.getLinkProperties(it) }
                val addr = lp?.linkAddresses
                    ?.mapNotNull { it.address as? Inet4Address }
                    ?.firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?: lp?.linkAddresses
                        ?.mapNotNull { it.address as? Inet4Address }
                        ?.firstOrNull { !it.isLoopbackAddress }
                if (addr?.hostAddress != null) return addr.hostAddress!!
            }
        }

        // 2. Fallback: scan NetworkInterfaces preferring wlan*/eth* private IPv4
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
            val lanIfaces = ifaces.filter { iface ->
                val n = iface.name.lowercase()
                (n.startsWith("wlan") || n.startsWith("eth") || n.startsWith("ap")) &&
                    !n.startsWith("tun") && !n.startsWith("ppp") && !n.startsWith("rmnet")
            }
            val ordered = lanIfaces + ifaces.filterNot { it in lanIfaces }
            ordered.flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
                ?: ordered.flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress }
                    ?.hostAddress
        }.getOrNull() ?: "127.0.0.1"
    }

    fun sanitizeProxyHeaders(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        return buildMap {
            headers.forEach { (rawKey, rawVal) ->
                val k = rawKey.trim()
                val v = rawVal.trim()
                if (k.isNotBlank() && v.isNotBlank() &&
                    k.lowercase() !in FORBIDDEN_PROXY_HEADERS &&
                    !k.contains('\r') && !k.contains('\n') &&
                    !v.contains('\r') && !v.contains('\n')
                ) {
                    put(k, v)
                }
            }
        }
    }

    fun isHlsPlaylistUrl(url: String): Boolean {
        val path = url.substringBefore("?").substringBefore("#").lowercase()
        return path.endsWith(".m3u8")
    }

    fun looksLikeHlsPlaylistBytes(bytes: ByteArray, length: Int = bytes.size): Boolean {
        val limit = length.coerceAtMost(bytes.size)
        if (limit < 7) return false
        var offset = 0
        if (limit >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            offset = 3
        }
        while (offset < limit && (bytes[offset] == ' '.code.toByte() || bytes[offset] == '\t'.code.toByte() ||
                bytes[offset] == '\r'.code.toByte() || bytes[offset] == '\n'.code.toByte())
        ) {
            offset++
        }
        if (limit - offset < 7) return false
        val prefix = String(bytes, offset, 7, Charsets.ISO_8859_1)
        return prefix.equals("#EXTM3U", ignoreCase = true)
    }

    fun httpReasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        204 -> "No Content"
        206 -> "Partial Content"
        301 -> "Moved Permanently"
        302 -> "Found"
        304 -> "Not Modified"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        416 -> "Range Not Satisfiable"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        504 -> "Gateway Timeout"
        else -> if (code in 200..299) "OK" else "Error"
    }

    fun buildCorsAndPnaHeaders(requestedHeaders: String? = null): String {
        val allowHeaders = requestedHeaders
            ?.trim()
            ?.takeIf { it.isNotBlank() && !it.contains('\r') && !it.contains('\n') }
            ?: "Range, Origin, Content-Type, Accept, User-Agent, X-Requested-With, Authorization"
        return buildString {
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: ").append(allowHeaders).append("\r\n")
            append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges, Content-Type, Date\r\n")
            append("Access-Control-Allow-Private-Network: true\r\n")
            append("Access-Control-Max-Age: 86400\r\n")
        }
    }

    fun normalizeSegmentContentType(
        rawContentType: String,
        targetUrl: String,
        isHlsSegment: Boolean,
    ): String {
        val clean = rawContentType.substringBefore(";").trim().lowercase()
        val path = targetUrl.substringBefore("?").substringBefore("#").lowercase()
        val isDisguisedOrGeneric = clean.isBlank() ||
            clean == "application/octet-stream" ||
            clean == "binary/octet-stream" ||
            clean.startsWith("image/") ||
            clean.startsWith("text/html") ||
            clean.startsWith("text/plain") ||
            clean.contains("javascript")

        if (isHlsSegment) {
            if (!isDisguisedOrGeneric && (clean.startsWith("video/") || clean.startsWith("audio/") || clean == "text/vtt")) {
                return clean
            }
            return when {
                path.endsWith(".m4s") || path.endsWith(".mp4") || path.endsWith(".m4v") -> "video/mp4"
                path.endsWith(".m4a") -> "audio/mp4"
                path.endsWith(".aac") -> "audio/aac"
                path.endsWith(".vtt") -> "text/vtt"
                path.endsWith(".key") -> "application/octet-stream"
                else -> "video/mp2t"
            }
        }

        if (!isDisguisedOrGeneric) return clean
        return when {
            path.endsWith(".webm") -> "video/webm"
            path.endsWith(".mkv") -> "video/x-matroska"
            path.endsWith(".ts") || path.endsWith(".m2ts") -> "video/mp2t"
            else -> "video/mp4"
        }
    }

    fun proxyPathExtensionForUrl(url: String, isHlsHint: Boolean = false): String {
        val path = url.substringBefore("?").substringBefore("#").lowercase()
        return when {
            isHlsHint || path.endsWith(".m3u8") -> ".m3u8"
            path.endsWith(".m4s") -> ".m4s"
            path.endsWith(".ts") || path.endsWith(".m2ts") -> ".ts"
            path.endsWith(".key") -> ".key"
            path.endsWith(".webm") -> ".webm"
            path.endsWith(".mkv") -> ".mkv"
            path.endsWith(".vtt") -> ".vtt"
            else -> ".mp4"
        }
    }

    fun decompressIfGzip(bytes: ByteArray): ByteArray {
        if (bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
            return runCatching {
                java.util.zip.GZIPInputStream(bytes.inputStream()).use { it.readBytes() }
            }.getOrDefault(bytes)
        }
        return bytes
    }

    fun decodeSubtitleBytesToUtf8(rawBytes: ByteArray): String {
        val bytes = decompressIfGzip(rawBytes)
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        if (utf8.count { it == '\uFFFD' } >= 3) {
            val cp1256 = runCatching {
                String(bytes, java.nio.charset.Charset.forName("windows-1256"))
            }.getOrNull()
            if (cp1256 != null && cp1256.any { it in '\u0600'..'\u06FF' }) {
                return cp1256
            }
        }
        return utf8
    }

    private val SRT_TIMECODE_REGEX = Regex(
        """^(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})(.*)$""",
    )

    fun convertSrtToWebVtt(raw: String): String {
        val cleaned = raw
            .trimStart('\uFEFF')
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("""\{\\[^}]*\}"""), "")
            .replace(Regex("""</?font[^>]*>""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleaned.startsWith("WEBVTT", ignoreCase = true)) {
            return cleaned
        }
        val out = StringBuilder("WEBVTT\n\n")
        val lines = cleaned.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) {
                i++
                continue
            }
            // Skip numeric SRT cue index line if followed by a timecode line
            if (line.all { it.isDigit() } && i + 1 < lines.size && SRT_TIMECODE_REGEX.matches(lines[i + 1].trim())) {
                i++
                continue
            }
            val match = SRT_TIMECODE_REGEX.matchEntire(line)
            if (match != null) {
                val h1 = match.groupValues[1].padStart(2, '0')
                val m1 = match.groupValues[2]
                val s1 = match.groupValues[3]
                val ms1 = match.groupValues[4].padEnd(3, '0')
                val h2 = match.groupValues[5].padStart(2, '0')
                val m2 = match.groupValues[6]
                val s2 = match.groupValues[7]
                val ms2 = match.groupValues[8].padEnd(3, '0')
                out.append("$h1:$m1:$s1.$ms1 --> $h2:$m2:$s2.$ms2\n")
                i++
                while (i < lines.size && lines[i].trim().isNotEmpty()) {
                    out.append(lines[i].trim()).append('\n')
                    i++
                }
                out.append('\n')
            } else {
                i++
            }
        }
        return out.toString()
    }
}
