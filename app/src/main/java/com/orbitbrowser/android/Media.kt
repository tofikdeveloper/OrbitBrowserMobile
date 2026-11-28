package com.orbitbrowser.android

import android.app.Notification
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
import java.lang.ref.WeakReference

/** Lets the notification reach the browser that plays. */
object MediaControl {
    var browser: WeakReference<Browser>? = null
    var title: String = ""
    var paused = false

    fun command(context: Context, cmd: String) {
        val b = browser?.get()
        when (cmd) {
            "pause" -> { paused = true; b?.media("pause") }
            "play" -> { paused = false; b?.media("play") }
            "stop" -> { b?.media("pause"); MediaService.stop(context); return }
        }
        MediaService.start(context, title)
    }
}

class MediaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        MediaControl.command(context, intent.getStringExtra("cmd") ?: return)
    }
}

/** Foreground service that keeps a page playing while Orbit is in the background. */
class MediaService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = notification(this, intent?.getStringExtra("title").orEmpty())
        // Android requires startForeground() after startForegroundService(), even
        // when playback already stopped again; a stop that came early ends it here
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(ID, n)
        }.isSuccess
        foreground = ok
        if (!ok || !running) {
            if (ok) stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        foreground = false
        super.onDestroy()
    }

    companion object {
        private const val ID = 42
        private const val CHANNEL = "media"
        var running = false
            private set
        private var foreground = false

        private fun action(context: Context, cmd: String, code: Int) = PendingIntent.getBroadcast(
            context, code,
            Intent(context, MediaReceiver::class.java).putExtra("cmd", cmd),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun notification(context: Context, title: String): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.media_channel), NotificationManager.IMPORTANCE_LOW))
            }
            val paused = MediaControl.paused
            val open = PendingIntent.getActivity(
                context, 5,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title.ifBlank { context.getString(R.string.app_name) })
                .setContentText(context.getString(if (paused) R.string.media_paused else R.string.media_playing))
                .setContentIntent(open)
                .setOngoing(!paused)
                .setOnlyAlertOnce(true)
                .addAction(
                    Notification.Action.Builder(
                        null, context.getString(if (paused) R.string.media_play else R.string.media_pause),
                        action(context, if (paused) "play" else "pause", 1),
                    ).build(),
                )
                .addAction(Notification.Action.Builder(null, context.getString(R.string.media_stop), action(context, "stop", 2)).build())
                .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0, 1))
                .build()
        }

        fun start(context: Context, title: String) {
            MediaControl.title = title
            running = true
            runCatching { context.startForegroundService(Intent(context, MediaService::class.java).putExtra("title", title)) }
                .onFailure { running = false }
        }

        fun stop(context: Context) {
            if (!running) return
            running = false
            // not in the foreground yet: onStartCommand finishes the start and then stops
            if (foreground) runCatching { context.stopService(Intent(context, MediaService::class.java)) }
        }
    }
}
