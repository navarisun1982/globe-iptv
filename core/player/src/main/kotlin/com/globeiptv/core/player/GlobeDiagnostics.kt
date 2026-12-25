package com.globeiptv.core.player

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Lightweight in-memory playback event ring buffer + persistent crash recorder
 * exposed via GlobeCastReceiver (/cast/debug) for zero-ADB Android TV diagnostics.
 */
object GlobeDiagnostics {
    private const val PREFS_NAME = "globe_tv_diagnostics"
    private const val KEY_LAST_CRASH = "last_crash_trace"
    private const val KEY_LAST_CRASH_AT = "last_crash_at"
    private const val MAX_EVENTS = 80

    private val lock = Any()
    private val events = ArrayDeque<String>(MAX_EVENTS + 4)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var crashHandlerInstalled = false

    fun log(tag: String, message: String) {
        val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
        val line = "$ts [$tag] $message"
        synchronized(lock) {
            if (events.size >= MAX_EVENTS) {
                events.removeFirst()
            }
            events.addLast(line)
        }
    }

    fun installCrashHandler(context: Context) {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val appCtx = context.applicationContext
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
        synchronized(lock) {
            events.forEach { evArray.put(it) }
        }

        val root = JSONObject()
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
        root.put("events", evArray)
        return root.toString(2)
    }
}
