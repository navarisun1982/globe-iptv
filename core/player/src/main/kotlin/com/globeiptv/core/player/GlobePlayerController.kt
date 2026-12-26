package com.globeiptv.core.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import com.globeiptv.core.model.StreamCandidate
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class TrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String?,
    val isSelected: Boolean,
)

data class VideoQualityOption(
    val maxHeight: Int?,
    val label: String,
    val isSelected: Boolean = false,
)

data class OnlineSubtitle(
    val id: String,
    val lang: String,
    val label: String,
    val url: String,
    val matchesPreferredLang: Boolean = false,
    val syncScore: Int = 50,
    val syncBadge: String? = null,
)

data class PlaybackUiState(
    val title: String = "",
    val streamUrl: String = "",
    val isLive: Boolean = false,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val audioTracks: List<TrackOption> = emptyList(),
    val subtitleTracks: List<TrackOption> = emptyList(),
    val videoQualities: List<VideoQualityOption> = emptyList(),
    val selectedMaxVideoHeight: Int? = null,
    val onlineSubtitles: List<OnlineSubtitle> = emptyList(),
    val externalSubtitleUrl: String? = null,
    val externalSubtitleLabel: String? = null,
    val subtitleStatus: String? = null,
    val subtitleOffsetMs: Long = 0L,
    val activeCueText: String? = null,
    val availableSources: List<StreamCandidate> = emptyList(),
    val activeSourceIndex: Int = 0,
    val activeSourceName: String? = null,
    val failoverStatus: String? = null,
    val errorMessage: String? = null,
    val playerGeneration: Int = 0,
)

data class NextEpisodeContext(
    val seriesTitle: String,
    val tmdbId: String? = null,
    val imdbId: String? = null,
    val year: Int? = null,
    val category: com.globeiptv.core.model.DiscoveryCategory? = null,
    val currentSeason: Int,
    val currentEpisode: Int,
    val nextSeason: Int,
    val nextEpisode: Int,
    val nextEpisodeTitle: String? = null,
    val totalSeasons: Int? = null,
    val seasonEpisodeCounts: Map<Int, Int> = emptyMap(),
    val watchedBaseKey: String? = null,
) {
    fun formattedNextCode(): String =
        "S${nextSeason.toString().padStart(2, '0')}E${nextEpisode.toString().padStart(2, '0')}"

    fun advanceToFollowing(): NextEpisodeContext? {
        val maxEpInNextSeason = seasonEpisodeCounts[nextSeason]?.takeIf { it > 0 }
        return when {
            maxEpInNextSeason != null && nextEpisode < maxEpInNextSeason -> copy(
                currentSeason = nextSeason,
                currentEpisode = nextEpisode,
                nextSeason = nextSeason,
                nextEpisode = nextEpisode + 1,
                nextEpisodeTitle = null,
            )
            totalSeasons != null && nextSeason < totalSeasons -> copy(
                currentSeason = nextSeason,
                currentEpisode = nextEpisode,
                nextSeason = nextSeason + 1,
                nextEpisode = 1,
                nextEpisodeTitle = null,
            )
            maxEpInNextSeason == null -> copy(
                currentSeason = nextSeason,
                currentEpisode = nextEpisode,
                nextSeason = nextSeason,
                nextEpisode = nextEpisode + 1,
                nextEpisodeTitle = null,
            )
            else -> null
        }
    }
}

data class PlaybackMediaContext(
    val cwKey: String,
    val isDiscovery: Boolean = true,
    val discoveryId: String? = null,
    val entryId: Long? = null,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    val imdbId: String? = null,
    val contentType: String = "MOVIE",
    val category: String = "MOVIES",
    val season: Int? = null,
    val episode: Int? = null,
)

/**
 * Lightweight handoff buffer so Detail screens can pass the full ordered list of verified
 * StreamCandidates (including per-source HTTP headers) and optional IMDb ID / Next Episode context to PlayerViewModel.
 */
object StreamFailoverQueue {
    @Volatile
    private var candidates: List<StreamCandidate> = emptyList()

    @Volatile
    private var startIndex: Int = 0

    @Volatile
    private var lastImdbId: String? = null

    @Volatile
    private var nextEpisode: NextEpisodeContext? = null

    @Volatile
    private var lastArtworkUrl: String? = null

    @Volatile
    private var mediaContext: PlaybackMediaContext? = null

    @Synchronized
    fun prepare(
        list: List<StreamCandidate>,
        selectedIndex: Int = 0,
        imdbId: String? = null,
        nextEpisode: NextEpisodeContext? = null,
        artworkUrl: String? = null,
        mediaContext: PlaybackMediaContext? = null,
    ) {
        candidates = list
        startIndex = selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        lastImdbId = imdbId?.takeIf { it.startsWith("tt") }
        this.nextEpisode = nextEpisode
        lastArtworkUrl = artworkUrl?.takeIf { it.isNotBlank() }
        this.mediaContext = mediaContext
    }

    @Synchronized
    fun peekImdbId(): String? = lastImdbId

    @Synchronized
    fun peekArtworkUrl(): String? = lastArtworkUrl

    @Synchronized
    fun consumeMediaContext(): PlaybackMediaContext? {
        val ctx = mediaContext
        mediaContext = null
        return ctx
    }

    @Synchronized
    fun consumeNextEpisode(): NextEpisodeContext? {
        val ctx = nextEpisode
        nextEpisode = null
        return ctx
    }

    @Synchronized
    fun consumeMatching(streamUrl: String): Pair<List<StreamCandidate>, Int>? {
        val current = candidates
        if (current.isEmpty()) return null
        val idx = current.indexOfFirst { it.streamUrl == streamUrl }
        return if (idx >= 0) {
            candidates = emptyList()
            startIndex = 0
            current to idx
        } else {
            null
        }
    }

