package com.globeiptv.mobile

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps the Mobile app process, CPU wake lock, and local Chromecast/DLNA HTTP proxy server alive
 * when the phone screen turns off during casting, preventing Android 12-15 background freeze
 * that otherwise causes the TV to stall on infinite Loading after 3-4 minutes.
 */
class CastProxyForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        acquireWakeLock()
        val notification = latestNotification
        if (notification != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceCompat.startForeground(
                        this,
                        CastNotificationManager.NOTIF_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                    )
                } else {
                    startForeground(CastNotificationManager.NOTIF_ID, notification)
                }
            }.onFailure {
                stopSelf()
            }
        } else {
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "globeiptv:mobile_cast_proxy").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L) // max 4h safety cap
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    companion object {
        private const val ACTION_STOP = "com.globeiptv.mobile.ACTION_STOP_CAST_FGS"

        @Volatile
        private var latestNotification: Notification? = null

        fun startOrUpdate(context: Context, notification: Notification) {
            latestNotification = notification
            runCatching {
                val intent = Intent(context.applicationContext, CastProxyForegroundService::class.java)
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun stop(context: Context) {
            latestNotification = null
            runCatching {
                val intent = Intent(context.applicationContext, CastProxyForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.applicationContext.stopService(intent)
            }
        }
    }
}
