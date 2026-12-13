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
}
