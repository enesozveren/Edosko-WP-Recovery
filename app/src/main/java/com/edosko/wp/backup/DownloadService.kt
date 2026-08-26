package com.edosko.wp.backup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.edosko.wp.R
import com.edosko.wp.SessionHolder
import com.edosko.wp.ui.HomeActivity
import com.edosko.wp.ui.RecoveryActivity

class DownloadService : Service() {

    companion object {
        const val CHANNEL_ID = "edosko_wp_download"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.edosko.wp.STOP_DOWNLOAD"
        const val EXTRA_PERCENT = "percent"
        const val EXTRA_DETAIL = "detail"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val percent = intent?.getIntExtra(EXTRA_PERCENT, -1) ?: -1
        val detail = intent?.getStringExtra(EXTRA_DETAIL) ?: ""
        if (percent >= 0) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(percent, detail))
        } else {
            startForeground(NOTIFICATION_ID, buildNotification(0, detail.ifBlank { getString(R.string.notification_starting) }))
        }
        return START_STICKY
    }

    private fun buildNotification(percent: Int, detail: String): Notification {
        val openIntent = if (SessionHolder.recoveryInProgress) {
            Intent(this, RecoveryActivity::class.java)
        } else {
            Intent(this, HomeActivity::class.java)
        }
        val pending = PendingIntent.getActivity(
            this, 0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notification_download, percent))
            .setSubText(detail)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentIntent(pending)
            .setOngoing(true)
            .setProgress(100, percent.coerceIn(0, 100), percent <= 0)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }
}
