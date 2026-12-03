package io.github.mostodont01.console

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

private const val CONNECTED = "connected"
private const val BELL = "bell"
private const val SERVICE_ID = 1
const val EXTRA_TAB = "tab"

private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java).apply {
    createNotificationChannel(NotificationChannel(CONNECTED, "Connected tabs", NotificationManager.IMPORTANCE_MIN))
    createNotificationChannel(NotificationChannel(BELL, "A tab wants you", NotificationManager.IMPORTANCE_HIGH))
}

private fun openTab(context: Context, tab: Int) = PendingIntent.getActivity(
    context, tab,
    Intent(context, MainActivity::class.java).putExtra(EXTRA_TAB, tab)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** A terminal rang its bell while Console was out of sight. */
fun notifyBell(context: Context, tab: Int, title: String) {
    manager(context).notify(
        100 + tab,
        Notification.Builder(context, BELL).setSmallIcon(R.drawable.bell).setContentTitle(title)
            .setContentText("Finished, or waiting for you").setContentIntent(openTab(context, tab))
            .setAutoCancel(true).build(),
    )
}

fun clearBell(context: Context, tab: Int) = manager(context).cancel(100 + tab)

/** Keeps Android from cutting the connections while Console is in the background. */
class KeepAlive : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            Store.sessions.values.forEach { it.finishIfRunning() }
            stopSelf()
            return START_NOT_STICKY
        }
        manager(this)
        val stop = PendingIntent.getService(
            this, 0, Intent(this, KeepAlive::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val note = Notification.Builder(this, CONNECTED).setSmallIcon(R.drawable.bell)
            .setContentTitle("Console is connected")
            .addAction(Notification.Action.Builder(null, "Disconnect", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(SERVICE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(SERVICE_ID, note)
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val STOP = "stop"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, KeepAlive::class.java))
        }

        fun stopIfIdle(context: Context) {
            if (Store.sessions.values.none { it.isRunning }) context.stopService(Intent(context, KeepAlive::class.java))
        }
    }
}
