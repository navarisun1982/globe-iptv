package com.globeiptv.core.player

import android.content.Context
import android.net.Uri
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
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.extractor.DefaultExtractorsFactory
import com.globeiptv.core.model.StreamCandidate
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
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

data class OnlineSubtitle(
    val id: String,
    val lang: String,
    val label: String,
    val url: String,
    val matchesPreferredLang: Boolean = false,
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
    val onlineSubtitles: List<OnlineSubtitle> = emptyList(),
    val externalSubtitleUrl: String? = null,
    val externalSubtitleLabel: String? = null,
    val subtitleStatus: String? = null,
    val activeSourceName: String? = null,
    val failoverStatus: String? = null,
    val errorMessage: String? = null,
)

/**
 * Lightweight handoff buffer so Detail screens can pass the full ordered list of verified
 * StreamCandidates (including per-source HTTP headers) to PlayerViewModel for automatic failover.
 */
object StreamFailoverQueue {
    @Volatile
    private var candidates: List<StreamCandidate> = emptyList()

    @Volatile
    private var startIndex: Int = 0

    @Synchronized
    fun prepare(list: List<StreamCandidate>, selectedIndex: Int = 0) {
        candidates = list
        startIndex = selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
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
    private var currentHeaders: Map<String, String> = emptyMap()
    private var autoEnableSubs: Boolean = true
    private var preferredSubLanguage: String = "Arabic"
    private var fallbackCandidates: List<StreamCandidate> = emptyList()
    private var currentCandidateIndex: Int = 0
    private var currentTitle: String = ""
    private var currentIsLive: Boolean = false

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 60_000, 1_500, 3_000)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val renderersFactory = DefaultRenderersFactory(context)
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
            .build()
        player.volume = 1.0f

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
                            failoverStatus = if (playbackState == Player.STATE_READY) null else it.failoverStatus,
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
                    // Seamless Auto-Failover: try the next verified stream candidate automatically
                    if (currentCandidateIndex + 1 < fallbackCandidates.size) {
                        currentCandidateIndex++
                        val next = fallbackCandidates[currentCandidateIndex]
                        val stepLabel = "Source failed — trying ${next.sourceName} (${currentCandidateIndex + 1}/${fallbackCandidates.size})..."
                        playStreamInternal(
                            title = currentTitle,
                            streamUrl = next.streamUrl,
                            isLive = currentIsLive,
                            headers = next.headers,
                            resumePositionMs = 0L,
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
                            failoverStatus = null,
                            errorMessage = detail,
                        )
                    }
                }
            },
        )
        exoPlayer = player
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
        val endpoint = if (isSeries && season != null && episode != null) {
            "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:$season:$episode.json"
        } else {
            "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
        }
        val req = Request.Builder()
            .url(endpoint)
            .header("User-Agent", "GlobeIPTV/1.3 (Android)")
            .header("Accept", "application/json")
            .get()
            .build()

        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string().orEmpty()
                val arr = JSONObject(body).optJSONArray("subtitles") ?: return@withContext emptyList()
                val prefCodes = preferredLanguageCodes(preferredLanguage).toSet()
                val parsed = mutableListOf<OnlineSubtitle>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url").trim()
                    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) continue
                    val lang = obj.optString("lang").trim().lowercase(Locale.US)
                    val id = obj.optString("id").ifBlank { i.toString() }
                    val fileName = obj.optString("subtitleFileName").trim()
                    val matchesPref = lang in prefCodes || prefCodes.any { lang.startsWith(it) }
                    val langDisplay = when {
                        lang.startsWith("ar") -> "Arabic"
                        lang.startsWith("en") -> "English"
                        lang.startsWith("fr") -> "French"
                        lang.isNotBlank() -> lang.uppercase(Locale.US)
                        else -> "Sub"
                    }
                    val shortName = fileName.takeIf { it.isNotBlank() }?.take(34) ?: "OpenSubtitles #${i + 1}"
                    parsed.add(
                        OnlineSubtitle(
                            id = id,
                            lang = lang,
                            label = "$langDisplay • $shortName",
                            url = url,
                            matchesPreferredLang = matchesPref,
                        ),
                    )
                }
                val preferred = parsed.filter { it.matchesPreferredLang }.take(6)
                val others = parsed.filterNot { it.matchesPreferredLang }
                    .sortedBy { if (it.lang.startsWith("en")) 0 else 1 }
                    .take(6)
                (preferred + others).distinctBy { it.url }
            }
        }.getOrDefault(emptyList())
    }

    fun setOnlineSubtitles(subs: List<OnlineSubtitle>, status: String? = null) {
        _state.update { it.copy(onlineSubtitles = subs, subtitleStatus = status) }
    }

    fun selectOnlineSubtitle(sub: OnlineSubtitle) {
        val cur = _state.value
        if (cur.streamUrl.isBlank()) return
        val resumeAt = currentPositionMs()
        playStream(
            title = cur.title,
            streamUrl = cur.streamUrl,
            isLive = cur.isLive,
            headers = currentHeaders,
            resumePositionMs = resumeAt,
            subtitleUri = Uri.parse(sub.url),
            subtitleLabel = sub.label,
            preserveOnlineSubs = cur.onlineSubtitles,
        )
    }

    fun playCandidateQueue(
        title: String,
        candidates: List<StreamCandidate>,
        startIndex: Int = 0,
        isLive: Boolean = false,
    ) {
        if (candidates.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, candidates.lastIndex)
        fallbackCandidates = candidates
        currentCandidateIndex = safeIdx
        currentTitle = title
        currentIsLive = isLive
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
    ) {
        if (subtitleUri == null) {
            fallbackCandidates = emptyList()
            currentCandidateIndex = 0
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
    ) {
        val player = getOrCreatePlayer()
        currentHeaders = headers
        // Release previous decoder cleanly before switching channels
        player.stop()
        player.clearMediaItems()
        player.volume = 1.0f
        val langCodes = preferredLanguageCodes(preferredSubLanguage)
        val trackParams = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !(autoEnableSubs || subtitleUri != null))
        if (langCodes.isNotEmpty()) {
            trackParams.setPreferredTextLanguages(*langCodes.toTypedArray())
            trackParams.setSelectUndeterminedTextLanguage(true)
        }
        player.trackSelectionParameters = trackParams.build()

        val streamClient = okHttpClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
        val dsFactory = OkHttpDataSource.Factory(streamClient).apply {
            val merged = buildMap {
                put("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) GlobeIPTV/1.3")
                putAll(headers)
            }
            setDefaultRequestProperties(merged)
        }
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        val mediaItemBuilder = ExoMediaItem.Builder().setUri(streamUrl)
        if (subtitleUri != null) {
            val mimeType = inferSubtitleMimeType(subtitleLabel ?: subtitleUri.toString())
            val subLang = preferredLanguageCodes(preferredSubLanguage).firstOrNull() ?: "ar"
            val subConfig = ExoMediaItem.SubtitleConfiguration.Builder(subtitleUri)
                .setMimeType(mimeType)
                .setLanguage(subLang)
                .setLabel(subtitleLabel ?: "External Subtitle")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
                .build()
            mediaItemBuilder.setSubtitleConfigurations(listOf(subConfig))
        }
        val mediaSource = DefaultMediaSourceFactory(dsFactory, extractorsFactory)
            .createMediaSource(mediaItemBuilder.build())

        _state.value = PlaybackUiState(
            title = title,
            streamUrl = streamUrl,
            isLive = isLive,
            isBuffering = true,
            onlineSubtitles = preserveOnlineSubs,
            externalSubtitleUrl = subtitleUri?.toString(),
            externalSubtitleLabel = subtitleLabel,
            activeSourceName = activeSourceName,
            failoverStatus = failoverStatus,
        )
        player.setMediaSource(mediaSource)
        if (!isLive && resumePositionMs > 0L) {
            player.seekTo(resumePositionMs)
        }
        player.prepare()
        player.playWhenReady = true
    }

    fun loadExternalSubtitle(uri: Uri, label: String) {
        val cur = _state.value
        if (cur.streamUrl.isBlank()) return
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

    private fun inferSubtitleMimeType(nameOrUri: String): String {
        val lower = nameOrUri.lowercase()
        return when {
            lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            lower.endsWith(".ttml") || lower.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    fun togglePlayPause() {
        val p = exoPlayer ?: return
        if (p.playbackState == Player.STATE_IDLE && _state.value.streamUrl.isNotBlank()) {
            val resumeAt = _state.value.positionMs
            _state.update { it.copy(errorMessage = null, isBuffering = true) }
            p.prepare()
            if (resumeAt > 0L) p.seekTo(resumeAt)
            p.playWhenReady = true
            return
        }
        if (p.isPlaying) p.pause() else p.play()
    }

    fun seekBy(deltaMs: Long) {
        val p = exoPlayer ?: return
        val dur = p.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val raw = (p.currentPosition + deltaMs).coerceAtLeast(0L)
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
        p.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped, errorMessage = null) }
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
        fallbackCandidates = emptyList()
        currentCandidateIndex = 0
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        _state.update { it.copy(isPlaying = false, isBuffering = false, failoverStatus = null) }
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
