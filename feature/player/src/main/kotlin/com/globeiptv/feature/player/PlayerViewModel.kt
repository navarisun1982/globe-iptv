package com.globeiptv.feature.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.globeiptv.core.database.CatalogDao
import com.globeiptv.core.database.MediaEntryEntity
import com.globeiptv.core.database.UserMediaStateEntity
import com.globeiptv.core.database.UserStateDao
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.player.GlobePlayerController
import com.globeiptv.core.player.PlaybackUiState
import com.globeiptv.core.player.TrackOption
import com.globeiptv.core.security.AdultPinManager
import dagger.hilt.android.lifecycle.HiltViewModel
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
) : ViewModel() {

    val playbackState: StateFlow<PlaybackUiState> = controller.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaybackUiState())

    private var currentEntry: MediaEntryEntity? = null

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
            controller.playStream(
                title = entry.title,
                streamUrl = overrideUrl ?: entry.streamUrl,
                isLive = isLive,
                headers = headers,
                resumePositionMs = if (isLive) 0L else (savedState?.resumePositionMs ?: 0L),
            )
        }
    }

    fun playDirectUrl(
        title: String,
        streamUrl: String,
        isLive: Boolean = false,
        headers: Map<String, String> = emptyMap(),
    ) {
        currentEntry = null
        controller.playStream(
            title = title,
            streamUrl = streamUrl,
            isLive = isLive,
            headers = headers,
            resumePositionMs = 0L,
        )
    }

    fun togglePlayPause() = controller.togglePlayPause()

    fun seekBy(deltaMs: Long) = controller.seekBy(deltaMs)

    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    fun setPlaybackSpeed(speed: Float) = controller.setPlaybackSpeed(speed)

    fun selectTrack(option: TrackOption) = controller.selectTrack(option)

    fun loadExternalSubtitle(uri: Uri, label: String) = controller.loadExternalSubtitle(uri, label)

    fun disableSubtitles() = controller.disableSubtitles()

    fun refreshPosition() = controller.refreshPosition()

    fun saveProgressAndStop() {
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
