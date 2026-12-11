package com.globeiptv.core.player

import com.globeiptv.core.model.StreamCandidate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerQualityAndQueueTest {

    @After
    fun tearDown() {
        StreamFailoverQueue.clear()
    }

    @Test
    fun buildVideoQualityOptionsReturnsEmptyForSingleOrZeroResolutions() {
        assertTrue(GlobePlayerController.buildVideoQualityOptions(emptyList(), null).isEmpty())
        assertTrue(GlobePlayerController.buildVideoQualityOptions(listOf(1080), null).isEmpty())
        assertTrue(GlobePlayerController.buildVideoQualityOptions(listOf(1080, 1080, 0, -1), null).isEmpty())
    }

    @Test
    fun buildVideoQualityOptionsDeduplicatesSortsDescendingAndMarksAutoByDefault() {
        val options = GlobePlayerController.buildVideoQualityOptions(
            rawHeights = listOf(480, 1080, 720, 2160, 720, 100),
            selectedMaxHeight = null,
        )

        assertEquals(listOf("Auto", "4K (2160p)", "1080p", "720p", "480p"), options.map { it.label })
        assertEquals(listOf(null, 2160, 1080, 720, 480), options.map { it.maxHeight })
        assertTrue(options[0].isSelected)
        assertTrue(options.drop(1).none { it.isSelected })
    }

    @Test
    fun buildVideoQualityOptionsMarksSelectedHeightAndFallsBackToAutoIfMissing() {
        val selected720 = GlobePlayerController.buildVideoQualityOptions(
            rawHeights = listOf(1080, 720, 480),
            selectedMaxHeight = 720,
        )
        assertFalse(selected720[0].isSelected)
        assertTrue(selected720.first { it.maxHeight == 720 }.isSelected)

        val fallbackAuto = GlobePlayerController.buildVideoQualityOptions(
            rawHeights = listOf(1080, 720, 480),
            selectedMaxHeight = 2160,
        )
        assertTrue(fallbackAuto[0].isSelected)
    }

    @Test
    fun failoverQueuePreservesAllCandidatesAndSelectedIndexForInPlayerSwitching() {
        val list = listOf(
            StreamCandidate(sourceName = "Server A", streamUrl = "https://a.test/video.m3u8", qualityLabel = "1080p"),
            StreamCandidate(sourceName = "Server B", streamUrl = "https://b.test/video.mp4", qualityLabel = "720p"),
            StreamCandidate(sourceName = "Server C", streamUrl = "https://c.test/video.m3u8", qualityLabel = "4K"),
        )
        StreamFailoverQueue.prepare(list = list, selectedIndex = 1, imdbId = "tt1160419")

        assertEquals("tt1160419", StreamFailoverQueue.peekImdbId())
        val consumed = StreamFailoverQueue.consumeMatching("https://b.test/video.mp4")
        assertNotNull(consumed)
        assertEquals(3, consumed!!.first.size)
        assertEquals(1, consumed.second)
        assertNull(StreamFailoverQueue.consumeMatching("https://b.test/video.mp4"))
    }
}
