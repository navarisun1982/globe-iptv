package com.globeiptv.feature.settings

import com.globeiptv.core.database.ContinueWatchingDao
import com.globeiptv.core.database.ContinueWatchingEntity
import com.globeiptv.core.database.FavoriteDao
import com.globeiptv.core.database.FavoriteItemEntity
import com.globeiptv.core.database.WatchedDao
import com.globeiptv.core.database.WatchedItemEntity
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoveryCategory
import com.globeiptv.core.model.DiscoveryItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

data class TraktDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresIn: Int,
    val interval: Int,
)

data class TraktSyncSummary(
    val pulledMovies: Int = 0,
    val pulledShows: Int = 0,
    val pulledPlayback: Int = 0,
    val pulledWatchlist: Int = 0,
    val pushedWatched: Int = 0,
)

data class TraktCalendarEpisode(
    val showTitle: String,
    val episodeTitle: String,
    val season: Int,
    val episode: Int,
    val airDate: String,
    val isUpcoming: Boolean,
    val discoveryId: String,
    val imdbId: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: Int? = null,
)

data class TraktListSummary(
    val listKey: String,
    val ownerSlug: String,
    val listId: String,
    val name: String,
    val description: String = "",
    val itemCount: Int = 0,
    val isPersonal: Boolean = false,
)

data class TraktRatingPrompt(
    val title: String,
    val imdbId: String,
    val isSeries: Boolean,
)

data class TraktUserStats(
    val moviesWatched: Int = 0,
    val showsWatched: Int = 0,
    val episodesWatched: Int = 0,
    val totalMinutes: Long = 0L,
    val ratingsCount: Int = 0,
)

enum class TraktPollStatus {
    PENDING,
    AUTHORIZED,
    SLOW_DOWN,
    EXPIRED,
    DENIED,
    ERROR,
}

data class TraktPollResult(
    val status: TraktPollStatus,
    val username: String? = null,
    val error: String? = null,
)

/**
 * Per-user Trakt.tv API v2 client & two-way sync engine.
 * Every user configures their own Trakt Client ID (and Client Secret for OAuth Device Code sign-in).
 * Supports:
 * - Device Code OAuth (`POST /oauth/device/code` & `POST /oauth/device/token`) for TV & Mobile
 * - Automatic token refresh (`POST /oauth/token`)
 * - Two-way watched history sync (`GET /sync/watched/movies`, `GET /sync/watched/shows`, `POST /sync/history`)
 * - Playback progress sync (`GET /sync/playback`, `POST /scrobble/stop`)
 * - Public profile pull fallback (`GET /users/{username}/watched/movies`) when only Client ID + Username are set
 */
