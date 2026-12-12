package com.globeiptv.feature.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.globeiptv.core.database.CatalogDao
import com.globeiptv.core.database.MediaEntryEntity
import com.globeiptv.core.database.UserMediaStateEntity
import com.globeiptv.core.database.UserStateDao
import com.globeiptv.core.database.WatchedDao
import com.globeiptv.core.database.WatchedItemEntity
import com.globeiptv.core.metadata.MetadataRepository
import com.globeiptv.core.model.AppSettings
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.ProviderResult
import com.globeiptv.core.model.StreamCandidate
import com.globeiptv.core.model.SubtitleColorOption
import com.globeiptv.core.model.SubtitleSizeOption
import com.globeiptv.core.pairing.CastDevice
import com.globeiptv.core.pairing.CastPlayRequest
import com.globeiptv.core.pairing.DlnaCastManager
import com.globeiptv.core.pairing.DlnaDevice
import com.globeiptv.core.pairing.DlnaPlaybackState
import com.globeiptv.core.pairing.GlobeCastConstants
import com.globeiptv.core.pairing.GlobeCastSender
import com.globeiptv.core.player.GlobePlayerController
import com.globeiptv.core.player.NextEpisodeContext
import com.globeiptv.core.player.OnlineSubtitle
import com.globeiptv.core.player.PlaybackUiState
import com.globeiptv.core.player.StreamFailoverQueue
import com.globeiptv.core.player.TrackOption
import com.globeiptv.core.scraper.ScraperRepository
import com.globeiptv.core.security.AdultPinManager
import com.globeiptv.feature.settings.AppSettingsRepository
import com.globeiptv.feature.settings.CloudSyncManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    val controller: GlobePlayerController,
    private val catalogDao: CatalogDao,
    private val userStateDao: UserStateDao,
    private val watchedDao: WatchedDao,
    private val adultPinManager: AdultPinManager,
    private val metadataRepository: MetadataRepository,
    private val scraperRepository: ScraperRepository,
    private val settingsRepository: AppSettingsRepository,
    private val cloudSyncManager: CloudSyncManager,
    private val castSender: GlobeCastSender,
    private val dlnaCastManager: DlnaCastManager,
) : ViewModel() {

    val playbackState: StateFlow<PlaybackUiState> = controller.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaybackUiState())

    val appSettings: StateFlow<AppSettings> = settingsRepository.settings

    val castDevices: StateFlow<List<CastDevice>> = castSender.devices
    val dlnaDevices: StateFlow<List<DlnaDevice>> = dlnaCastManager.devices
    val isDlnaDiscovering: StateFlow<Boolean> = dlnaCastManager.isDiscovering
    val dlnaPlaybackState: StateFlow<DlnaPlaybackState> = dlnaCastManager.playbackState

    private val _castStatus = MutableStateFlow<String?>(null)
    val castStatus: StateFlow<String?> = _castStatus.asStateFlow()

    private val _nextEpisodeContext = MutableStateFlow<NextEpisodeContext?>(null)
    val nextEpisodeContext: StateFlow<NextEpisodeContext?> = _nextEpisodeContext.asStateFlow()

    private val _isLoadingNextEpisode = MutableStateFlow(false)
    val isLoadingNextEpisode: StateFlow<Boolean> = _isLoadingNextEpisode.asStateFlow()

    private val _nextEpisodeError = MutableStateFlow<String?>(null)
    val nextEpisodeError: StateFlow<String?> = _nextEpisodeError.asStateFlow()

    private val _artworkUrl = MutableStateFlow<String?>(null)
    val artworkUrl: StateFlow<String?> = _artworkUrl.asStateFlow()

    private var currentEntry: MediaEntryEntity? = null
    private var autoSubtitleJob: Job? = null
    private var nextEpisodeJob: Job? = null

    init {
        viewModelScope.launch {
            dlnaCastManager.devices.collect { list ->
                list.forEach { dev ->
                    if (dev.host.isNotBlank()) {
                        castSender.probeHost(dev.host)
                    }
                }
            }
        }
    }

    fun playEntry(entryId: Long, overrideUrl: String? = null) {
        viewModelScope.launch {
            val flag = if (adultPinManager.isAdultUnlocked.value) 1 else 0
            val entry = catalogDao.getById(entryId, flag) ?: return@launch
            currentEntry = entry
            _artworkUrl.value = entry.logoUrl?.takeIf { it.isNotBlank() }
            val savedState = userStateDao.getByKey(entry.contentKey)
            val headers = buildMap {
                entry.httpUserAgent?.let { put("User-Agent", it) }
                entry.httpReferrer?.let { put("Referer", it) }
            }
            val isLive = entry.contentType == ContentType.LIVE.name
            val s = settingsRepository.settings.value
            controller.applySubtitleSettings(s.autoEnableSubtitles, s.subtitleLanguage)
            controller.playStream(
                title = entry.title,
                streamUrl = overrideUrl ?: entry.streamUrl,
                isLive = isLive,
                headers = headers,
                resumePositionMs = if (isLive) 0L else (savedState?.resumePositionMs ?: 0L),
            )
            if (!isLive) {
                fetchAndAutoApplyOnlineSubtitles(
                    title = entry.title,
                    year = entry.year,
                    isSeries = entry.contentType == ContentType.SERIES_EPISODE.name,
                    season = entry.season,
                    episode = entry.episode,
                )
            }
        }
    }

    fun playDirectUrl(
        title: String,
        streamUrl: String,
        isLive: Boolean = false,
        headers: Map<String, String> = emptyMap(),
    ) {
        currentEntry = null
        val s = settingsRepository.settings.value
        controller.applySubtitleSettings(s.autoEnableSubtitles, s.subtitleLanguage)
        val knownImdbId = StreamFailoverQueue.peekImdbId()
        _artworkUrl.value = StreamFailoverQueue.peekArtworkUrl()
        _nextEpisodeContext.value = StreamFailoverQueue.consumeNextEpisode()
        _nextEpisodeError.value = null
        val queued = StreamFailoverQueue.consumeMatching(streamUrl)
        if (queued != null) {
            controller.playCandidateQueue(
                title = title,
                candidates = queued.first,
                startIndex = queued.second,
                isLive = isLive,
            )
        } else {
            controller.playStream(
                title = title,
                streamUrl = streamUrl,
                isLive = isLive,
                headers = headers,
                resumePositionMs = 0L,
            )
        }
        if (!isLive && title.isNotBlank()) {
            val seMatch = Regex("""S(\d{1,2})\s*E(\d{1,2})""", RegexOption.IGNORE_CASE).find(title)
            val season = seMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            val episode = seMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
            val cleanTitle = title
                .replace(Regex("""\s*-\s*S\d{1,2}E\d{1,2}.*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*\(\d{4}\)\s*$"""), "")
                .trim()
            fetchAndAutoApplyOnlineSubtitles(
                title = cleanTitle.ifBlank { title },
                year = null,
                isSeries = season != null && episode != null,
                season = season,
                episode = episode,
                knownImdbId = knownImdbId,
            )
        }
    }

    private fun fetchAndAutoApplyOnlineSubtitles(
        title: String,
        year: Int?,
        isSeries: Boolean,
        season: Int?,
        episode: Int?,
        knownImdbId: String? = null,
    ) {
        autoSubtitleJob?.cancel()
        autoSubtitleJob = viewModelScope.launch {
            val s = settingsRepository.settings.value
            val normalized = title.lowercase().replace(Regex("[^a-z0-9\\u0600-\\u06FF\\s]"), " ").replace(Regex("\\s+"), " ").trim()
            if (normalized.isBlank() && knownImdbId.isNullOrBlank()) return@launch
            controller.setOnlineSubtitles(emptyList(), "Searching ${s.subtitleLanguage} subtitles...")

            val imdbId = knownImdbId?.takeIf { it.startsWith("tt") } ?: run {
                val meta = runCatching {
                    metadataRepository.resolveMetadata(
                        normalizedTitle = normalized,
                        displayTitle = title,
                        year = year,
                        contentType = if (isSeries) ContentType.SERIES_EPISODE else ContentType.MOVIE,
                    )
                }.getOrNull()
                if (_artworkUrl.value.isNullOrBlank()) {
                    _artworkUrl.value = meta?.backdropUrl?.takeIf { it.isNotBlank() }
                        ?: meta?.posterUrl?.takeIf { it.isNotBlank() }
                }
                meta?.imdbId?.takeIf { it.startsWith("tt") }
            }

            if (imdbId == null) {
                runCatching { android.util.Log.w("GlobeSub", "NO_IMDB title='$title'") }
                controller.setOnlineSubtitles(emptyList(), "No IMDb match for auto-subtitles")
                return@launch
            }

            val rawSubs = controller.fetchOnlineSubtitles(
                imdbId = imdbId,
                isSeries = isSeries,
                season = season,
                episode = episode,
                preferredLanguage = s.subtitleLanguage,
            )
            runCatching { android.util.Log.i("GlobeSub", "FETCH imdb=$imdbId lang=${s.subtitleLanguage} auto=${s.autoEnableSubtitles} total=${rawSubs.size} pref=${rawSubs.count { it.matchesPreferredLang }}") }
            if (rawSubs.isEmpty()) {
                controller.setOnlineSubtitles(emptyList(), "No online subtitles found for $imdbId")
                return@launch
            }

            // Wait briefly (up to 3s) for ExoPlayer to report real video duration so we can detect best sync!
            var videoDurationMs = controller.state.value.durationMs
            var waited = 0
            while (videoDurationMs <= 60_000L && waited < 3000) {
                delay(250)
                waited += 250
                videoDurationMs = controller.state.value.durationMs
            }

            controller.setOnlineSubtitles(rawSubs, "Checking subtitle sync...")
            val (rankedSubs, bestSynced) = controller.rankOnlineSubtitlesBySync(rawSubs, videoDurationMs)
            val bestPreferred = bestSynced?.first ?: rankedSubs.firstOrNull { it.matchesPreferredLang }

            controller.setOnlineSubtitles(
                subs = rankedSubs,
                status = if (bestPreferred != null) {
                    val badge = bestPreferred.syncBadge?.let { " ($it)" }.orEmpty()
                    "Auto-synced ${s.subtitleLanguage} subtitle$badge"
                } else {
                    "${rankedSubs.size} online subtitle(s) available in CC menu"
                },
            )

            // Guarantee auto-enable when Auto-Enable Subtitles is ON in Settings
            val currentState = controller.state.value
            val embeddedPreferred = currentState.subtitleTracks.firstOrNull { track ->
                val lang = track.language?.lowercase().orEmpty()
                controller.preferredLanguageCodes(s.subtitleLanguage).any { lang.startsWith(it) }
            }
            if (s.autoEnableSubtitles && currentState.externalSubtitleLabel == null) {
                when {
                    embeddedPreferred != null -> {
                        if (!embeddedPreferred.isSelected) {
                            controller.selectTrack(embeddedPreferred)
                        }
                    }
                    bestPreferred != null -> {
                        controller.selectOnlineSubtitleSmart(bestPreferred, preloadedUtf8Text = bestSynced?.second)
                    }
                }
            }
        }
    }

    fun playCastRequest(req: CastPlayRequest) {
        currentEntry = null
        req.subtitleColor?.let { colorName ->
            runCatching { SubtitleColorOption.valueOf(colorName) }.getOrNull()?.let(::setSubtitleColor)
        }
        req.subtitleSize?.let { sizeName ->
            runCatching { SubtitleSizeOption.valueOf(sizeName) }.getOrNull()?.let(::setSubtitleSize)
        }
        val s = settingsRepository.settings.value
        controller.applySubtitleSettings(s.autoEnableSubtitles || !req.subtitleUrl.isNullOrBlank(), s.subtitleLanguage)
        controller.playStream(
            title = req.title,
            streamUrl = req.streamUrl,
            isLive = req.isLive,
            resumePositionMs = req.positionMs,
            subtitleUri = req.subtitleUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse),
            subtitleLabel = req.subtitleLabel,
        )
    }

    fun startCastDiscovery() {
        _castStatus.value = null
        castSender.startDiscovery()
        dlnaCastManager.startDiscovery()
        dlnaCastManager.devices.value.forEach { dev ->
            if (dev.host.isNotBlank()) {
                castSender.probeHost(dev.host)
            }
        }
    }

    fun stopCastDiscovery() {
        castSender.stopDiscovery()
        dlnaCastManager.stopDiscovery()
    }

    fun castCurrentStreamToDlna(device: DlnaDevice) {
        val cur = controller.state.value
        if (cur.streamUrl.isBlank()) {
            _castStatus.value = "No active video to cast"
            return
        }
        val activeHeaders = cur.availableSources.getOrNull(cur.activeSourceIndex)?.headers.orEmpty()
        val startPos = controller.currentPositionMs()
        viewModelScope.launch {
            _castStatus.value = "Connecting to ${device.name}..."
            dlnaCastManager.castToDevice(
                device = device,
                title = cur.title.ifBlank { "Globe IPTV" },
                streamUrl = cur.streamUrl,
                headers = activeHeaders,
                isLive = cur.isLive,
                startPositionMs = startPos,
                subtitleUrl = cur.externalSubtitleUrl,
                subtitleLabel = cur.externalSubtitleLabel,
                artworkUrl = _artworkUrl.value,
            ).onSuccess { devName ->
                if (cur.isPlaying) controller.togglePlayPause()
                _castStatus.value = "✓ Casting to $devName"
            }.onFailure { err ->
                _castStatus.value = "DLNA Cast failed: ${err.message}"
            }
        }
    }

    private fun syncActiveDlnaSession(
        overrideSubtitleUrl: String? = null,
        overrideSubtitleLabel: String? = null,
        clearSubtitle: Boolean = false,
        overrideSourceIndex: Int? = null,
    ) {
        val activeDlna = dlnaCastManager.playbackState.value
        val device = activeDlna.device
        if (!activeDlna.isActive || device == null) return

        val cur = controller.state.value
        val candidate = overrideSourceIndex?.let { cur.availableSources.getOrNull(it) }
            ?: cur.availableSources.getOrNull(cur.activeSourceIndex)
        val streamUrl = candidate?.streamUrl?.takeIf { it.isNotBlank() } ?: cur.streamUrl
        if (streamUrl.isBlank()) return
        val headers = candidate?.headers.orEmpty()
        val subUrl = when {
            clearSubtitle -> null
            overrideSubtitleUrl != null -> overrideSubtitleUrl
            else -> cur.externalSubtitleUrl ?: activeDlna.subtitleUrl
        }
        val subLabel = when {
            clearSubtitle -> null
            overrideSubtitleLabel != null -> overrideSubtitleLabel
            else -> cur.externalSubtitleLabel ?: activeDlna.subtitleLabel
        }
        val resumeMs = activeDlna.positionMs.coerceAtLeast(0L)
        viewModelScope.launch {
            dlnaCastManager.castToDevice(
                device = device,
                title = cur.title.ifBlank { activeDlna.title.ifBlank { "Globe IPTV" } },
                streamUrl = streamUrl,
                headers = headers,
                isLive = cur.isLive,
                startPositionMs = resumeMs,
                subtitleUrl = subUrl,
                subtitleLabel = subLabel,
                artworkUrl = _artworkUrl.value ?: activeDlna.artworkUrl,
            )
            if (controller.state.value.isPlaying) {
                controller.togglePlayPause()
            }
        }
    }

    fun dlnaTogglePlayPause() {
        viewModelScope.launch { dlnaCastManager.togglePlayPause() }
    }

    fun dlnaSeekBy(deltaMs: Long) {
        viewModelScope.launch { dlnaCastManager.seekBy(deltaMs) }
    }

    fun dlnaSeekTo(positionMs: Long) {
        viewModelScope.launch { dlnaCastManager.seekTo(positionMs) }
    }

    fun dlnaAdjustVolume(delta: Int) {
        viewModelScope.launch { dlnaCastManager.adjustVolume(delta) }
    }

    fun dlnaToggleMute() {
        viewModelScope.launch { dlnaCastManager.toggleMute() }
    }

    fun dlnaStopCasting() {
        viewModelScope.launch { dlnaCastManager.stopCasting() }
    }

    fun castCurrentStreamTo(host: String, port: Int = GlobeCastConstants.CAST_PORT) {
        val cur = controller.state.value
        if (cur.streamUrl.isBlank()) {
            _castStatus.value = "No active video to cast"
            return
        }
        val s = settingsRepository.settings.value
        val subUrl = cur.externalSubtitleUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
        val subLabel = cur.externalSubtitleLabel
        viewModelScope.launch {
            _castStatus.value = "Connecting to TV ($host)..."
            val req = CastPlayRequest(
                title = cur.title,
                streamUrl = cur.streamUrl,
                isLive = cur.isLive,
                positionMs = controller.currentPositionMs(),
                subtitleUrl = subUrl,
                subtitleLabel = subLabel,
                subtitleColor = s.subtitleColor.name,
                subtitleSize = s.subtitleSize.name,
            )
            castSender.castToDevice(host, port, req)
                .onSuccess { devName ->
                    if (cur.isPlaying) controller.togglePlayPause()
                    val subNote = if (subUrl != null) " + Subtitles" else ""
                    _castStatus.value = "✓ Casted to $devName$subNote"
                }
                .onFailure { err ->
                    _castStatus.value = "Cast failed: ${err.message}"
                }
        }
    }

    fun togglePlayPause() = controller.togglePlayPause()

    fun seekBy(deltaMs: Long) = controller.seekBy(deltaMs)

    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    fun setPlaybackSpeed(speed: Float) = controller.setPlaybackSpeed(speed)

    fun playNextEpisode() {
        val ctx = _nextEpisodeContext.value ?: return
        if (_isLoadingNextEpisode.value) return
        nextEpisodeJob?.cancel()
        nextEpisodeJob = viewModelScope.launch {
            _isLoadingNextEpisode.value = true
            _nextEpisodeError.value = null
            try {
                val meta = MetadataRecord(
                    cacheKey = "next_${ctx.tmdbId ?: ctx.seriesTitle}_${ctx.nextSeason}_${ctx.nextEpisode}",
                    normalizedTitle = ctx.seriesTitle.lowercase(),
                    year = ctx.year,
                    contentType = ContentType.SERIES_EPISODE,
                    displayTitle = ctx.seriesTitle,
                    imdbId = ctx.imdbId,
                    tmdbId = ctx.tmdbId,
                )
                val collected = mutableListOf<StreamCandidate>()
                val seenUrls = HashSet<String>()
                scraperRepository.resolveForMetadataFlow(
                    metadata = meta,
                    season = ctx.nextSeason,
                    episode = ctx.nextEpisode,
                    validateLinks = true,
                    category = ctx.category,
                ).collect { res ->
                    if (res is ProviderResult.Success) {
                        res.candidates.forEach { c ->
                            if (seenUrls.add(c.streamUrl)) {
                                collected.add(c)
                            }
                        }
                    }
                }
                if (collected.isEmpty()) {
                    _nextEpisodeError.value = "No streams found for ${ctx.formattedNextCode()}"
                    return@launch
                }
                ctx.watchedBaseKey?.let { base ->
                    val watchedKey = "${base}_S${ctx.nextSeason}E${ctx.nextEpisode}"
                    watchedDao.markWatched(
                        WatchedItemEntity(
                            itemKey = watchedKey,
                            title = "${ctx.seriesTitle} ${ctx.formattedNextCode()}",
                            imdbId = ctx.imdbId,
                            userName = settingsRepository.settings.value.signedInUserName,
                        ),
                    )
                    cloudSyncManager.schedulePushAsync()
                }
                val ranked = com.globeiptv.core.model.StreamSourceRanker.rankCandidates(
                    candidates = collected,
                    preferArabic = settingsRepository.settings.value.subtitleLanguage.equals("Arabic", ignoreCase = true),
                )
                val nextTitle = "${ctx.seriesTitle} - ${ctx.formattedNextCode()}"
                _nextEpisodeContext.value = ctx.advanceToFollowing()
                controller.playCandidateQueue(
                    title = nextTitle,
                    candidates = ranked,
                    startIndex = 0,
                    isLive = false,
                )
                fetchAndAutoApplyOnlineSubtitles(
                    title = ctx.seriesTitle,
                    year = ctx.year,
                    isSeries = true,
                    season = ctx.nextSeason,
                    episode = ctx.nextEpisode,
                    knownImdbId = ctx.imdbId,
                )
            } finally {
                _isLoadingNextEpisode.value = false
            }
        }
    }

    fun selectTrack(option: TrackOption) = controller.selectTrack(option)

    fun switchSource(index: Int) {
        controller.switchSource(index)
        syncActiveDlnaSession(overrideSourceIndex = index)
    }

    fun selectVideoQuality(maxHeight: Int?) = controller.selectVideoQuality(maxHeight)

    fun selectOnlineSubtitle(sub: OnlineSubtitle) {
        viewModelScope.launch {
            controller.selectOnlineSubtitleSmart(sub)
            syncActiveDlnaSession(
                overrideSubtitleUrl = controller.state.value.externalSubtitleUrl ?: sub.url,
                overrideSubtitleLabel = controller.state.value.externalSubtitleLabel ?: sub.label,
            )
        }
    }

    fun adjustSubtitleOffset(deltaMs: Long) {
        viewModelScope.launch {
            controller.adjustSubtitleOffset(deltaMs)
        }
    }

    fun resetSubtitleOffset() {
        viewModelScope.launch {
            controller.resetSubtitleOffset()
        }
    }

    fun tryNextOnlineSubtitle() {
        viewModelScope.launch {
            controller.tryNextOnlineSubtitle()
        }
    }

    fun loadExternalSubtitle(uri: Uri, label: String) {
        controller.loadExternalSubtitle(uri, label)
        syncActiveDlnaSession(overrideSubtitleUrl = uri.toString(), overrideSubtitleLabel = label)
    }

    fun setSubtitleSize(size: SubtitleSizeOption) {
        settingsRepository.update { it.copy(subtitleSize = size) }
    }

    fun setSubtitleColor(color: SubtitleColorOption) {
        settingsRepository.update { it.copy(subtitleColor = color) }
    }

    fun cycleSubtitleSize() {
        val values = SubtitleSizeOption.entries
        val next = values[(values.indexOf(settingsRepository.settings.value.subtitleSize) + 1) % values.size]
        setSubtitleSize(next)
    }

    fun cycleSubtitleColor() {
        val values = SubtitleColorOption.entries
        val next = values[(values.indexOf(settingsRepository.settings.value.subtitleColor) + 1) % values.size]
        setSubtitleColor(next)
    }

    fun disableSubtitles() {
        controller.disableSubtitles()
        syncActiveDlnaSession(clearSubtitle = true)
    }

    fun refreshPosition() = controller.refreshPosition()

    fun saveProgressAndStop() {
        autoSubtitleJob?.cancel()
        val entry = currentEntry
        val pos = controller.currentPositionMs()
        val dur = controller.state.value.durationMs
        controller.stop()
        if (entry != null) {
            viewModelScope.launch {
                val existing = userStateDao.getByKey(entry.contentKey)
                userStateDao.upsert(
                    UserMediaStateEntity(
                        contentKey = entry.contentKey,
                        isFavorite = existing?.isFavorite ?: false,
                        lastWatchedAt = System.currentTimeMillis(),
                        resumePositionMs = pos,
                        durationMs = dur,
                    ),
                )
                cloudSyncManager.schedulePushAsync()
            }
        }
    }
}
