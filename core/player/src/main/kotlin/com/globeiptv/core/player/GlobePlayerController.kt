package com.globeiptv.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class TrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String?,
    val isSelected: Boolean,
)

data class PlaybackUiState(
    val title: String = "",
    val streamUrl: String = "",
    val isLive: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val audioTracks: List<TrackOption> = emptyList(),
    val subtitleTracks: List<TrackOption> = emptyList(),
    val errorMessage: String? = null,
)

/**
 * Owns a single ExoPlayer instance across the app lifecycle to avoid MediaCodec exhaustion
 * on budget Android 8 TV boxes (Amlogic/Rockchip/Allwinner SoCs).
 */
@OptIn(UnstableApi::class)
@Singleton
class GlobePlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private var exoPlayer: ExoPlayer? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(10_000, 25_000, 1_500, 3_000)
            .setTargetBufferBytes(12 * 1024 * 1024) // 12 MB cap for 1 GB Android 8 boxes
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .build()

        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    _state.update {
                        it.copy(
                            isBuffering = playbackState == Player.STATE_BUFFERING,
                            durationMs = player.duration.coerceAtLeast(0L),
                        )
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    val audio = mutableListOf<TrackOption>()
                    val subs = mutableListOf<TrackOption>()
                    tracks.groups.forEachIndexed { gIdx, group ->
                        for (tIdx in 0 until group.length) {
                            if (!group.isTrackSupported(tIdx)) continue
                            val fmt = group.getTrackFormat(tIdx)
                            val label = fmt.label ?: fmt.language?.uppercase() ?: "Track ${tIdx + 1}"
                            val opt = TrackOption(
                                groupIndex = gIdx,
                                trackIndex = tIdx,
                                label = label,
                                language = fmt.language,
                                isSelected = group.isTrackSelected(tIdx),
                            )
                            when (group.type) {
                                C.TRACK_TYPE_AUDIO -> audio.add(opt)
                                C.TRACK_TYPE_TEXT -> subs.add(opt)
                            }
                        }
                    }
                    _state.update { it.copy(audioTracks = audio, subtitleTracks = subs) }
                }

                override fun onPlayerError(error: PlaybackException) {
                    val cause = error.cause
                    val detail = when (cause) {
                        is HttpDataSource.InvalidResponseCodeException ->
                            "Stream HTTP ${cause.responseCode} (blocked, expired, or unavailable)"
                        is UnrecognizedInputFormatException ->
                            "Not a playable video stream (URL returned HTML/unsupported format)"
                        else -> {
                            val rootMsg = cause?.localizedMessage?.takeIf { it.isNotBlank() }
                                ?: error.localizedMessage?.takeIf { it.isNotBlank() }
                                ?: error.errorCodeName
                            "$rootMsg (${error.errorCodeName})"
                        }
                    }
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            errorMessage = detail,
                        )
                    }
                }
            },
        )
        exoPlayer = player
        return player
    }

    fun playStream(
        title: String,
        streamUrl: String,
        isLive: Boolean,
        headers: Map<String, String> = emptyMap(),
        resumePositionMs: Long = 0L,
    ) {
        val player = getOrCreatePlayer()
        // Release previous decoder cleanly before switching channels
        player.stop()
        player.clearMediaItems()

        val dsFactory = OkHttpDataSource.Factory(okHttpClient).apply {
            val merged = buildMap {
                put("User-Agent", "GlobeIPTV/1.0 (Android)")
                putAll(headers)
            }
            setDefaultRequestProperties(merged)
        }
        val mediaSource = DefaultMediaSourceFactory(dsFactory)
            .createMediaSource(ExoMediaItem.fromUri(streamUrl))

        _state.value = PlaybackUiState(
            title = title,
            streamUrl = streamUrl,
            isLive = isLive,
            isBuffering = true,
        )
        player.setMediaSource(mediaSource)
        if (!isLive && resumePositionMs > 0L) {
            player.seekTo(resumePositionMs)
        }
        player.prepare()
        player.playWhenReady = true
    }

    fun togglePlayPause() {
        val p = exoPlayer ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun seekBy(deltaMs: Long) {
        val p = exoPlayer ?: return
        val target = (p.currentPosition + deltaMs).coerceAtLeast(0L)
        p.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun seekTo(positionMs: Long) {
        val p = exoPlayer ?: return
        p.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs) }
    }

    fun selectTrack(option: TrackOption) {
        val p = exoPlayer ?: return
        val group = p.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
        p.trackSelectionParameters = p.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(override)
            .build()
    }

    fun disableSubtitles() {
        val p = exoPlayer ?: return
        p.trackSelectionParameters = p.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    fun setPlaybackSpeed(speed: Float) {
        val p = exoPlayer ?: return
        p.setPlaybackSpeed(speed)
        _state.update { it.copy(playbackSpeed = speed) }
    }

    fun refreshPosition() {
        val p = exoPlayer ?: return
        _state.update {
            it.copy(
                positionMs = p.currentPosition.coerceAtLeast(0L),
                durationMs = p.duration.coerceAtLeast(0L),
            )
        }
    }

    fun currentPositionMs(): Long = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun stop() {
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    fun release() {
        exoPlayer?.release()
        exoPlayer = null
    }
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}
