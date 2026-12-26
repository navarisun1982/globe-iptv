package com.globeiptv.core.player

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Lightweight in-memory + disk-persisted playback event ring buffer & crash recorder
 * exposed via GlobeCastReceiver (/cast/debug) so even native crashes (SIGSEGV/LMKD)
 * leave the exact last events before process death.
 */
object GlobeDiagnostics {
    private const val PREFS_NAME = "globe_tv_diagnostics"
    private const val KEY_LAST_CRASH = "last_crash_trace"
    private const val KEY_LAST_CRASH_AT = "last_crash_at"
    private const val MAX_EVENTS = 80
    private const val CURRENT_LOG_FILE = "diag_current_session.log"
    private const val PREV_LOG_FILE = "diag_prev_session.log"

    private val lock = Any()
    private val events = ArrayDeque<String>(MAX_EVENTS + 4)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var crashHandlerInstalled = false

    @Volatile
    private var logFile: File? = null

    @Volatile
    private var prevSessionLines: List<String> = emptyList()

    fun log(tag: String, message: String) {
        val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
        val rt = Runtime.getRuntime()
        val jvmMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val natMb = Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
        val thr = Thread.activeCount()
        val line = "$ts [$tag] (jvm=${jvmMb}M nat=${natMb}M thr=$thr) $message"
        synchronized(lock) {
            if (events.size >= MAX_EVENTS) {
                events.removeFirst()
            }
            events.addLast(line)
            logFile?.let { file ->
                runCatching {
                    FileOutputStream(file, true).use { fos ->
                        fos.write((line + "\n").toByteArray(Charsets.UTF_8))
                        fos.flush()
                    }
                }
            }
        }
    }

    fun installCrashHandler(context: Context) {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val appCtx = context.applicationContext
        runCatching {
            val curFile = File(appCtx.filesDir, CURRENT_LOG_FILE)
            val prevFile = File(appCtx.filesDir, PREV_LOG_FILE)
            if (curFile.exists() && curFile.length() > 0L) {
                prevSessionLines = curFile.readLines().takeLast(40)
                curFile.copyTo(prevFile, overwrite = true)
            } else if (prevFile.exists()) {
                prevSessionLines = prevFile.readLines().takeLast(40)
            }
            curFile.writeText("")
            logFile = curFile
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val trace = sw.toString().lines().take(24).joinToString("\n")
                val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit()
                    .putString(KEY_LAST_CRASH_AT, nowStr)
                    .putString(KEY_LAST_CRASH, "Thread=${thread.name}\n$trace")
                    .commit()
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun buildDebugJson(context: Context): String {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastCrashAt = prefs.getString(KEY_LAST_CRASH_AT, null)
        val lastCrash = prefs.getString(KEY_LAST_CRASH, null)
        val profile = runCatching { PlaybackDeviceProfile.detect(appCtx) }.getOrNull()

        val evArray = JSONArray()
        val prevArray = JSONArray()
        synchronized(lock) {
            events.forEach { evArray.put(it) }
            prevSessionLines.forEach { prevArray.put(it) }
        }

        val root = JSONObject()
        val pkgInfo = runCatching { appCtx.packageManager.getPackageInfo(appCtx.packageName, 0) }.getOrNull()
        root.put("versionName", pkgInfo?.versionName ?: "unknown")
        @Suppress("DEPRECATION")
        root.put("versionCode", pkgInfo?.versionCode ?: -1)
        root.put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
        root.put("androidSdk", Build.VERSION.SDK_INT)
        root.put("androidRelease", Build.VERSION.RELEASE)
        root.put("abis", Build.SUPPORTED_ABIS.joinToString(","))
        root.put("totalMemMb", memInfo.totalMem / (1024L * 1024L))
        root.put("availMemMb", memInfo.availMem / (1024L * 1024L))
        root.put("lowMemory", memInfo.lowMemory)
        root.put("activeThreads", Thread.activeCount())
        root.put("isTvProfile", profile?.isTv ?: false)
        root.put("preferPcmStereo", profile?.preferPcmStereoAudio ?: false)
        root.put("lastCrashAt", lastCrashAt ?: JSONObject.NULL)
        root.put("lastCrash", lastCrash ?: JSONObject.NULL)
        root.put("prevSessionEvents", prevArray)
        root.put("events", evArray)
        val crashLogArr = JSONArray()
        runCatching {
            val proc = ProcessBuilder("logcat", "-d", "-b", "crash", "-v", "time", "-t", "80")
                .redirectErrorStream(true)
                .start()
            val lines = proc.inputStream.bufferedReader().use { it.readLines() }
            proc.waitFor()
            lines.takeLast(80).forEach { crashLogArr.put(it) }
        }
        root.put("logcatCrash", crashLogArr)

        val errLogArr = JSONArray()
        runCatching {
            val proc = ProcessBuilder(
                "logcat", "-d", "-v", "time", "-t", "120",
                "MediaCodec:V", "ACodec:V", "OMXClient:V", "ExoPlayerImpl:V",
                "ExoPlayerImplInternal:V", "FfmpegAudioRenderer:V", "AudioTrack:W",
                "GlobeScraper:I", "*:E",
            )
                .redirectErrorStream(true)
                .start()
            val lines = proc.inputStream.bufferedReader().use { it.readLines() }
            proc.waitFor()
            lines.takeLast(120).forEach { errLogArr.put(it) }
        }
        root.put("logcatErrors", errLogArr)
        return root.toString(2)
    }
}
