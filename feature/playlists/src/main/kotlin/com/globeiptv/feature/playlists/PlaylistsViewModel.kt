package com.globeiptv.feature.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.globeiptv.core.database.CatalogDao
import com.globeiptv.core.database.PlaylistDao
import com.globeiptv.core.database.PlaylistEntity
import com.globeiptv.core.database.SeriesDao
import com.globeiptv.core.model.ImportProgress
import com.globeiptv.core.model.PairingPayload
import com.globeiptv.core.model.ScraperProviderConfig
import com.globeiptv.core.pairing.PairingSessionInfo
import com.globeiptv.core.pairing.TvPairingServer
import com.globeiptv.core.parser.PlaylistImporter
import com.globeiptv.core.scraper.ScraperRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PublicIptvPreset(val title: String, val url: String) {
    ARABIC("Free Arabic TV (iptv-org)", "https://iptv-org.github.io/iptv/languages/ara.m3u"),
    EGYPT("Free Egypt TV (iptv-org)", "https://iptv-org.github.io/iptv/countries/eg.m3u"),
    GLOBAL("Free Global TV (iptv-org)", "https://iptv-org.github.io/iptv/index.m3u"),
}

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val catalogDao: CatalogDao,
    private val seriesDao: SeriesDao,
    private val importer: PlaylistImporter,
    private val scraperRepository: ScraperRepository,
    private val pairingServer: TvPairingServer,
) : ViewModel() {

    val playlists: StateFlow<List<PlaylistEntity>> = playlistDao.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scraperProviders: StateFlow<List<ScraperProviderConfig>> = scraperRepository.observeProviders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _importProgress = MutableStateFlow<ImportProgress?>(null)
    val importProgress: StateFlow<ImportProgress?> = _importProgress.asStateFlow()

    private val _pairingSession = MutableStateFlow<PairingSessionInfo?>(null)
    val pairingSession: StateFlow<PairingSessionInfo?> = _pairingSession.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        viewModelScope.launch {
            pairingServer.payloads.collect { payload ->
                when (payload) {
                    is PairingPayload.PlaylistUrl -> addAndImportPlaylist(payload.name, payload.url)
                    is PairingPayload.PlaylistFile -> addAndImportPlaylist(payload.name, payload.filePath)
                    is PairingPayload.ProvidersJson -> importProvidersJson(payload.rawJson)
                    is PairingPayload.ProvidersUrl -> importProvidersFromUrl(payload.url)
                }
            }
        }
    }

    fun startQrPairing() {
        _pairingSession.value = pairingServer.startSession()
    }

    fun stopQrPairing() {
        pairingServer.stopSession()
        _pairingSession.value = null
    }

    fun loadFreePublicChannels(preset: PublicIptvPreset) {
        _statusMessage.value = "Loading ${preset.title}..."
        addAndImportPlaylist(name = preset.title, sourceUri = preset.url)
    }

    fun addAndImportPlaylist(name: String, sourceUri: String) {
        viewModelScope.launch {
            val entity = PlaylistEntity(name = name.ifBlank { "My IPTV" }, sourceUri = sourceUri.trim())
            importer.importPlaylist(entity).collect { progress ->
                _importProgress.value = progress
                if (progress.isComplete) {
                    _statusMessage.value = progress.errorMessage
                        ?: "Imported ${progress.insertedCount} entries"
                }
            }
        }
    }

    fun refreshPlaylist(playlist: PlaylistEntity) {
        viewModelScope.launch {
            importer.importPlaylist(playlist).collect { progress ->
                _importProgress.value = progress
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            catalogDao.deleteByPlaylist(playlistId)
            seriesDao.deleteByPlaylist(playlistId)
            playlistDao.deleteById(playlistId)
        }
    }

    fun importProvidersJson(rawJson: String) {
        viewModelScope.launch {
            runCatching { scraperRepository.importProvidersJson(rawJson) }
                .onSuccess { count -> _statusMessage.value = "Loaded $count JSON scraper provider(s)" }
                .onFailure { err -> _statusMessage.value = "Invalid providers.json: ${err.message}" }
        }
    }

    fun importProvidersFromUrl(url: String) {
        viewModelScope.launch {
            _statusMessage.value = "Fetching providers.json from URL..."
            scraperRepository.importProvidersFromUrl(url)
                .onSuccess { count -> _statusMessage.value = "Loaded $count provider(s) from URL" }
                .onFailure { err -> _statusMessage.value = "URL import failed: ${err.message}" }
        }
    }

    override fun onCleared() {
        super.onCleared()
        pairingServer.stopSession()
    }
}
