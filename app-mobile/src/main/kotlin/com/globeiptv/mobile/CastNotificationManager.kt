package com.globeiptv.mobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.globeiptv.core.pairing.UnifiedCastSessionManager
import com.globeiptv.core.pairing.UnifiedCastState
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CastNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val nm: NotificationManager? by lazy {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    }

    @Volatile
    private var lastNotifiedSignature: String? = null

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "TV Remote Control",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Quick Play/Pause and Stop controls while casting to your TV"
            setShowBadge(false)
        }
        nm?.createNotificationChannel(channel)
    }

    fun update(state: UnifiedCastState) {
        if (!state.isConnected) {
            if (lastNotifiedSignature != null) {
                dismiss()
            }
            return
        }
        val signature = "${state.isConnected}|${state.isPlaying}|${state.title}|${state.deviceName}"
        if (signature == lastNotifiedSignature) return
        lastNotifiedSignature = signature
        runCatching {
            ensureChannel()
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_REMOTE, true)
            }
            val openPending = PendingIntent.getActivity(
                context,
                REQ_OPEN,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val toggleIntent = Intent(context, CastNotificationActionReceiver::class.java).apply {
                action = ACTION_TOGGLE_PLAY
            }
            val togglePending = PendingIntent.getBroadcast(
                context,
                REQ_TOGGLE,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val stopIntent = Intent(context, CastNotificationActionReceiver::class.java).apply {
                action = ACTION_STOP_CAST
            }
            val stopPending = PendingIntent.getBroadcast(
                context,
                REQ_STOP,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val playPauseIcon = if (state.isPlaying) {
                android.R.drawable.ic_media_pause
            } else {
                android.R.drawable.ic_media_play
            }
            val playPauseLabel = if (state.isPlaying) "Pause" else "Play"

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(state.title.ifBlank { "Globe IPTV" })
                .setContentText("Casting to ${state.deviceName}")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(openPending)
                .addAction(playPauseIcon, playPauseLabel, togglePending)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop TV", stopPending)
                .setStyle(
                    MediaStyle()
                        .setShowActionsInCompactView(0, 1),
                )
                .build()

            nm?.notify(NOTIF_ID, notification)
            CastProxyForegroundService.startOrUpdate(context, notification)
        }
    }

    fun dismiss() {
        lastNotifiedSignature = null
        CastProxyForegroundService.stop(context)
        runCatching { nm?.cancel(NOTIF_ID) }
    }

    companion object {
        const val CHANNEL_ID = "globe_mobile_cast_remote"
        const val NOTIF_ID = 8895
        const val EXTRA_OPEN_REMOTE = "extra_open_remote"
        const val ACTION_TOGGLE_PLAY = "com.globeiptv.mobile.ACTION_CAST_TOGGLE_PLAY"
        const val ACTION_STOP_CAST = "com.globeiptv.mobile.ACTION_CAST_STOP"
        private const val REQ_OPEN = 8801
        private const val REQ_TOGGLE = 8802
        private const val REQ_STOP = 8803
    }
}

@AndroidEntryPoint
class CastNotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var unifiedCastManager: UnifiedCastSessionManager

    @Inject
    lateinit var castNotificationManager: CastNotificationManager

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            CastNotificationManager.ACTION_TOGGLE_PLAY -> {
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    runCatching { unifiedCastManager.togglePlayPause() }
                    kotlinx.coroutines.delay(350L)
                    castNotificationManager.update(unifiedCastManager.state.value)
                    pending.finish()
                }
            }
            CastNotificationManager.ACTION_STOP_CAST -> {
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    runCatching { unifiedCastManager.disconnectAndStop() }
                    castNotificationManager.dismiss()
                    pending.finish()
                }
            }
        }
    }
}
