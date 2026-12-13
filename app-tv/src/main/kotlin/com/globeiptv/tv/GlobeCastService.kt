package com.globeiptv.tv

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.globeiptv.core.pairing.CastPlayRequest
import com.globeiptv.core.pairing.GlobeCastReceiver
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class GlobeCastService : Service() {

    @Inject
    lateinit var castReceiver: GlobeCastReceiver

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels()
        startForegroundSafe()
        castReceiver.onCastReceived = { req ->
            bringPlayerToForeground(req)
        }
        castReceiver.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()
        castReceiver.onCastReceived = { req ->
            bringPlayerToForeground(req)
        }
        castReceiver.start()
        return START_STICKY
    }

    override fun onDestroy() {
        castReceiver.onCastReceived = null
        castReceiver.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundSafe() {
        runCatching {
            val openAppIntent = Intent(this, TvMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val contentPendingIntent = PendingIntent.getActivity(
                this,
                REQ_OPEN_APP,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(this, CHANNEL_READY)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Globe IPTV Cast Ready")
                .setContentText("Listening for cast requests on Wi-Fi")
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(contentPendingIntent)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID_SERVICE,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIF_ID_SERVICE, notification)
            }
        }.onFailure {
            // Avoid Android 12-15 ForegroundServiceDidNotStartInTimeException crash if FGS start is disallowed
            runCatching { stopSelf() }
        }
    }

    private fun bringPlayerToForeground(req: CastPlayRequest) {
        // 1. Briefly wake the TV screen if dimmed/sleeping (also helps trigger HDMI-CEC One Touch Play)
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            @Suppress("DEPRECATION")
            val wl = pm?.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "globeiptv:cast_wake",
            )
            wl?.acquire(5_000L)
        }

        val launchIntent = Intent(this, TvMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra(EXTRA_FROM_CAST, true)
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            REQ_INCOMING_CAST,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // 2. High-priority full-screen intent notification (Android 10-15 sanctioned background launch)
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val castNotif = NotificationCompat.Builder(this, CHANNEL_INCOMING)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Casting to Globe IPTV")
                .setContentText(req.title.ifBlank { "Playing casted video" })
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setTimeoutAfter(6_000L)
                .setContentIntent(fullScreenPendingIntent)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .build()
            nm?.notify(NOTIF_ID_INCOMING, castNotif)
        }

        // 3. Direct Activity launch (works immediately when TV allows FGS activity start or overlay permission is granted)
        runCatching {
            startActivity(launchIntent)
        }
    }

    private fun ensureNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val readyChannel = NotificationChannel(
            CHANNEL_READY,
            "Cast Receiver",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = "Keeps Globe IPTV ready to receive casts in the background"
            setShowBadge(false)
        }
        val incomingChannel = NotificationChannel(
            CHANNEL_INCOMING,
            "Incoming Cast",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Opens Globe IPTV player when a video is casted from your phone"
            setShowBadge(false)
        }
        nm.createNotificationChannel(readyChannel)
        nm.createNotificationChannel(incomingChannel)
    }

    companion object {
        const val EXTRA_FROM_CAST = "extra_from_cast"
        const val NOTIF_ID_SERVICE = 8795
        const val NOTIF_ID_INCOMING = 8796
        private const val REQ_OPEN_APP = 8701
        private const val REQ_INCOMING_CAST = 8702
        private const val CHANNEL_READY = "globe_cast_ready"
        private const val CHANNEL_INCOMING = "globe_cast_incoming"

        fun start(context: Context) {
            runCatching {
                val intent = Intent(context.applicationContext, GlobeCastService::class.java)
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun dismissIncomingNotification(context: Context) {
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIF_ID_INCOMING)
            }
        }
    }
}

class GlobeCastBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            GlobeCastService.start(context)
        }
    }
}
