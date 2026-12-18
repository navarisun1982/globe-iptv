package com.globeiptv.core.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastNetworkUtilsTest {

    @Test
    fun looksLikeHlsPlaylistBytes_detectsPlainAndBomPrefixedPlaylists() {
        assertTrue(CastNetworkUtils.looksLikeHlsPlaylistBytes("#EXTM3U\n#EXT-X-VERSION:3".toByteArray()))
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "  \r\n#EXTM3U\n".toByteArray()
        assertTrue(CastNetworkUtils.looksLikeHlsPlaylistBytes(withBom))
        assertFalse(CastNetworkUtils.looksLikeHlsPlaylistBytes("ftypmp42".toByteArray()))
        assertFalse(CastNetworkUtils.looksLikeHlsPlaylistBytes("<html>403</html>".toByteArray()))
    }

    @Test
    fun buildCorsAndPnaHeaders_includesPrivateNetworkAccessAndEchoesRequestedHeaders() {
        val defaultHeaders = CastNetworkUtils.buildCorsAndPnaHeaders(null)
        assertTrue(defaultHeaders.contains("Access-Control-Allow-Origin: *\r\n"))
        assertTrue(defaultHeaders.contains("Access-Control-Allow-Private-Network: true\r\n"))
        assertTrue(defaultHeaders.contains("Access-Control-Allow-Headers: Range,"))

        val echoed = CastNetworkUtils.buildCorsAndPnaHeaders("range, x-custom-header")
        assertTrue(echoed.contains("Access-Control-Allow-Headers: range, x-custom-header\r\n"))
        assertTrue(echoed.contains("Access-Control-Allow-Private-Network: true\r\n"))
    }

    @Test
    fun normalizeSegmentContentType_fixesDisguisedHlsSegments() {
        assertEquals(
            "video/mp2t",
            CastNetworkUtils.normalizeSegmentContentType("image/png", "https://cdn.example/seg1.png", isHlsSegment = true),
        )
        assertEquals(
            "video/mp2t",
            CastNetworkUtils.normalizeSegmentContentType("text/html; charset=utf-8", "https://cdn.example/chunk01", isHlsSegment = true),
        )
        assertEquals(
            "video/mp4",
            CastNetworkUtils.normalizeSegmentContentType("application/octet-stream", "https://cdn.example/init.m4s?token=1", isHlsSegment = true),
        )
        assertEquals(
            "video/mp4",
            CastNetworkUtils.normalizeSegmentContentType("video/mp4; codecs=avc1", "https://cdn.example/movie.mp4", isHlsSegment = false),
        )
    }

    @Test
    fun httpReasonPhrase_returnsStandardPhrasesForHttp2EmptyMessages() {
        assertEquals("OK", CastNetworkUtils.httpReasonPhrase(200))
        assertEquals("Partial Content", CastNetworkUtils.httpReasonPhrase(206))
        assertEquals("Forbidden", CastNetworkUtils.httpReasonPhrase(403))
        assertEquals("Not Found", CastNetworkUtils.httpReasonPhrase(404))
    }

    @Test
    fun proxyPathExtensionForUrl_preservesCastFriendlyExtensions() {
        assertEquals(".m3u8", CastNetworkUtils.proxyPathExtensionForUrl("https://cdn.example/master", isHlsHint = true))
        assertEquals(".m3u8", CastNetworkUtils.proxyPathExtensionForUrl("https://cdn.example/index.m3u8?a=1"))
        assertEquals(".ts", CastNetworkUtils.proxyPathExtensionForUrl("https://cdn.example/seg01.ts?token=x"))
        assertEquals(".m4s", CastNetworkUtils.proxyPathExtensionForUrl("https://cdn.example/seg01.m4s"))
        assertEquals(".mp4", CastNetworkUtils.proxyPathExtensionForUrl("https://cdn.example/movie/12345"))
    }
}
