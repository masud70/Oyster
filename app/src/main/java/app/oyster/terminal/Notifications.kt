package app.oyster.terminal

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.oyster.terminal.session.TerminalService
import java.util.concurrent.atomic.AtomicInteger

object Notifications {
    const val CHANNEL_SESSIONS = "sessions"
    const val CHANNEL_MESSAGES = "messages"
    const val ID_SERVICE = 1
    private val nextId = AtomicInteger(100)

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SESSIONS, "Running sessions", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while terminal sessions are running"
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MESSAGES, "Messages from commands", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Sent by 'oy notify' in a terminal session"
            },
        )
    }

    fun serviceNotification(context: Context, sessionCount: Int, wakeLockHeld: Boolean): Notification {
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(action: String, code: Int) = PendingIntent.getService(
            context, code, Intent(context, TerminalService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        )
        val text = buildString {
            append(if (sessionCount == 1) "1 session running" else "$sessionCount sessions running")
            if (wakeLockHeld) append(" · wake lock on")
        }
        return NotificationCompat.Builder(context, CHANNEL_SESSIONS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Oyster")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Exit all", action(TerminalService.ACTION_STOP, 1))
            .addAction(0, if (wakeLockHeld) "Release wake lock" else "Hold wake lock", action(TerminalService.ACTION_TOGGLE_WAKE_LOCK, 2))
            .build()
    }

    fun showMessage(context: Context, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) throw IllegalStateException("notifications are turned off for Oyster")
        val n = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Oyster")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(nextId.incrementAndGet(), n)
    }
}
