package com.globeiptv.core.player

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class OfflineDownloadStatus {
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

data class OfflineDownloadItem(
    val id: String,
    val title: String,
    val sourceUrl: String,
    val localFilePath: String,
    val posterUrl: String? = null,
    val status: OfflineDownloadStatus = OfflineDownloadStatus.DOWNLOADING,
    val progressPercent: Int = 0,
    val sizeBytes: Long = 0L,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun localFileUriString(): String = Uri.fromFile(File(localFilePath)).toString()
}

/**
 * Mobile Offline Download Manager supporting direct video files (.mp4/.mkv/.webm)
 * and adaptive HLS (.m3u8) streams saved to app-private storage for offline ExoPlayer playback.
 */
@Singleton
class OfflineDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val downloadsDir = File(context.filesDir, "offline_downloads").apply { mkdirs() }
    private val manifestFile = File(context.filesDir, "offline_downloads_manifest.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _downloads = MutableStateFlow<List<OfflineDownloadItem>>(loadManifest())
    val downloads: StateFlow<List<OfflineDownloadItem>> = _downloads.asStateFlow()

    fun startDownload(
        title: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        posterUrl: String? = null,
    ): String {
        val existing = _downloads.value.firstOrNull {
            it.sourceUrl == streamUrl && it.status != OfflineDownloadStatus.FAILED
        }
        if (existing != null) return existing.id

        val id = UUID.randomUUID().toString().take(12)
        val isHls = streamUrl.contains(".m3u8", ignoreCase = true) || streamUrl.contains("/hls/", ignoreCase = true)
        val ext = if (isHls) "ts" else "mp4"
        val outFile = File(downloadsDir, "dl_${id}.$ext")
        val item = OfflineDownloadItem(
            id = id,
            title = title.ifBlank { "Video" },
            sourceUrl = streamUrl,
            localFilePath = outFile.absolutePath,
            posterUrl = posterUrl,
            status = OfflineDownloadStatus.DOWNLOADING,
            progressPercent = 0,
            sizeBytes = 0L,
        )
        _downloads.update { listOf(item) + it }
        saveManifest()

        val job = scope.launch {
            val client = okHttpClient.newBuilder()
                .connectTimeout(25, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
            val sanitizedHeaders = buildMap {
                put("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                putAll(GlobePlayerController.sanitizePlaybackHeaders(headers))
            }

            runCatching {
                if (isHls) {
                    downloadHlsToTs(client, streamUrl, sanitizedHeaders, outFile) { pct, bytes ->
                        updateItem(id) { it.copy(progressPercent = pct, sizeBytes = bytes) }
                    }
                } else {
                    downloadDirectFile(client, streamUrl, sanitizedHeaders, outFile) { pct, bytes ->
                        updateItem(id) { it.copy(progressPercent = pct, sizeBytes = bytes) }
                    }
                }
                if (!outFile.exists() || outFile.length() < 32 * 1024L) {
                    error("Downloaded file was too small or empty")
                }
                updateItem(id) {
                    it.copy(
                        status = OfflineDownloadStatus.COMPLETED,
                        progressPercent = 100,
                        sizeBytes = outFile.length(),
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                if (isActive) {
                    runCatching { outFile.delete() }
                    updateItem(id) {
                        it.copy(
                            status = OfflineDownloadStatus.FAILED,
                            errorMessage = err.message ?: "Download failed",
                        )
                    }
                }
            }
            activeJobs.remove(id)
            saveManifest()
        }
        activeJobs[id] = job
        return id
    }

    fun deleteDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        val target = _downloads.value.firstOrNull { it.id == id }
        if (target != null) {
            runCatching { File(target.localFilePath).delete() }
        }
        _downloads.update { list -> list.filterNot { it.id == id } }
        saveManifest()
    }

    private fun downloadDirectFile(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        outFile: File,
        onProgress: (Int, Long) -> Unit,
    ) {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body ?: error("Empty response body")
            val total = body.contentLength()
            var copied = 0L
            var lastReportedPct = -1
            body.byteStream().use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (Thread.currentThread().isInterrupted || !outFile.exists()) {
                            throw kotlinx.coroutines.CancellationException("Download cancelled")
                        }
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        copied += read
                        val pct = if (total > 0L) ((copied * 100L) / total).toInt().coerceIn(0, 99) else 0
                        if (pct != lastReportedPct && (total <= 0L || pct - lastReportedPct >= 2)) {
                            lastReportedPct = pct
                            onProgress(pct, copied)
                        }
                    }
                }
            }
        }
    }

    private fun downloadHlsToTs(
        client: OkHttpClient,
        playlistUrl: String,
        headers: Map<String, String>,
        outFile: File,
        onProgress: (Int, Long) -> Unit,
    ) {
        fun fetchText(u: String): String {
            val rb = Request.Builder().url(u).get()
            headers.forEach { (k, v) -> rb.header(k, v) }
            client.newCall(rb.build()).execute().use { resp ->
                if (!resp.isSuccessful) error("HLS HTTP ${resp.code}")
                return resp.body?.string().orEmpty()
            }
        }

        fun resolveUrl(base: String, ref: String): String {
            if (ref.startsWith("http://", true) || ref.startsWith("https://", true)) return ref
            return base.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: ref
        }

        var mediaUrl = playlistUrl
        var text = fetchText(mediaUrl)
        // If master playlist, pick the highest-bandwidth variant
        if (text.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
            val lines = text.lines().map { it.trim() }
            var bestBw = -1L
            var bestVariant: String? = null
            for (i in lines.indices) {
                if (lines[i].startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) {
                    val bw = Regex("""BANDWIDTH=(\d+)""").find(lines[i])?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    val nextUri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                    if (nextUri != null && bw >= bestBw) {
                        bestBw = bw
                        bestVariant = resolveUrl(mediaUrl, nextUri)
                    }
                }
            }
            if (bestVariant != null) {
                mediaUrl = bestVariant
                text = fetchText(mediaUrl)
            }
        }

        if (text.contains("#EXT-X-KEY", ignoreCase = true) && !text.contains("METHOD=NONE", ignoreCase = true)) {
            error("Encrypted HLS streams are not supported for offline download")
        }

        val segments = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { resolveUrl(mediaUrl, it) }
        if (segments.isEmpty()) error("No media segments found in HLS playlist")

        var totalBytes = 0L
        FileOutputStream(outFile).use { output ->
            segments.forEachIndexed { idx, segUrl ->
                val rb = Request.Builder().url(segUrl).get()
                headers.forEach { (k, v) -> rb.header(k, v) }
                client.newCall(rb.build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("Segment ${idx + 1} HTTP ${resp.code}")
                    val bytes = resp.body?.bytes() ?: error("Empty segment ${idx + 1}")
                    output.write(bytes)
                    totalBytes += bytes.size
                }
                val pct = (((idx + 1) * 100) / segments.size).coerceIn(1, 99)
                if (idx == 0 || idx % 3 == 0 || idx == segments.lastIndex) {
                    onProgress(pct, totalBytes)
                }
            }
        }
    }

    private fun updateItem(id: String, transform: (OfflineDownloadItem) -> OfflineDownloadItem) {
        _downloads.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
    }

    private fun saveManifest() {
        runCatching {
            val arr = buildJsonArray {
                _downloads.value.forEach { item ->
                    add(
                        buildJsonObject {
                            put("id", item.id)
                            put("title", item.title)
                            put("sourceUrl", item.sourceUrl)
                            put("localFilePath", item.localFilePath)
                            item.posterUrl?.let { put("posterUrl", it) }
                            put("status", item.status.name)
                            put("progressPercent", item.progressPercent)
                            put("sizeBytes", item.sizeBytes)
                            item.errorMessage?.let { put("errorMessage", it) }
                            put("createdAt", item.createdAt)
                        },
                    )
                }
            }
            manifestFile.writeText(arr.toString())
        }
    }

    private fun loadManifest(): List<OfflineDownloadItem> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = json.parseToJsonElement(manifestFile.readText()).jsonArray
            arr.mapNotNull { el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val sourceUrl = obj["sourceUrl"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val path = obj["localFilePath"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val rawStatus = obj["status"]?.jsonPrimitive?.contentOrNull ?: OfflineDownloadStatus.FAILED.name
                val status = runCatching { OfflineDownloadStatus.valueOf(rawStatus) }
                    .getOrDefault(OfflineDownloadStatus.FAILED)
                    .let { if (it == OfflineDownloadStatus.DOWNLOADING) OfflineDownloadStatus.FAILED else it }
                if (status == OfflineDownloadStatus.COMPLETED && !File(path).exists()) return@mapNotNull null
                OfflineDownloadItem(
                    id = id,
                    title = title,
                    sourceUrl = sourceUrl,
                    localFilePath = path,
                    posterUrl = obj["posterUrl"]?.jsonPrimitive?.contentOrNull,
                    status = status,
                    progressPercent = obj["progressPercent"]?.jsonPrimitive?.intOrNull ?: 0,
                    sizeBytes = obj["sizeBytes"]?.jsonPrimitive?.longOrNull ?: 0L,
                    errorMessage = obj["errorMessage"]?.jsonPrimitive?.contentOrNull,
                    createdAt = obj["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L,
                )
            }
        }.getOrDefault(emptyList())
    }
}
