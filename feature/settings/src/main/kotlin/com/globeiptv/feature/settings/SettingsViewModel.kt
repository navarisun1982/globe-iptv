package com.globeiptv.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.globeiptv.core.metadata.MetadataRepository
import com.globeiptv.core.model.AppLanguage
import com.globeiptv.core.model.AppSettings
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DefaultPlayerOption
import com.globeiptv.core.model.MetadataRecord
import com.globeiptv.core.model.ProviderResult
import com.globeiptv.core.model.ScraperExtractConfig
import com.globeiptv.core.model.ScraperProviderConfig
import com.globeiptv.core.model.ScraperSearchConfig
import com.globeiptv.core.model.SubtitleColorOption
import com.globeiptv.core.model.SubtitleSizeOption
import com.globeiptv.core.scraper.ProviderDiagnosticReport
import com.globeiptv.core.scraper.ProviderHealthReport
import com.globeiptv.core.scraper.ProviderHealthStatus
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
        val lang = runCatching {
            AppLanguage.valueOf(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.name) ?: AppLanguage.SYSTEM.name)
        }.getOrDefault(AppLanguage.SYSTEM)
        val player = runCatching {
            DefaultPlayerOption.valueOf(prefs.getString(KEY_DEFAULT_PLAYER, DefaultPlayerOption.INTERNAL_EXOPLAYER.name)!!)
        }.getOrDefault(DefaultPlayerOption.INTERNAL_EXOPLAYER)
        val subSize = runCatching {
            SubtitleSizeOption.valueOf(prefs.getString(KEY_SUB_SIZE, SubtitleSizeOption.MEDIUM.name)!!)
        }.getOrDefault(SubtitleSizeOption.MEDIUM)
        val subColor = runCatching {
            SubtitleColorOption.valueOf(prefs.getString(KEY_SUB_COLOR, SubtitleColorOption.WHITE.name)!!)
        }.getOrDefault(SubtitleColorOption.WHITE)
        val plan = runCatching {
            com.globeiptv.core.model.SubscriptionPlan.valueOf(
                prefs.getString(KEY_SUBSCRIPTION_PLAN, com.globeiptv.core.model.SubscriptionPlan.GUEST.name).orEmpty(),
            )
        }.getOrDefault(com.globeiptv.core.model.SubscriptionPlan.GUEST)

        return AppSettings(
            language = lang,
            hdPostersOnly = prefs.getBoolean(KEY_HD_POSTERS, true),
            imdbEnrichmentEnabled = prefs.getBoolean(KEY_IMDB_ENABLED, true),
            autoResumePlayback = prefs.getBoolean(KEY_AUTO_RESUME, true),
            autoPlayNextEpisode = prefs.getBoolean(KEY_AUTO_NEXT, true),
            lowRamBufferMode = prefs.getBoolean(KEY_LOW_RAM, true),
            hideWatchedItems = prefs.getBoolean(KEY_HIDE_WATCHED, true),
            hideWatchedEpisodes = prefs.getBoolean(KEY_HIDE_WATCHED_EP, false),
            showAdultZoneInMenu = prefs.getBoolean(KEY_SHOW_ADULT_MENU, true),
            defaultPlayer = player,
            seekStepSeconds = prefs.getInt(KEY_SEEK_STEP, 10),
            preferredAspectMode = prefs.getInt(KEY_ASPECT_MODE, 0),
            autoEnableSubtitles = prefs.getBoolean(KEY_AUTO_SUBS, true),
            subtitleLanguage = prefs.getString(KEY_SUB_LANG, "Arabic").orEmpty(),
            subtitleSize = subSize,
            subtitleColor = subColor,
            subtitleEncoding = prefs.getString(KEY_SUB_ENC, "UTF-8").orEmpty(),
            signedInUserName = prefs.getString(KEY_SIGNED_IN_USER, "").orEmpty(),
            isAdminSignedIn = prefs.getBoolean(KEY_IS_ADMIN, false),
            authToken = prefs.getString(KEY_AUTH_TOKEN, "").orEmpty(),
            subscriptionPlan = plan,
            planExpiresAt = prefs.getLong(KEY_PLAN_EXPIRES_AT, 0L),
            hasSeenAuthGate = prefs.getBoolean(KEY_HAS_SEEN_AUTH_GATE, false),
            optionalTmdbApiKey = prefs.getString(KEY_TMDB_KEY, "").orEmpty(),
            optionalOmdbApiKey = prefs.getString(KEY_OMDB_KEY, "").orEmpty(),
            updateManifestUrl = prefs.getString(KEY_UPDATE_URL, "").orEmpty(),
            traktClientId = prefs.getString(KEY_TRAKT_CLIENT_ID, "").orEmpty(),
            traktClientSecret = prefs.getString(KEY_TRAKT_CLIENT_SECRET, "").orEmpty(),
            traktAccessToken = prefs.getString(KEY_TRAKT_ACCESS_TOKEN, "").orEmpty(),
            traktRefreshToken = prefs.getString(KEY_TRAKT_REFRESH_TOKEN, "").orEmpty(),
            traktTokenExpiresAt = prefs.getLong(KEY_TRAKT_EXPIRES_AT, 0L),
            traktUsername = prefs.getString(KEY_TRAKT_USERNAME, "").orEmpty(),
            traktLastSyncedAt = prefs.getLong(KEY_TRAKT_LAST_SYNCED, 0L),
            traktPinnedListsCsv = prefs.getString(KEY_TRAKT_PINNED_LISTS, "").orEmpty(),
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs.edit()
            .putString(KEY_LANGUAGE, updated.language.name)
            .putBoolean(KEY_HD_POSTERS, updated.hdPostersOnly)
            .putBoolean(KEY_IMDB_ENABLED, updated.imdbEnrichmentEnabled)
            .putBoolean(KEY_AUTO_RESUME, updated.autoResumePlayback)
            .putBoolean(KEY_AUTO_NEXT, updated.autoPlayNextEpisode)
            .putBoolean(KEY_LOW_RAM, updated.lowRamBufferMode)
            .putBoolean(KEY_HIDE_WATCHED, updated.hideWatchedItems)
            .putBoolean(KEY_HIDE_WATCHED_EP, updated.hideWatchedEpisodes)
            .putBoolean(KEY_SHOW_ADULT_MENU, updated.showAdultZoneInMenu)
            .putString(KEY_DEFAULT_PLAYER, updated.defaultPlayer.name)
            .putInt(KEY_SEEK_STEP, updated.seekStepSeconds)
            .putInt(KEY_ASPECT_MODE, updated.preferredAspectMode)
            .putBoolean(KEY_AUTO_SUBS, updated.autoEnableSubtitles)
            .putString(KEY_SUB_LANG, updated.subtitleLanguage)
            .putString(KEY_SUB_SIZE, updated.subtitleSize.name)
            .putString(KEY_SUB_COLOR, updated.subtitleColor.name)
            .putString(KEY_SUB_ENC, updated.subtitleEncoding)
            .putString(KEY_SIGNED_IN_USER, updated.signedInUserName)
            .putBoolean(KEY_IS_ADMIN, updated.isAdminSignedIn)
            .putString(KEY_AUTH_TOKEN, updated.authToken)
            .putString(KEY_SUBSCRIPTION_PLAN, updated.subscriptionPlan.name)
            .putLong(KEY_PLAN_EXPIRES_AT, updated.planExpiresAt)
            .putBoolean(KEY_HAS_SEEN_AUTH_GATE, updated.hasSeenAuthGate)
            .putString(KEY_TMDB_KEY, updated.optionalTmdbApiKey)
            .putString(KEY_OMDB_KEY, updated.optionalOmdbApiKey)
            .putString(KEY_UPDATE_URL, updated.updateManifestUrl)
            .putString(KEY_TRAKT_CLIENT_ID, updated.traktClientId)
            .putString(KEY_TRAKT_CLIENT_SECRET, updated.traktClientSecret)
            .putString(KEY_TRAKT_ACCESS_TOKEN, updated.traktAccessToken)
            .putString(KEY_TRAKT_REFRESH_TOKEN, updated.traktRefreshToken)
            .putLong(KEY_TRAKT_EXPIRES_AT, updated.traktTokenExpiresAt)
            .putString(KEY_TRAKT_USERNAME, updated.traktUsername)
            .putLong(KEY_TRAKT_LAST_SYNCED, updated.traktLastSyncedAt)
            .putString(KEY_TRAKT_PINNED_LISTS, updated.traktPinnedListsCsv)
            .apply()
    }

    fun resetDefaults() {
        prefs.edit().clear().apply()
        _settings.value = AppSettings()
    }

    companion object {
        private const val KEY_LANGUAGE = "language"
        private const val KEY_HD_POSTERS = "hd_posters"
        private const val KEY_IMDB_ENABLED = "imdb_enrichment"
        private const val KEY_AUTO_RESUME = "auto_resume"
        private const val KEY_AUTO_NEXT = "auto_play_next"
        private const val KEY_LOW_RAM = "low_ram_buffer"
        private const val KEY_HIDE_WATCHED = "hide_watched"
        private const val KEY_HIDE_WATCHED_EP = "hide_watched_ep"
        private const val KEY_SHOW_ADULT_MENU = "show_adult_menu"
        private const val KEY_DEFAULT_PLAYER = "default_player"
        private const val KEY_SEEK_STEP = "seek_step_sec"
        private const val KEY_ASPECT_MODE = "aspect_mode"
        private const val KEY_AUTO_SUBS = "auto_subs"
        private const val KEY_SUB_LANG = "sub_lang"
        private const val KEY_SUB_SIZE = "sub_size"
        private const val KEY_SUB_COLOR = "sub_color"
        private const val KEY_SUB_ENC = "sub_enc"
        private const val KEY_SIGNED_IN_USER = "signed_in_user"
        private const val KEY_IS_ADMIN = "is_admin_signed_in"
        private const val KEY_AUTH_TOKEN = "auth_jwt_token"
        private const val KEY_SUBSCRIPTION_PLAN = "subscription_plan"
        private const val KEY_PLAN_EXPIRES_AT = "plan_expires_at"
        private const val KEY_HAS_SEEN_AUTH_GATE = "has_seen_auth_gate"
        private const val KEY_TMDB_KEY = "tmdb_api_key"
        private const val KEY_OMDB_KEY = "omdb_api_key"
        private const val KEY_UPDATE_URL = "update_manifest_url"
        private const val KEY_TRAKT_CLIENT_ID = "trakt_client_id"
        private const val KEY_TRAKT_CLIENT_SECRET = "trakt_client_secret"
        private const val KEY_TRAKT_ACCESS_TOKEN = "trakt_access_token"
        private const val KEY_TRAKT_REFRESH_TOKEN = "trakt_refresh_token"
        private const val KEY_TRAKT_EXPIRES_AT = "trakt_expires_at"
        private const val KEY_TRAKT_USERNAME = "trakt_username"
        private const val KEY_TRAKT_LAST_SYNCED = "trakt_last_synced"
        private const val KEY_TRAKT_PINNED_LISTS = "trakt_pinned_lists"
    }
}

