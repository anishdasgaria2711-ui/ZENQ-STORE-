package com.example.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.domain.UpdateEntry

/** Posts a user-visible summary when newer upstream releases are found for installed apps. */
object UpdateNotifier {
    private const val CHANNEL_ID = "zenq_app_updates"
    private const val CHANNEL_NAME = "App updates"

    fun show(context: Context, updates: List<UpdateEntry>) {
        if (updates.isEmpty()) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                manager.getNotificationChannel(CHANNEL_ID) == null
            ) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Notifies when installed apps have newer releases available."
                    }
                )
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context, 4201, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val lines = updates.take(6).map { entry ->
                "${entry.app.name}: ${entry.installed.versionName} → ${entry.release.version}"
            }
            val summary = if (updates.size == 1) {
                "${updates.first().app.name} has a newer version."
            } else {
                "${updates.size} installed apps have updates available."
            }
            val body = lines.joinToString(" • ")
            val notificationId = 4200 + (updates.joinToString("|") {
                "${it.app.packageName}:${it.release.version}"
            }.hashCode() and 0x3fffffff)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("ZENQ STORE updates")
                .setContentText(summary)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setNumber(updates.size)
                .build()
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }
}