    @Synchronized
    fun clear() {
        candidates = emptyList()
        startIndex = 0
        lastImdbId = null
        nextEpisode = null
        lastArtworkUrl = null
        mediaContext = null
    }
}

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
    private val deviceProfile: PlaybackDeviceProfile by lazy { PlaybackDeviceProfile.detect(context) }
    private val streamHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
    private var forcePcmStereoAudio: Boolean = false
    private var bypassCustomAudioSink: Boolean = false
    private var preferSoftwareVideoDecoder: Boolean = false
    private var currentHeaders: Map<String, String> = emptyMap()
    private var autoEnableSubs: Boolean = true
    private var preferredSubLanguage: String = "Arabic"
    private var fallbackCandidates: List<StreamCandidate> = emptyList()
    private var currentCandidateIndex: Int = 0
    private var selectedMaxVideoHeight: Int? = null
    private var currentTitle: String = ""
    private var currentIsLive: Boolean = false
    private var activeRawSubtitleText: String? = null
    private var activeSubtitleIsVtt: Boolean = false
    @Volatile
    private var activeSubtitleCues: List<SubtitleCue> = emptyList()
    private var activeSubtitleOffsetMs: Long = 0L
    private var activeOnlineSubtitleIndex: Int = -1
    private var userManuallyDisabledSubs: Boolean = false
    private var autoSelectedTrackForCurrentMedia: Boolean = false
    private var retryCountForCurrentSource: Int = 0
    private var stallRecoveryCount: Int = 0
    private var bufferingStallStartMs: Long = 0L
    private var lastStallCheckPositionMs: Long = -1L
    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekUntilMs: Long = 0L
    private var lastGoodPositionMs: Long = 0L
    private val activeSessionId = java.util.concurrent.atomic.AtomicLong(0L)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var playerGenerationCounter: Int = 0

    fun claimSession(): Long = activeSessionId.incrementAndGet()

    fun isActiveSession(sessionId: Long): Boolean = sessionId != 0L && activeSessionId.get() == sessionId

    fun activeHeaders(): Map<String, String> = currentHeaders

    fun pause() {
        exoPlayer?.let { p ->
            p.playWhenReady = false
            p.pause()
            _state.update { it.copy(isPlaying = false, playWhenReady = false) }
        }
    }

    /**
     * Stops active network loading and releases hardware decoders on the phone while casting
     * so the phone does not compete with the TV for Wi-Fi bandwidth, while preserving the
     * prepared MediaItem & UI state so disconnecting cast can resume seamlessly.
     */
    fun suspendForCast() {
        exoPlayer?.let { p ->
            p.playWhenReady = false
            p.pause()
            p.stop()
            _state.update { it.copy(isPlaying = false, playWhenReady = false, isBuffering = false) }
        }
    }

    fun resumeFromCast(positionMs: Long) {
        exoPlayer?.let { p ->
            if (p.playbackState == Player.STATE_IDLE && p.mediaItemCount > 0) {
                p.prepare()
            }
            if (positionMs > 0L) {
                p.seekTo(positionMs)
            }
            p.playWhenReady = false
            p.pause()
            _state.update { it.copy(isPlaying = false, playWhenReady = false, positionMs = positionMs.coerceAtLeast(0L)) }
        }
    }

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        // Hardware-aware LoadControl: keeps 60s/15s on mobile, caps RAM buffer on Android TV / low-RAM boxes
        val profile = deviceProfile
        val loadControlBuilder = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                profile.minBufferMs,
                profile.maxBufferMs,
                profile.bufferForPlaybackMs,
                profile.bufferForPlaybackAfterRebufferMs,
            )
            .setBackBuffer(profile.backBufferMs, profile.retainBackBufferFromKeyframe)
            .setPrioritizeTimeOverSizeThresholds(true)
        if (profile.targetBufferBytes != C.LENGTH_UNSET) {
            loadControlBuilder.setTargetBufferBytes(profile.targetBufferBytes)
        }
        val loadControl = loadControlBuilder.build()

        val usePcmStereo = (profile.preferPcmStereoAudio || forcePcmStereoAudio) && !bypassCustomAudioSink
        val useSwVideo = preferSoftwareVideoDecoder
        val codecSelector = if (useSwVideo) {
            MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                val all = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                if (mimeType.startsWith("video/")) {
                    val sw = all.filter { info ->
                        info.softwareOnly ||
                            info.name.startsWith("OMX.google.", ignoreCase = true) ||
                            info.name.startsWith("c2.android.", ignoreCase = true)
                    }
                    if (sw.isNotEmpty()) sw + all.filterNot { it in sw } else all
                } else {
                    all
                }
            }
        } else {
            MediaCodecSelector.DEFAULT
        }
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildVideoRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: Handler,
                eventListener: VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: ArrayList<Renderer>,
            ) {
                if (profile.isTv) {
                    val tvVideoRenderer = object : MediaCodecVideoRenderer(
                        context,
                        codecAdapterFactory,
                        mediaCodecSelector,
                        allowedVideoJoiningTimeMs,
                        enableDecoderFallback,
                        eventHandler,
                        eventListener,
                        MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY,
                    ) {
                        override fun getDecoderInfos(
                            mediaCodecSelector: MediaCodecSelector,
                            format: Format,
                            requiresSecureDecoder: Boolean,
                        ): MutableList<MediaCodecInfo> {
                            val base = ArrayList(super.getDecoderInfos(mediaCodecSelector, format, requiresSecureDecoder))
                            // MediaTek OMX.MTK.* hardware decoders on Android 8-9 TVs crash natively (SIGSEGV)
                            // or fail init on non-16-aligned widths/heights (e.g., 850x480). Proactively prefer
                            // software decoder (OMX.google.*) BEFORE OMX.MTK is ever initialized!
                            val hasOddDimensions = format.width > 0 && format.height > 0 &&
                                (format.width % 16 != 0 || format.height % 8 != 0)
                            if (hasOddDimensions && base.any { it.name.startsWith("OMX.MTK.", ignoreCase = true) }) {
                                val safe = base.filterNot { it.name.startsWith("OMX.MTK.", ignoreCase = true) }
                                if (safe.isNotEmpty()) {
                                    GlobeDiagnostics.log(
                                        "CODEC",
                                        "Bypassed OMX.MTK for ${format.width}x${format.height} -> ${safe.first().name}",
                                    )
                                    return ArrayList(safe)
                                }
                            }
                            return base
                        }
                    }
                    out.add(tvVideoRenderer)
                } else {
                    super.buildVideoRenderers(
                        context,
                        extensionRendererMode,
                        mediaCodecSelector,
                        enableDecoderFallback,
                        eventHandler,
                        eventListener,
                        allowedVideoJoiningTimeMs,
                        out,
                    )
                }
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink? {
                return if (usePcmStereo) {
                    // Force stereo PCM on Android TV / audio-fallback so broken HDMI AC3/EAC3/DTS
                    // passthrough never causes silent playback; FFmpeg decodes surround tracks to PCM cleanly.
                    DefaultAudioSink.Builder(context)
                        .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                        .setEnableFloatOutput(false)
                        .setEnableAudioTrackPlaybackParams(false)
                        .build()
                } else {
                    super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
                }
            }
        }
            .setMediaCodecSelector(codecSelector)
            // Always prefer bundled FFmpeg audio renderer (AAC, MP3, AC3, EAC3, DTS, TrueHD, Opus)
            // so Android 8 TVs never hit OMX.google.aac.decoder init failures alongside OMX video codecs.
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
        player.volume = 1.0f

        player.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onAudioInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
                ) {
                    GlobeDiagnostics.log("AUDIO_FMT", "mime=${format.sampleMimeType} ch=${format.channelCount} hz=${format.sampleRate} br=${format.bitrate}")
                }

                override fun onAudioDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    GlobeDiagnostics.log("AUDIO_DEC", "init=$decoderName (${initializationDurationMs}ms)")
                }

                override fun onVideoInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
                ) {
                    GlobeDiagnostics.log("VIDEO_FMT", "mime=${format.sampleMimeType} ${format.width}x${format.height} codecs=${format.codecs}")
                }

                override fun onVideoDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    GlobeDiagnostics.log("VIDEO_DEC", "init=$decoderName (${initializationDurationMs}ms)")
                }

                override fun onRenderedFirstFrame(
                    eventTime: AnalyticsListener.EventTime,
                    output: Any,
                    renderTimeMs: Long,
                ) {
                    GlobeDiagnostics.log("FIRST_FRAME", "rendered on ${output.javaClass.simpleName}")
                }

                override fun onVideoCodecError(eventTime: AnalyticsListener.EventTime, videoCodecError: Exception) {
                    GlobeDiagnostics.log("VIDEO_ERR", "${videoCodecError.javaClass.simpleName}: ${videoCodecError.message?.take(120)}")
                }

                override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
                    GlobeDiagnostics.log("AUDIO_ERR", "${audioCodecError.javaClass.simpleName}: ${audioCodecError.message?.take(120)}")
                }

                override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
                    GlobeDiagnostics.log("SINK_ERR", "${audioSinkError.javaClass.simpleName}: ${audioSinkError.message?.take(120)}")
                }
            },
        )

        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { cur ->
                        cur.copy(
                            isPlaying = isPlaying,
                            playWhenReady = player.playWhenReady,
                            errorMessage = if (isPlaying) null else cur.errorMessage,
                            failoverStatus = if (isPlaying) null else cur.failoverStatus,
                        )
                    }
                    if (isPlaying) {
                        retryCountForCurrentSource = 0
                        stallRecoveryCount = 0
                        bufferingStallStartMs = 0L
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    _state.update { it.copy(playWhenReady = playWhenReady) }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    val isReady = playbackState == Player.STATE_READY
                    if (isReady) {
                        retryCountForCurrentSource = 0
                        bufferingStallStartMs = 0L
                        pendingSeekTargetMs = null
                        GlobeDiagnostics.log("PLAYER", "STATE_READY dur=${player.duration}ms pos=${player.currentPosition}ms")
                    } else if (playbackState == Player.STATE_BUFFERING && bufferingStallStartMs == 0L) {
                        bufferingStallStartMs = SystemClock.elapsedRealtime()
                        lastStallCheckPositionMs = player.currentPosition.coerceAtLeast(0L)
                        GlobeDiagnostics.log("PLAYER", "STATE_BUFFERING pos=${player.currentPosition}ms")
                    } else if (playbackState != Player.STATE_BUFFERING) {
                        bufferingStallStartMs = 0L
                        GlobeDiagnostics.log("PLAYER", "STATE=$playbackState pos=${player.currentPosition}ms")
                    }
                    _state.update { cur ->
                        cur.copy(
                            isBuffering = playbackState == Player.STATE_BUFFERING,
                            isPlaying = player.isPlaying,
                            playWhenReady = player.playWhenReady,
                            durationMs = player.duration.coerceAtLeast(0L),
                            failoverStatus = if (isReady) null else cur.failoverStatus,
                            errorMessage = if (isReady) null else cur.errorMessage,
                        )
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    val audio = mutableListOf<TrackOption>()
                    val subs = mutableListOf<TrackOption>()
                    val videoHeights = mutableListOf<Int>()
                    tracks.groups.forEachIndexed { gIdx, group ->
                        for (tIdx in 0 until group.length) {
                            if (!group.isTrackSupported(tIdx)) continue
                            val fmt = group.getTrackFormat(tIdx)
                            if (group.type == C.TRACK_TYPE_VIDEO) {
                                if (fmt.height > 0) videoHeights.add(fmt.height)
                                continue
                            }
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
                    val qualities = buildVideoQualityOptions(videoHeights, selectedMaxVideoHeight)
                    val trackSummary = tracks.groups.joinToString(" | ") { g ->
                        val fmt = if (g.length > 0) g.getTrackFormat(0) else null
                        "t=${g.type} mime=${fmt?.sampleMimeType} ${fmt?.width}x${fmt?.height} ch=${fmt?.channelCount} sup=${g.isSupported}"
                    }
                    GlobeDiagnostics.log("TRACKS", "audio=${audio.size} subs=${subs.size} [$trackSummary]")
                    _state.update {
                        it.copy(
                            audioTracks = audio,
                            subtitleTracks = subs,
                            videoQualities = qualities,
                            selectedMaxVideoHeight = selectedMaxVideoHeight,
                        )
                    }

                    // Guarantee auto-selection for embedded text tracks when Auto-Enable Subtitles is ON
                    // and no external/online cue list is currently active.
                    if (!userManuallyDisabledSubs &&
                        !autoSelectedTrackForCurrentMedia &&
                        activeSubtitleCues.isEmpty() &&
                        subs.isNotEmpty() &&
                        autoEnableSubs
                    ) {
                        val prefCodes = preferredLanguageCodes(preferredSubLanguage)
                        val targetSub = subs.firstOrNull { tr ->
                            val l = tr.language?.lowercase(Locale.US).orEmpty()
                            val lbl = tr.label.lowercase(Locale.US)
                            prefCodes.any { code -> l.startsWith(code) || lbl.contains(preferredSubLanguage.lowercase(Locale.US)) }
                        }
                        if (targetSub != null) {
                            autoSelectedTrackForCurrentMedia = true
                            selectTrack(targetSub)
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    GlobeDiagnostics.log(
                        "ERROR",
                        "code=${error.errorCodeName}(${error.errorCode}) cause=${error.cause?.javaClass?.simpleName}:${error.cause?.message?.take(140)}",
                    )
                    val curUrl = _state.value.streamUrl
                    val causeMsg = error.cause?.message
                    val isUnplayableFormat = error.cause is UnrecognizedInputFormatException
                    val isAudioDecoderErr = PlaybackDeviceProfile.isAudioDecoderError(error.errorCode, causeMsg)
                    val isVideoDecoderErr = PlaybackDeviceProfile.isVideoDecoderError(error.errorCode, causeMsg)
                    val isAudioTrackErr = PlaybackDeviceProfile.isAudioTrackError(error.errorCode)

                    // 0a. AudioTrack/Passthrough or Audio decoder error -> rebuild player asynchronously.
                    // If custom PCM sink was not active yet, enable it; if it WAS already active on TV
                    // and AudioTrack init failed (e.g. buffer/config mismatch), fall back to default AudioSink!
                    val canRetryAudio = if ((profile.preferPcmStereoAudio || forcePcmStereoAudio) && !bypassCustomAudioSink) {
                        true
                    } else {
                        !forcePcmStereoAudio
                    }
                    if ((isAudioTrackErr || isAudioDecoderErr) && canRetryAudio && curUrl.isNotBlank()) {
                        if ((profile.preferPcmStereoAudio || forcePcmStereoAudio) && !bypassCustomAudioSink) {
                            bypassCustomAudioSink = true
                        } else {
                            forcePcmStereoAudio = true
                        }
                        val resumeAt = if (currentIsLive) 0L else lastGoodPositionMs.coerceAtLeast(player.currentPosition.coerceAtLeast(0L))
                        val curState = _state.value
                        val targetSession = activeSessionId.get()
                        val targetTitle = currentTitle.ifBlank { curState.title }
                        val targetHeaders = currentHeaders
                        val targetLive = currentIsLive
                        GlobeDiagnostics.log("FALLBACK", "Audio error -> scheduling async rebuild (pcm=$forcePcmStereoAudio bypassSink=$bypassCustomAudioSink)")
                        runCatching { player.stop() }
                        _state.update {
                            it.copy(
                                isBuffering = true,
                                errorMessage = null,
                                failoverStatus = "Switching audio output mode...",
                            )
                        }
                        mainHandler.postDelayed({
                            if (activeSessionId.get() != targetSession) return@postDelayed
                            release()
                            playStreamInternal(
                                title = targetTitle,
                                streamUrl = curUrl,
                                isLive = targetLive,
                                headers = targetHeaders,
                                resumePositionMs = resumeAt,
                                preserveOnlineSubs = curState.onlineSubtitles,
                                activeSourceName = curState.activeSourceName,
                                failoverStatus = "Switching audio output mode...",
                                subtitleStatus = curState.subtitleStatus,
                            )
                        }, 150L)
                        return
                    }

                    // 0b. Video decoder failure (e.g. OMX.MTK.VIDEO.DECODER.AVC failing on non-16-aligned
                    // 850x480 or unsupported H.264/HEVC profiles on Android 8 TVs):
                    // Stop cleanly and schedule async rebuild on mainHandler so MediaCodec finishes native
                    // binder teardown BEFORE the new ExoPlayer initializes OMX.google software decoder!
                    if (isVideoDecoderErr && !preferSoftwareVideoDecoder && curUrl.isNotBlank()) {
                        preferSoftwareVideoDecoder = true
                        val resumeAt = if (currentIsLive) 0L else lastGoodPositionMs.coerceAtLeast(player.currentPosition.coerceAtLeast(0L))
                        val curState = _state.value
                        val targetSession = activeSessionId.get()
                        val targetTitle = currentTitle.ifBlank { curState.title }
                        val targetHeaders = currentHeaders
                        val targetLive = currentIsLive
                        GlobeDiagnostics.log("FALLBACK", "Hardware video decoder failed -> scheduling async rebuild with software decoder (OMX.google)")
                        runCatching { player.stop() }
                        _state.update {
                            it.copy(
                                isBuffering = true,
                                errorMessage = null,
                                failoverStatus = "Switching to software video decoder...",
                            )
                        }
                        mainHandler.postDelayed({
                            if (activeSessionId.get() != targetSession) return@postDelayed
                            release()
                            playStreamInternal(
                                title = targetTitle,
                                streamUrl = curUrl,
                                isLive = targetLive,
                                headers = targetHeaders,
                                resumePositionMs = resumeAt,
                                preserveOnlineSubs = curState.onlineSubtitles,
                                activeSourceName = curState.activeSourceName,
                                failoverStatus = "Switching to software video decoder...",
                                subtitleStatus = curState.subtitleStatus,
                            )
                        }, 150L)
                        return
                    }

                    // 0c. If software decoder also exceeded capabilities on multi-variant HLS/DASH, step down resolution
                    if (isVideoDecoderErr && curUrl.isNotBlank()) {
                        val fallbackHeight = PlaybackDeviceProfile.nextFallbackMaxVideoHeight(selectedMaxVideoHeight)
                        if (fallbackHeight != null && _state.value.videoQualities.isNotEmpty()) {
                            selectedMaxVideoHeight = fallbackHeight
                            val resumeAt = if (currentIsLive) 0L else lastGoodPositionMs.coerceAtLeast(player.currentPosition.coerceAtLeast(0L))
                            player.trackSelectionParameters = player.trackSelectionParameters
                                .buildUpon()
                                .setMaxVideoSize(Int.MAX_VALUE, fallbackHeight)
                                .build()
                            _state.update {
                                it.copy(
                                    isBuffering = true,
                                    errorMessage = null,
                                    selectedMaxVideoHeight = fallbackHeight,
                                    failoverStatus = "Decoder fallback — retrying at ${fallbackHeight}p...",
                                )
                            }
                            if (!currentIsLive && resumeAt > 0L) {
                                player.seekTo(resumeAt)
                            }
                            player.prepare()
                            player.playWhenReady = true
                            return
                        }
                    }

                    // 1. Silent self-recovery on transient network/seek hiccups (up to 2 attempts) BEFORE showing error
                    if (!isUnplayableFormat && !isVideoDecoderErr && !isAudioTrackErr && !isAudioDecoderErr && curUrl.isNotBlank() && retryCountForCurrentSource < 2) {
                        retryCountForCurrentSource++
                        val resumeAt = if (currentIsLive) 0L else lastGoodPositionMs.coerceAtLeast(player.currentPosition.coerceAtLeast(0L))
                        _state.update {
                            it.copy(
                                isBuffering = true,
                                errorMessage = null,
                                failoverStatus = "Reconnecting stream (attempt $retryCountForCurrentSource/2)...",
                            )
                        }
                        if (!currentIsLive && resumeAt > 0L) {
                            player.seekTo(resumeAt)
                        }
                        player.prepare()
                        player.playWhenReady = true
                        return
                    }

                    // 2. Seamless Auto-Failover: try the next verified stream candidate automatically
                    if (currentCandidateIndex + 1 < fallbackCandidates.size) {
                        currentCandidateIndex++
                        retryCountForCurrentSource = 0
                        val next = fallbackCandidates[currentCandidateIndex]
                        val stepLabel = "Source failed — trying ${next.sourceName} (${currentCandidateIndex + 1}/${fallbackCandidates.size})..."
                        playStreamInternal(
                            title = currentTitle,
                            streamUrl = next.streamUrl,
                            isLive = currentIsLive,
                            headers = next.headers,
                            resumePositionMs = if (currentIsLive) 0L else lastGoodPositionMs,
                            preserveOnlineSubs = _state.value.onlineSubtitles,
                            activeSourceName = next.sourceName,
                            failoverStatus = stepLabel,
                        )
                        return
                    }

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
                            playWhenReady = false,
                            failoverStatus = null,
                            errorMessage = detail,
                        )
                    }
                }
            },
        )
        exoPlayer = player
        playerGenerationCounter++
        _state.update { it.copy(playerGeneration = playerGenerationCounter) }
        return player
    }

    fun applySubtitleSettings(autoEnable: Boolean, preferredLanguage: String) {
        autoEnableSubs = autoEnable
        preferredSubLanguage = preferredLanguage
        val player = getOrCreatePlayer()
        val langCodes = preferredLanguageCodes(preferredLanguage)
        val builder = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !autoEnable)
        if (autoEnable && langCodes.isNotEmpty()) {
            builder.setPreferredTextLanguages(*langCodes.toTypedArray())
            builder.setSelectUndeterminedTextLanguage(true)
        }
        player.trackSelectionParameters = builder.build()
    }

    fun preferredLanguageCodes(preferredLanguage: String): List<String> {
        return when (preferredLanguage.lowercase(Locale.US)) {
            "arabic", "العربية", "ar", "ara" -> listOf("ar", "ara", "arb")
            "english", "en", "eng" -> listOf("en", "eng")
            "french", "fr", "fre", "fra" -> listOf("fr", "fre", "fra")
            else -> {
                val sys = Locale.getDefault().language.lowercase(Locale.US)
                when (sys) {
                    "ar" -> listOf("ar", "ara", "arb")
                    "fr" -> listOf("fr", "fre", "fra")
                    else -> listOf("en", "eng")
                }
            }
        }
    }

    suspend fun fetchOnlineSubtitles(
        imdbId: String,
        isSeries: Boolean,
        season: Int?,
        episode: Int?,
        preferredLanguage: String,
    ): List<OnlineSubtitle> = withContext(Dispatchers.IO) {
        if (!imdbId.startsWith("tt")) return@withContext emptyList()
        val prefCodes = preferredLanguageCodes(preferredLanguage).toSet()
        val streamHint = "${_state.value.activeSourceName.orEmpty()} ${_state.value.streamUrl}"

        // 1. Primary Open-Source provider: Stremio OpenSubtitles v3 addon
        val primaryEndpoint = if (isSeries && season != null && episode != null) {
            "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:$season:$episode.json"
        } else {
            "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
        }
        val primaryParsed = fetchStremioSubtitleAddon(
            endpoint = primaryEndpoint,
            prefCodes = prefCodes,
            streamHint = streamHint,
            sourcePrefix = "OpenSubtitles",
        )

        // 2. Secondary Open-Source mirror: Stremio OpenSubtitles v1 addon (different backend/cache from v3)
        val hasPreferredInPrimary = primaryParsed.any { it.matchesPreferredLang }
        val v1MirrorParsed = if (primaryParsed.isEmpty() || !hasPreferredInPrimary) {
            val v1Endpoint = if (isSeries && season != null && episode != null) {
                "https://opensubtitles.strem.io/stremio/v1/subtitles/series/$imdbId:$season:$episode.json"
            } else {
                "https://opensubtitles.strem.io/stremio/v1/subtitles/movie/$imdbId.json"
            }
            fetchStremioSubtitleAddon(
                endpoint = v1Endpoint,
                prefCodes = prefCodes,
                streamHint = streamHint,
                sourcePrefix = "OpenSubtitles v1",
            )
        } else {
            emptyList()
        }

        // 3. Tertiary Fallback: OpenSubtitles Open REST API (if both Stremio mirrors lack preferred-lang match)
        val hasPreferredSoFar = hasPreferredInPrimary || v1MirrorParsed.any { it.matchesPreferredLang }
        val fallbackParsed = if ((primaryParsed.isEmpty() && v1MirrorParsed.isEmpty()) || !hasPreferredSoFar) {
            fetchOpenSubtitlesRestFallback(
                imdbId = imdbId,
                isSeries = isSeries,
                season = season,
                episode = episode,
                prefCodes = prefCodes,
                streamHint = streamHint,
            )
        } else {
            emptyList()
        }

        val combined = (primaryParsed + v1MirrorParsed + fallbackParsed).distinctBy { it.url }
        val preferred = combined
            .filter { it.matchesPreferredLang }
            .sortedByDescending { it.syncScore }
            .take(8)
        val others = combined.filterNot { it.matchesPreferredLang }
            .sortedWith(compareBy<OnlineSubtitle> { if (it.lang.startsWith("en")) 0 else 1 }.thenByDescending { it.syncScore })
            .take(6)
        (preferred + others).distinctBy { it.url }
    }

    private fun fetchStremioSubtitleAddon(
        endpoint: String,
        prefCodes: Set<String>,
        streamHint: String,
        sourcePrefix: String,
    ): List<OnlineSubtitle> {
        val req = Request.Builder()
            .url(endpoint)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
            .header("Accept", "application/json")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                parseStremioSubtitlesJson(body, prefCodes, streamHint, sourcePrefix)
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchOpenSubtitlesRestFallback(
        imdbId: String,
        isSeries: Boolean,
        season: Int?,
        episode: Int?,
        prefCodes: Set<String>,
        streamHint: String,
    ): List<OnlineSubtitle> {
        val numericImdb = imdbId.removePrefix("tt").trimStart('0').ifBlank { imdbId.removePrefix("tt") }
        if (numericImdb.isBlank() || !numericImdb.all(Char::isDigit)) return emptyList()
        val iso3 = when {
            prefCodes.any { it.startsWith("ar") } -> "ara"
            prefCodes.any { it.startsWith("fr") } -> "fre"
            else -> "eng"
        }
        val path = buildString {
            append("https://rest.opensubtitles.org/search")
            if (isSeries && season != null && episode != null) {
                append("/episode-").append(episode)
            }
            append("/imdbid-").append(numericImdb)
            if (isSeries && season != null && episode != null) {
                append("/season-").append(season)
            }
            append("/sublanguageid-").append(iso3)
        }
        val req = Request.Builder()
            .url(path)
            .header("User-Agent", "TemporaryUserAgent")
            .header("Accept", "application/json")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                parseOpenSubtitlesRestJson(body, prefCodes, streamHint)
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Downloads top preferred-language subtitle candidates in parallel, decodes UTF-8/Windows-1256,
     * scores their actual SRT/VTT duration alignment against [videoDurationMs], and returns
     * the re-ranked list + the best-synced subtitle's decoded text ready for instant local playback.
     */
    suspend fun rankOnlineSubtitlesBySync(
        subs: List<OnlineSubtitle>,
        videoDurationMs: Long,
    ): Pair<List<OnlineSubtitle>, Pair<OnlineSubtitle, String>?> = coroutineScope {
        val preferred = subs.filter { it.matchesPreferredLang }
        if (preferred.isEmpty()) return@coroutineScope subs to null

        val topCandidates = preferred.take(if (deviceProfile.isTv || deviceProfile.isLowRamDevice) 3 else 6)
        val evaluated = topCandidates.map { sub ->
            async(Dispatchers.IO) {
                val rawText = downloadSubtitleUtf8(sub.url)
                if (rawText.isNullOrBlank()) {
                    Triple(sub.copy(syncScore = sub.syncScore - 60, syncBadge = "Unavailable"), null as String?, -100)
                } else {
                    val timing = SubtitleSyncEngine.inspectTiming(rawText)
                    if (timing == null || timing.cueCount < 5) {
                        Triple(sub.copy(syncScore = sub.syncScore - 55, syncBadge = "Empty/invalid"), null as String?, -90)
                    } else {
                        val (durScore, durNote) = SubtitleSyncEngine.scoreDurationAlignment(timing, videoDurationMs)
                        val total = sub.syncScore + durScore
                        val updated = sub.copy(
                            syncScore = total,
                            syncBadge = durNote,
                        )
                        Triple(updated, rawText, total)
                    }
                }
            }
        }.awaitAll().sortedByDescending { it.third }

        val evaluatedByUrl = evaluated.associateBy { it.first.url }
        val reordered = buildList {
            evaluated.forEach { add(it.first) }
            subs.forEach { if (it.url !in evaluatedByUrl) add(it) }
        }
        val bestTriple = evaluated.firstOrNull { it.second != null }
        val bestPair = bestTriple?.let { it.first to it.second!! }
        reordered to bestPair
    }

    private fun downloadSubtitleUtf8(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
            .header("Accept", "text/plain, text/vtt, application/x-subrip, */*")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val contentLen = resp.body?.contentLength() ?: -1L
                if (contentLen > 2L * 1024L * 1024L) return null
                val rawBytes = resp.body?.bytes() ?: return null
                if (rawBytes.size > 2 * 1024 * 1024) return null
                val bytes = decompressIfGzip(rawBytes)
                SubtitleSyncEngine.decodeToUtf8(bytes)
            }
        }.getOrNull()
    }

    private fun writeLocalSubtitleFile(rawUtf8Text: String, isVtt: Boolean, offsetMs: Long): Uri? {
        return runCatching {
            val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
            // Prune older cached subtitle files so we always write a fresh unique URI without leaking storage
            dir.listFiles()?.forEach { old ->
                if (old.name.startsWith("active_sub_")) runCatching { old.delete() }
            }
            val ext = if (isVtt) "vtt" else "srt"
            val file = File(dir, "active_sub_${System.nanoTime()}_${offsetMs}.$ext")
            // Normalize BOM/line-endings and strip ASS/SSA override tags & HTML wrappers without Regex (Android 8 safe)
            val cleaned = SubtitleSyncEngine.stripAssAndHtmlTags(
                rawUtf8Text
                    .trimStart('\uFEFF')
                    .replace("\r\n", "\n")
                    .replace("\r", "\n"),
            )
            val content = SubtitleSyncEngine.shiftTimestamps(cleaned, offsetMs)
            file.writeText(content, StandardCharsets.UTF_8)
            Uri.fromFile(file)
        }.getOrNull()
    }

    fun setOnlineSubtitles(subs: List<OnlineSubtitle>, status: String? = null) {
        _state.update { it.copy(onlineSubtitles = subs, subtitleStatus = status) }
    }

    fun setCastSubtitleState(subtitleUrl: String?, subtitleLabel: String?, status: String? = null) {
        _state.update {
            it.copy(
                externalSubtitleUrl = subtitleUrl,
                externalSubtitleLabel = subtitleLabel,
                subtitleStatus = status ?: it.subtitleStatus,
            )
        }
    }

    suspend fun selectOnlineSubtitleSmart(sub: OnlineSubtitle, preloadedUtf8Text: String? = null) {
        val cur = _state.value
        if (cur.streamUrl.isBlank()) return
        userManuallyDisabledSubs = false
        val rawText = preloadedUtf8Text ?: withContext(Dispatchers.IO) { downloadSubtitleUtf8(sub.url) }
        if (rawText.isNullOrBlank()) {
            _state.update { it.copy(subtitleStatus = "Failed to download subtitle — try another") }
            return
        }
        val cues = withContext(Dispatchers.Default) { SubtitleSyncEngine.parseCues(rawText) }
        if (cues.isEmpty()) {
            _state.update { it.copy(subtitleStatus = "Subtitle file is empty/unsupported — try another") }
            return
        }
        val isVtt = rawText.trimStart().startsWith("WEBVTT", ignoreCase = true) ||
            sub.url.lowercase(Locale.US).endsWith(".vtt")
        activeRawSubtitleText = rawText
        activeSubtitleIsVtt = isVtt
        activeSubtitleCues = cues
        activeSubtitleOffsetMs = 0L
        activeOnlineSubtitleIndex = cur.onlineSubtitles.indexOfFirst { it.url == sub.url }

        // Also cache locally for Chromecast / Globe TV Cast handoff
        val localUri = withContext(Dispatchers.IO) { writeLocalSubtitleFile(rawText, isVtt, 0L) }
        val badgeText = sub.syncBadge?.let { " • $it" }.orEmpty()
        runCatching { android.util.Log.i("GlobeSub", "APPLY_CUES sub='${sub.label}' cues=${cues.size} isVtt=$isVtt") }
        withContext(Dispatchers.Main) {
            // Disable embedded ExoPlayer text track so it never overlaps with our instant cue overlay
            exoPlayer?.let { p ->
                p.trackSelectionParameters = p.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            val pos = currentPositionMs()
            val cueNow = SubtitleSyncEngine.findActiveText(cues, pos)
            _state.update {
                it.copy(
                    externalSubtitleUrl = localUri?.toString() ?: sub.url,
                    externalSubtitleLabel = sub.label,
                    subtitleStatus = "✓ ${sub.label}$badgeText (${cues.size} lines)",
                    subtitleOffsetMs = 0L,
                    activeCueText = cueNow,
                )
            }
        }
    }

    suspend fun loadExternalSubtitleSmart(uri: Uri, label: String): Boolean {
        val rawText = withContext(Dispatchers.IO) {
            val rawStr = uri.toString()
            when {
                rawStr.startsWith("http://", ignoreCase = true) || rawStr.startsWith("https://", ignoreCase = true) -> {
                    downloadSubtitleUtf8(rawStr)
                }
                rawStr.startsWith("content://", ignoreCase = true) -> {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?.let { SubtitleSyncEngine.decodeToUtf8(decompressIfGzip(it)) }
                    }.getOrNull()
                }
                rawStr.startsWith("file://", ignoreCase = true) -> {
                    runCatching {
                        val path = uri.path ?: return@runCatching null
                        File(path).takeIf { it.exists() }?.readBytes()
                            ?.let { SubtitleSyncEngine.decodeToUtf8(decompressIfGzip(it)) }
                    }.getOrNull()
                }
                else -> null
            }
        }
        if (rawText.isNullOrBlank()) return false
        val cues = withContext(Dispatchers.Default) { SubtitleSyncEngine.parseCues(rawText) }
        if (cues.isEmpty()) return false
        val isVtt = rawText.trimStart().startsWith("WEBVTT", ignoreCase = true) ||
            uri.toString().substringBefore("?").lowercase(Locale.US).endsWith(".vtt")
        userManuallyDisabledSubs = false
        activeRawSubtitleText = rawText
        activeSubtitleIsVtt = isVtt
        activeSubtitleCues = cues
        activeSubtitleOffsetMs = 0L
        val localUri = withContext(Dispatchers.IO) { writeLocalSubtitleFile(rawText, isVtt, 0L) } ?: uri
        withContext(Dispatchers.Main) {
            exoPlayer?.let { p ->
                p.trackSelectionParameters = p.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            val pos = currentPositionMs()
            val cueNow = SubtitleSyncEngine.findActiveText(cues, pos)
            _state.update {
                it.copy(
                    externalSubtitleUrl = localUri.toString(),
                    externalSubtitleLabel = label,
                    subtitleStatus = "✓ $label (${cues.size} lines)",
                    subtitleOffsetMs = 0L,
                    activeCueText = cueNow,
                )
            }
        }
        return true
    }

    /**
     * Shifts the currently active subtitle earlier (negative ms) or later (positive ms)
     * instantaneously in memory — zero video reload or rebuffering.
     */
    suspend fun adjustSubtitleOffset(deltaMs: Long) {
        val cues = activeSubtitleCues
        if (cues.isEmpty()) {
            _state.update { it.copy(subtitleStatus = "Sync offset works on online/external subtitles") }
            return
        }
        val newOffset = (activeSubtitleOffsetMs + deltaMs).coerceIn(-60_000L, 60_000L)
        activeSubtitleOffsetMs = newOffset
        val offsetSec = String.format(Locale.US, "%+.1fs", newOffset / 1000.0)
        withContext(Dispatchers.Main) {
            val pos = currentPositionMs()
            val cueNow = SubtitleSyncEngine.findActiveText(cues, pos - newOffset)
            _state.update {
                it.copy(
                    subtitleOffsetMs = newOffset,
                    subtitleStatus = "Subtitle sync: $offsetSec",
                    activeCueText = cueNow,
                )
            }
        }
    }

    suspend fun resetSubtitleOffset() {
        if (activeSubtitleOffsetMs == 0L) return
        adjustSubtitleOffset(-activeSubtitleOffsetMs)
    }

    suspend fun tryNextOnlineSubtitle() {
        val subs = _state.value.onlineSubtitles
        val preferred = subs.filter { it.matchesPreferredLang }.ifEmpty { subs }
        if (preferred.isEmpty()) return
        val currentIdx = preferred.indexOfFirst { it.label == _state.value.externalSubtitleLabel }
        val next = preferred[(currentIdx + 1) % preferred.size]
        selectOnlineSubtitleSmart(next)
    }

    /**
     * Switches immediately to another candidate source in the active failover queue
     * while preserving current playback position and any attached external/online subtitles.
     */
    fun switchSource(index: Int) {
        if (index !in fallbackCandidates.indices) return
        val cur = _state.value
        if (index == currentCandidateIndex && cur.errorMessage == null) return
        val target = fallbackCandidates[index]
        val resumeAt = if (currentIsLive) {
            0L
        } else {
            maxOf(currentPositionMs(), lastGoodPositionMs)
        }
        currentCandidateIndex = index
        val existingSubUri = cur.externalSubtitleUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        playStreamInternal(
            title = currentTitle.ifBlank { cur.title },
            streamUrl = target.streamUrl,
            isLive = currentIsLive,
            headers = target.headers,
            resumePositionMs = resumeAt,
            subtitleUri = existingSubUri,
            subtitleLabel = cur.externalSubtitleLabel,
            preserveOnlineSubs = cur.onlineSubtitles,
            activeSourceName = target.sourceName,
            failoverStatus = "Switching to ${target.sourceName} (${index + 1}/${fallbackCandidates.size})...",
            subtitleStatus = cur.subtitleStatus,
        )
    }

    fun selectVideoQuality(maxHeight: Int?) {
        selectedMaxVideoHeight = maxHeight
        val p = exoPlayer ?: return
        val builder = p.trackSelectionParameters.buildUpon()
        if (maxHeight == null) {
            builder.clearVideoSizeConstraints()
        } else {
            builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
        }
        p.trackSelectionParameters = builder.build()
        _state.update { cur ->
            cur.copy(
                selectedMaxVideoHeight = maxHeight,
                videoQualities = cur.videoQualities.map { opt ->
                    opt.copy(isSelected = opt.maxHeight == maxHeight)
                },
            )
        }
    }

    fun playCandidateQueue(
        title: String,
        candidates: List<StreamCandidate>,
        startIndex: Int = 0,
        isLive: Boolean = false,
    ) {
        if (candidates.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, candidates.lastIndex)
        if (preferSoftwareVideoDecoder) {
            preferSoftwareVideoDecoder = false
            release()
        }
        fallbackCandidates = candidates
        currentCandidateIndex = safeIdx
        currentTitle = title
        currentIsLive = isLive
        activeRawSubtitleText = null
        activeSubtitleCues = emptyList()
        activeSubtitleOffsetMs = 0L
        userManuallyDisabledSubs = false
        val first = candidates[safeIdx]
        playStreamInternal(
            title = title,
            streamUrl = first.streamUrl,
            isLive = isLive,
            headers = first.headers,
            resumePositionMs = 0L,
            activeSourceName = first.sourceName,
            failoverStatus = null,
        )
    }

    fun playStream(
        title: String,
        streamUrl: String,
        isLive: Boolean,
        headers: Map<String, String> = emptyMap(),
        resumePositionMs: Long = 0L,
        subtitleUri: Uri? = null,
        subtitleLabel: String? = null,
        preserveOnlineSubs: List<OnlineSubtitle> = emptyList(),
        subtitleStatus: String? = null,
    ) {
        if (subtitleUri == null) {
            if (preferSoftwareVideoDecoder) {
                preferSoftwareVideoDecoder = false
                release()
            }
            fallbackCandidates = emptyList()
            currentCandidateIndex = 0
            activeRawSubtitleText = null
            activeSubtitleCues = emptyList()
            activeSubtitleOffsetMs = 0L
            userManuallyDisabledSubs = false
        }
        currentTitle = title
        currentIsLive = isLive
        playStreamInternal(
            title = title,
            streamUrl = streamUrl,
            isLive = isLive,
            headers = headers,
            resumePositionMs = resumePositionMs,
            subtitleUri = subtitleUri,
            subtitleLabel = subtitleLabel,
            preserveOnlineSubs = preserveOnlineSubs,
            activeSourceName = _state.value.activeSourceName,
            failoverStatus = null,
            subtitleStatus = subtitleStatus,
        )
    }

    private fun playStreamInternal(
        title: String,
        streamUrl: String,
        isLive: Boolean,
        headers: Map<String, String> = emptyMap(),
        resumePositionMs: Long = 0L,
        subtitleUri: Uri? = null,
        subtitleLabel: String? = null,
        preserveOnlineSubs: List<OnlineSubtitle> = emptyList(),
        activeSourceName: String? = null,
        failoverStatus: String? = null,
        subtitleStatus: String? = null,
    ) {
        val player = getOrCreatePlayer()
        GlobeDiagnostics.log("PLAY", "url=${streamUrl.take(120)} live=$isLive hdrs=${headers.keys.joinToString(",")} resume=$resumePositionMs")
        currentHeaders = headers
        autoSelectedTrackForCurrentMedia = false
        selectedMaxVideoHeight = null
        // Release previous decoder cleanly before switching channels
        player.stop()
        player.clearMediaItems()
        player.volume = 1.0f
        val langCodes = preferredLanguageCodes(preferredSubLanguage)
        val trackParams = player.trackSelectionParameters
            .buildUpon()
            .clearVideoSizeConstraints()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !(autoEnableSubs || subtitleUri != null))
        if (langCodes.isNotEmpty()) {
            trackParams.setPreferredTextLanguages(*langCodes.toTypedArray())
            trackParams.setSelectUndeterminedTextLanguage(true)
        }
        player.trackSelectionParameters = trackParams.build()

        val httpDsFactory = OkHttpDataSource.Factory(streamHttpClient).apply {
            val sanitized = sanitizePlaybackHeaders(headers)
            val hasCustomUa = sanitized.keys.any { it.equals("User-Agent", ignoreCase = true) }
            val merged = buildMap {
                if (!hasCustomUa) {
                    put("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                }
                putAll(sanitized)
            }
            setDefaultRequestProperties(merged)
        }
        // Wrap OkHttpDataSource in DefaultDataSource so file:// (auto-synced cached subtitles)
        // and content:// (user-picked .srt/.vtt files) load seamlessly alongside http(s):// video streams!
        val dsFactory = DefaultDataSource.Factory(context, httpDsFactory)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
        val mediaItemBuilder = ExoMediaItem.Builder().setUri(streamUrl)
        if (subtitleUri != null && activeSubtitleCues.isEmpty()) {
            // Only attach via ExoPlayer SubtitleConfiguration if in-memory cue overlay isn't already handling it
            val uriPath = subtitleUri.path?.substringBefore("?").orEmpty()
            val mimeType = inferSubtitleMimeType(uriPath, subtitleLabel)
            val subLang = preferredLanguageCodes(preferredSubLanguage).firstOrNull() ?: "ar"
            val subConfig = ExoMediaItem.SubtitleConfiguration.Builder(subtitleUri)
                .setMimeType(mimeType)
                .setLanguage(subLang)
                .setLabel(subtitleLabel ?: "External Subtitle")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
                .build()
            mediaItemBuilder.setSubtitleConfigurations(listOf(subConfig))
        }
        val mediaSource = runCatching {
            DefaultMediaSourceFactory(dsFactory, extractorsFactory)
                .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(2))
                .createMediaSource(mediaItemBuilder.build())
        }.getOrElse { err ->
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    playWhenReady = false,
                    failoverStatus = null,
                    errorMessage = "Unsupported stream URL: ${err.localizedMessage ?: err::class.simpleName}",
                )
            }
            return
        }

        retryCountForCurrentSource = 0
        bufferingStallStartMs = SystemClock.elapsedRealtime()
        lastStallCheckPositionMs = resumePositionMs.coerceAtLeast(0L)
        pendingSeekTargetMs = null
        lastGoodPositionMs = resumePositionMs.coerceAtLeast(0L)
        _state.value = PlaybackUiState(
            title = title,
            streamUrl = streamUrl,
            isLive = isLive,
            playWhenReady = true,
            isBuffering = true,
            positionMs = resumePositionMs.coerceAtLeast(0L),
            onlineSubtitles = preserveOnlineSubs,
            externalSubtitleUrl = subtitleUri?.toString(),
            externalSubtitleLabel = subtitleLabel,
            subtitleStatus = subtitleStatus ?: _state.value.subtitleStatus,
            subtitleOffsetMs = activeSubtitleOffsetMs,
            availableSources = fallbackCandidates,
            activeSourceIndex = currentCandidateIndex,
            activeSourceName = activeSourceName,
            failoverStatus = failoverStatus,
            errorMessage = null,
        )
        runCatching {
            player.setMediaSource(mediaSource)
            if (!isLive && resumePositionMs > 0L) {
                player.seekTo(resumePositionMs)
            }
            player.prepare()
            player.playWhenReady = true
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    playWhenReady = false,
                    failoverStatus = null,
                    errorMessage = "Playback init failed: ${err.localizedMessage ?: err::class.simpleName}",
                )
            }
        }
    }

    suspend fun prepareRemoteSubtitleUri(url: String): Uri? {
        val rawText = withContext(Dispatchers.IO) { downloadSubtitleUtf8(url) } ?: return null
        val isVtt = rawText.trimStart().startsWith("WEBVTT", ignoreCase = true) ||
            url.substringBefore("?").lowercase(Locale.US).endsWith(".vtt")
        activeRawSubtitleText = rawText
        activeSubtitleIsVtt = isVtt
        activeSubtitleOffsetMs = 0L
        return withContext(Dispatchers.IO) { writeLocalSubtitleFile(rawText, isVtt, 0L) }
    }

    fun loadExternalSubtitle(uri: Uri, label: String) {
        val cur = _state.value
        if (cur.streamUrl.isBlank()) return
        userManuallyDisabledSubs = false
        val resumeAt = currentPositionMs()
        playStream(
            title = cur.title,
            streamUrl = cur.streamUrl,
            isLive = cur.isLive,
            headers = currentHeaders,
            resumePositionMs = resumeAt,
            subtitleUri = uri,
            subtitleLabel = label,
            preserveOnlineSubs = cur.onlineSubtitles,
        )
    }

    private fun inferSubtitleMimeType(uriPath: String, label: String? = null): String {
        val candidates = listOf(uriPath, label.orEmpty())
            .map { it.substringBefore("?").substringBefore("#").trim().lowercase() }
            .filter { it.isNotBlank() }
        for (c in candidates) {
            when {
                c.endsWith(".vtt") || c.contains(".vtt ") -> return MimeTypes.TEXT_VTT
                c.endsWith(".ass") || c.endsWith(".ssa") -> return MimeTypes.TEXT_SSA
                c.endsWith(".ttml") || c.endsWith(".xml") -> return MimeTypes.APPLICATION_TTML
                c.endsWith(".srt") -> return MimeTypes.APPLICATION_SUBRIP
            }
        }
        return MimeTypes.APPLICATION_SUBRIP
    }

    fun togglePlayPause() {
        val p = exoPlayer ?: return
        if (p.playbackState == Player.STATE_IDLE && _state.value.streamUrl.isNotBlank()) {
            val resumeAt = _state.value.positionMs
            retryCountForCurrentSource = 0
            _state.update { it.copy(errorMessage = null, isBuffering = true, playWhenReady = true) }
            p.prepare()
            if (resumeAt > 0L) p.seekTo(resumeAt)
            p.playWhenReady = true
            return
        }
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0L)
            p.playWhenReady = true
            _state.update { it.copy(playWhenReady = true, positionMs = 0L, errorMessage = null) }
            return
        }
        if (p.playWhenReady || p.isPlaying) {
            p.pause()
            _state.update { it.copy(isPlaying = false, playWhenReady = false) }
        } else {
            p.play()
            _state.update { it.copy(playWhenReady = true, errorMessage = null) }
        }
    }

    fun seekBy(deltaMs: Long) {
        val p = exoPlayer ?: return
        val dur = p.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val now = SystemClock.elapsedRealtime()
        // Accumulate rapid +10s / -10s taps cleanly instead of snapping back to the old position
        val basePos = if (pendingSeekTargetMs != null && now < pendingSeekUntilMs) {
            pendingSeekTargetMs!!
        } else {
            p.currentPosition.coerceAtLeast(0L)
        }
        val raw = (basePos + deltaMs).coerceAtLeast(0L)
        val target = if (dur > 0L) raw.coerceAtMost(dur) else raw
        seekTo(target)
    }

    fun seekTo(positionMs: Long) {
        val p = exoPlayer ?: return
        val dur = p.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        if (p.playbackState == Player.STATE_IDLE && _state.value.streamUrl.isNotBlank()) {
            p.prepare()
            p.playWhenReady = true
        }
        pendingSeekTargetMs = clamped
        pendingSeekUntilMs = SystemClock.elapsedRealtime() + 1_500L
        lastGoodPositionMs = clamped
        p.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped, errorMessage = null) }
    }

    fun selectTrack(option: TrackOption) {
        val p = exoPlayer ?: return
        val group = p.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        if (group.type == C.TRACK_TYPE_TEXT) {
            userManuallyDisabledSubs = false
            activeSubtitleCues = emptyList()
            activeRawSubtitleText = null
            activeSubtitleOffsetMs = 0L
            _state.update {
                it.copy(
                    externalSubtitleUrl = null,
                    externalSubtitleLabel = null,
                    activeCueText = null,
                    subtitleOffsetMs = 0L,
                )
            }
        }
        val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
        p.trackSelectionParameters = p.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(override)
            .build()
    }

    fun disableSubtitles() {
        userManuallyDisabledSubs = true
        activeSubtitleCues = emptyList()
        activeRawSubtitleText = null
        activeSubtitleOffsetMs = 0L
        _state.update {
            it.copy(
                externalSubtitleUrl = null,
                externalSubtitleLabel = null,
                activeCueText = null,
                subtitleOffsetMs = 0L,
                subtitleStatus = "Subtitles off",
            )
        }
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
        val now = SystemClock.elapsedRealtime()
        val pendingTarget = pendingSeekTargetMs
        val livePos = p.currentPosition.coerceAtLeast(0L)
        val effectivePos = if (pendingTarget != null && now < pendingSeekUntilMs) {
            // Avoid snapping slider thumb backward while ExoPlayer is seeking to the new byte range
            pendingTarget
        } else {
            pendingSeekTargetMs = null
            if (livePos > 0L) lastGoodPositionMs = livePos
            livePos
        }
        val cues = activeSubtitleCues
        val cueText = if (cues.isNotEmpty() && !userManuallyDisabledSubs) {
            SubtitleSyncEngine.findActiveText(cues, effectivePos - activeSubtitleOffsetMs)
        } else {
            null
        }
        _state.update {
            it.copy(
                positionMs = effectivePos,
                durationMs = p.duration.coerceAtLeast(0L),
                isPlaying = p.isPlaying,
                playWhenReady = p.playWhenReady,
                activeCueText = cueText,
            )
        }

        // Active Buffering Stall Watchdog: 30s on initial load (allows slow-start MP4 moov parsing),
        // 15s mid-playback (breaks 3-4 min Wi-Fi/CDN stalls cleanly).
        if (p.playbackState == Player.STATE_BUFFERING && p.playWhenReady && _state.value.streamUrl.isNotBlank()) {
            val stallLimitMs = if (livePos <= 0L && lastGoodPositionMs <= 0L) {
                PlaybackDeviceProfile.INITIAL_BUFFERING_STALL_TIMEOUT_MS
            } else {
                PlaybackDeviceProfile.BUFFERING_STALL_TIMEOUT_MS
            }
            if (bufferingStallStartMs == 0L || livePos != lastStallCheckPositionMs) {
                bufferingStallStartMs = now
                lastStallCheckPositionMs = livePos
            } else if (now - bufferingStallStartMs >= stallLimitMs) {
                bufferingStallStartMs = now
                val curState = _state.value
                val resumeAt = if (currentIsLive) 0L else maxOf(livePos, lastGoodPositionMs)
                GlobeDiagnostics.log("STALL", "Stalled >${stallLimitMs / 1000}s at pos=$resumeAt attempt=$stallRecoveryCount")
                if (stallRecoveryCount < 2) {
                    stallRecoveryCount++
                    playStreamInternal(
                        title = currentTitle.ifBlank { curState.title },
                        streamUrl = curState.streamUrl,
                        isLive = currentIsLive,
                        headers = currentHeaders,
                        resumePositionMs = resumeAt,
                        preserveOnlineSubs = curState.onlineSubtitles,
                        activeSourceName = curState.activeSourceName,
                        failoverStatus = "Stream stalled — reconnecting ($stallRecoveryCount/2)...",
                        subtitleStatus = curState.subtitleStatus,
                    )
                } else if (currentCandidateIndex + 1 < fallbackCandidates.size) {
                    stallRecoveryCount = 0
                    currentCandidateIndex++
                    val next = fallbackCandidates[currentCandidateIndex]
                    playStreamInternal(
                        title = currentTitle.ifBlank { curState.title },
                        streamUrl = next.streamUrl,
                        isLive = currentIsLive,
                        headers = next.headers,
                        resumePositionMs = resumeAt,
                        preserveOnlineSubs = curState.onlineSubtitles,
                        activeSourceName = next.sourceName,
                        failoverStatus = "Stream stalled — trying ${next.sourceName}...",
                        subtitleStatus = curState.subtitleStatus,
                    )
                } else {
                    p.stop()
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            playWhenReady = false,
                            failoverStatus = null,
                            errorMessage = "Stream timed out (server stopped responding). Try another source.",
                        )
                    }
                }
            }
        } else {
            bufferingStallStartMs = 0L
        }
    }

    companion object {
        private val BLOCKED_STREAM_HEADERS = setOf(
            "range",
            "if-range",
            "host",
            "content-length",
            "connection",
            "accept-encoding",
            "sec-fetch-dest",
            "sec-fetch-mode",
            "sec-fetch-site",
        )

        /**
         * Strips range-breaking / hop-by-hop headers (especially `Range: bytes=0-` captured from WebView)
         * so ExoPlayer can freely issue HTTP Range requests when seeking forward/backward or scrubbing!
         */
        fun sanitizePlaybackHeaders(headers: Map<String, String>): Map<String, String> =
            headers.filterKeys { key -> key.trim().lowercase(Locale.US) !in BLOCKED_STREAM_HEADERS }

        /**
         * Builds deduplicated, descending adaptive quality choices (Auto + 4K/1080p/720p/480p...)
         * for HLS/DASH multi-variant streams. Returns empty list when only a single resolution exists.
         */
        fun buildVideoQualityOptions(
            rawHeights: Collection<Int>,
            selectedMaxHeight: Int?,
        ): List<VideoQualityOption> {
            val distinctHeights = rawHeights
                .filter { it >= 144 }
                .distinct()
                .sortedDescending()
            if (distinctHeights.size <= 1) return emptyList()
            val effectiveSelected = selectedMaxHeight?.takeIf { it in distinctHeights }
            val options = mutableListOf(
                VideoQualityOption(
                    maxHeight = null,
                    label = "Auto",
                    isSelected = effectiveSelected == null,
                ),
            )
            distinctHeights.forEach { h ->
                val label = if (h >= 2160) "4K (${h}p)" else "${h}p"
                options.add(
                    VideoQualityOption(
                        maxHeight = h,
                        label = label,
                        isSelected = effectiveSelected == h,
                    ),
                )
            }
            return options
        }

        internal fun decompressIfGzip(bytes: ByteArray): ByteArray {
            if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
                return runCatching {
                    GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
                }.getOrDefault(bytes)
            }
            return bytes
        }

        private val subtitleJson = Json { ignoreUnknownKeys = true }

        internal fun parseStremioSubtitlesJson(
            body: String,
            prefCodes: Set<String>,
            streamHint: String,
            sourcePrefix: String = "OpenSubtitles",
        ): List<OnlineSubtitle> {
            val arr = runCatching { subtitleJson.parseToJsonElement(body).jsonObject["subtitles"]?.jsonArray }.getOrNull()
                ?: return emptyList()
            val parsed = mutableListOf<OnlineSubtitle>()
            arr.forEachIndexed { i, el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEachIndexed
                val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@forEachIndexed
                val lang = obj["lang"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase(Locale.US).orEmpty()
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: i.toString()
                val fileName = obj["subtitleFileName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val matchesPref = lang in prefCodes || prefCodes.any { lang.startsWith(it) }
                val langDisplay = when {
                    lang.startsWith("ar") -> "Arabic"
                    lang.startsWith("en") -> "English"
                    lang.startsWith("fr") -> "French"
                    lang.isNotBlank() -> lang.uppercase(Locale.US)
                    else -> "Sub"
                }
                val shortName = fileName.takeIf { it.isNotBlank() }?.take(34) ?: "$sourcePrefix #${i + 1}"
                val releaseScore = SubtitleSyncEngine.scoreReleaseMatch(
                    fileNameOrLabel = "$fileName $shortName",
                    streamHint = streamHint,
                )
                parsed.add(
                    OnlineSubtitle(
                        id = id,
                        lang = lang,
                        label = "$langDisplay • $shortName",
                        url = url,
                        matchesPreferredLang = matchesPref,
                        syncScore = releaseScore,
                    ),
                )
            }
            return parsed
        }

        internal fun parseOpenSubtitlesRestJson(
            body: String,
            prefCodes: Set<String>,
            streamHint: String,
        ): List<OnlineSubtitle> {
            val arr = runCatching { subtitleJson.parseToJsonElement(body).jsonArray }.getOrNull()
                ?: return emptyList()
            val parsed = mutableListOf<OnlineSubtitle>()
            arr.forEachIndexed { i, el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEachIndexed
                val url = obj["SubDownloadLink"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@forEachIndexed
                val lang = obj["ISO639"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase(Locale.US)
                    ?.takeIf { it.isNotBlank() }
                    ?: obj["SubLanguageID"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase(Locale.US).orEmpty()
                val id = obj["IDSubtitleFile"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "osrest_$i"
                val fileName = obj["SubFileName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val matchesPref = lang in prefCodes || prefCodes.any { lang.startsWith(it) }
                val langDisplay = when {
                    lang.startsWith("ar") -> "Arabic"
                    lang.startsWith("en") -> "English"
                    lang.startsWith("fr") -> "French"
                    lang.isNotBlank() -> lang.uppercase(Locale.US)
                    else -> "Sub"
                }
                val shortName = fileName.takeIf { it.isNotBlank() }?.take(34) ?: "OpenSubtitles Mirror #${i + 1}"
                val releaseScore = SubtitleSyncEngine.scoreReleaseMatch(
                    fileNameOrLabel = "$fileName $shortName",
                    streamHint = streamHint,
                )
                parsed.add(
                    OnlineSubtitle(
                        id = id,
                        lang = lang,
                        label = "$langDisplay • $shortName [OS-REST]",
                        url = url,
                        matchesPreferredLang = matchesPref,
                        syncScore = releaseScore,
                    ),
                )
            }
            return parsed
        }
    }

    fun currentPositionMs(): Long = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun stopIfOwner(sessionId: Long) {
        if (!isActiveSession(sessionId)) return
        stop()
    }

    fun stop() {
        fallbackCandidates = emptyList()
        currentCandidateIndex = 0
        activeSubtitleCues = emptyList()
        activeRawSubtitleText = null
        activeSubtitleOffsetMs = 0L
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        _state.update { it.copy(isPlaying = false, isBuffering = false, failoverStatus = null, activeCueText = null) }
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
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val profile = PlaybackDeviceProfile.detect(context)
        val constrained = profile.isTv || profile.isLowRamDevice
        val maxThreads = if (constrained) 10 else 24
        val executor = java.util.concurrent.ThreadPoolExecutor(
            maxThreads,
            maxThreads,
            30L,
            TimeUnit.SECONDS,
            java.util.concurrent.LinkedBlockingQueue(),
        ) { runnable ->
            Thread(runnable, "globe-http").apply { isDaemon = true }
        }.apply {
            allowCoreThreadTimeOut(true)
        }
        val dispatcher = okhttp3.Dispatcher(executor).apply {
            maxRequests = if (constrained) 14 else 48
            maxRequestsPerHost = if (constrained) 4 else 8
        }
        val pool = okhttp3.ConnectionPool(
            if (constrained) 5 else 12,
            90L,
            TimeUnit.SECONDS,
        )
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(pool)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
