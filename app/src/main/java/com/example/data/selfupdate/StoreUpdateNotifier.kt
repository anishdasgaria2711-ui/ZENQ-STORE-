package com.example.data.selfupdate

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Independent notification channel & publisher strictly for ZENQ STORE self-updates.
 * Never shares channels, IDs, or routes with catalogue app updates.
 */
class StoreUpdateNotifier(private val context: Context) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ID,
                            "ZENQ STORE Updates",
                            NotificationManager.IMPORTANCE_DEFAULT,
                        ).apply {
                            description = "Notifications when a new version of ZENQ STORE itself is published"
                        }
                    )
                }
            }
        }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun notifyStoreUpdateAvailable(release: StoreReleaseInfo, installedVersion: String): Boolean {
        ensureChannel()
        if (!hasNotificationPermission()) return false

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_STORE_UPDATES, true)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentPi = PendingIntent.getActivity(context, NOTIF_ID, openIntent, piFlags)

        val latestLabel = "v${release.displayVersion}"
        val summary = "Installed: v$installedVersion → Latest: $latestLabel"
        val bigText = buildString {
            append(summary)
            if (release.releaseNotes.isNotBlank()) {
                append("\n")
                append(release.releaseNotes.trim().take(240))
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("A new ZENQ STORE version is available")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun cancelNotification() {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID) }
    }

    companion object {
        const val CHANNEL_ID = "zenq_store_self_updates"
        const val NOTIF_ID = 42001
        const val EXTRA_OPEN_STORE_UPDATES = "zenq_open_store_updates"
    }
}
