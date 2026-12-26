package com.globeiptv.core.player

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackDeviceProfileTest {

    @Test
    fun tvProfileUsesConstrainedBufferAndForcesPcmStereoAudio() {
        val tv = PlaybackDeviceProfile.fromFlags(isTv = true, isLowRamDevice = false)
        assertTrue(tv.isTv)
        assertTrue(tv.preferPcmStereoAudio)
        assertEquals(8_000, tv.minBufferMs)
        assertEquals(16_000, tv.maxBufferMs)
        assertEquals(2_000, tv.backBufferMs)
        assertFalse(tv.retainBackBufferFromKeyframe)
        assertEquals(C.LENGTH_UNSET, tv.targetBufferBytes)
        assertEquals(15_000L, PlaybackDeviceProfile.BUFFERING_STALL_TIMEOUT_MS)
    }

    @Test
    fun mobileNormalRamProfilePreservesFullBufferAndDefaultAudioSink() {
        val mobile = PlaybackDeviceProfile.fromFlags(isTv = false, isLowRamDevice = false)
        assertFalse(mobile.isTv)
        assertFalse(mobile.preferPcmStereoAudio)
        assertEquals(20_000, mobile.minBufferMs)
        assertEquals(60_000, mobile.maxBufferMs)
        assertEquals(15_000, mobile.backBufferMs)
        assertTrue(mobile.retainBackBufferFromKeyframe)
        assertEquals(C.LENGTH_UNSET, mobile.targetBufferBytes)
    }

    @Test
    fun videoDecoderErrorClassificationAndFallbackStepDown() {
        assertTrue(PlaybackDeviceProfile.isVideoDecoderError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertTrue(
            PlaybackDeviceProfile.isVideoDecoderError(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                "Decoder init failed: OMX.MTK.VIDEO.DECODER.AVC, Format(1, video/avc)",
            ),
        )
        assertFalse(
            PlaybackDeviceProfile.isVideoDecoderError(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                "Decoder init failed: OMX.google.aac.decoder, Format(2, audio/mp4a-latm, mp4a.40.2)",
            ),
        )
        assertTrue(
            PlaybackDeviceProfile.isAudioDecoderError(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                "Decoder init failed: OMX.google.aac.decoder, Format(2, audio/mp4a-latm, mp4a.40.2)",
            ),
        )
        assertFalse(
            PlaybackDeviceProfile.isAudioDecoderError(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                "Decoder init failed: OMX.MTK.VIDEO.DECODER.AVC, Format(1, video/avc)",
            ),
        )
        assertTrue(PlaybackDeviceProfile.isVideoDecoderError(PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES))
        assertFalse(PlaybackDeviceProfile.isVideoDecoderError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))

        assertTrue(PlaybackDeviceProfile.isAudioTrackError(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertTrue(PlaybackDeviceProfile.isAudioTrackError(PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED))
        assertFalse(PlaybackDeviceProfile.isAudioTrackError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))

        assertEquals(1080, PlaybackDeviceProfile.nextFallbackMaxVideoHeight(null))
        assertEquals(1080, PlaybackDeviceProfile.nextFallbackMaxVideoHeight(2160))
        assertEquals(720, PlaybackDeviceProfile.nextFallbackMaxVideoHeight(1080))
        assertNull(PlaybackDeviceProfile.nextFallbackMaxVideoHeight(720))
    }
}
