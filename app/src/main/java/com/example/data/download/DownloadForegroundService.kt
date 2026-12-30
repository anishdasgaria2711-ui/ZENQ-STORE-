package com.example.data.download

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
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.branding.BrandConfig

class DownloadForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "${BrandConfig.SHORT_NAME} Download"
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: "Downloading package…"
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1
        val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 0) ?: 0

        if (intent?.action == ACTION_STOP || activeCount <= 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification(title, subtitle, progress, activeCount)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(
        title: String,
        subtitle: String,
        progress: Int,
        activeCount: Int,
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val header = if (activeCount > 1) "$title (+${activeCount - 1} more)" else title
        return NotificationCompat.Builder(this, BrandConfig.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(header)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .apply {
                if (progress in 0..100) setProgress(100, progress, false)
                else setProgress(100, 0, true)
            }
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 4109
        const val ACTION_UPDATE = "com.zenq.store.DOWNLOAD_UPDATE"
        const val ACTION_STOP = "com.zenq.store.DOWNLOAD_STOP"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SUBTITLE = "subtitle"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_ACTIVE_COUNT = "active_count"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                if (nm.getNotificationChannel(BrandConfig.DOWNLOAD_CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        BrandConfig.DOWNLOAD_CHANNEL_ID,
                        BrandConfig.DOWNLOAD_CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = "Shows progress for active ${BrandConfig.APP_NAME} downloads"
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun updateNotification(
            context: Context,
            title: String,
            subtitle: String,
            progress: Int,
            activeCount: Int,
        ) {
            runCatching {
                val intent = Intent(context, DownloadForegroundService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_SUBTITLE, subtitle)
                    putExtra(EXTRA_PROGRESS, progress)
                    putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activeCount > 0) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, DownloadForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }
        }
    }
}
