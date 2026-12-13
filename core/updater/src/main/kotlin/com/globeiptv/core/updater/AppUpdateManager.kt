package com.globeiptv.core.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val mobileApkUrl: String = "",
    val tvApkUrl: String = "",
    val changelogEn: String = "",
    val changelogAr: String = "",
    val forceUpdate: Boolean = false,
    val sha256Mobile: String? = null,
    val sha256Tv: String? = null,
)

enum class AppPlatform {
    MOBILE,
    TV,
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersionName: String) : UpdateState
    data class UpdateAvailable(
        val manifest: UpdateManifest,
        val apkUrl: String,
        val expectedSha256: String?,
    ) : UpdateState

    data class Downloading(
        val manifest: UpdateManifest,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateState

    data class ReadyToInstall(
        val manifest: UpdateManifest,
        val apkFile: File,
    ) : UpdateState

    data class Error(val message: String) : UpdateState
}

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun getInstalledVersionCode(): Int {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
        }.getOrDefault(1)
    }

    fun getInstalledVersionName(): String {
        return runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        }.getOrDefault("1.0.0")
    }

    val builtInManifestUrl: String
        get() = BuildConfig.UPDATE_MANIFEST_URL

    suspend fun checkForUpdate(
        platform: AppPlatform,
        manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
        currentVersionCode: Int = getInstalledVersionCode(),
        currentVersionName: String = getInstalledVersionName(),
        allowSameVersionReinstall: Boolean = false,
    ): UpdateState = withContext(Dispatchers.IO) {
        val targetUrl = manifestUrl.trim().ifBlank { BuildConfig.UPDATE_MANIFEST_URL }
        if (targetUrl.isBlank()) {
            return@withContext UpdateState.UpToDate(currentVersionName)
        }
        if (!targetUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext UpdateState.Error("Update manifest must use HTTPS")
        }
        val req = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", "GlobeIPTV-Updater/1.0")
            .header("Cache-Control", "no-cache")
            .get()
            .build()

        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext UpdateState.Error("Unable to check updates right now (HTTP ${resp.code})")
                }
                val body = resp.body?.string().orEmpty()
                evaluateManifestJson(body, platform, currentVersionCode, currentVersionName, allowSameVersionReinstall)
            }
        }.getOrElse { err ->
            UpdateState.Error(err.message ?: "Unable to reach update server")
        }
    }

    internal fun evaluateManifestJson(
        rawJson: String,
        platform: AppPlatform,
        currentVersionCode: Int,
        currentVersionName: String,
        allowSameVersionReinstall: Boolean = false,
    ): UpdateState {
        // Support both custom update.json AND GitHub Releases API (/releases/latest)
        val manifest = runCatching { json.decodeFromString<UpdateManifest>(rawJson) }.getOrNull()
            ?: parseGitHubReleaseAsManifest(rawJson, currentVersionCode)
            ?: return UpdateState.Error("Invalid update manifest format")

        if (!allowSameVersionReinstall &&
            manifest.versionCode <= currentVersionCode &&
            compareSemVer(manifest.versionName, currentVersionName) <= 0
        ) {
            return UpdateState.UpToDate(currentVersionName)
        }

        val apkUrl = when (platform) {
            AppPlatform.MOBILE -> manifest.mobileApkUrl
            AppPlatform.TV -> manifest.tvApkUrl
        }.trim()

        if (apkUrl.isBlank() || !apkUrl.startsWith("https://", ignoreCase = true)) {
            return UpdateState.Error("Invalid or insecure APK download URL for ${platform.name}")
        }

        val sha = when (platform) {
            AppPlatform.MOBILE -> manifest.sha256Mobile
            AppPlatform.TV -> manifest.sha256Tv
        }?.trim()?.takeIf { it.isNotBlank() }

        return UpdateState.UpdateAvailable(
            manifest = manifest,
            apkUrl = apkUrl,
            expectedSha256 = sha,
        )
    }

    internal fun parseGitHubReleaseAsManifest(rawJson: String, fallbackCode: Int): UpdateManifest? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val tag = root["tag_name"]?.jsonPrimitive?.content?.trimStart('v', 'V') ?: return null
            val body = root["body"]?.jsonPrimitive?.content.orEmpty()
            val assets = root["assets"]?.jsonArray.orEmpty().mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            val mobileAssets = assets.filter { obj ->
                val n = obj["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                n.endsWith(".apk") && n.contains("mobile")
            }
            val mobileUrl = (mobileAssets.firstOrNull {
                it["name"]?.jsonPrimitive?.content.orEmpty().contains("universal", ignoreCase = true)
            } ?: mobileAssets.firstOrNull())?.get("browser_download_url")?.jsonPrimitive?.content.orEmpty()

            val tvAssets = assets.filter { obj ->
                val n = obj["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                n.endsWith(".apk") && n.contains("tv")
            }
            val tvUrl = (tvAssets.firstOrNull {
                it["name"]?.jsonPrimitive?.content.orEmpty().contains("universal", ignoreCase = true)
            } ?: tvAssets.firstOrNull())?.get("browser_download_url")?.jsonPrimitive?.content.orEmpty()

            UpdateManifest(
                versionCode = fallbackCode,
                versionName = tag,
                mobileApkUrl = mobileUrl,
                tvApkUrl = tvUrl,
                changelogEn = body,
                changelogAr = body,
            )
        }.getOrNull()
    }

    internal fun compareSemVer(remote: String, local: String): Int {
        val rParts = remote.trimStart('v', 'V').substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val lParts = local.trimStart('v', 'V').substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        return 0
    }

    fun downloadUpdate(
        manifest: UpdateManifest,
        apkUrl: String,
        expectedSha256: String?,
    ): Flow<UpdateState> = flow {
        if (!apkUrl.startsWith("https://", ignoreCase = true)) {
            emit(UpdateState.Error("APK download must use HTTPS"))
            return@flow
        }
        val cleanSha = expectedSha256?.trim().orEmpty()
        if (cleanSha.length != 64 || !cleanSha.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            emit(UpdateState.Error("Missing or invalid SHA-256 checksum — download aborted for safety"))
            return@flow
        }
        emit(UpdateState.Downloading(manifest, 0, 0L, -1L))
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(updatesDir, "globe_update_${manifest.versionCode}.apk")
        if (targetFile.exists()) targetFile.delete()

        val req = Request.Builder()
            .url(apkUrl)
            .header("User-Agent", "GlobeIPTV-Updater/1.0")
            .get()
            .build()

        try {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    emit(UpdateState.Error("APK download failed (HTTP ${resp.code})"))
                    return@flow
                }
                val body = resp.body ?: run {
                    emit(UpdateState.Error("Empty APK download response"))
                    return@flow
                }
                val totalBytes = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReportedPct = -1

                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            val pct = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                emit(UpdateState.Downloading(manifest, pct, downloaded, totalBytes))
                            }
                        }
                    }
                }

                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHex.equals(cleanSha, ignoreCase = true)) {
                    targetFile.delete()
                    emit(UpdateState.Error("APK checksum mismatch — download aborted for safety"))
                    return@flow
                }

                emit(UpdateState.ReadyToInstall(manifest, targetFile))
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            targetFile.delete()
            throw ce
        } catch (t: Throwable) {
            targetFile.delete()
            emit(UpdateState.Error(t.message ?: "APK download failed"))
        }
    }.flowOn(Dispatchers.IO)

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    /**
     * Launches Android's package installer for [apkFile], or opens "Install unknown apps"
     * permission screen on Android 8+ if not yet granted.
     */
    fun launchInstaller(apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
            return false
        }

        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(installIntent)
            true
        }.getOrDefault(false)
    }

    companion object {
        fun sha256Hex(bytes: ByteArray): String {
            return MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }
    }
}
