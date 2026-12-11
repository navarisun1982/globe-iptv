package com.globeiptv.core.player

import com.globeiptv.core.model.StreamCandidate
import com.globeiptv.core.model.StreamSourceRanker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class SmartSourceRankerAndSubFallbackTest {

    @Test
    fun ranksHighestQualityAndHlsAheadOfLowerResolutions() {
        val candidates = listOf(
            StreamCandidate(sourceName = "VidLink Server 2", streamUrl = "https://cdn.test/v480.mp4", qualityLabel = "480p"),
            StreamCandidate(sourceName = "WeCima Server 1", streamUrl = "https://wecima.test/master.m3u8", qualityLabel = "1080p"),
            StreamCandidate(sourceName = "VidFast Ultra", streamUrl = "https://vidfast.test/uhd.m3u8", qualityLabel = "4K"),
            StreamCandidate(sourceName = "CimaLight HD", streamUrl = "https://cimalight.test/hd.mp4", qualityLabel = "720p"),
        )

        val ranked = StreamSourceRanker.rankCandidates(candidates, preferArabic = true)

        assertEquals("VidFast Ultra", ranked[0].sourceName)
        assertEquals("WeCima Server 1", ranked[1].sourceName)
        assertEquals("CimaLight HD", ranked[2].sourceName)
        assertEquals("VidLink Server 2", ranked[3].sourceName)

        val wecimaBadge = StreamSourceRanker.analyze(ranked[1], preferArabic = true)
        assertEquals("1080p", wecimaBadge.qualityBadge)
        assertEquals("HLS", wecimaBadge.protocolBadge)
        assertEquals("مترجم عربي", wecimaBadge.languageBadge)
        assertTrue(wecimaBadge.isArabicSubbed)

        val vidfastBadge = StreamSourceRanker.analyze(ranked[0], preferArabic = true)
        assertEquals("4K", vidfastBadge.qualityBadge)
        assertEquals("Original", vidfastBadge.languageBadge)
        assertFalse(vidfastBadge.isArabicSubbed)
    }

    @Test
    fun parsesOpenSubtitlesRestFallbackAndDecompressesGzip() {
        val sampleJson = """
            [
              {
                "IDSubtitleFile": "1957415603",
                "ISO639": "ar",
                "SubLanguageID": "ara",
                "SubFileName": "Dune.2021.1080p.WEB-DL.srt",
                "SubDownloadLink": "https://dl.opensubtitles.org/en/download/src-api/filead/1957415603.gz"
              }
            ]
        """.trimIndent()

        val subs = GlobePlayerController.parseOpenSubtitlesRestJson(
            body = sampleJson,
            prefCodes = setOf("ar", "ara"),
            streamHint = "VidFast 1080p WEB-DL",
        )
        assertEquals(1, subs.size)
        assertTrue(subs[0].matchesPreferredLang)
        assertTrue(subs[0].label.contains("Arabic"))
        assertTrue(subs[0].label.contains("[OS-REST]"))

        // Verify GZIP decompression helper
        val originalSrt = "1\n00:00:01,000 --> 00:00:03,000\nمرحباً بالعالم\n"
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(originalSrt.toByteArray(Charsets.UTF_8)) }
        val decompressed = GlobePlayerController.decompressIfGzip(baos.toByteArray())
        assertEquals(originalSrt, String(decompressed, Charsets.UTF_8))
    }
}
