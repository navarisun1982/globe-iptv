package com.globeiptv.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerHeaderSanitizerTest {

    @Test
    fun stripsRangeAndHopByHopHeadersWhilePreservingAuthAndReferer() {
        val raw = mapOf(
            "User-Agent" to "Mozilla/5.0",
            "Referer" to "https://m.myseed.tv/",
            "Origin" to "https://m.myseed.tv",
            "Cookie" to "sid=123",
            "Range" to "bytes=0-",
            "range" to "bytes=0-1024",
            "If-Range" to "\"etag\"",
            "Host" to "cdn.makeup",
            "Accept-Encoding" to "gzip, deflate",
            "Connection" to "keep-alive",
        )

        val cleaned = GlobePlayerController.sanitizePlaybackHeaders(raw)

        assertEquals("Mozilla/5.0", cleaned["User-Agent"])
        assertEquals("https://m.myseed.tv/", cleaned["Referer"])
        assertEquals("https://m.myseed.tv", cleaned["Origin"])
        assertEquals("sid=123", cleaned["Cookie"])
        assertFalse("Range header must be stripped so ExoPlayer seeking works", cleaned.keys.any { it.equals("Range", true) })
        assertFalse(cleaned.keys.any { it.equals("If-Range", true) })
        assertFalse(cleaned.keys.any { it.equals("Host", true) })
        assertFalse(cleaned.keys.any { it.equals("Accept-Encoding", true) })
        assertTrue(cleaned.size == 4)
    }
}
