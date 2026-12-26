package com.globeiptv.core.player

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.media3.common.C
import androidx.media3.common.PlaybackException

/**
 * Hardware-aware playback configuration that adapts ExoPlayer buffering, audio routing,
 * and decoder fallback to Android TV / low-RAM boxes while leaving high-RAM mobile behavior intact.
 */
data class PlaybackDeviceProfile(
    val isTv: Boolean,
    val isLowRamDevice: Boolean,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val backBufferMs: Int,
    val retainBackBufferFromKeyframe: Boolean,
    val targetBufferBytes: Int,
    val preferPcmStereoAudio: Boolean,
) {
    companion object {
        private const val LOW_RAM_THRESHOLD_BYTES = 2_500L * 1024L * 1024L
        const val INITIAL_BUFFERING_STALL_TIMEOUT_MS = 30_000L
        const val BUFFERING_STALL_TIMEOUT_MS = 15_000L

        fun fromFlags(isTv: Boolean, isLowRamDevice: Boolean): PlaybackDeviceProfile {
            val constrained = isTv || isLowRamDevice
            return if (constrained) {
                PlaybackDeviceProfile(
                    isTv = isTv,
                    isLowRamDevice = isLowRamDevice,
                    minBufferMs = 8_000,
                    maxBufferMs = 16_000,
                    bufferForPlaybackMs = 1_500,
                    bufferForPlaybackAfterRebufferMs = 2_500,
                    backBufferMs = 2_000,
                    retainBackBufferFromKeyframe = false,
                    targetBufferBytes = C.LENGTH_UNSET,
                    preferPcmStereoAudio = isTv,
                )
            } else {
                PlaybackDeviceProfile(
                    isTv = false,
                    isLowRamDevice = false,
                    minBufferMs = 20_000,
                    maxBufferMs = 60_000,
                    bufferForPlaybackMs = 1_500,
                    bufferForPlaybackAfterRebufferMs = 3_000,
                    backBufferMs = 15_000,
                    retainBackBufferFromKeyframe = true,
                    targetBufferBytes = C.LENGTH_UNSET,
                    preferPcmStereoAudio = false,
                )
            }
        }

        fun detect(context: Context): PlaybackDeviceProfile {
            val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            val isTvUiMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
            val hasLeanback = runCatching {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
            }.getOrDefault(false)
            val isTv = isTvUiMode || hasLeanback

            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val lowRamFlag = activityManager?.isLowRamDevice == true
            val totalMemBytes = runCatching {
                val memInfo = ActivityManager.MemoryInfo()
                activityManager?.getMemoryInfo(memInfo)
                memInfo.totalMem
            }.getOrDefault(0L)
            val isLowRam = lowRamFlag || (totalMemBytes in 1L..LOW_RAM_THRESHOLD_BYTES)

            return fromFlags(isTv = isTv, isLowRamDevice = isLowRam)
        }

        private fun isDecoderErrorCode(errorCode: Int): Boolean = when (errorCode) {
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true
            else -> false
        }

        fun isAudioDecoderError(errorCode: Int, causeMessage: String?): Boolean {
            if (!isDecoderErrorCode(errorCode) || causeMessage.isNullOrBlank()) return false
            val m = causeMessage.lowercase()
            return m.contains("audio/") ||
                m.contains(".aac") ||
                m.contains(".mp3") ||
                m.contains(".ac3") ||
                m.contains(".eac3") ||
                m.contains(".opus") ||
                m.contains(".vorbis") ||
                m.contains(".flac") ||
                m.contains("audiorenderer") ||
                m.contains("ffmpegaudio")
        }

        fun isVideoDecoderError(errorCode: Int, causeMessage: String? = null): Boolean =
            isDecoderErrorCode(errorCode) && !isAudioDecoderError(errorCode, causeMessage)

        fun isAudioTrackError(errorCode: Int): Boolean = when (errorCode) {
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> true
            else -> false
        }

        /**
         * Returns the next lower fallback video height cap when a hardware decoder fails
         * on high-resolution/10-bit streams (e.g., 4K -> 1080p -> 720p -> null).
         */
        fun nextFallbackMaxVideoHeight(currentMaxHeight: Int?): Int? = when {
            currentMaxHeight == null || currentMaxHeight > 1080 -> 1080
            currentMaxHeight > 720 -> 720
            else -> null
        }
    }
}
