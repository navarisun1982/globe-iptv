package com.globeiptv.feature.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.globeiptv.core.database.CatalogDao
import com.globeiptv.core.database.ContinueWatchingDao
import com.globeiptv.core.database.ContinueWatchingEntity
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
import com.globeiptv.core.pairing.DlnaDevice
import com.globeiptv.core.pairing.GlobeCastConstants
import com.globeiptv.core.pairing.GoogleCastDevice
import com.globeiptv.core.pairing.UnifiedCastSessionManager
import com.globeiptv.core.pairing.UnifiedCastState
import com.globeiptv.core.player.GlobePlayerController
import com.globeiptv.core.player.NextEpisodeContext
import com.globeiptv.core.player.OnlineSubtitle
import com.globeiptv.core.player.PlaybackMediaContext
import com.globeiptv.core.player.PlaybackUiState
import com.globeiptv.core.player.StreamFailoverQueue
import com.globeiptv.core.player.TrackOption
import com.globeiptv.core.scraper.ScraperRepository
import com.globeiptv.core.security.AdultPinManager
import com.globeiptv.feature.settings.AppSettingsRepository
import com.globeiptv.feature.settings.CloudSyncManager
import com.globeiptv.feature.settings.TraktSyncManager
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
    private val continueWatchingDao: ContinueWatchingDao,
    private val adultPinManager: AdultPinManager,
    private val metadataRepository: MetadataRepository,
    private val scraperRepository: ScraperRepository,
    private val settingsRepository: AppSettingsRepository,
    private val cloudSyncManager: CloudSyncManager,
    private val traktSyncManager: TraktSyncManager,
    val unifiedCastManager: UnifiedCastSessionManager,
) : ViewModel() {

    val playbackState: StateFlow<PlaybackUiState> = controller.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaybackUiState())

    val appSettings: StateFlow<AppSettings> = settingsRepository.settings

    val chromecastDevices: StateFlow<List<GoogleCastDevice>> = unifiedCastManager.chromecastDevices
    val castDevices: StateFlow<List<CastDevice>> = unifiedCastManager.globeTvDevices
    val dlnaDevices: StateFlow<List<DlnaDevice>> = unifiedCastManager.dlnaDevices
    val isDlnaDiscovering: StateFlow<Boolean> = unifiedCastManager.isDiscovering
    val unifiedCastState: StateFlow<UnifiedCastState> = unifiedCastManager.state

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
    private var currentMediaContext: PlaybackMediaContext? = null
    private var autoSubtitleJob: Job? = null
    private var nextEpisodeJob: Job? = null
    private var scrobbleAndCheckpointJob: Job? = null
    private var ownedSessionId: Long = 0L

    private fun startScrobbleAndLocalCheckpoints() {
        scrobbleAndCheckpointJob?.cancel()
        scrobbleAndCheckpointJob = viewModelScope.launch {
            var lastPlaying: Boolean? = null
            var lastLocalSaveMs = 0L
            while (isCurrentPlaybackOwner()) {
                val st = controller.state.value
                val pos = controller.currentPositionMs()
                val dur = st.durationMs
                val pct = if (dur > 0L) (pos * 100.0 / dur).coerceIn(0.0, 100.0) else 0.0
                val mediaCtx = currentMediaContext
                if (mediaCtx != null && !st.isLive && lastPlaying != st.isPlaying) {
                    if (st.isPlaying) {
                        lastPlaying = true
                        traktSyncManager.scrobbleStartAsync(
                            imdbId = mediaCtx.imdbId,
                            isSeries = mediaCtx.contentType == ContentType.SERIES_EPISODE.name,
                            season = mediaCtx.season,
                            episode = mediaCtx.episode,
                            progressPercent = pct,
                        )
                    } else if (lastPlaying == true && pos > 5_000L) {
                        lastPlaying = false
                        traktSyncManager.scrobblePauseAsync(
                            imdbId = mediaCtx.imdbId,
                            isSeries = mediaCtx.contentType == ContentType.SERIES_EPISODE.name,
                            season = mediaCtx.season,
                            episode = mediaCtx.episode,
                            progressPercent = pct,
                        )
                        // Local-only checkpoint on pause (zero Cloudflare traffic)
                        persistLocalCheckpoint(pos, dur)
                        lastLocalSaveMs = System.currentTimeMillis()
                    }
                }
                val now = System.currentTimeMillis()
                if (st.isPlaying && !st.isLive && pos > 5_000L && now - lastLocalSaveMs >= 30_000L) {
                    persistLocalCheckpoint(pos, dur)
                    lastLocalSaveMs = now
                }
                delay(2_000L)
            }
        }
    }

    private suspend fun persistLocalCheckpoint(pos: Long, dur: Long) {
        val mediaCtx = currentMediaContext
        val entry = currentEntry
        runCatching {
            if (mediaCtx != null) {
                continueWatchingDao.upsert(
                    ContinueWatchingEntity(
                        cwKey = mediaCtx.cwKey,
                        isDiscovery = mediaCtx.isDiscovery,
                        entryId = mediaCtx.entryId,
                        discoveryId = mediaCtx.discoveryId,
                        title = mediaCtx.title,
                        posterUrl = mediaCtx.posterUrl,
                        backdropUrl = mediaCtx.backdropUrl ?: mediaCtx.posterUrl,
                        year = mediaCtx.year,
                        rating = mediaCtx.rating,
                        imdbId = mediaCtx.imdbId,
                        contentType = mediaCtx.contentType,
                        category = mediaCtx.category,
                        season = mediaCtx.season,
                        episode = mediaCtx.episode,
                        resumePositionMs = pos,
                        durationMs = dur,
                        lastWatchedAt = System.currentTimeMillis(),
                    ),
                )
            } else if (entry != null && entry.contentType != ContentType.LIVE.name) {
                continueWatchingDao.upsert(
                    ContinueWatchingEntity(
                        cwKey = "m3u_${entry.contentKey}",
                        isDiscovery = false,
                        entryId = entry.id,
                        title = entry.title,
                        posterUrl = entry.logoUrl,
                        backdropUrl = entry.logoUrl,
                        year = entry.year,
                        contentType = entry.contentType,
                        category = entry.groupName,
                        season = entry.season,
                        episode = entry.episode,
                        resumePositionMs = pos,
                        durationMs = dur,
                        lastWatchedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    fun isCurrentPlaybackOwner(): Boolean = controller.isActiveSession(ownedSessionId)

    fun playEntry(entryId: Long, overrideUrl: String? = null) {
        val currentSettings = settingsRepository.settings.value
        if (!currentSettings.canWatchStreams) {
            _castStatus.value = "Sign in required to watch streams"
            return
        }
        ownedSessionId = controller.claimSession()
        viewModelScope.launch {
            val flag = if (adultPinManager.isAdultUnlocked.value) 1 else 0
            val entry = catalogDao.getById(entryId, flag) ?: return@launch
            val isLive = entry.contentType == ContentType.LIVE.name
            if (isLive && !settingsRepository.settings.value.canUseLiveTv) {
                _castStatus.value = "Live TV channels require Ultra plan"
                return@launch
            }
            currentEntry = entry
            currentMediaContext = null
            _artworkUrl.value = entry.logoUrl?.takeIf { it.isNotBlank() }
            val savedState = userStateDao.getByKey(entry.contentKey)
            val headers = buildMap {
                entry.httpUserAgent?.let { put("User-Agent", it) }
                entry.httpReferrer?.let { put("Referer", it) }
            }
            val s = settingsRepository.settings.value
            controller.applySubtitleSettings(s.autoEnableSubtitles, s.subtitleLanguage)
            val targetUrl = overrideUrl ?: entry.streamUrl
            val resumePos = if (isLive) 0L else (savedState?.resumePositionMs ?: 0L)
            controller.playStream(
                title = entry.title,
                streamUrl = targetUrl,
                isLive = isLive,
                headers = headers,
                resumePositionMs = resumePos,
            )
            // If already connected to a TV/Chromecast/DLNA, automatically cast the newly selected item and pause phone playback
            if (unifiedCastManager.state.value.isConnected && targetUrl.isNotBlank()) {
                val activeCast = unifiedCastManager.state.value
                if (activeCast.streamUrl != targetUrl || activeCast.title != entry.title) {
                    val sNow = settingsRepository.settings.value
                    unifiedCastManager.castMediaToCurrentTarget(
                        title = entry.title,
                        streamUrl = targetUrl,
                        headers = headers,
                        isLive = isLive,
                        startPositionMs = resumePos,
                        subtitleColor = sNow.subtitleColor.name,
                        subtitleSize = sNow.subtitleSize.name,
                        artworkUrl = _artworkUrl.value,
                    )
                }
                controller.suspendForCast()
            }
            if (!isLive) {
                startScrobbleAndLocalCheckpoints()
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
        val currentSettings = settingsRepository.settings.value
        if (!currentSettings.canWatchStreams) {
            _castStatus.value = "Sign in required to watch streams"
            return
        }
        if (isLive && !currentSettings.canUseLiveTv) {
            _castStatus.value = "Live TV channels require Ultra plan"
            return
        }
        ownedSessionId = controller.claimSession()
        currentEntry = null
        val s = settingsRepository.settings.value
        controller.applySubtitleSettings(s.autoEnableSubtitles, s.subtitleLanguage)
        val knownImdbId = StreamFailoverQueue.peekImdbId()
        _artworkUrl.value = StreamFailoverQueue.peekArtworkUrl()
        _nextEpisodeContext.value = StreamFailoverQueue.consumeNextEpisode()
        currentMediaContext = StreamFailoverQueue.consumeMediaContext()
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
        val mediaCtx = currentMediaContext
        if (!isLive) {
            startScrobbleAndLocalCheckpoints()
        }
        if (mediaCtx != null && !isLive && s.autoResumePlayback) {
            viewModelScope.launch {
                val saved = continueWatchingDao.getByKey(mediaCtx.cwKey)
                val sameEpisode = mediaCtx.season == null || (saved?.season == mediaCtx.season && saved?.episode == mediaCtx.episode)
                if (saved != null && sameEpisode && saved.resumePositionMs > 5_000L) {
                    delay(800L)
                    if (isCurrentPlaybackOwner() && controller.currentPositionMs() < 5_000L) {
                        controller.seekTo(saved.resumePositionMs)
                    }
                }
            }
        }
        val resolvedHeaders = queued?.first?.getOrNull(queued.second)?.headers ?: headers
        val resolvedUrl = queued?.first?.getOrNull(queued.second)?.streamUrl ?: streamUrl
        if (unifiedCastManager.state.value.isConnected && resolvedUrl.isNotBlank()) {
            val activeCast = unifiedCastManager.state.value
            if (activeCast.streamUrl != resolvedUrl || activeCast.title != title) {
                viewModelScope.launch {
                    val sNow = settingsRepository.settings.value
                    unifiedCastManager.castMediaToCurrentTarget(
                        title = title.ifBlank { "Globe IPTV" },
                        streamUrl = resolvedUrl,
                        headers = resolvedHeaders,
                        isLive = isLive,
                        startPositionMs = 0L,
                        subtitleColor = sNow.subtitleColor.name,
                        subtitleSize = sNow.subtitleSize.name,
                        artworkUrl = _artworkUrl.value,
                    )
                    controller.suspendForCast()
                }
            } else {
                controller.suspendForCast()
            }
        }
        if (!isLive && title.isNotBlank()) {
            val parsed = parseTitleForSubtitles(title)
            fetchAndAutoApplyOnlineSubtitles(
                title = parsed.cleanTitle,
                year = parsed.year,
                isSeries = parsed.isSeries,
                season = parsed.season,
                episode = parsed.episode,
                knownImdbId = knownImdbId,
            )
        }
    }

    private data class ParsedSubtitleQuery(
        val cleanTitle: String,
        val year: Int?,
        val isSeries: Boolean,
        val season: Int?,
        val episode: Int?,
    )

    private fun parseTitleForSubtitles(rawTitle: String): ParsedSubtitleQuery {
        val seMatch = Regex("""\bS(\d{1,2})\s*E(\d{1,2})\b""", RegexOption.IGNORE_CASE).find(rawTitle)
            ?: Regex("""\bSeason\s*(\d{1,2})\s*Episode\s*(\d{1,2})\b""", RegexOption.IGNORE_CASE).find(rawTitle)
        val season = seMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
        val episode = seMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
        val year = Regex("""[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]""").find(rawTitle)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        val cleanTitle = rawTitle
            .replace(Regex("""\s*[-–|:]?\s*\bS\d{1,2}\s*E\d{1,2}\b.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[-–|:]?\s*\bSeason\s*\d{1,2}\s*Episode\s*\d{1,2}\b.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[\(\[]\s*(?:19|20)\d{2}\s*[\)\]]"""), "")
            .replace(Regex("""\s*[\(\[](?:4K|2160p|1080p|720p|480p|HD|FHD|UHD|WEB-?DL|WEBRip|BluRay|AR|EN)[\)\]]""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { rawTitle.trim() }
        return ParsedSubtitleQuery(
            cleanTitle = cleanTitle,
            year = year,
            isSeries = season != null && episode != null,
            season = season,
            episode = episode,
        )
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
                val primaryType = if (isSeries) ContentType.SERIES_EPISODE else ContentType.MOVIE
                val meta = runCatching {
                    metadataRepository.resolveMetadata(
                        normalizedTitle = normalized,
                        displayTitle = title,
                        year = year,
                        contentType = primaryType,
                    )
                }.getOrNull() ?: run {
                    // Retry without year or with alternate type if initial lookup missed
                    runCatching {
                        metadataRepository.resolveMetadata(
                            normalizedTitle = normalized,
                            displayTitle = title,
                            year = null,
                            contentType = if (isSeries) ContentType.MOVIE else ContentType.SERIES_EPISODE,
                        )
                    }.getOrNull()
                }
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
            // When casting, skip waiting on suspended local ExoPlayer and use cast duration if available.
            var videoDurationMs = if (unifiedCastManager.state.value.isConnected) {
                unifiedCastManager.state.value.durationMs
            } else {
                controller.state.value.durationMs
            }
            if (!unifiedCastManager.state.value.isConnected) {
                var waited = 0
                while (videoDurationMs <= 60_000L && waited < 3000) {
                    delay(250)
                    waited += 250
                    videoDurationMs = controller.state.value.durationMs
                }
            }

            controller.setOnlineSubtitles(rawSubs, "Checking subtitle sync...")
            val (rankedSubs, bestSynced) = controller.rankOnlineSubtitlesBySync(rawSubs, videoDurationMs)
            val bestPreferred = bestSynced?.first ?: rankedSubs.firstOrNull {
                it.matchesPreferredLang && it.syncBadge != "Unavailable" && it.syncBadge != "Empty/invalid"
            }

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
                        // Always apply explicit override so Media3 TextRenderer binds immediately
                        controller.selectTrack(embeddedPreferred)
                    }
                    bestPreferred != null -> {
                        if (unifiedCastManager.state.value.isConnected) {
                            controller.setCastSubtitleState(
                                subtitleUrl = bestPreferred.url,
                                subtitleLabel = bestPreferred.label,
                                status = "✓ Cast subtitle: ${bestPreferred.label}",
                            )
                            syncActiveDlnaSession(
                                overrideSubtitleUrl = bestPreferred.url,
                                overrideSubtitleLabel = bestPreferred.label,
                            )
                            controller.suspendForCast()
                        } else {
                            controller.selectOnlineSubtitleSmart(bestPreferred, preloadedUtf8Text = bestSynced?.second)
                        }
                    }
                }
            }
        }
    }

    fun playCastRequest(req: CastPlayRequest) {
        val currentSettings = settingsRepository.settings.value
        if (!currentSettings.canWatchStreams) return
        if (req.isLive && !currentSettings.canUseLiveTv) return
        ownedSessionId = controller.claimSession()
        currentEntry = null
        req.subtitleColor?.let { colorName ->
            runCatching { SubtitleColorOption.valueOf(colorName) }.getOrNull()?.let(::setSubtitleColor)
        }
        req.subtitleSize?.let { sizeName ->
            runCatching { SubtitleSizeOption.valueOf(sizeName) }.getOrNull()?.let(::setSubtitleSize)
        }
        val s = settingsRepository.settings.value
        val rawSubUrl = req.subtitleUrl?.takeIf { it.isNotBlank() }
        controller.applySubtitleSettings(s.autoEnableSubtitles || rawSubUrl != null, s.subtitleLanguage)
        viewModelScope.launch {
            controller.playStream(
                title = req.title,
                streamUrl = req.streamUrl,
                isLive = req.isLive,
                headers = req.headers,
                resumePositionMs = req.positionMs,
            )
            val loadedFromSender = if (rawSubUrl != null) {
                kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                    controller.loadExternalSubtitleSmart(
                        uri = Uri.parse(rawSubUrl),
                        label = req.subtitleLabel ?: "Subtitles",
                    )
                } == true
            } else {
                false
            }
            // If no subtitle was attached (or phone subtitle URL was unreachable), auto-search & apply on TV
            if (!loadedFromSender && !req.isLive && req.title.isNotBlank()) {
                val parsed = parseTitleForSubtitles(req.title)
                fetchAndAutoApplyOnlineSubtitles(
                    title = parsed.cleanTitle,
                    year = parsed.year,
                    isSeries = parsed.isSeries,
                    season = parsed.season,
                    episode = parsed.episode,
                    knownImdbId = null,
                )
            }
        }
    }

    fun refreshAutoSubtitles() {
        val cur = controller.state.value
        if (cur.isLive || cur.title.isBlank()) return
        val parsed = parseTitleForSubtitles(cur.title)
        fetchAndAutoApplyOnlineSubtitles(
            title = parsed.cleanTitle,
            year = parsed.year,
            isSeries = parsed.isSeries,
            season = parsed.season,
            episode = parsed.episode,
            knownImdbId = StreamFailoverQueue.peekImdbId(),
        )
    }

    fun setActiveMediaRoute(route: String?) {
        unifiedCastManager.setActiveMediaRoute(route)
    }

    fun startCastDiscovery() {
        _castStatus.value = null
        unifiedCastManager.startDiscovery()
    }

    fun stopCastDiscovery() {
        unifiedCastManager.stopDiscovery()
    }

    fun castCurrentStreamToChromecast(device: GoogleCastDevice) {
        val cur = controller.state.value
        if (cur.streamUrl.isBlank()) {
            _castStatus.value = "No active video to cast"
            return
        }
        val activeHeaders = cur.availableSources.getOrNull(cur.activeSourceIndex)?.headers
            ?.takeIf { it.isNotEmpty() }
            ?: controller.activeHeaders()
        val startPos = controller.currentPositionMs()
        // Release local IPTV/CDN socket BEFORE probing & casting so max_connections=1 servers don't drop Chromecast
        controller.suspendForCast()
        viewModelScope.launch {
            _castStatus.value = "Connecting to ${device.name}..."
            unifiedCastManager.castToChromecast(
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
                controller.suspendForCast()
                _castStatus.value = "✓ Casting to $devName"
            }.onFailure { err ->
                controller.resumeFromCast(startPos)
                _castStatus.value = "Chromecast failed: ${err.message}"
            }
        }
    }

    fun castCurrentStreamToDlna(device: DlnaDevice) {
        val cur = controller.state.value
        if (cur.streamUrl.isBlank()) {
            _castStatus.value = "No active video to cast"
            return
        }
        val activeHeaders = cur.availableSources.getOrNull(cur.activeSourceIndex)?.headers
            ?.takeIf { it.isNotEmpty() }
            ?: controller.activeHeaders()
        val startPos = controller.currentPositionMs()
        viewModelScope.launch {
            _castStatus.value = "Connecting to ${device.name}..."
            unifiedCastManager.castToDlna(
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
                controller.suspendForCast()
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
        val activeCast = unifiedCastManager.state.value
        if (!activeCast.isConnected) return

        val cur = controller.state.value
        val s = settingsRepository.settings.value
        val subUrl = when {
            clearSubtitle -> null
            overrideSubtitleUrl != null -> overrideSubtitleUrl
            else -> cur.externalSubtitleUrl ?: activeCast.subtitleUrl
        }
        val subLabel = when {
            clearSubtitle -> null
            overrideSubtitleLabel != null -> overrideSubtitleLabel
            else -> cur.externalSubtitleLabel ?: activeCast.subtitleLabel
        }

        if (overrideSourceIndex == null && (overrideSubtitleUrl != null || clearSubtitle)) {
            unifiedCastManager.updateSubtitleOnActiveCast(
                subtitleUrl = subUrl,
                subtitleLabel = subLabel,
                subtitleColor = s.subtitleColor.name,
                subtitleSize = s.subtitleSize.name,
            )
            return
        }

        val candidate = overrideSourceIndex?.let { cur.availableSources.getOrNull(it) }
            ?: cur.availableSources.getOrNull(cur.activeSourceIndex)
        val streamUrl = candidate?.streamUrl?.takeIf { it.isNotBlank() } ?: cur.streamUrl
        if (streamUrl.isBlank()) return
        val headers = candidate?.headers?.takeIf { it.isNotEmpty() } ?: controller.activeHeaders()
        val resumeMs = activeCast.positionMs.coerceAtLeast(0L)
        viewModelScope.launch {
            unifiedCastManager.castMediaToCurrentTarget(
                title = cur.title.ifBlank { activeCast.title.ifBlank { "Globe IPTV" } },
                streamUrl = streamUrl,
                headers = headers,
                isLive = cur.isLive,
                startPositionMs = resumeMs,
                subtitleUrl = subUrl,
                subtitleLabel = subLabel,
                subtitleColor = s.subtitleColor.name,
                subtitleSize = s.subtitleSize.name,
                artworkUrl = _artworkUrl.value ?: activeCast.artworkUrl,
            )
            controller.suspendForCast()
        }
    }

    fun dlnaTogglePlayPause() = unifiedCastManager.togglePlayPause()

    fun dlnaSeekBy(deltaMs: Long) = unifiedCastManager.seekBy(deltaMs)

    fun dlnaSeekTo(positionMs: Long) = unifiedCastManager.seekTo(positionMs)

    fun dlnaAdjustVolume(delta: Int) = unifiedCastManager.adjustVolume(delta)

    fun dlnaToggleMute() = unifiedCastManager.toggleMute()

    fun remoteSetPlaybackSpeed(speed: Float) = unifiedCastManager.setPlaybackSpeed(speed)

    fun dlnaStopCasting() {
        viewModelScope.launch {
            val lastPos = unifiedCastManager.disconnectAndStop()
            val cur = controller.state.value
            if (!cur.isLive && lastPos > 0L && cur.streamUrl.isNotBlank()) {
                controller.resumeFromCast(lastPos)
            } else if (cur.streamUrl.isNotBlank()) {
                controller.resumeFromCast(0L)
            }
            _castStatus.value = null
        }
    }

    fun castCurrentStreamTo(host: String, port: Int = GlobeCastConstants.CAST_PORT) {
        val cur = controller.state.value
        if (cur.streamUrl.isBlank()) {
            _castStatus.value = "No active video to cast"
            return
        }
        val activeHeaders = cur.availableSources.getOrNull(cur.activeSourceIndex)?.headers
            ?.takeIf { it.isNotEmpty() }
            ?: controller.activeHeaders()
        val s = settingsRepository.settings.value
        val subUrl = cur.externalSubtitleUrl?.takeIf { it.isNotBlank() }
        val subLabel = cur.externalSubtitleLabel
        viewModelScope.launch {
            _castStatus.value = "Connecting to TV ($host)..."
            unifiedCastManager.castToGlobeTv(
                host = host,
                port = port,
                title = cur.title.ifBlank { "Globe IPTV" },
                streamUrl = cur.streamUrl,
                headers = activeHeaders,
                isLive = cur.isLive,
                startPositionMs = controller.currentPositionMs(),
                subtitleUrl = subUrl,
                subtitleLabel = subLabel,
                subtitleColor = s.subtitleColor.name,
                subtitleSize = s.subtitleSize.name,
                artworkUrl = _artworkUrl.value,
            ).onSuccess { devName ->
                controller.suspendForCast()
                val subNote = if (subUrl != null) " + Subtitles" else ""
                _castStatus.value = "✓ Casted to $devName$subNote"
            }.onFailure { err ->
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
                    maxProviders = settingsRepository.settings.value.maxAllowedProviders,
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
                if (unifiedCastManager.state.value.isConnected && ranked.isNotEmpty()) {
                    val first = ranked.first()
                    val sNow = settingsRepository.settings.value
                    unifiedCastManager.castMediaToCurrentTarget(
                        title = nextTitle,
                        streamUrl = first.streamUrl,
                        headers = first.headers,
                        isLive = false,
                        startPositionMs = 0L,
                        subtitleColor = sNow.subtitleColor.name,
                        subtitleSize = sNow.subtitleSize.name,
                        artworkUrl = _artworkUrl.value,
                    )
                    controller.pause()
                }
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
            if (unifiedCastManager.state.value.isConnected) {
                controller.setCastSubtitleState(
                    subtitleUrl = sub.url,
                    subtitleLabel = sub.label,
                    status = "✓ Cast subtitle: ${sub.label}",
                )
                syncActiveDlnaSession(
                    overrideSubtitleUrl = sub.url,
                    overrideSubtitleLabel = sub.label,
                )
                controller.suspendForCast()
            } else {
                controller.selectOnlineSubtitleSmart(sub)
            }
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
        if (unifiedCastManager.state.value.isConnected) {
            controller.setCastSubtitleState(
                subtitleUrl = uri.toString(),
                subtitleLabel = label,
                status = "✓ Cast subtitle: $label",
            )
            syncActiveDlnaSession(overrideSubtitleUrl = uri.toString(), overrideSubtitleLabel = label)
            controller.suspendForCast()
        } else {
            viewModelScope.launch {
                val loaded = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                    controller.loadExternalSubtitleSmart(uri, label)
                } == true
                if (!loaded) {
                    controller.loadExternalSubtitle(uri, label)
                }
            }
        }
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
        if (unifiedCastManager.state.value.isConnected) {
            controller.pause()
        }
    }

    fun refreshPosition() = controller.refreshPosition()

    fun saveProgressAndStop() {
        autoSubtitleJob?.cancel()
        scrobbleAndCheckpointJob?.cancel()
        val entry = currentEntry
        val mediaCtx = currentMediaContext
        val isOwner = isCurrentPlaybackOwner()
        val castPos = unifiedCastManager.state.value.takeIf { it.isConnected }?.positionMs ?: 0L
        val localPos = if (isOwner) controller.currentPositionMs() else 0L
        val pos = if (castPos > 0L) castPos else localPos
        val dur = if (castPos > 0L) {
            unifiedCastManager.state.value.durationMs.takeIf { it > 0L } ?: controller.state.value.durationMs
        } else {
            controller.state.value.durationMs
        }
        controller.stopIfOwner(ownedSessionId)
        val progressPct = if (dur > 0L) (pos * 100.0 / dur).coerceIn(0.0, 100.0) else 0.0
        val isCompleted = dur > 0L && progressPct >= 85.0

        if (entry != null && entry.contentType != ContentType.LIVE.name && pos > 5_000L) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    val existing = userStateDao.getByKey(entry.contentKey)
                    val cwKey = "m3u_${entry.contentKey}"
                    if (isCompleted) {
                        userStateDao.clearContinueWatching(entry.contentKey)
                        continueWatchingDao.deleteByKey(cwKey)
                        watchedDao.markWatched(
                            WatchedItemEntity(
                                itemKey = cwKey,
                                title = entry.title,
                                userName = settingsRepository.settings.value.signedInUserName,
                            ),
                        )
                    } else {
                        userStateDao.upsert(
                            UserMediaStateEntity(
                                contentKey = entry.contentKey,
                                isFavorite = existing?.isFavorite ?: false,
                                lastWatchedAt = System.currentTimeMillis(),
                                resumePositionMs = pos,
                                durationMs = dur,
                            ),
                        )
                        continueWatchingDao.upsert(
                            ContinueWatchingEntity(
                                cwKey = cwKey,
                                isDiscovery = false,
                                entryId = entry.id,
                                title = entry.title,
                                posterUrl = entry.logoUrl,
                                backdropUrl = entry.logoUrl,
                                year = entry.year,
                                contentType = entry.contentType,
                                category = entry.groupName,
                                season = entry.season,
                                episode = entry.episode,
                                resumePositionMs = pos,
                                durationMs = dur,
                                lastWatchedAt = System.currentTimeMillis(),
                            ),
                        )
                    }
                    cloudSyncManager.schedulePushAsync()
                }
            }
        } else if (mediaCtx != null && pos > 5_000L) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    val isSeries = mediaCtx.contentType == ContentType.SERIES_EPISODE.name
                    if (isCompleted && !isSeries) {
                        continueWatchingDao.deleteByKey(mediaCtx.cwKey)
                        watchedDao.markWatched(
                            WatchedItemEntity(
                                itemKey = mediaCtx.cwKey,
                                title = mediaCtx.title,
                                imdbId = mediaCtx.imdbId,
                                userName = settingsRepository.settings.value.signedInUserName,
                            ),
                        )
                    } else {
                        if (isCompleted && isSeries && mediaCtx.season != null && mediaCtx.episode != null) {
                            watchedDao.markWatched(
                                WatchedItemEntity(
                                    itemKey = "${mediaCtx.cwKey}_S${mediaCtx.season}E${mediaCtx.episode}",
                                    title = "${mediaCtx.title} S${mediaCtx.season.toString().padStart(2, '0')}E${mediaCtx.episode.toString().padStart(2, '0')}",
                                    imdbId = mediaCtx.imdbId,
                                    userName = settingsRepository.settings.value.signedInUserName,
                                ),
                            )
                        }
                        val nextCtx = _nextEpisodeContext.value
                        val targetSeason = if (isCompleted && isSeries) {
                            nextCtx?.nextSeason ?: mediaCtx.season
                        } else {
                            mediaCtx.season
                        }
                        val targetEpisode = if (isCompleted && isSeries) {
                            nextCtx?.nextEpisode ?: mediaCtx.episode?.plus(1)
                        } else {
                            mediaCtx.episode
                        }
                        continueWatchingDao.upsert(
                            ContinueWatchingEntity(
                                cwKey = mediaCtx.cwKey,
                                isDiscovery = mediaCtx.isDiscovery,
                                entryId = mediaCtx.entryId,
                                discoveryId = mediaCtx.discoveryId,
                                title = mediaCtx.title,
                                posterUrl = mediaCtx.posterUrl,
                                backdropUrl = mediaCtx.backdropUrl ?: mediaCtx.posterUrl,
                                year = mediaCtx.year,
                                rating = mediaCtx.rating,
                                imdbId = mediaCtx.imdbId,
                                contentType = mediaCtx.contentType,
                                category = mediaCtx.category,
                                season = targetSeason,
                                episode = targetEpisode,
                                resumePositionMs = if (isCompleted) 0L else pos,
                                durationMs = if (isCompleted) 0L else dur,
                                lastWatchedAt = System.currentTimeMillis(),
                            ),
                        )
                    }
                    traktSyncManager.scrobbleStopAsync(
                        imdbId = mediaCtx.imdbId,
                        isSeries = isSeries,
                        season = mediaCtx.season,
                        episode = mediaCtx.episode,
                        progressPercent = progressPct,
                    )
                    if (isCompleted && !mediaCtx.imdbId.isNullOrBlank()) {
                        traktSyncManager.triggerPostWatchRatingIfConnected(
                            title = mediaCtx.title,
                            imdbId = mediaCtx.imdbId,
                            isSeries = isSeries,
                        )
                    }
                    cloudSyncManager.schedulePushAsync()
                }
            }
        }
    }
}
