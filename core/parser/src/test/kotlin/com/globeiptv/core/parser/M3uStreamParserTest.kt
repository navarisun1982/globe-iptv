package com.globeiptv.core.parser

import com.globeiptv.core.model.ContentType
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uStreamParserTest {

    private val parser = M3uStreamParser()

    @Test(expected = HlsManifestNotPlaylistException::class)
    fun rejectsSingleChannelHlsManifest() {
        val hls = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:10
            #EXTINF:10.0,
            segment001.ts
        """.trimIndent()
        val buf = Buffer().writeUtf8(hls)
        parser.parseStream(buf, playlistId = 1L, syncGeneration = 1L) {}
    }

    @Test
    fun parsesArabicAndLatinEntriesWithSeriesAndAdultFlag() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="mbc1" tvg-logo="http://img/mbc.png" group-title="Arabic Live",|AR| MBC 1 FHD
            #EXTVLCOPT:http-user-agent=CustomAgent/1.0
            http://stream.example/live/101
            #EXTINF:-1 group-title="Movies 4K",Inception (2010) 4K
            http://stream.example/movie/inception.mkv
            #EXTINF:-1 group-title="Series",Breaking Bad S02E05
            http://stream.example/series/bb_s02e05.mp4
            #EXTINF:-1 group-title="مسلسلات عربية",الاختيار الموسم 1 الحلقة 3
            http://stream.example/series/ar_ep3.mp4
            #EXTINF:-1 group-title="Adult 18+ VIP",Late Night Channel
            http://stream.example/adult/999
        """.trimIndent()

        val entries = mutableListOf<com.globeiptv.core.database.MediaEntryEntity>()
        val count = parser.parseStream(Buffer().writeUtf8(m3u), playlistId = 1L, syncGeneration = 42L) {
            entries.add(it)
        }

        assertEquals(5, count)
        assertEquals(ContentType.LIVE.name, entries[0].contentType)
        assertEquals("CustomAgent/1.0", entries[0].httpUserAgent)
        assertEquals(ContentType.MOVIE.name, entries[1].contentType)
        assertEquals(2010, entries[1].year)
        assertEquals(ContentType.SERIES_EPISODE.name, entries[2].contentType)
        assertEquals(2, entries[2].season)
        assertEquals(5, entries[2].episode)
        assertEquals("breaking bad", entries[2].seriesKey)
        assertEquals(ContentType.SERIES_EPISODE.name, entries[3].contentType)
        assertEquals(1, entries[3].season)
        assertEquals(3, entries[3].episode)
        assertEquals(1, entries[4].isAdult)
    }

    @Test
    fun streamsOneMillionEntriesWithoutOom() {
        val total = 1_000_000
        val syntheticSource = object : Source {
            private var index = 0
            private var headerSent = false

            override fun read(sink: Buffer, byteCount: Long): Long {
                if (!headerSent) {
                    headerSent = true
                    val header = "#EXTM3U\n"
                    sink.writeUtf8(header)
                    return header.length.toLong()
                }
                if (index >= total) return -1L
                val startSize = sink.size
                val batchEnd = minOf(index + 500, total)
                while (index < batchEnd) {
                    val i = index++
                    sink.writeUtf8("#EXTINF:-1 group-title=\"Group ${i % 200}\",Channel $i\nhttp://s.example/$i\n")
                }
                return sink.size - startSize
            }

            override fun timeout(): Timeout = Timeout.NONE
            override fun close() = Unit
        }.buffer()

        var counted = 0
        val parsed = parser.parseStream(syntheticSource, playlistId = 1L, syncGeneration = 1L) {
            counted++
        }

        assertEquals(total, parsed)
        assertEquals(total, counted)
        assertTrue(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() < 256L * 1024L * 1024L)
    }
}
