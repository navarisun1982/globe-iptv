package com.globeiptv.feature.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

data class CloudUser(
    val id: Long,
    val username: String,
    val displayName: String,
    val role: String,
    val isActive: Boolean,
    val plan: String = "free",
    val planExpiresAt: Long = 0L,
    val maxProviders: Int = 2,
    val canCast: Boolean = false,
    val canDownload: Boolean = false,
    val canLiveTv: Boolean = false,
    val createdAt: Long = 0L,
    val lastLoginAt: Long = 0L,
) {
    val isAdmin: Boolean get() = role.equals("admin", ignoreCase = true)
}

data class CloudAuthResult(
    val ok: Boolean,
    val token: String = "",
    val user: CloudUser? = null,
    val error: String? = null,
    val statusCode: Int = 200,
)

data class AdminUsersPage(
    val total: Int = 0,
    val users: List<CloudUser> = emptyList(),
    val error: String? = null,
)

/**
 * Online Cloud Account & Admin User Management client backed by Cloudflare Workers + D1.
 */
@Singleton
class CloudAuthClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    var baseUrl: String = DEFAULT_BACKEND_URL
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun register(username: String, password: String, displayName: String = username): CloudAuthResult =
        postAuth(
            path = "/auth/register",
            body = buildJsonObject {
                put("username", username.trim())
                put("password", password)
                put("displayName", displayName.trim().ifBlank { username.trim() })
            }.toString(),
        )

    suspend fun login(username: String, password: String): CloudAuthResult =
        postAuth(
            path = "/auth/login",
            body = buildJsonObject {
                put("username", username.trim())
                put("password", password)
            }.toString(),
        )

    suspend fun fetchMe(token: String): CloudAuthResult = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext CloudAuthResult(ok = false, error = "Not signed in", statusCode = 401)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/auth/me")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()
        executeAuthRequest(req, fallbackToken = token)
    }

    suspend fun changePassword(token: String, currentPassword: String, newPassword: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("currentPassword", currentPassword)
                put("newPassword", newPassword)
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/auth/change-password")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error(extractError(text) ?: "Failed (${resp.code})")
                    }
                }
            }
        }

    suspend fun listUsers(token: String, query: String = "", limit: Int = 100): AdminUsersPage =
        withContext(Dispatchers.IO) {
            val urlBuilder = "${baseUrl.trimEnd('/')}/admin/users".toHttpUrlOrNull()?.newBuilder()
                ?: return@withContext AdminUsersPage(error = "Invalid backend URL")
            if (query.isNotBlank()) urlBuilder.addQueryParameter("q", query.trim())
            urlBuilder.addQueryParameter("limit", limit.toString())
            val req = Request.Builder()
                .url(urlBuilder.build())
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .get()
                .build()
            runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext AdminUsersPage(error = extractError(text) ?: "HTTP ${resp.code}")
                    }
                    val root = json.parseToJsonElement(text).jsonObject
                    val total = root["total"]?.jsonPrimitive?.intOrNull ?: 0
                    val users = root["users"]?.jsonArray
                        ?.mapNotNull { runCatching { parseUser(it.jsonObject) }.getOrNull() }
                        .orEmpty()
                    AdminUsersPage(total = total, users = users)
                }
            }.getOrElse { AdminUsersPage(error = it.message ?: "Network error") }
        }

    suspend fun setUserActive(token: String, userId: Long, isActive: Boolean): Result<Unit> =
        postAdminAction(
            token = token,
            path = "/admin/users/status",
            body = buildJsonObject {
                put("userId", userId)
                put("isActive", isActive)
            }.toString(),
        )

    suspend fun setUserRole(token: String, userId: Long, role: String): Result<Unit> =
        postAdminAction(
            token = token,
            path = "/admin/users/role",
            body = buildJsonObject {
                put("userId", userId)
                put("role", role)
            }.toString(),
        )

    suspend fun deleteUser(token: String, userId: Long): Result<Unit> =
        postAdminAction(
            token = token,
            path = "/admin/users/delete",
            body = buildJsonObject {
                put("userId", userId)
            }.toString(),
        )

    private suspend fun postAuth(path: String, body: String): CloudAuthResult = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .header("Accept", "application/json")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        executeAuthRequest(req, fallbackToken = "")
    }

    private suspend fun postAdminAction(token: String, path: String, body: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}$path")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error(extractError(text) ?: "Request failed (${resp.code})")
                    }
                }
            }
        }

    suspend fun publishProvidersToGitHub(
        token: String,
        providersJson: String,
        commitMessage: String = "Admin Provider Lab: publish providers.json",
    ): Result<String> = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("providersJson", providersJson)
            put("commitMessage", commitMessage)
        }.toString()
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/admin/providers/publish")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error(extractError(text) ?: "GitHub publish failed (HTTP ${resp.code})")
                }
                val root = json.parseToJsonElement(text).jsonObject
                val count = root["count"]?.jsonPrimitive?.content ?: "?"
                val sha = root["commitSha"]?.jsonPrimitive?.content?.take(7).orEmpty()
                "✓ Published $count provider(s) live to GitHub" + if (sha.isNotBlank()) " ($sha)" else ""
            }
        }
    }

    suspend fun adminSetUserPlan(
        token: String,
        userId: Long,
        plan: String,
        durationDays: Int = 0,
    ): Result<Unit> =
        postAdminAction(
            token = token,
            path = "/admin/users/plan",
            body = buildJsonObject {
                put("userId", userId)
                put("plan", plan.lowercase())
                put("durationDays", durationDays)
            }.toString(),
        )

    private fun executeAuthRequest(req: Request, fallbackToken: String): CloudAuthResult {
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return CloudAuthResult(
                        ok = false,
                        error = extractError(text) ?: "HTTP ${resp.code}",
                        statusCode = resp.code,
                    )
                }
                val root = json.parseToJsonElement(text).jsonObject
                val token = root["token"]?.jsonPrimitive?.content ?: fallbackToken
                val userObj = root["user"]?.jsonObject ?: return CloudAuthResult(ok = false, error = "Invalid response", statusCode = resp.code)
                CloudAuthResult(
                    ok = true,
                    token = token,
                    user = parseUser(userObj),
                    statusCode = resp.code,
                )
            }
        }.getOrElse { err ->
            CloudAuthResult(ok = false, error = err.message ?: "Network error", statusCode = 0)
        }
    }

    private fun parseUser(obj: JsonObject): CloudUser = CloudUser(
        id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
        username = obj["username"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        role = obj["role"]?.jsonPrimitive?.contentOrNull ?: "user",
        isActive = obj["isActive"]?.jsonPrimitive?.booleanOrNull ?: true,
        plan = obj["plan"]?.jsonPrimitive?.contentOrNull ?: "free",
        planExpiresAt = obj["planExpiresAt"]?.jsonPrimitive?.longOrNull ?: 0L,
        maxProviders = obj["maxProviders"]?.jsonPrimitive?.intOrNull ?: 2,
        canCast = obj["canCast"]?.jsonPrimitive?.booleanOrNull ?: false,
        canDownload = obj["canDownload"]?.jsonPrimitive?.booleanOrNull ?: false,
        canLiveTv = obj["canLiveTv"]?.jsonPrimitive?.booleanOrNull ?: false,
        createdAt = obj["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L,
        lastLoginAt = obj["lastLoginAt"]?.jsonPrimitive?.longOrNull ?: 0L,
    )

    private fun extractError(raw: String): String? = runCatching {
        json.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    companion object {
        const val DEFAULT_BACKEND_URL = "https://globe-iptv-tmdb-proxy.navarisun.workers.dev"
    }
}