data class TraktUiState(
    val isBusy: Boolean = false,
    val deviceCode: TraktDeviceCode? = null,
    val status: String? = null,
    val error: String? = null,
    val stats: TraktUserStats? = null,
)

data class AccountAuthUiState(
    val isBusy: Boolean = false,
    val error: String? = null,
    val info: String? = null,
)

data class AdminUsersUiState(
    val isLoading: Boolean = false,
    val total: Int = 0,
    val users: List<CloudUser> = emptyList(),
    val query: String = "",
    val error: String? = null,
)

data class ScraperImportUiState(
    val isLoading: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val lastSuccessCount: Int = 0,
    val successSeq: Int = 0,
)

data class ProviderLabUiState(
    val isOpen: Boolean = false,
    val draft: ScraperProviderConfig = defaultDraftProvider(),
    val autoDetectUrl: String = "",
    val testTitle: String = "Dune",
    val testYear: String = "2021",
    val testImdbId: String = "tt1160419",
    val testIsSeries: Boolean = false,
    val testSeason: String = "1",
    val testEpisode: String = "1",
    val isRunning: Boolean = false,
    val report: ProviderDiagnosticReport? = null,
    val generatedJson: String = "",
    val statusNote: String? = null,
) {
    companion object {
        fun defaultDraftProvider(): ScraperProviderConfig = ScraperProviderConfig(
            id = "custom_provider",
            name = "Custom Provider",
            enabled = true,
            priority = 10,
            supports = listOf("movie", "series"),
            baseUrl = "https://example.com",
            headers = mapOf(
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36",
                "Accept-Language" to "en-US,en;q=0.9",
            ),
            search = ScraperSearchConfig(
                urlTemplate = "{baseUrl}/?s={titleEncoded}",
                resultSelector = "article a[href]",
                hrefAttr = "href",
            ),
            extract = ScraperExtractConfig(
                mode = "webview_sniffer",
                streamSelector = "iframe[src]",
                streamAttr = "src",
                regexFallback = """(https?://[^"'\s]+(?:\.m3u8|\.mp4)[^"'\s]*)""",
            ),
        )
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: AppSettingsRepository,
    private val metadataRepository: MetadataRepository,
    private val scraperRepository: ScraperRepository,
    private val adultPinManager: AdultPinManager,
    private val cloudAuthClient: CloudAuthClient,
    private val cloudSyncManager: CloudSyncManager,
    private val traktSyncManager: TraktSyncManager,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val isAdultUnlocked: StateFlow<Boolean> = adultPinManager.isAdultUnlocked
    val scraperProviders: StateFlow<List<ScraperProviderConfig>> = scraperRepository.observeProviders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _providerTestResults = MutableStateFlow<Map<String, String>>(emptyMap())
    val providerTestResults: StateFlow<Map<String, String>> = _providerTestResults.asStateFlow()

    private val _providerHealth = MutableStateFlow<Map<String, ProviderHealthReport>>(emptyMap())
    val providerHealth: StateFlow<Map<String, ProviderHealthReport>> = _providerHealth.asStateFlow()

    private val _isCheckingProvidersHealth = MutableStateFlow(false)
    val isCheckingProvidersHealth: StateFlow<Boolean> = _isCheckingProvidersHealth.asStateFlow()

    private val _scraperImportState = MutableStateFlow(ScraperImportUiState())
    val scraperImportState: StateFlow<ScraperImportUiState> = _scraperImportState.asStateFlow()

    private val _providerLab = MutableStateFlow(ProviderLabUiState())
    val providerLab: StateFlow<ProviderLabUiState> = _providerLab.asStateFlow()

    private val _isPublishingToGitHub = MutableStateFlow(false)
    val isPublishingToGitHub: StateFlow<Boolean> = _isPublishingToGitHub.asStateFlow()

    private val _githubPublishStatus = MutableStateFlow<String?>(null)
    val githubPublishStatus: StateFlow<String?> = _githubPublishStatus.asStateFlow()

    private val _authUiState = MutableStateFlow(AccountAuthUiState())
    val authUiState: StateFlow<AccountAuthUiState> = _authUiState.asStateFlow()

    private val _adminUsersState = MutableStateFlow(AdminUsersUiState())
    val adminUsersState: StateFlow<AdminUsersUiState> = _adminUsersState.asStateFlow()

    private val _traktUiState = MutableStateFlow(TraktUiState())
    val traktUiState: StateFlow<TraktUiState> = _traktUiState.asStateFlow()

    private var traktPollJob: kotlinx.coroutines.Job? = null

    init {
        refreshTraktStats()
    }

    fun refreshTraktStats() {
        viewModelScope.launch {
            val loaded = runCatching { traktSyncManager.fetchUserStats() }.getOrNull()
            if (loaded != null) {
                _traktUiState.value = _traktUiState.value.copy(stats = loaded)
            }
        }
    }

    val isPinConfigured: Boolean
        get() = adultPinManager.isPinConfigured()

    fun setLanguage(language: AppLanguage) {
        settingsRepository.update { it.copy(language = language) }
        _statusMessage.value = "Language saved"
    }

    fun setHdPostersOnly(enabled: Boolean) = settingsRepository.update { it.copy(hdPostersOnly = enabled) }
    fun setImdbEnrichment(enabled: Boolean) = settingsRepository.update { it.copy(imdbEnrichmentEnabled = enabled) }
    fun setAutoResume(enabled: Boolean) = settingsRepository.update { it.copy(autoResumePlayback = enabled) }
    fun setAutoPlayNextEpisode(enabled: Boolean) = settingsRepository.update { it.copy(autoPlayNextEpisode = enabled) }
    fun setLowRamBuffer(enabled: Boolean) = settingsRepository.update { it.copy(lowRamBufferMode = enabled) }
    fun setHideWatchedItems(enabled: Boolean) = settingsRepository.update { it.copy(hideWatchedItems = enabled) }
    fun setHideWatchedEpisodes(enabled: Boolean) = settingsRepository.update { it.copy(hideWatchedEpisodes = enabled) }
    fun setShowAdultZoneInMenu(enabled: Boolean) = settingsRepository.update { it.copy(showAdultZoneInMenu = enabled) }

    fun cycleDefaultPlayer() {
        val next = if (settings.value.defaultPlayer == DefaultPlayerOption.INTERNAL_EXOPLAYER) {
            DefaultPlayerOption.EXTERNAL_PLAYER
        } else {
            DefaultPlayerOption.INTERNAL_EXOPLAYER
        }
        settingsRepository.update { it.copy(defaultPlayer = next) }
    }

    fun cycleSeekStep() {
        val next = when (settings.value.seekStepSeconds) {
            10 -> 15
            15 -> 30
            else -> 10
        }
        settingsRepository.update { it.copy(seekStepSeconds = next) }
    }

    fun cycleAspectMode() {
        val next = (settings.value.preferredAspectMode + 1) % 3
        settingsRepository.update { it.copy(preferredAspectMode = next) }
    }

    fun setAutoEnableSubtitles(enabled: Boolean) = settingsRepository.update { it.copy(autoEnableSubtitles = enabled) }

    fun setDefaultPlayer(player: DefaultPlayerOption) = settingsRepository.update { it.copy(defaultPlayer = player) }

    fun setSubtitleLanguage(lang: String) = settingsRepository.update { it.copy(subtitleLanguage = lang) }

    fun setSubtitleSize(size: SubtitleSizeOption) = settingsRepository.update { it.copy(subtitleSize = size) }

    fun setSubtitleColor(color: SubtitleColorOption) = settingsRepository.update { it.copy(subtitleColor = color) }

    fun cycleSubtitleLanguage() {
        val langs = listOf("Arabic", "English", "French", "Auto")
        val idx = langs.indexOf(settings.value.subtitleLanguage).let { if (it < 0) 0 else (it + 1) % langs.size }
        settingsRepository.update { it.copy(subtitleLanguage = langs[idx]) }
    }

    fun cycleSubtitleSize() {
        val values = SubtitleSizeOption.entries
        val next = values[(values.indexOf(settings.value.subtitleSize) + 1) % values.size]
        settingsRepository.update { it.copy(subtitleSize = next) }
    }

    fun cycleSubtitleColor() {
        val values = SubtitleColorOption.entries
        val next = values[(values.indexOf(settings.value.subtitleColor) + 1) % values.size]
        settingsRepository.update { it.copy(subtitleColor = next) }
    }

    fun cycleSubtitleEncoding() {
        val next = if (settings.value.subtitleEncoding == "UTF-8") "Windows-1256 (Arabic)" else "UTF-8"
        settingsRepository.update { it.copy(subtitleEncoding = next) }
    }

    fun loginOnline(username: String, password: String) {
        val cleanUser = username.trim()
        if (cleanUser.isBlank() || password.isBlank()) {
            _authUiState.value = AccountAuthUiState(error = "Enter username and password")
            return
        }
        viewModelScope.launch {
            _authUiState.value = AccountAuthUiState(isBusy = true)
            val res = cloudAuthClient.login(cleanUser, password)
            if (res.ok && res.user != null) {
                settingsRepository.update {
                    it.copy(
                        signedInUserName = res.user.username,
                        isAdminSignedIn = res.user.isAdmin,
                        authToken = res.token,
                        subscriptionPlan = com.globeiptv.core.model.SubscriptionPlan.fromRemote(res.user.plan),
                        planExpiresAt = res.user.planExpiresAt,
                        hasSeenAuthGate = true,
                    )
                }
                val note = if (res.user.isAdmin) {
                    "✓ Signed in as Admin (${res.user.username}) — Provider Lab & User Management unlocked"
                } else {
                    "✓ Signed in as ${res.user.username}"
                }
                _authUiState.value = AccountAuthUiState(info = note)
                _statusMessage.value = note
                cloudSyncManager.pullInBackground { traktSyncManager.syncInBackgroundIfConnected() }
                if (res.user.isAdmin) loadAdminUsers()
            } else {
                _authUiState.value = AccountAuthUiState(error = res.error ?: "Login failed")
            }
        }
    }

    fun registerOnline(username: String, password: String, displayName: String = username) {
        val cleanUser = username.trim()
        if (cleanUser.length < 3 || password.length < 4) {
            _authUiState.value = AccountAuthUiState(error = "Username (3+ chars) & Password (4+ chars) required")
            return
        }
        viewModelScope.launch {
            _authUiState.value = AccountAuthUiState(isBusy = true)
            val res = cloudAuthClient.register(cleanUser, password, displayName)
            if (res.ok && res.user != null) {
                settingsRepository.update {
                    it.copy(
                        signedInUserName = res.user.username,
                        isAdminSignedIn = res.user.isAdmin,
                        authToken = res.token,
                        subscriptionPlan = com.globeiptv.core.model.SubscriptionPlan.fromRemote(res.user.plan),
                        planExpiresAt = res.user.planExpiresAt,
                        hasSeenAuthGate = true,
                    )
                }
                val note = "✓ Account created & signed in as ${res.user.username}"
                _authUiState.value = AccountAuthUiState(info = note)
                _statusMessage.value = note
                cloudSyncManager.schedulePushAsync(debounceMs = 500L)
                cloudSyncManager.pushTraktToCloudAsync()
            } else {
                _authUiState.value = AccountAuthUiState(error = res.error ?: "Registration failed")
            }
        }
    }

    fun refreshOnlineSession() {
        val token = settings.value.authToken
        if (token.isBlank()) return
        viewModelScope.launch {
            val res = cloudAuthClient.fetchMe(token)
            if (settings.value.authToken != token) return@launch
            if (res.ok && res.user != null) {
                settingsRepository.update {
                    it.copy(
                        signedInUserName = res.user.username,
                        isAdminSignedIn = res.user.isAdmin,
                        subscriptionPlan = com.globeiptv.core.model.SubscriptionPlan.fromRemote(res.user.plan),
                        planExpiresAt = res.user.planExpiresAt,
                    )
                }
                cloudSyncManager.pullInBackground { traktSyncManager.syncInBackgroundIfConnected() }
                if (res.user.isAdmin) loadAdminUsers(_adminUsersState.value.query)
            } else if (res.statusCode == 401 || res.statusCode == 403) {
                settingsRepository.update {
                    it.copy(
                        signedInUserName = "",
                        isAdminSignedIn = false,
                        authToken = "",
                        subscriptionPlan = com.globeiptv.core.model.SubscriptionPlan.GUEST,
                        planExpiresAt = 0L,
                    )
                }
                _providerLab.value = _providerLab.value.copy(isOpen = false)
                _adminUsersState.value = AdminUsersUiState()
                _authUiState.value = AccountAuthUiState(error = res.error ?: "Session expired")
            }
        }
    }

    fun syncCloudNow() {
        if (settings.value.authToken.isBlank()) {
            _authUiState.value = AccountAuthUiState(error = "Sign in first to sync")
            return
        }
        viewModelScope.launch {
            _authUiState.value = AccountAuthUiState(isBusy = true, info = "Syncing with Cloudflare D1...")
            cloudSyncManager.syncNowTwoWay()
                .onSuccess { s ->
                    if (s.traktConnected) {
                        traktSyncManager.syncInBackgroundIfConnected()
                    }
                    val traktTag = if (s.traktConnected) " • Trakt synced" else ""
                    val msg = "✓ Cloud Sync complete (${s.favoritesCount} favorites • ${s.watchedCount} watched$traktTag)"
                    _authUiState.value = AccountAuthUiState(info = msg)
                    _statusMessage.value = msg
                }
                .onFailure { err ->
                    _authUiState.value = AccountAuthUiState(error = err.message ?: "Cloud sync failed")
                }
        }
    }

    fun changeOnlinePassword(currentPassword: String, newPassword: String) {
        val token = settings.value.authToken
        if (token.isBlank()) {
            _authUiState.value = AccountAuthUiState(error = "Sign in first")
            return
        }
        if (newPassword.length < 4) {
            _authUiState.value = AccountAuthUiState(error = "New password must be at least 4 characters")
            return
        }
        viewModelScope.launch {
            _authUiState.value = AccountAuthUiState(isBusy = true)
            cloudAuthClient.changePassword(token, currentPassword, newPassword)
                .onSuccess {
                    _authUiState.value = AccountAuthUiState(info = "✓ Password updated in Cloudflare D1")
                    _statusMessage.value = "✓ Password updated"
                }
                .onFailure { err ->
                    _authUiState.value = AccountAuthUiState(error = err.message ?: "Password update failed")
                }
        }
    }

    fun loadAdminUsers(query: String = "") {
        val token = settings.value.authToken
        if (!settings.value.isAdminSignedIn || token.isBlank()) return
        viewModelScope.launch {
            _adminUsersState.value = _adminUsersState.value.copy(isLoading = true, query = query, error = null)
            val page = cloudAuthClient.listUsers(token, query = query)
            _adminUsersState.value = AdminUsersUiState(
                isLoading = false,
                total = page.total,
                users = page.users,
                query = query,
                error = page.error,
            )
        }
    }

    fun setAdminUserActive(userId: Long, isActive: Boolean) {
        val token = settings.value.authToken
        if (!settings.value.isAdminSignedIn || token.isBlank()) return
        viewModelScope.launch {
            cloudAuthClient.setUserActive(token, userId, isActive)
                .onSuccess {
                    _statusMessage.value = if (isActive) "✓ User activated" else "✓ User suspended"
                    loadAdminUsers(_adminUsersState.value.query)
                }
                .onFailure { err ->
                    _adminUsersState.value = _adminUsersState.value.copy(error = err.message)
                }
        }
    }

    fun setAdminUserRole(userId: Long, makeAdmin: Boolean) {
        val token = settings.value.authToken
        if (!settings.value.isAdminSignedIn || token.isBlank()) return
        viewModelScope.launch {
            val role = if (makeAdmin) "admin" else "user"
            cloudAuthClient.setUserRole(token, userId, role)
                .onSuccess {
                    _statusMessage.value = "✓ Role updated to $role"
                    loadAdminUsers(_adminUsersState.value.query)
                }
                .onFailure { err ->
                    _adminUsersState.value = _adminUsersState.value.copy(error = err.message)
                }
        }
    }

    fun deleteAdminUser(userId: Long) {
        val token = settings.value.authToken
        if (!settings.value.isAdminSignedIn || token.isBlank()) return
        viewModelScope.launch {
            cloudAuthClient.deleteUser(token, userId)
                .onSuccess {
                    _statusMessage.value = "✓ User deleted"
                    loadAdminUsers(_adminUsersState.value.query)
                }
                .onFailure { err ->
                    _adminUsersState.value = _adminUsersState.value.copy(error = err.message)
                }
        }
    }

    fun markAuthGateSeen() {
        settingsRepository.update { it.copy(hasSeenAuthGate = true) }
    }

    fun adminSetUserPlan(userId: Long, plan: String, durationDays: Int = 30) {
        val token = settings.value.authToken
        if (token.isBlank() || !settings.value.isAdminSignedIn) return
        viewModelScope.launch {
            cloudAuthClient.adminSetUserPlan(token, userId, plan, durationDays)
                .onSuccess {
                    _statusMessage.value = "✓ Plan updated to ${plan.uppercase()}"
                    loadAdminUsers(_adminUsersState.value.query)
                }
                .onFailure { err ->
                    _adminUsersState.value = _adminUsersState.value.copy(error = err.message)
                }
        }
    }

    fun signOut() {
        cloudSyncManager.cancelPending()
        settingsRepository.update {
            it.copy(
                signedInUserName = "",
                isAdminSignedIn = false,
                authToken = "",
                subscriptionPlan = com.globeiptv.core.model.SubscriptionPlan.GUEST,
                planExpiresAt = 0L,
            )
        }
        _providerLab.value = _providerLab.value.copy(isOpen = false)
        _adminUsersState.value = AdminUsersUiState()
        _authUiState.value = AccountAuthUiState(info = "Signed out")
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

    fun resetAllSettings() {
        settingsRepository.resetDefaults()
        _statusMessage.value = "All settings reset to defaults"
    }

    fun importProvidersJson(rawJson: String) {
        if (rawJson.isBlank()) {
            _scraperImportState.value = ScraperImportUiState(
                isLoading = false,
                message = "Please paste JSON content or pick a .json file first.",
                isError = true,
            )
            return
        }
        viewModelScope.launch {
            _scraperImportState.value = ScraperImportUiState(
                isLoading = true,
                message = "Parsing providers.json...",
                isError = false,
                successSeq = _scraperImportState.value.successSeq,
            )
            runCatching { scraperRepository.importProvidersJson(rawJson) }
                .onSuccess { count ->
                    val msg = "✓ Imported $count JSON scraper provider(s)"
                    _scraperImportState.value = ScraperImportUiState(
                        isLoading = false,
                        message = msg,
                        isError = false,
                        lastSuccessCount = count,
                        successSeq = _scraperImportState.value.successSeq + 1,
                    )
                    _statusMessage.value = msg
                }
                .onFailure { err ->
                    val reason = err.message ?: "Invalid or empty providers.json"
                    _scraperImportState.value = ScraperImportUiState(
                        isLoading = false,
                        message = "JSON parse failed: $reason",
                        isError = true,
                        successSeq = _scraperImportState.value.successSeq,
                    )
                    _statusMessage.value = "JSON parse failed: $reason"
                }
        }
    }

    fun syncDefaultProvidersNow() {
        importProvidersFromUrl(com.globeiptv.core.scraper.ScraperRepository.DEFAULT_PROVIDERS_URL)
    }

    fun importProvidersFromUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            _scraperImportState.value = ScraperImportUiState(
                isLoading = false,
                message = "Please enter a providers.json URL (http:// or https://).",
                isError = true,
                successSeq = _scraperImportState.value.successSeq,
            )
            return
        }
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            _scraperImportState.value = ScraperImportUiState(
                isLoading = false,
                message = "Invalid URL: must start with http:// or https://",
                isError = true,
                successSeq = _scraperImportState.value.successSeq,
            )
            return
        }
        viewModelScope.launch {
            _scraperImportState.value = ScraperImportUiState(
                isLoading = true,
                message = "Fetching & validating providers.json...",
                isError = false,
                successSeq = _scraperImportState.value.successSeq,
            )
            _statusMessage.value = "Fetching providers.json..."
            scraperRepository.importProvidersFromUrl(trimmed)
                .onSuccess { count ->
                    val msg = "✓ Imported $count provider(s) from URL"
                    _scraperImportState.value = ScraperImportUiState(
                        isLoading = false,
                        message = msg,
                        isError = false,
                        lastSuccessCount = count,
                        successSeq = _scraperImportState.value.successSeq + 1,
                    )
                    _statusMessage.value = msg
                }
                .onFailure { err ->
                    val reason = err.message ?: err::class.simpleName ?: "Unknown network/JSON error"
                    val msg = "Import failed: $reason"
                    _scraperImportState.value = ScraperImportUiState(
                        isLoading = false,
                        message = msg,
                        isError = true,
                        successSeq = _scraperImportState.value.successSeq,
                    )
                    _statusMessage.value = msg
                }
        }
    }

    fun installPublicDomainDemo() {
        viewModelScope.launch {
            _scraperImportState.value = ScraperImportUiState(
                isLoading = true,
                message = "Installing Public-Domain demo provider...",
                isError = false,
                successSeq = _scraperImportState.value.successSeq,
            )
            runCatching { scraperRepository.installPublicDomainDemoProvider() }
                .onSuccess { count ->
                    val msg = "✓ Installed Public-Domain demo provider ($count)"
                    _scraperImportState.value = ScraperImportUiState(
                        isLoading = false,
                        message = msg,
                        isError = false,
                        lastSuccessCount = count,
                        successSeq = _scraperImportState.value.successSeq + 1,
                    )
                    _statusMessage.value = msg
                }
                .onFailure { err ->
                    val msg = "Failed to install demo: ${err.message ?: "Unknown error"}"
                    _scraperImportState.value = ScraperImportUiState(
                        isLoading = false,
                        message = msg,
                        isError = true,
                        successSeq = _scraperImportState.value.successSeq,
                    )
                    _statusMessage.value = msg
                }
        }
    }

    fun toggleProviderEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { scraperRepository.setEnabled(id, enabled) }
    }

    fun deleteProvider(id: String) {
        viewModelScope.launch {
            scraperRepository.deleteProvider(id)
            _providerTestResults.value = _providerTestResults.value - id
            _statusMessage.value = "Provider removed"
        }
    }

    fun testProvider(provider: ScraperProviderConfig) {
        viewModelScope.launch {
            _providerTestResults.value = _providerTestResults.value + (provider.id to "Testing...")
            val result = scraperRepository.testProvider(provider)
            val label = when (result) {
                is ProviderResult.Success -> "✓ OK (${result.candidates.size} stream(s))"
                is ProviderResult.Empty -> "No match on test title"
                is ProviderResult.Blocked -> "Blocked (${result.reason})"
                is ProviderResult.Error -> "Error: ${result.message}"
            }
            _providerTestResults.value = _providerTestResults.value + (provider.id to label)
        }
    }

    fun checkAllProvidersHealth() {
        val list = scraperProviders.value
        if (list.isEmpty() || _isCheckingProvidersHealth.value) return
        viewModelScope.launch {
            _isCheckingProvidersHealth.value = true
            _providerHealth.value = list.associate { p ->
                p.id to ProviderHealthReport(
                    providerId = p.id,
                    status = ProviderHealthStatus.CHECKING,
                    detail = "Checking...",
                )
            }
            try {
                scraperRepository.checkAllProvidersHealthFlow(list).collect { report ->
                    _providerHealth.value = _providerHealth.value + (report.providerId to report)
                }
            } finally {
                _isCheckingProvidersHealth.value = false
            }
        }
    }

    fun disableDownProviders() {
        val healthMap = _providerHealth.value
        val downIds = scraperProviders.value
            .filter { p ->
                p.enabled && healthMap[p.id]?.status in setOf(
                    ProviderHealthStatus.DOWN,
                    ProviderHealthStatus.BLOCKED,
                )
            }
            .map { it.id }
        if (downIds.isEmpty()) return
        viewModelScope.launch {
            downIds.forEach { scraperRepository.setEnabled(it, false) }
            _statusMessage.value = "Disabled ${downIds.size} down/blocked provider(s)"
        }
    }

    fun lockAdultSection() {
        adultPinManager.lock()
        _statusMessage.value = "Adult section locked"
    }

    // ── ADMIN PROVIDER LAB (Auto-Detector + Step-by-Step Trace + Live Editor + JSON Export) ──

    fun openProviderLab(existing: ScraperProviderConfig? = null) {
        val draft = existing ?: ProviderLabUiState.defaultDraftProvider()
        _providerLab.value = _providerLab.value.copy(
            isOpen = true,
            draft = draft,
            report = null,
            generatedJson = scraperRepository.formatProviderAsJson(draft),
            statusNote = null,
        )
    }

    fun closeProviderLab() {
        _providerLab.value = _providerLab.value.copy(isOpen = false)
    }

    fun updateLabDraft(transform: (ScraperProviderConfig) -> ScraperProviderConfig) {
        val updated = transform(_providerLab.value.draft)
        _providerLab.value = _providerLab.value.copy(
            draft = updated,
            generatedJson = scraperRepository.formatProviderAsJson(updated),
        )
    }

    fun updateLabInputs(
        autoDetectUrl: String = _providerLab.value.autoDetectUrl,
        testTitle: String = _providerLab.value.testTitle,
        testYear: String = _providerLab.value.testYear,
        testImdbId: String = _providerLab.value.testImdbId,
        testIsSeries: Boolean = _providerLab.value.testIsSeries,
        testSeason: String = _providerLab.value.testSeason,
        testEpisode: String = _providerLab.value.testEpisode,
    ) {
        _providerLab.value = _providerLab.value.copy(
            autoDetectUrl = autoDetectUrl,
            testTitle = testTitle,
            testYear = testYear,
            testImdbId = testImdbId,
            testIsSeries = testIsSeries,
            testSeason = testSeason,
            testEpisode = testEpisode,
        )
    }

    fun runLabDiagnostic() {
        val lab = _providerLab.value
        val title = lab.testTitle.trim().ifBlank { "Dune" }
        val year = lab.testYear.trim().toIntOrNull()
        val imdb = lab.testImdbId.trim().takeIf { it.startsWith("tt") }
        val season = lab.testSeason.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        val episode = lab.testEpisode.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        val meta = MetadataRecord(
            cacheKey = "lab|$title|${year ?: 0}",
            normalizedTitle = title.lowercase(),
            year = year,
            contentType = if (lab.testIsSeries) ContentType.SERIES_EPISODE else ContentType.MOVIE,
            displayTitle = title,
            imdbId = imdb,
        )

        viewModelScope.launch {
            _providerLab.value = _providerLab.value.copy(isRunning = true, report = null, statusNote = "Running step-by-step trace...")
            val report = scraperRepository.diagnoseProvider(
                provider = lab.draft,
                metadata = meta,
                season = season,
                episode = episode,
                runProbe = true,
            )
            val summary = when (val r = report.result) {
                is ProviderResult.Success -> "✓ Playable (${r.candidates.size} stream(s) verified)"
                is ProviderResult.Blocked -> "Blocked: ${r.reason}"
                is ProviderResult.Error -> "Error: ${r.message}"
                is ProviderResult.Empty -> "No streams found — check trace steps below"
            }
            _providerLab.value = _providerLab.value.copy(
                isRunning = false,
                report = report,
                generatedJson = scraperRepository.formatProviderAsJson(lab.draft),
                statusNote = summary,
            )
        }
    }

    fun runLabAutoDetect() {
        val lab = _providerLab.value
        val url = lab.autoDetectUrl.trim()
        if (url.isBlank()) {
            _providerLab.value = lab.copy(statusNote = "Paste a site, search, or embed URL first")
            return
        }
        val title = lab.testTitle.trim().ifBlank { if (lab.testIsSeries) "Stranger Things" else "Dune" }
        val year = lab.testYear.trim().toIntOrNull()
        val imdb = lab.testImdbId.trim().takeIf { it.startsWith("tt") }
        val season = lab.testSeason.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        val episode = lab.testEpisode.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1

        viewModelScope.launch {
            _providerLab.value = _providerLab.value.copy(isRunning = true, report = null, statusNote = "Auto-detecting site structure & streams...")
            val report = scraperRepository.autoDetectProvider(
                rawUrl = url,
                sampleTitle = title,
                sampleYear = year,
                sampleImdbId = imdb,
                isSeries = lab.testIsSeries,
                sampleSeason = season,
                sampleEpisode = episode,
            )
            val nextDraft = report.suggestedConfig ?: _providerLab.value.draft
            val summary = when (val r = report.result) {
                is ProviderResult.Success -> "✓ Auto-detected '${nextDraft.extract.mode}' with ${r.candidates.size} stream(s)!"
                is ProviderResult.Blocked -> "Site blocked (${r.reason}) — cannot scrape"
                is ProviderResult.Error -> "Auto-detect error: ${r.message}"
                is ProviderResult.Empty -> "Suggested '${nextDraft.extract.mode}' config — review & test"
            }
            _providerLab.value = _providerLab.value.copy(
                isRunning = false,
                draft = nextDraft,
                report = report,
                generatedJson = scraperRepository.formatProviderAsJson(nextDraft),
                statusNote = summary,
            )
        }
    }

    fun saveLabDraft() {
        val draft = _providerLab.value.draft
        viewModelScope.launch {
            scraperRepository.saveProvider(draft)
            val formatted = scraperRepository.formatProviderAsJson(draft)
            _providerLab.value = _providerLab.value.copy(
                generatedJson = formatted,
                statusNote = "✓ Saved '${draft.name}' to app providers! Copy the JSON below to add to providers.json.",
            )
            _statusMessage.value = "✓ Saved provider '${draft.name}'"
        }
    }

    fun buildFullProvidersFileJson(): String {
        val currentList = scraperProviders.value
        val draft = _providerLab.value.draft
        val merged = if (_providerLab.value.isOpen) {
            (currentList.filterNot { it.id == draft.id } + draft).sortedBy { it.priority }
        } else {
            currentList
        }
        return scraperRepository.formatProvidersFileJson(merged)
    }

    fun buildSelectedProvidersFileJson(selectedIds: Set<String>): String {
        val currentList = scraperProviders.value
        val selected = if (selectedIds.isEmpty()) {
            currentList
        } else {
            currentList.filter { it.id in selectedIds }
        }.sortedBy { it.priority }
        return scraperRepository.formatProvidersFileJson(selected)
    }

    fun publishProvidersToGitHub(selectedIds: Set<String> = emptySet()) {
        val s = settingsRepository.settings.value
        if (!s.isAdminSignedIn || s.authToken.isBlank()) {
            _githubPublishStatus.value = "Admin sign-in required to publish to GitHub"
            return
        }
        if (_isPublishingToGitHub.value) return
        val jsonOut = if (selectedIds.isNotEmpty()) {
            buildSelectedProvidersFileJson(selectedIds)
        } else {
            buildFullProvidersFileJson()
        }
        viewModelScope.launch {
            _isPublishingToGitHub.value = true
            _githubPublishStatus.value = "Publishing providers.json to GitHub..."
            cloudAuthClient.publishProvidersToGitHub(
                token = s.authToken,
                providersJson = jsonOut,
            ).onSuccess { msg ->
                _githubPublishStatus.value = msg
                _statusMessage.value = msg
            }.onFailure { err ->
                val msg = "✗ ${err.message ?: "Publish failed"}"
                _githubPublishStatus.value = msg
                _statusMessage.value = msg
            }
            _isPublishingToGitHub.value = false
        }
    }

    fun saveTraktCredentials(clientId: String, clientSecret: String, username: String = "") {
        settingsRepository.update {
            it.copy(
                traktClientId = clientId.trim(),
                traktClientSecret = clientSecret.trim(),
                traktUsername = username.trim().ifBlank { it.traktUsername },
            )
        }
        _traktUiState.value = _traktUiState.value.copy(
            status = "✓ Trakt ID saved",
            error = null,
        )
        _statusMessage.value = "✓ Trakt credentials saved"
    }

    fun startTraktDeviceLogin(clientId: String = "", clientSecret: String = "") {
        val cleanId = traktSyncManager.effectiveClientId(clientId)
        val cleanSecret = clientSecret.trim()
        settingsRepository.update {
            it.copy(traktClientId = cleanId, traktClientSecret = cleanSecret)
        }
        traktPollJob?.cancel()
        traktPollJob = viewModelScope.launch {
            _traktUiState.value = TraktUiState(isBusy = true, status = "Requesting Trakt activation code...")
            val codeResult = traktSyncManager.requestDeviceCode(cleanId)
            val code = codeResult.getOrElse { err ->
                _traktUiState.value = TraktUiState(error = err.message ?: "Failed to start Trakt login")
                return@launch
            }
            _traktUiState.value = TraktUiState(
                isBusy = true,
                deviceCode = code,
                status = "Go to ${code.verificationUrl} and enter code: ${code.userCode}",
            )
            val deadlineMs = System.currentTimeMillis() + code.expiresIn * 1_000L
            var pollDelayMs = code.interval * 1_000L
            while (System.currentTimeMillis() < deadlineMs) {
                kotlinx.coroutines.delay(pollDelayMs)
                val poll = traktSyncManager.pollDeviceTokenOnce(cleanId, cleanSecret, code.deviceCode)
                when (poll.status) {
                    TraktPollStatus.PENDING -> Unit
                    TraktPollStatus.SLOW_DOWN -> pollDelayMs += 2_000L
                    TraktPollStatus.AUTHORIZED -> {
                        _traktUiState.value = TraktUiState(
                            isBusy = true,
                            status = "✓ Connected as @${poll.username.orEmpty()}. Syncing watched history...",
                        )
                        val syncRes = traktSyncManager.syncNow()
                        val stats = runCatching { traktSyncManager.fetchUserStats() }.getOrNull()
                        syncRes.onSuccess { summary ->
                            _traktUiState.value = TraktUiState(
                                isBusy = false,
                                status = "✓ Connected & synced (${summary.pulledMovies} movies, ${summary.pulledShows} eps, ${summary.pulledPlayback} in-progress)",
                                stats = stats,
                            )
                        }.onFailure { err ->
                            _traktUiState.value = TraktUiState(
                                isBusy = false,
                                status = "✓ Connected as @${poll.username.orEmpty()}",
                                error = err.message,
                                stats = stats,
                            )
                        }
                        return@launch
                    }
                    TraktPollStatus.EXPIRED, TraktPollStatus.DENIED, TraktPollStatus.ERROR -> {
                        _traktUiState.value = TraktUiState(error = poll.error ?: "Trakt login failed")
                        return@launch
                    }
                }
            }
            _traktUiState.value = TraktUiState(error = "Activation code expired. Try again.")
        }
    }

    fun cancelTraktDeviceLogin() {
        traktPollJob?.cancel()
        traktPollJob = null
        _traktUiState.value = TraktUiState()
    }

    fun syncTraktNow(clientId: String? = null, clientSecret: String? = null, username: String? = null) {
        if (!clientId.isNullOrBlank() || !clientSecret.isNullOrBlank() || !username.isNullOrBlank()) {
            settingsRepository.update {
                it.copy(
                    traktClientId = clientId?.trim()?.ifBlank { it.traktClientId } ?: it.traktClientId,
                    traktClientSecret = clientSecret?.trim()?.ifBlank { it.traktClientSecret } ?: it.traktClientSecret,
                    traktUsername = username?.trim()?.ifBlank { it.traktUsername } ?: it.traktUsername,
                )
            }
        }
        viewModelScope.launch {
            _traktUiState.value = _traktUiState.value.copy(isBusy = true, error = null, status = "Syncing with Trakt.tv...")
            traktSyncManager.syncNow().onSuccess { summary ->
                val stats = runCatching { traktSyncManager.fetchUserStats() }.getOrNull() ?: _traktUiState.value.stats
                val msg = "✓ Trakt synced: ${summary.pulledMovies} movies, ${summary.pulledShows} eps, ${summary.pulledWatchlist} watchlist, ${summary.pulledPlayback} in-progress"
                _traktUiState.value = TraktUiState(isBusy = false, status = msg, stats = stats)
                _statusMessage.value = msg
            }.onFailure { err ->
                val msg = err.message ?: "Trakt sync failed"
                _traktUiState.value = TraktUiState(isBusy = false, error = msg)
                _statusMessage.value = "✗ $msg"
            }
        }
    }

    fun disconnectTrakt() {
        traktPollJob?.cancel()
        traktPollJob = null
        traktSyncManager.disconnect()
        _traktUiState.value = TraktUiState(status = "Trakt disconnected")
    }
}
