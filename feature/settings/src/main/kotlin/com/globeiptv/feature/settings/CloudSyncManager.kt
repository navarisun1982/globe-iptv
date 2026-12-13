package com.globeiptv.feature.settings

import com.globeiptv.core.database.FavoriteDao
import com.globeiptv.core.database.FavoriteItemEntity
import com.globeiptv.core.database.UserMediaStateEntity
import com.globeiptv.core.database.UserStateDao
import com.globeiptv.core.database.WatchedDao
import com.globeiptv.core.database.WatchedItemEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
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

data class CloudSyncSummary(
    val favoritesCount: Int,
    val continueWatchingCount: Int,
    val watchedCount: Int,
)

/**
 * Automatic two-way Cloud Sync for Favorites, Continue Watching, and Watched state
 * backed by Cloudflare D1 (`GET/POST /api/sync/state`), active whenever the user is signed in.
 */
@Singleton
class CloudSyncManager @Inject constructor(
    private val settingsRepository: AppSettingsRepository,
    private val okHttpClient: OkHttpClient,
    private val favoriteDao: FavoriteDao,
    private val userStateDao: UserStateDao,
    private val watchedDao: WatchedDao,
) {
    var baseUrl: String = CloudAuthClient.DEFAULT_BACKEND_URL

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val syncMutex = Mutex()
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var debouncedPushJob: Job? = null

    fun pullInBackground() {
        if (settingsRepository.settings.value.authToken.isBlank()) return
        syncScope.launch {
            runCatching { pullAndMergeFromCloud() }
        }
    }

    fun cancelPending() {
        debouncedPushJob?.cancel()
        debouncedPushJob = null
    }

    fun schedulePushAsync(debounceMs: Long = 1_500L) {
        val originToken = settingsRepository.settings.value.authToken
        if (originToken.isBlank()) return
        debouncedPushJob?.cancel()
        debouncedPushJob = syncScope.launch {
            delay(debounceMs)
            if (settingsRepository.settings.value.authToken != originToken) return@launch
            runCatching { pushCurrentStateToCloud() }
        }
    }

    suspend fun syncNowTwoWay(): Result<CloudSyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            pullAndMergeFromCloud().getOrThrow()
            pushCurrentStateToCloud().getOrThrow()
        }
    }

    suspend fun pullAndMergeFromCloud(): Result<CloudSyncSummary> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val token = settingsRepository.settings.value.authToken
                if (token.isBlank()) error("Sign in to sync your account")

                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/sync/state")
                    .header("Authorization", "Bearer $token")
                    .header("Accept", "application/json")
                    .get()
                    .build()

                val body = okHttpClient.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val errMsg = runCatching {
                            json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                        }.getOrNull()
                        error(errMsg ?: "Cloud sync failed (HTTP ${resp.code})")
                    }
                    text
                }

                val root = json.parseToJsonElement(body).jsonObject
                val stateObj = root["state"]?.jsonObject
                val remoteFavs = stateObj?.get("favorites")?.jsonArray.orEmpty()
                val remoteCw = stateObj?.get("continueWatching")?.jsonArray.orEmpty()
                val remoteWatched = stateObj?.get("watched")?.jsonArray.orEmpty()

                var favMerged = 0
                remoteFavs.forEach { el ->
                    val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                    val favKey = obj["favKey"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@forEach
                    val title = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@forEach
                    val remoteAdded = obj["addedAt"]?.jsonPrimitive?.longOrNull ?: 0L
                    val local = favoriteDao.getByKey(favKey)
                    if (local == null || remoteAdded > local.addedAt) {
                        favoriteDao.upsert(
                            FavoriteItemEntity(
                                favKey = favKey,
                                isDiscovery = obj["isDiscovery"]?.jsonPrimitive?.booleanOrNull ?: true,
                                entryId = obj["entryId"]?.jsonPrimitive?.longOrNull,
                                discoveryId = obj["discoveryId"]?.jsonPrimitive?.contentOrNull,
                                title = title,
                                posterUrl = obj["posterUrl"]?.jsonPrimitive?.contentOrNull,
                                backdropUrl = obj["backdropUrl"]?.jsonPrimitive?.contentOrNull,
                                year = obj["year"]?.jsonPrimitive?.intOrNull,
                                rating = obj["rating"]?.jsonPrimitive?.doubleOrNull,
                                imdbId = obj["imdbId"]?.jsonPrimitive?.contentOrNull,
                                contentType = obj["contentType"]?.jsonPrimitive?.contentOrNull ?: "MOVIE",
                                category = obj["category"]?.jsonPrimitive?.contentOrNull ?: "MOVIES",
                                synopsis = obj["synopsis"]?.jsonPrimitive?.contentOrNull,
                                addedAt = if (remoteAdded > 0L) remoteAdded else System.currentTimeMillis(),
                            ),
                        )
                        favMerged++
                    }
                }

                var cwMerged = 0
                remoteCw.forEach { el ->
                    val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                    val contentKey = obj["contentKey"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@forEach
                    val remoteTs = obj["lastWatchedAt"]?.jsonPrimitive?.longOrNull ?: 0L
                    val local = userStateDao.getByKey(contentKey)
                    if (local == null || remoteTs > local.lastWatchedAt) {
                        userStateDao.upsert(
                            UserMediaStateEntity(
                                contentKey = contentKey,
                                isFavorite = obj["isFavorite"]?.jsonPrimitive?.booleanOrNull ?: (local?.isFavorite ?: false),
                                lastWatchedAt = remoteTs,
                                resumePositionMs = obj["resumePositionMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                                durationMs = obj["durationMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                            ),
                        )
                        cwMerged++
                    }
                }

                var watchedMerged = 0
                remoteWatched.forEach { el ->
                    val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                    val itemKey = obj["itemKey"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@forEach
                    if (!watchedDao.isWatched(itemKey)) {
                        watchedDao.markWatched(
                            WatchedItemEntity(
                                itemKey = itemKey,
                                title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                imdbId = obj["imdbId"]?.jsonPrimitive?.contentOrNull,
                                userName = settingsRepository.settings.value.signedInUserName,
                                watchedAt = obj["watchedAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
                            ),
                        )
                        watchedMerged++
                    }
                }

                CloudSyncSummary(
                    favoritesCount = favMerged,
                    continueWatchingCount = cwMerged,
                    watchedCount = watchedMerged,
                )
            }
        }
    }

    suspend fun pushCurrentStateToCloud(): Result<CloudSyncSummary> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val token = settingsRepository.settings.value.authToken
                if (token.isBlank()) error("Sign in to sync your account")

                val favs = favoriteDao.getAll()
                val cw = userStateDao.getAll()
                val watched = watchedDao.getAll()

                val payload = buildJsonObject {
                    put(
                        "favorites",
                        buildJsonArray {
                            favs.forEach { f ->
                                add(
                                    buildJsonObject {
                                        put("favKey", f.favKey)
                                        put("isDiscovery", f.isDiscovery)
                                        f.entryId?.let { put("entryId", it) }
                                        f.discoveryId?.let { put("discoveryId", it) }
                                        put("title", f.title)
                                        f.posterUrl?.let { put("posterUrl", it) }
                                        f.backdropUrl?.let { put("backdropUrl", it) }
                                        f.year?.let { put("year", it) }
                                        f.rating?.let { put("rating", it) }
                                        f.imdbId?.let { put("imdbId", it) }
                                        put("contentType", f.contentType)
                                        put("category", f.category)
                                        f.synopsis?.let { put("synopsis", it) }
                                        put("addedAt", f.addedAt)
                                    },
                                )
                            }
                        },
                    )
                    put(
                        "continueWatching",
                        buildJsonArray {
                            cw.forEach { u ->
                                add(
                                    buildJsonObject {
                                        put("contentKey", u.contentKey)
                                        put("isFavorite", u.isFavorite)
                                        put("lastWatchedAt", u.lastWatchedAt)
                                        put("resumePositionMs", u.resumePositionMs)
                                        put("durationMs", u.durationMs)
                                    },
                                )
                            }
                        },
                    )
                    put(
                        "watched",
                        buildJsonArray {
                            watched.forEach { w ->
                                add(
                                    buildJsonObject {
                                        put("itemKey", w.itemKey)
                                        put("title", w.title)
                                        w.imdbId?.let { put("imdbId", it) }
                                        put("watchedAt", w.watchedAt)
                                    },
                                )
                            }
                        },
                    )
                }.toString()

                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/sync/state")
                    .header("Authorization", "Bearer $token")
                    .header("Accept", "application/json")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()

                okHttpClient.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val errMsg = runCatching {
                            json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                        }.getOrNull()
                        error(errMsg ?: "Cloud sync upload failed (HTTP ${resp.code})")
                    }
                }

                CloudSyncSummary(
                    favoritesCount = favs.size,
                    continueWatchingCount = cw.size,
                    watchedCount = watched.size,
                )
            }
        }
    }
}
