package com.globeiptv.feature.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.globeiptv.core.database.CatalogDao
import com.globeiptv.core.database.MediaEntryEntity
import com.globeiptv.core.database.UserMediaStateEntity
import com.globeiptv.core.database.UserStateDao
import com.globeiptv.core.metadata.MetadataRepository
import com.globeiptv.core.model.AppSettings
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.player.GlobePlayerController
import com.globeiptv.core.player.OnlineSubtitle
import com.globeiptv.core.player.PlaybackUiState
import com.globeiptv.core.player.TrackOption
import com.globeiptv.core.security.AdultPinManager
import com.globeiptv.feature.settings.AppSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    val controller: GlobePlayerController,
    private val catalogDao: CatalogDao,
    private val userStateDao: UserStateDao,
    private val adultPinManager: AdultPinManager,
    private val metadataRepository: MetadataRepository,
    private val settingsRepository: AppSettingsRepository,
) : ViewModel() {

    val playbackState: StateFlow<PlaybackUiState> = controller.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaybackUiState())

    val appSettings: StateFlow<AppSettings> = settingsRepository.settings

    private var currentEntry: MediaEntryEntity? = null
    private var autoSubtitleJob: Job? = null

    fun playEntry(entryId: Long, overrideUrl: String? = null) {
        viewModelScope.launch {
            val flag = if (adultPinManager.isAdultUnlocked.value) 1 else 0
            val entry = catalogDao.getById(entryId, flag) ?: return@launch
            currentEntry = entry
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
        controller.playStream(
            title = title,
            streamUrl = streamUrl,
            isLive = isLive,
            headers = headers,
            resumePositionMs = 0L,
        )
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
            )
        }
    }

    private fun fetchAndAutoApplyOnlineSubtitles(
        title: String,
        year: Int?,
        isSeries: Boolean,
        season: Int?,
        episode: Int?,
    ) {
        autoSubtitleJob?.cancel()
        autoSubtitleJob = viewModelScope.launch {
            val s = settingsRepository.settings.value
            val normalized = title.lowercase().replace(Regex("[^a-z0-9\\u0600-\\u06FF\\s]"), " ").replace(Regex("\\s+"), " ").trim()
            if (normalized.isBlank()) return@launch
            controller.setOnlineSubtitles(emptyList(), "Searching ${s.subtitleLanguage} subtitles...")
            val meta = runCatching {
                metadataRepository.resolveMetadata(
                    normalizedTitle = normalized,
                    displayTitle = title,
                    year = year,
                    contentType = if (isSeries) ContentType.SERIES_EPISODE else ContentType.MOVIE,
                )
            }.getOrNull()

            val imdbId = meta?.imdbId?.takeIf { it.startsWith("tt") }
            if (imdbId == null) {
                controller.setOnlineSubtitles(emptyList(), "No IMDb match for auto-subtitles")
                return@launch
            }

            val subs = controller.fetchOnlineSubtitles(
                imdbId = imdbId,
                isSeries = isSeries,
                season = season,
                episode = episode,
                preferredLanguage = s.subtitleLanguage,
            )
            if (subs.isEmpty()) {
                controller.setOnlineSubtitles(emptyList(), "No online subtitles found for $imdbId")
                return@launch
            }

            val bestPreferred = subs.firstOrNull { it.matchesPreferredLang }
            controller.setOnlineSubtitles(
                subs = subs,
                status = if (bestPreferred != null) {
                    "Auto-loaded ${s.subtitleLanguage} subtitle"
                } else {
                    "${subs.size} online subtitle(s) available in CC menu"
                },
            )

            // If Auto-Enable Subtitles is ON in Settings, auto-attach the preferred language subtitle!
            val currentState = controller.state.value
            val hasEmbeddedPreferred = currentState.subtitleTracks.any { track ->
                val lang = track.language?.lowercase().orEmpty()
                controller.preferredLanguageCodes(s.subtitleLanguage).any { lang.startsWith(it) }
            }
            if (s.autoEnableSubtitles && !hasEmbeddedPreferred && bestPreferred != null && currentState.externalSubtitleLabel == null) {
                controller.selectOnlineSubtitle(bestPreferred)
            }
        }
    }

    fun togglePlayPause() = controller.togglePlayPause()

    fun seekBy(deltaMs: Long) = controller.seekBy(deltaMs)

    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    fun setPlaybackSpeed(speed: Float) = controller.setPlaybackSpeed(speed)

    fun selectTrack(option: TrackOption) = controller.selectTrack(option)

    fun selectOnlineSubtitle(sub: OnlineSubtitle) = controller.selectOnlineSubtitle(sub)

    fun loadExternalSubtitle(uri: Uri, label: String) = controller.loadExternalSubtitle(uri, label)

    fun disableSubtitles() = controller.disableSubtitles()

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
            }
        }
    }
}
