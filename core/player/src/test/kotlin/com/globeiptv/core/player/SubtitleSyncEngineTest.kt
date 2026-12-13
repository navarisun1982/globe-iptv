package com.globeiptv.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class SubtitleSyncEngineTest {

    @Test
    fun scoresWebDlHigherThanCamAndExtendedCuts() {
        val webDl = SubtitleSyncEngine.scoreReleaseMatch("Dune.2021.1080p.WEB-DL.x264-Arabic.srt")
        val cam = SubtitleSyncEngine.scoreReleaseMatch("Dune.2021.HDCAM.Arabic.srt")
        val extended = SubtitleSyncEngine.scoreReleaseMatch("Dune.2021.Extended.Cut.25fps.srt")

        assertTrue("WEB-DL ($webDl) should outscore HDCAM ($cam)", webDl > cam)
        assertTrue("WEB-DL ($webDl) should outscore Extended 25fps ($extended)", webDl > extended)
    }

    @Test
    fun scoresDurationAlignmentAndRejectsOversizedCuts() {
        val synced = SubtitleCueTiming(cueCount = 850, firstCueStartMs = 12_000L, lastCueEndMs = 5_600_000L) // ~93m
        val wrongCut = SubtitleCueTiming(cueCount = 950, firstCueStartMs = 12_000L, lastCueEndMs = 6_900_000L) // ~115m
        val videoDurationMs = 6_000_000L // 100m

        val (syncedScore, _) = SubtitleSyncEngine.scoreDurationAlignment(synced, videoDurationMs)
        val (wrongScore, _) = SubtitleSyncEngine.scoreDurationAlignment(wrongCut, videoDurationMs)

        assertTrue("Synced ($syncedScore) should be positive", syncedScore > 0)
        assertTrue("Wrong cut ($wrongScore) should be negative", wrongScore < 0)
    }

    @Test
    fun shiftsSrtTimestampsForwardAndBackwardCleanly() {
        val sample = """
            1
            00:00:01,500 --> 00:00:04,000
            مرحبا بكم

            2
            00:01:00,000 --> 00:01:02,500
            الترجمة مضبوطة
        """.trimIndent()

        val delayed = SubtitleSyncEngine.shiftTimestamps(sample, +1500L)
        assertTrue(delayed.contains("00:00:03,000 --> 00:00:05,500"))
        assertTrue(delayed.contains("00:01:01,500 --> 00:01:04,000"))

        val advanced = SubtitleSyncEngine.shiftTimestamps(sample, -2000L)
        assertTrue(advanced.contains("00:00:00,000 --> 00:00:02,000"))
        assertTrue(advanced.contains("00:00:58,000 --> 00:01:00,500"))

        val timing = SubtitleSyncEngine.inspectTiming(delayed)
        assertNotNull(timing)
        assertEquals(2, timing!!.cueCount)
        assertEquals(3_000L, timing.firstCueStartMs)
        assertEquals(64_000L, timing.lastCueEndMs)
    }

    @Test
    fun decodesWindows1256ArabicBytesCleanlyToUtf8() {
        val arabic = "أهلاً بكم في الفيلم العربي"
        val cp1256Bytes = arabic.toByteArray(Charset.forName("windows-1256"))
        val decoded = SubtitleSyncEngine.decodeToUtf8(cp1256Bytes)
        assertEquals(arabic, decoded)
    }

    @Test
    fun parsesArabicSrtAndFindsActiveCuesAccurately() {
        val srt = "\uFEFF1\r\n00:00:01,000 --> 00:00:03,500\r\n{\\an8}<i>أهلاً بكم</i>\r\nالسطر الثاني\r\n\r\n2\r\n00:00:05.000 --> 00:00:08.000\r\n<font color=\"#fff\">مرحباً &amp; أهلاً</font>\r\n"
        val cues = SubtitleSyncEngine.parseCues(srt)
        assertEquals(2, cues.size)
        assertEquals("أهلاً بكم\nالسطر الثاني", SubtitleSyncEngine.findActiveText(cues, 2_000L))
        assertEquals(null, SubtitleSyncEngine.findActiveText(cues, 4_000L))
        assertEquals("مرحباً & أهلاً", SubtitleSyncEngine.findActiveText(cues, 6_000L))
    }
}