@Singleton
class TraktSyncManager @Inject constructor(
    private val settingsRepository: AppSettingsRepository,
    private val okHttpClient: OkHttpClient,
    private val watchedDao: WatchedDao,
    private val continueWatchingDao: ContinueWatchingDao,
    private val favoriteDao: FavoriteDao,
    private val cloudSyncManager: CloudSyncManager,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val syncMutex = Mutex()
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _pendingPostWatchRating = MutableStateFlow<TraktRatingPrompt?>(null)
    val pendingPostWatchRating: StateFlow<TraktRatingPrompt?> = _pendingPostWatchRating.asStateFlow()

    fun triggerPostWatchRatingIfConnected(title: String, imdbId: String?, isSeries: Boolean) {
        if (!settingsRepository.settings.value.isTraktConnected) return
        val cleanImdb = imdbId?.takeIf { it.startsWith("tt") } ?: return
        _pendingPostWatchRating.value = TraktRatingPrompt(title = title, imdbId = cleanImdb, isSeries = isSeries)
    }

    fun dismissPostWatchRating() {
        _pendingPostWatchRating.value = null
    }

    fun submitRatingAsync(imdbId: String?, isSeries: Boolean, rating: Int) {
        val cleanImdb = imdbId?.takeIf { it.startsWith("tt") } ?: return
        val clamped = rating.coerceIn(1, 10)
        bgScope.launch {
            runCatching {
                val (cid, token) = ensureFreshToken() ?: return@launch
                val payload = buildJsonObject {
                    val key = if (isSeries) "shows" else "movies"
                    put(
                        key,
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("rating", clamped)
                                    put("ids", buildJsonObject { put("imdb", cleanImdb) })
                                },
                            )
                        },
                    )
                }.toString()
                val req = Request.Builder()
                    .url("$TRAKT_API_BASE/sync/ratings")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", cid)
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    fun syncInBackgroundIfConnected() {
        val s = settingsRepository.settings.value
        if (!s.isTraktConnected && (s.traktClientId.isBlank() || s.traktUsername.isBlank())) return
        bgScope.launch {
            runCatching { syncNow() }
        }
    }

    fun effectiveClientId(override: String? = null): String =
        override?.trim()?.takeIf { it.isNotBlank() }
            ?: settingsRepository.settings.value.traktClientId.trim().ifBlank { DEFAULT_CLIENT_ID }

    suspend fun requestDeviceCode(clientId: String = ""): Result<TraktDeviceCode> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = effectiveClientId(clientId)
            val payload = buildJsonObject {
                put("client_id", cleanId)
            }.toString()
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/oauth/device/code")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cleanId)
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Trakt device code failed (HTTP ${resp.code})")
                text
            }
            val obj = json.parseToJsonElement(body).jsonObject
            TraktDeviceCode(
                deviceCode = obj["device_code"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                userCode = obj["user_code"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                verificationUrl = obj["verification_url"]?.jsonPrimitive?.contentOrNull ?: "https://auth.trakt.tv/activate",
                expiresIn = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 600,
                interval = (obj["interval"]?.jsonPrimitive?.intOrNull ?: 5).coerceAtLeast(3),
            )
        }
    }

    suspend fun pollDeviceTokenOnce(
        clientId: String = "",
        clientSecret: String = "",
        deviceCode: String,
    ): TraktPollResult = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = effectiveClientId(clientId)
            val cleanSecret = clientSecret.trim()
            val payload = buildJsonObject {
                put("code", deviceCode)
                put("client_id", cleanId)
                if (cleanSecret.isNotBlank()) {
                    put("client_secret", cleanSecret)
                }
            }.toString()
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/oauth/device/token")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cleanId)
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                when (resp.code) {
                    200 -> {
                        val obj = json.parseToJsonElement(text).jsonObject
                        val accessToken = obj["access_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val expiresInSec = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 7_776_000L
                        val expiresAt = System.currentTimeMillis() + expiresInSec * 1_000L
                        val username = fetchUsername(cleanId, accessToken).orEmpty()
                        settingsRepository.update {
                            it.copy(
                                traktClientId = cleanId,
                                traktClientSecret = cleanSecret,
                                traktAccessToken = accessToken,
                                traktRefreshToken = refreshToken,
                                traktTokenExpiresAt = expiresAt,
                                traktUsername = username.ifBlank { it.traktUsername },
                            )
                        }
                        cloudSyncManager.pushTraktToCloudAsync()
                        TraktPollResult(status = TraktPollStatus.AUTHORIZED, username = username)
                    }
                    400 -> TraktPollResult(status = TraktPollStatus.PENDING)
                    404 -> TraktPollResult(status = TraktPollStatus.ERROR, error = "Invalid device code")
                    409 -> TraktPollResult(status = TraktPollStatus.ERROR, error = "Code already used")
                    410 -> TraktPollResult(status = TraktPollStatus.EXPIRED, error = "Code expired, request a new one")
                    418 -> TraktPollResult(status = TraktPollStatus.DENIED, error = "Authorization denied on Trakt")
                    429 -> TraktPollResult(status = TraktPollStatus.SLOW_DOWN)
                    else -> TraktPollResult(status = TraktPollStatus.ERROR, error = "Trakt auth error (HTTP ${resp.code})")
                }
            }
        }.getOrElse { err ->
            TraktPollResult(status = TraktPollStatus.ERROR, error = err.message ?: "Network error")
        }
    }

    private fun fetchUsername(clientId: String, accessToken: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/users/settings")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                obj["user"]?.jsonObject?.get("username")?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()
    }

    private suspend fun ensureFreshToken(): Pair<String, String>? {
        val s = settingsRepository.settings.value
        val clientId = effectiveClientId()
        val accessToken = s.traktAccessToken.trim()
        if (accessToken.isBlank()) return null

        val now = System.currentTimeMillis()
        if (s.traktTokenExpiresAt > 0L && now + 300_000L >= s.traktTokenExpiresAt) {
            // Prefer centralized server-side refresh when signed in to Cloud Account to avoid refresh-token rotation conflicts across devices
            if (s.authToken.isNotBlank()) {
                val cloudRefreshed = runCatching {
                    cloudSyncManager.syncTraktFromCloud(forceRefresh = true).getOrNull()
                }.getOrNull()
                if (cloudRefreshed?.connected == true) {
                    val freshToken = settingsRepository.settings.value.traktAccessToken.trim()
                    if (freshToken.isNotBlank()) {
                        return effectiveClientId() to freshToken
                    }
                }
            }
            if (s.traktRefreshToken.isNotBlank()) {
                runCatching {
                    val payload = buildJsonObject {
                        put("refresh_token", s.traktRefreshToken)
                        put("client_id", clientId)
                        if (s.traktClientSecret.isNotBlank()) {
                            put("client_secret", s.traktClientSecret.trim())
                        }
                        put("redirect_uri", "urn:ietf:wg:oauth:2.0:oob")
                        put("grant_type", "refresh_token")
                    }.toString()
                    val req = Request.Builder()
                        .url("$TRAKT_API_BASE/oauth/token")
                        .header("Content-Type", "application/json")
                        .header("trakt-api-version", "2")
                        .header("trakt-api-key", clientId)
                        .post(payload.toRequestBody(jsonMediaType))
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                            val newAccess = obj["access_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val newRefresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val expiresInSec = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 7_776_000L
                            if (newAccess.isNotBlank()) {
                                settingsRepository.update {
                                    it.copy(
                                        traktAccessToken = newAccess,
                                        traktRefreshToken = newRefresh.ifBlank { it.traktRefreshToken },
                                        traktTokenExpiresAt = System.currentTimeMillis() + expiresInSec * 1_000L,
                                    )
                                }
                                cloudSyncManager.pushTraktToCloudAsync()
                                return clientId to newAccess
                            }
                        }
                    }
                }
            }
        }
        return clientId to accessToken
    }

    suspend fun syncNow(): Result<TraktSyncSummary> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val s = settingsRepository.settings.value
                val clientId = effectiveClientId()

                val creds = ensureFreshToken()
                var pulledMovies = 0
                var pulledShows = 0
                var pulledPlayback = 0
                var pulledWatchlist = 0
                var pushedWatched = 0

                if (creds != null) {
                    val (cid, token) = creds
                    val droppedIds = pullHiddenDroppedShows(cid, token)
                    pulledMovies = pullWatchedMovies(cid, token, username = null)
                    pulledShows = pullWatchedShows(cid, token, username = null, droppedShowIds = droppedIds)
                    pulledPlayback = pullPlaybackProgress(cid, token)
                    pulledWatchlist = pullWatchlist(cid, token, username = null)
                    pushedWatched = pushLocalWatchedHistory(cid, token)
                    pushLocalWatchlist(cid, token)
                } else {
                    val username = s.traktUsername.trim()
                    if (username.isBlank()) error("Connect Trakt account or enter a public Trakt username")
                    pulledMovies = pullWatchedMovies(clientId, accessToken = null, username = username)
                    pulledShows = pullWatchedShows(clientId, accessToken = null, username = username)
                    pulledWatchlist = pullWatchlist(clientId, accessToken = null, username = username)
                }

                settingsRepository.update { it.copy(traktLastSyncedAt = System.currentTimeMillis()) }
                TraktSyncSummary(
                    pulledMovies = pulledMovies,
                    pulledShows = pulledShows,
                    pulledPlayback = pulledPlayback,
                    pulledWatchlist = pulledWatchlist,
                    pushedWatched = pushedWatched,
                )
            }
        }
    }

    private suspend fun pullWatchedMovies(clientId: String, accessToken: String?, username: String?): Int {
        val url = if (accessToken != null) {
            "$TRAKT_API_BASE/sync/watched/movies"
        } else {
            "$TRAKT_API_BASE/users/${username.orEmpty()}/watched/movies"
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .get()
        if (accessToken != null) reqBuilder.header("Authorization", "Bearer $accessToken")

        val body = okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("Trakt watched movies failed (HTTP ${resp.code})")
            resp.body?.string().orEmpty()
        }

        val arr = json.parseToJsonElement(body).jsonArray
        var count = 0
        arr.forEach { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
            val movie = obj["movie"]?.jsonObject ?: return@forEach
            val title = movie["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val ids = movie["ids"]?.jsonObject
            val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
            val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
            val itemKey = when {
                !tmdbId.isNullOrBlank() -> "disc_tmdb_movie_$tmdbId"
                !imdbId.isNullOrBlank() -> "trakt_movie_$imdbId"
                else -> return@forEach
            }
            if (!watchedDao.isWatched(itemKey)) {
                watchedDao.markWatched(
                    WatchedItemEntity(
                        itemKey = itemKey,
                        title = title,
                        imdbId = imdbId,
                        userName = settingsRepository.settings.value.traktUsername,
                    ),
                )
                count++
            }
            if (!imdbId.isNullOrBlank()) {
                continueWatchingDao.deleteByImdbId(imdbId)
            }
        }
        return count
    }

    private suspend fun pullHiddenDroppedShows(clientId: String, accessToken: String): Set<String> {
        val dropped = mutableSetOf<String>()
        runCatching {
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/users/hidden/progress_watched?type=show&limit=100")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching
                resp.body?.string().orEmpty()
            }
            json.parseToJsonElement(body).jsonArray.forEach { el ->
                val show = runCatching { el.jsonObject["show"]?.jsonObject }.getOrNull() ?: return@forEach
                val ids = show["ids"]?.jsonObject ?: return@forEach
                val imdbId = ids["imdb"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
                val tmdbId = ids["tmdb"]?.jsonPrimitive?.contentOrNull
                val traktId = ids["trakt"]?.jsonPrimitive?.contentOrNull
                if (!imdbId.isNullOrBlank()) {
                    dropped.add(imdbId.lowercase())
                    continueWatchingDao.deleteByImdbId(imdbId)
                }
                if (!tmdbId.isNullOrBlank()) {
                    dropped.add("tmdb:$tmdbId")
                    continueWatchingDao.deleteByKey("disc_tmdb_tv_$tmdbId")
                }
                if (!traktId.isNullOrBlank()) dropped.add("trakt:$traktId")
            }
        }
        return dropped
    }

    fun dropShowOnTraktAsync(imdbId: String?) {
        val cleanImdb = imdbId?.takeIf { it.startsWith("tt") } ?: return
        bgScope.launch {
            runCatching {
                val (cid, token) = ensureFreshToken() ?: return@launch
                val payload = buildJsonObject {
                    put("shows", buildJsonArray { add(buildJsonObject { put("ids", buildJsonObject { put("imdb", cleanImdb) }) }) })
                }.toString()
                val req = Request.Builder()
                    .url("$TRAKT_API_BASE/users/hidden/progress_watched")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", cid)
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    private suspend fun pullWatchedShows(
        clientId: String,
        accessToken: String?,
        username: String?,
        droppedShowIds: Set<String> = emptySet(),
    ): Int {
        val url = if (accessToken != null) {
            "$TRAKT_API_BASE/sync/watched/shows"
        } else {
            "$TRAKT_API_BASE/users/${username.orEmpty()}/watched/shows"
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .get()
        if (accessToken != null) reqBuilder.header("Authorization", "Bearer $accessToken")

        val body = okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("Trakt watched shows failed (HTTP ${resp.code})")
            resp.body?.string().orEmpty()
        }

        val arr = json.parseToJsonElement(body).jsonArray
        var count = 0
        data class WatchedShowRef(
            val traktSlugOrId: String,
            val title: String,
            val year: Int?,
            val imdbId: String?,
            val tmdbId: String?,
            val lastWatchedAtIso: String?,
        )
        val recentShows = mutableListOf<WatchedShowRef>()
        arr.forEach { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
            val show = obj["show"]?.jsonObject ?: return@forEach
            val title = show["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val year = show["year"]?.jsonPrimitive?.intOrNull
            val lastWatchedIso = obj["last_watched_at"]?.jsonPrimitive?.contentOrNull
            val ids = show["ids"]?.jsonObject
            val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
            val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
            val traktId = ids?.get("trakt")?.jsonPrimitive?.contentOrNull ?: imdbId
            if (!traktId.isNullOrBlank()) {
                recentShows.add(WatchedShowRef(traktId, title, year, imdbId, tmdbId, lastWatchedIso))
            }
            val baseKey = when {
                !tmdbId.isNullOrBlank() -> "disc_tmdb_tv_$tmdbId"
                !imdbId.isNullOrBlank() -> "trakt_show_$imdbId"
                else -> return@forEach
            }
            val seasons = obj["seasons"]?.jsonArray.orEmpty()
            seasons.forEach { seasonEl ->
                val seasonObj = runCatching { seasonEl.jsonObject }.getOrNull() ?: return@forEach
                val seasonNum = seasonObj["number"]?.jsonPrimitive?.intOrNull ?: return@forEach
                val episodes = seasonObj["episodes"]?.jsonArray.orEmpty()
                episodes.forEach { epEl ->
                    val epObj = runCatching { epEl.jsonObject }.getOrNull() ?: return@forEach
                    val epNum = epObj["number"]?.jsonPrimitive?.intOrNull ?: return@forEach
                    val epKey = "${baseKey}_S${seasonNum}E${epNum}"
                    if (!watchedDao.isWatched(epKey)) {
                        watchedDao.markWatched(
                            WatchedItemEntity(
                                itemKey = epKey,
                                title = "$title S${seasonNum.toString().padStart(2, '0')}E${epNum.toString().padStart(2, '0')}",
                                imdbId = null, // keep show-level imdbId distinct from per-episode keys
                                userName = settingsRepository.settings.value.traktUsername,
                            ),
                        )
                        count++
                    }
                }
            }
        }
        // Pull Trakt "Up Next" next_episode for the 12 most recently watched shows when authenticated
        if (accessToken != null && recentShows.isNotEmpty()) {
            val topRecent = recentShows
                .filterNot { ref ->
                    (ref.imdbId != null && ref.imdbId.lowercase() in droppedShowIds) ||
                        (ref.tmdbId != null && "tmdb:${ref.tmdbId}" in droppedShowIds) ||
                        ("trakt:${ref.traktSlugOrId}" in droppedShowIds)
                }
                .sortedByDescending { it.lastWatchedAtIso.orEmpty() }
                .take(12)
            topRecent.forEach { ref ->
                runCatching {
                    val progReq = Request.Builder()
                        .url("$TRAKT_API_BASE/shows/${ref.traktSlugOrId}/progress/watched?hidden=false&specials=false")
                        .header("Content-Type", "application/json")
                        .header("trakt-api-version", "2")
                        .header("trakt-api-key", clientId)
                        .header("Authorization", "Bearer $accessToken")
                        .get()
                        .build()
                    val progBody = okHttpClient.newCall(progReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching
                        resp.body?.string().orEmpty()
                    }
                    val progObj = json.parseToJsonElement(progBody).jsonObject
                    val nextEp = runCatching { progObj["next_episode"]?.jsonObject }.getOrNull() ?: return@runCatching
                    val nextSeason = nextEp["season"]?.jsonPrimitive?.intOrNull ?: return@runCatching
                    val nextNumber = nextEp["number"]?.jsonPrimitive?.intOrNull ?: return@runCatching
                    val discId = when {
                        !ref.tmdbId.isNullOrBlank() -> "tmdb_tv_${ref.tmdbId}"
                        !ref.imdbId.isNullOrBlank() -> "imdb_${ref.imdbId}"
                        else -> return@runCatching
                    }
                    val cwKey = "disc_$discId"
                    val existing = continueWatchingDao.getByKey(cwKey)
                    // Preserve active mid-episode pause if user is currently watching that exact episode
                    val hasActivePause = existing != null &&
                        existing.season == nextSeason &&
                        existing.episode == nextNumber &&
                        existing.resumePositionMs > 5_000L
                    if (!hasActivePause) {
                        continueWatchingDao.upsert(
                            ContinueWatchingEntity(
                                cwKey = cwKey,
                                isDiscovery = true,
                                discoveryId = discId,
                                title = existing?.title ?: ref.title,
                                posterUrl = existing?.posterUrl,
                                backdropUrl = existing?.backdropUrl,
                                year = ref.year ?: existing?.year,
                                rating = existing?.rating,
                                imdbId = ref.imdbId ?: existing?.imdbId,
                                contentType = ContentType.SERIES_EPISODE.name,
                                category = existing?.category ?: "TV_SERIES",
                                season = nextSeason,
                                episode = nextNumber,
                                resumePositionMs = 0L, // 0L + season/episode signals UP NEXT
                                durationMs = 0L,
                                lastWatchedAt = existing?.lastWatchedAt?.takeIf { it > 0L } ?: System.currentTimeMillis(),
                            ),
                        )
                    }
                }
            }
        }
        return count
    }

    private suspend fun pullPlaybackProgress(clientId: String, accessToken: String): Int {
        val req = Request.Builder()
            .url("$TRAKT_API_BASE/sync/playback")
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val body = okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return 0
            resp.body?.string().orEmpty()
        }
        val arr = json.parseToJsonElement(body).jsonArray
        var count = 0
        arr.forEach { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
            val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val progressPct = obj["progress"]?.jsonPrimitive?.doubleOrNull ?: return@forEach
            if (progressPct < 1.0 || progressPct >= 85.0) return@forEach

            if (type == "movie") {
                val movie = obj["movie"]?.jsonObject ?: return@forEach
                val title = movie["title"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val year = movie["year"]?.jsonPrimitive?.intOrNull
                val ids = movie["ids"]?.jsonObject
                val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
                val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
                val discId = when {
                    !tmdbId.isNullOrBlank() -> "tmdb_movie_$tmdbId"
                    !imdbId.isNullOrBlank() -> "imdb_$imdbId"
                    else -> return@forEach
                }
                val cwKey = "disc_$discId"
                val existing = continueWatchingDao.getByKey(cwKey)
                val estDuration = existing?.durationMs?.takeIf { it > 0L } ?: 7_200_000L
                val estPos = (estDuration * (progressPct / 100.0)).toLong()
                continueWatchingDao.upsert(
                    ContinueWatchingEntity(
                        cwKey = cwKey,
                        isDiscovery = true,
                        discoveryId = discId,
                        title = existing?.title ?: title,
                        posterUrl = existing?.posterUrl,
                        backdropUrl = existing?.backdropUrl,
                        year = year ?: existing?.year,
                        rating = existing?.rating,
                        imdbId = imdbId ?: existing?.imdbId,
                        contentType = ContentType.MOVIE.name,
                        category = existing?.category ?: "MOVIES",
                        resumePositionMs = estPos,
                        durationMs = estDuration,
                        lastWatchedAt = System.currentTimeMillis(),
                    ),
                )
                count++
            } else if (type == "episode") {
                val show = obj["show"]?.jsonObject ?: return@forEach
                val ep = obj["episode"]?.jsonObject ?: return@forEach
                val title = show["title"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val year = show["year"]?.jsonPrimitive?.intOrNull
                val season = ep["season"]?.jsonPrimitive?.intOrNull
                val epNum = ep["number"]?.jsonPrimitive?.intOrNull
                val ids = show["ids"]?.jsonObject
                val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
                val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
                val discId = when {
                    !tmdbId.isNullOrBlank() -> "tmdb_tv_$tmdbId"
                    !imdbId.isNullOrBlank() -> "imdb_$imdbId"
                    else -> return@forEach
                }
                val cwKey = "disc_$discId"
                val existing = continueWatchingDao.getByKey(cwKey)
                val estDuration = existing?.durationMs?.takeIf { it > 0L } ?: 2_700_000L
                val estPos = (estDuration * (progressPct / 100.0)).toLong()
                continueWatchingDao.upsert(
                    ContinueWatchingEntity(
                        cwKey = cwKey,
                        isDiscovery = true,
                        discoveryId = discId,
                        title = existing?.title ?: title,
                        posterUrl = existing?.posterUrl,
                        backdropUrl = existing?.backdropUrl,
                        year = year ?: existing?.year,
                        rating = existing?.rating,
                        imdbId = imdbId ?: existing?.imdbId,
                        contentType = ContentType.SERIES_EPISODE.name,
                        category = existing?.category ?: "TV_SERIES",
                        season = season,
                        episode = epNum,
                        resumePositionMs = estPos,
                        durationMs = estDuration,
                        lastWatchedAt = System.currentTimeMillis(),
                    ),
                )
                count++
            }
        }
        return count
    }

    private suspend fun pullWatchlist(clientId: String, accessToken: String?, username: String?): Int {
        val url = if (accessToken != null) {
            "$TRAKT_API_BASE/sync/watchlist"
        } else {
            "$TRAKT_API_BASE/users/${username.orEmpty()}/watchlist"
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .get()
        if (accessToken != null) reqBuilder.header("Authorization", "Bearer $accessToken")

        val body = okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return 0
            resp.body?.string().orEmpty()
        }
        val arr = json.parseToJsonElement(body).jsonArray
        var count = 0
        arr.forEach { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
            val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val mediaObj = when (type) {
                "movie" -> obj["movie"]?.jsonObject
                "show" -> obj["show"]?.jsonObject
                else -> null
            } ?: return@forEach
            val title = mediaObj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@forEach
            val year = mediaObj["year"]?.jsonPrimitive?.intOrNull
            val ids = mediaObj["ids"]?.jsonObject
            val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
            val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
            val isShow = type == "show"
            val discId = when {
                !tmdbId.isNullOrBlank() -> if (isShow) "tmdb_tv_$tmdbId" else "tmdb_movie_$tmdbId"
                !imdbId.isNullOrBlank() -> "imdb_$imdbId"
                else -> return@forEach
            }
            val favKey = "disc_$discId"
            val existing = favoriteDao.getByKey(favKey)
            if (existing == null) {
                favoriteDao.upsert(
                    FavoriteItemEntity(
                        favKey = favKey,
                        isDiscovery = true,
                        discoveryId = discId,
                        title = title,
                        posterUrl = imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" },
                        backdropUrl = imdbId?.let { "https://images.metahub.space/background/medium/$it/img" },
                        year = year,
                        imdbId = imdbId,
                        contentType = if (isShow) ContentType.SERIES_EPISODE.name else ContentType.MOVIE.name,
                        category = if (isShow) "TV_SERIES" else "MOVIES",
                    ),
                )
                count++
            }
        }
        return count
    }

    private suspend fun pushLocalWatchlist(clientId: String, accessToken: String) {
        val localFavs = favoriteDao.getAll()
        val movieImdbs = mutableSetOf<String>()
        val showImdbs = mutableSetOf<String>()
        localFavs.forEach { f ->
            val imdb = f.imdbId?.takeIf { it.startsWith("tt") } ?: return@forEach
            if (f.contentType == ContentType.SERIES_EPISODE.name) showImdbs.add(imdb) else movieImdbs.add(imdb)
        }
        if (movieImdbs.isEmpty() && showImdbs.isEmpty()) return
        val payload = buildJsonObject {
            if (movieImdbs.isNotEmpty()) {
                put("movies", buildJsonArray { movieImdbs.forEach { add(buildJsonObject { put("ids", buildJsonObject { put("imdb", it) }) }) } })
            }
            if (showImdbs.isNotEmpty()) {
                put("shows", buildJsonArray { showImdbs.forEach { add(buildJsonObject { put("ids", buildJsonObject { put("imdb", it) }) }) } })
            }
        }.toString()
        val req = Request.Builder()
            .url("$TRAKT_API_BASE/sync/watchlist")
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        runCatching { okHttpClient.newCall(req).execute().close() }
    }

    fun pushWatchlistAsync(imdbId: String?, isSeries: Boolean = false) {
        val cleanImdb = imdbId?.takeIf { it.startsWith("tt") } ?: return
        bgScope.launch {
            runCatching {
                val (cid, token) = ensureFreshToken() ?: return@launch
                val payload = buildHistoryPayload(cleanImdb, isSeries, null, null)
                val req = Request.Builder()
                    .url("$TRAKT_API_BASE/sync/watchlist")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", cid)
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    fun removeWatchlistAsync(imdbId: String?, isSeries: Boolean = false) {
        val cleanImdb = imdbId?.takeIf { it.startsWith("tt") } ?: return
        bgScope.launch {
            runCatching {
                val (cid, token) = ensureFreshToken() ?: return@launch
                val payload = buildHistoryPayload(cleanImdb, isSeries, null, null)
                val req = Request.Builder()
                    .url("$TRAKT_API_BASE/sync/watchlist/remove")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", cid)
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    private suspend fun pushLocalWatchedHistory(clientId: String, accessToken: String): Int {
        val localWatched = watchedDao.getAll()
        val movieImdbs = mutableSetOf<String>()
        val showEpisodes = mutableMapOf<String, MutableMap<Int, MutableSet<Int>>>()
        val epRegex = Regex("_S(\\d+)E(\\d+)$", RegexOption.IGNORE_CASE)

        localWatched.forEach { w ->
            val imdb = w.imdbId?.takeIf { it.startsWith("tt") } ?: return@forEach
            val match = epRegex.find(w.itemKey)
            if (match != null) {
                val s = match.groupValues[1].toIntOrNull() ?: return@forEach
                val e = match.groupValues[2].toIntOrNull() ?: return@forEach
                showEpisodes.getOrPut(imdb) { mutableMapOf() }.getOrPut(s) { mutableSetOf() }.add(e)
            } else if (!w.itemKey.startsWith("trakt_")) {
                movieImdbs.add(imdb)
            }
        }
        if (movieImdbs.isEmpty() && showEpisodes.isEmpty()) return 0

        val payload = buildJsonObject {
            if (movieImdbs.isNotEmpty()) {
                put(
                    "movies",
                    buildJsonArray {
                        movieImdbs.forEach { imdb ->
                            add(buildJsonObject { put("ids", buildJsonObject { put("imdb", imdb) }) })
                        }
                    },
                )
            }
            if (showEpisodes.isNotEmpty()) {
                put(
                    "shows",
                    buildJsonArray {
                        showEpisodes.forEach { (imdb, seasonsMap) ->
                            add(
                                buildJsonObject {
                                    put("ids", buildJsonObject { put("imdb", imdb) })
                                    put(
                                        "seasons",
                                        buildJsonArray {
                                            seasonsMap.forEach { (seasonNum, eps) ->
                                                add(
                                                    buildJsonObject {
                                                        put("number", seasonNum)
                                                        put(
                                                            "episodes",
                                                            buildJsonArray {
                                                                eps.forEach { epNum ->
                                                                    add(buildJsonObject { put("number", epNum) })
                                                                }
                                                            },
                                                        )
                                                    },
                                                )
                                            }
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            }
        }.toString()

        val req = Request.Builder()
            .url("$TRAKT_API_BASE/sync/history")
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return 0
        }
        return movieImdbs.size + showEpisodes.values.sumOf { m -> m.values.sumOf { it.size } }
    }

    fun pushWatchedAsync(
        imdbId: String?,
        isSeries: Boolean = false,
        season: Int? = null,
        episode: Int? = null,
    ) {
        val cleanImdb = imdbId?.takeIf { it.startsWith("tt") } ?: return
        bgScope.launch {
            runCatching {
                val (cid, token) = ensureFreshToken() ?: return@launch
                val payload = buildHistoryPayload(cleanImdb, isSeries, season, episode)
                val req = Request.Builder()
                    .url("$TRAKT_API_BASE/sync/history")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", cid)
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    fun removeWatchedAsync(
        imdbId: String?,
        isSeries: Boolean = false,
        season: Int? = null,
        episode: Int? = null,
    ) {
        val cleanImdb = imdbId?.takeIf { it.startsWith("tt") } ?: return
        bgScope.launch {
            runCatching {
                val (cid, token) = ensureFreshToken() ?: return@launch
                val payload = buildHistoryPayload(cleanImdb, isSeries, season, episode)
                val req = Request.Builder()
                    .url("$TRAKT_API_BASE/sync/history/remove")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", cid)
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    fun scrobbleStartAsync(
        imdbId: String?,
        isSeries: Boolean = false,
        season: Int? = null,
        episode: Int? = null,
        progressPercent: Double,
    ) = sendScrobbleAsync("start", imdbId, isSeries, season, episode, progressPercent)

    fun scrobblePauseAsync(
        imdbId: String?,
        isSeries: Boolean = false,
        season: Int? = null,
        episode: Int? = null,
        progressPercent: Double,
    ) = sendScrobbleAsync("pause", imdbId, isSeries, season, episode, progressPercent)

    fun scrobbleStopAsync(
        imdbId: String?,
        isSeries: Boolean = false,
        season: Int? = null,
        episode: Int? = null,
        progressPercent: Double,
    ) = sendScrobbleAsync("stop", imdbId, isSeries, season, episode, progressPercent)

    private fun sendScrobbleAsync(
        action: String,
        imdbId: String?,
        isSeries: Boolean,
        season: Int?,
        episode: Int?,
        progressPercent: Double,
    ) {
        val cleanImdb = imdbId?.takeIf { it.startsWith("tt") } ?: return
        val clamped = progressPercent.coerceIn(0.0, 100.0)
        bgScope.launch {
            runCatching {
                val (cid, token) = ensureFreshToken() ?: return@launch
                val payload = buildJsonObject {
                    if (isSeries && season != null && episode != null) {
                        put("show", buildJsonObject { put("ids", buildJsonObject { put("imdb", cleanImdb) }) })
                        put(
                            "episode",
                            buildJsonObject {
                                put("season", season)
                                put("number", episode)
                            },
                        )
                    } else {
                        put("movie", buildJsonObject { put("ids", buildJsonObject { put("imdb", cleanImdb) }) })
                    }
                    put("progress", clamped)
                }.toString()
                val req = Request.Builder()
                    .url("$TRAKT_API_BASE/scrobble/$action")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", cid)
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    suspend fun fetchRecommendations(limitPerType: Int = 10): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        val (cid, token) = ensureFreshToken() ?: return@withContext emptyList()
        val movies = runCatching {
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/recommendations/movies?limit=$limitPerType")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cid)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val year = obj["year"]?.jsonPrimitive?.intOrNull
                val ids = obj["ids"]?.jsonObject
                val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
                val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
                val id = when {
                    !tmdbId.isNullOrBlank() -> "tmdb_movie_$tmdbId"
                    !imdbId.isNullOrBlank() -> "imdb_$imdbId"
                    else -> return@mapNotNull null
                }
                DiscoveryItem(
                    id = id,
                    title = title,
                    posterUrl = imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" },
                    backdropUrl = imdbId?.let { "https://images.metahub.space/background/medium/$it/img" },
                    year = year,
                    contentType = ContentType.MOVIE,
                    category = DiscoveryCategory.MOVIES,
                    imdbId = imdbId,
                    attribution = "Trakt Recommendations",
                )
            }
        }.getOrDefault(emptyList())

        val shows = runCatching {
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/recommendations/shows?limit=$limitPerType")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cid)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val year = obj["year"]?.jsonPrimitive?.intOrNull
                val ids = obj["ids"]?.jsonObject
                val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
                val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
                val id = when {
                    !tmdbId.isNullOrBlank() -> "tmdb_tv_$tmdbId"
                    !imdbId.isNullOrBlank() -> "imdb_$imdbId"
                    else -> return@mapNotNull null
                }
                DiscoveryItem(
                    id = id,
                    title = title,
                    posterUrl = imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" },
                    backdropUrl = imdbId?.let { "https://images.metahub.space/background/medium/$it/img" },
                    year = year,
                    contentType = ContentType.SERIES_EPISODE,
                    category = DiscoveryCategory.TV_SERIES,
                    imdbId = imdbId,
                    attribution = "Trakt Recommendations",
                )
            }
        }.getOrDefault(emptyList())

        // Interleave movies and shows for a balanced "Recommended For You" row
        val merged = mutableListOf<DiscoveryItem>()
        val max = maxOf(movies.size, shows.size)
        for (i in 0 until max) {
            movies.getOrNull(i)?.let { merged.add(it) }
            shows.getOrNull(i)?.let { merged.add(it) }
        }
        merged
    }

    suspend fun fetchMyCalendar(daysBack: Int = 7, daysForward: Int = 7): List<TraktCalendarEpisode> = withContext(Dispatchers.IO) {
        val (cid, token) = ensureFreshToken() ?: return@withContext emptyList()
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val todayStr = fmt.format(java.util.Date())
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -daysBack)
        val startStr = fmt.format(cal.time)
        val totalDays = (daysBack + daysForward).coerceIn(1, 31)

        runCatching {
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/calendars/my/shows/$startStr/$totalDays")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cid)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val firstAired = obj["first_aired"]?.jsonPrimitive?.contentOrNull?.take(10) ?: return@mapNotNull null
                val show = obj["show"]?.jsonObject ?: return@mapNotNull null
                val ep = obj["episode"]?.jsonObject ?: return@mapNotNull null
                val showTitle = show["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val epTitle = ep["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val season = ep["season"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val epNum = ep["number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val year = show["year"]?.jsonPrimitive?.intOrNull
                val ids = show["ids"]?.jsonObject
                val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
                val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
                val discId = when {
                    !tmdbId.isNullOrBlank() -> "tmdb_tv_$tmdbId"
                    !imdbId.isNullOrBlank() -> "imdb_$imdbId"
                    else -> return@mapNotNull null
                }
                TraktCalendarEpisode(
                    showTitle = showTitle,
                    episodeTitle = epTitle,
                    season = season,
                    episode = epNum,
                    airDate = firstAired,
                    isUpcoming = firstAired > todayStr,
                    discoveryId = discId,
                    imdbId = imdbId,
                    posterUrl = imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" },
                    backdropUrl = imdbId?.let { "https://images.metahub.space/background/medium/$it/img" },
                    year = year,
                )
            }.sortedBy { it.airDate }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchMyLists(): List<TraktListSummary> = withContext(Dispatchers.IO) {
        val (cid, token) = ensureFreshToken() ?: return@withContext emptyList()
        runCatching {
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/users/me/lists")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cid)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                parseListObject(runCatching { el.jsonObject }.getOrNull(), isPersonal = true)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchPopularLists(limit: Int = 15): List<TraktListSummary> = withContext(Dispatchers.IO) {
        val cid = effectiveClientId()
        runCatching {
            val req = Request.Builder()
                .url("$TRAKT_API_BASE/lists/popular?limit=$limit")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cid)
                .get()
                .build()
            val body = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                val wrapper = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val listObj = wrapper["list"]?.jsonObject ?: wrapper
                parseListObject(listObj, isPersonal = false)
            }
        }.getOrDefault(emptyList())
    }

    private fun parseListObject(obj: kotlinx.serialization.json.JsonObject?, isPersonal: Boolean): TraktListSummary? {
        if (obj == null) return null
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val ids = obj["ids"]?.jsonObject
        val listId = ids?.get("trakt")?.jsonPrimitive?.contentOrNull
            ?: ids?.get("slug")?.jsonPrimitive?.contentOrNull
            ?: return null
        val ownerSlug = obj["user"]?.jsonObject?.get("ids")?.jsonObject?.get("slug")?.jsonPrimitive?.contentOrNull
            ?: obj["user"]?.jsonObject?.get("username")?.jsonPrimitive?.contentOrNull
            ?: if (isPersonal) "me" else ""
        val desc = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val itemCount = obj["item_count"]?.jsonPrimitive?.intOrNull ?: 0
        return TraktListSummary(
            listKey = "$ownerSlug|$listId",
            ownerSlug = ownerSlug,
            listId = listId,
            name = name,
            description = desc,
            itemCount = itemCount,
            isPersonal = isPersonal,
        )
    }

    suspend fun fetchListItems(ownerSlug: String, listId: String, limit: Int = 25): List<DiscoveryItem> = withContext(Dispatchers.IO) {
        val cid = effectiveClientId()
        val token = ensureFreshToken()?.second
        val url = if (ownerSlug.isNotBlank()) {
            "$TRAKT_API_BASE/users/$ownerSlug/lists/$listId/items?limit=$limit"
        } else {
            "$TRAKT_API_BASE/lists/$listId/items?limit=$limit"
        }
        runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cid)
                .get()
            if (!token.isNullOrBlank()) reqBuilder.header("Authorization", "Bearer $token")
            val body = okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val mediaObj = when (type) {
                    "movie" -> obj["movie"]?.jsonObject
                    "show" -> obj["show"]?.jsonObject
                    else -> null
                } ?: return@mapNotNull null
                val title = mediaObj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val year = mediaObj["year"]?.jsonPrimitive?.intOrNull
                val ids = mediaObj["ids"]?.jsonObject
                val imdbId = ids?.get("imdb")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("tt") }
                val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.contentOrNull
                val isShow = type == "show"
                val id = when {
                    !tmdbId.isNullOrBlank() -> if (isShow) "tmdb_tv_$tmdbId" else "tmdb_movie_$tmdbId"
                    !imdbId.isNullOrBlank() -> "imdb_$imdbId"
                    else -> return@mapNotNull null
                }
                DiscoveryItem(
                    id = id,
                    title = title,
                    posterUrl = imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" },
                    backdropUrl = imdbId?.let { "https://images.metahub.space/background/medium/$it/img" },
                    year = year,
                    contentType = if (isShow) ContentType.SERIES_EPISODE else ContentType.MOVIE,
                    category = if (isShow) DiscoveryCategory.TV_SERIES else DiscoveryCategory.MOVIES,
                    imdbId = imdbId,
                    attribution = "Trakt List",
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchUserStats(): TraktUserStats? = withContext(Dispatchers.IO) {
        val s = settingsRepository.settings.value
        val cid = effectiveClientId()
        val creds = ensureFreshToken()
        val url = when {
            creds != null -> "$TRAKT_API_BASE/users/me/stats"
            s.traktUsername.isNotBlank() -> "$TRAKT_API_BASE/users/${s.traktUsername.trim()}/stats"
            else -> return@withContext null
        }
        runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", cid)
                .get()
            if (creds != null) reqBuilder.header("Authorization", "Bearer ${creds.second}")
            val body = okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.string().orEmpty()
            }
            val obj = json.parseToJsonElement(body).jsonObject
            val movies = obj["movies"]?.jsonObject
            val shows = obj["shows"]?.jsonObject
            val episodes = obj["episodes"]?.jsonObject
            val ratings = obj["ratings"]?.jsonObject
            val movieMins = movies?.get("minutes")?.jsonPrimitive?.longOrNull ?: 0L
            val epMins = episodes?.get("minutes")?.jsonPrimitive?.longOrNull ?: 0L
            TraktUserStats(
                moviesWatched = movies?.get("watched")?.jsonPrimitive?.intOrNull ?: 0,
                showsWatched = shows?.get("watched")?.jsonPrimitive?.intOrNull ?: 0,
                episodesWatched = episodes?.get("watched")?.jsonPrimitive?.intOrNull ?: 0,
                totalMinutes = movieMins + epMins,
                ratingsCount = ratings?.get("total")?.jsonPrimitive?.intOrNull ?: 0,
            )
        }.getOrNull()
    }

    fun disconnect() {
        settingsRepository.update {
            it.copy(
                traktAccessToken = "",
                traktRefreshToken = "",
                traktTokenExpiresAt = 0L,
                traktUsername = "",
                traktLastSyncedAt = 0L,
            )
        }
        cloudSyncManager.clearTraktFromCloudAsync()
    }

    private fun buildHistoryPayload(
        imdbId: String,
        isSeries: Boolean,
        season: Int?,
        episode: Int?,
    ): String = buildJsonObject {
        if (isSeries && season != null && episode != null) {
            put(
                "shows",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("ids", buildJsonObject { put("imdb", imdbId) })
                            put(
                                "seasons",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("number", season)
                                            put(
                                                "episodes",
                                                buildJsonArray {
                                                    add(buildJsonObject { put("number", episode) })
                                                },
                                            )
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
        } else if (isSeries && season != null) {
            put(
                "shows",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("ids", buildJsonObject { put("imdb", imdbId) })
                            put(
                                "seasons",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("number", season)
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
        } else if (isSeries) {
            put(
                "shows",
                buildJsonArray {
                    add(buildJsonObject { put("ids", buildJsonObject { put("imdb", imdbId) }) })
                },
            )
        } else {
            put(
                "movies",
                buildJsonArray {
                    add(buildJsonObject { put("ids", buildJsonObject { put("imdb", imdbId) }) })
                },
            )
        }
    }.toString()

    companion object {
        const val TRAKT_API_BASE = "https://api.trakt.tv"
        const val DEFAULT_CLIENT_ID = "xfVLsBmeE1XDHM4DlIcAL7DWwjRD5hbXDX2kxJWhULE"
    }
}
