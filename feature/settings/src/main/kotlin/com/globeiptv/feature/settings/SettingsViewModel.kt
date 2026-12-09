package com.globeiptv.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.globeiptv.core.metadata.MetadataRepository
import com.globeiptv.core.model.AppLanguage
import com.globeiptv.core.model.AppSettings
import com.globeiptv.core.model.ScraperProviderConfig
import com.globeiptv.core.scraper.ScraperRepository
import com.globeiptv.core.security.AdultPinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppSettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("globe_app_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadFromPrefs())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadFromPrefs(): AppSettings {
        val langName = prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.name) ?: AppLanguage.SYSTEM.name
        val lang = runCatching { AppLanguage.valueOf(langName) }.getOrDefault(AppLanguage.SYSTEM)
        return AppSettings(
            language = lang,
            imdbEnrichmentEnabled = prefs.getBoolean(KEY_IMDB_ENABLED, true),
            autoResumePlayback = prefs.getBoolean(KEY_AUTO_RESUME, true),
            lowRamBufferMode = prefs.getBoolean(KEY_LOW_RAM, true),
            hideWatchedItems = prefs.getBoolean(KEY_HIDE_WATCHED, false),
            signedInUserName = prefs.getString(KEY_SIGNED_IN_USER, "").orEmpty(),
            optionalTmdbApiKey = prefs.getString(KEY_TMDB_KEY, "").orEmpty(),
            optionalOmdbApiKey = prefs.getString(KEY_OMDB_KEY, "").orEmpty(),
            updateManifestUrl = prefs.getString(KEY_UPDATE_URL, "").orEmpty(),
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs.edit()
            .putString(KEY_LANGUAGE, updated.language.name)
            .putBoolean(KEY_IMDB_ENABLED, updated.imdbEnrichmentEnabled)
            .putBoolean(KEY_AUTO_RESUME, updated.autoResumePlayback)
            .putBoolean(KEY_LOW_RAM, updated.lowRamBufferMode)
            .putBoolean(KEY_HIDE_WATCHED, updated.hideWatchedItems)
            .putString(KEY_SIGNED_IN_USER, updated.signedInUserName)
            .putString(KEY_TMDB_KEY, updated.optionalTmdbApiKey)
            .putString(KEY_OMDB_KEY, updated.optionalOmdbApiKey)
            .putString(KEY_UPDATE_URL, updated.updateManifestUrl)
            .apply()
    }

    companion object {
        private const val KEY_LANGUAGE = "language"
        private const val KEY_IMDB_ENABLED = "imdb_enrichment"
        private const val KEY_AUTO_RESUME = "auto_resume"
        private const val KEY_LOW_RAM = "low_ram_buffer"
        private const val KEY_HIDE_WATCHED = "hide_watched"
        private const val KEY_SIGNED_IN_USER = "signed_in_user"
        private const val KEY_TMDB_KEY = "tmdb_api_key"
        private const val KEY_OMDB_KEY = "omdb_api_key"
        private const val KEY_UPDATE_URL = "update_manifest_url"
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: AppSettingsRepository,
    private val metadataRepository: MetadataRepository,
    private val scraperRepository: ScraperRepository,
    private val adultPinManager: AdultPinManager,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val isAdultUnlocked: StateFlow<Boolean> = adultPinManager.isAdultUnlocked
    val scraperProviders: StateFlow<List<ScraperProviderConfig>> = scraperRepository.observeProviders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val isPinConfigured: Boolean
        get() = adultPinManager.isPinConfigured()

    fun setLanguage(language: AppLanguage) {
        settingsRepository.update { it.copy(language = language) }
        _statusMessage.value = "Language preference saved"
    }

    fun setImdbEnrichment(enabled: Boolean) {
        settingsRepository.update { it.copy(imdbEnrichmentEnabled = enabled) }
    }

    fun setAutoResume(enabled: Boolean) {
        settingsRepository.update { it.copy(autoResumePlayback = enabled) }
    }

    fun setLowRamBuffer(enabled: Boolean) {
        settingsRepository.update { it.copy(lowRamBufferMode = enabled) }
    }

    fun setHideWatchedItems(enabled: Boolean) {
        settingsRepository.update { it.copy(hideWatchedItems = enabled) }
        _statusMessage.value = if (enabled) "Watched items will be hidden from lists" else "Showing all items including watched"
    }

    fun signIn(userName: String) {
        val cleaned = userName.trim()
        if (cleaned.isBlank()) return
        settingsRepository.update { it.copy(signedInUserName = cleaned) }
        _statusMessage.value = "Signed in as $cleaned"
    }

    fun signOut() {
        settingsRepository.update { it.copy(signedInUserName = "") }
        _statusMessage.value = "Signed out"
    }

    fun saveOptionalKeys(tmdbKey: String, omdbKey: String) {
        settingsRepository.update {
            it.copy(
                optionalTmdbApiKey = tmdbKey.trim(),
                optionalOmdbApiKey = omdbKey.trim(),
            )
        }
        _statusMessage.value = "API keys saved locally"
    }

    fun clearMetadataCache() {
        viewModelScope.launch {
            metadataRepository.clearCache()
            _statusMessage.value = "IMDb & metadata cache cleared"
        }
    }

    fun importProvidersJson(rawJson: String) {
        viewModelScope.launch {
            val count = scraperRepository.importProvidersJson(rawJson)
            _statusMessage.value = if (count > 0) {
                "Imported $count JSON scraper provider(s)"
            } else {
                "Invalid or empty providers.json"
            }
        }
    }

    fun lockAdultSection() {
        adultPinManager.lock()
        _statusMessage.value = "Adult section locked"
    }
}
