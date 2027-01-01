package com.example.data.updates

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
import com.example.domain.UpdateEntry

/**
 * Notification publisher for ZENQ STORE app updates.
 * - Uses dedicated channel "zenq_updates"
 * - Deduplicates repeated notifications for the same upstream version
 * - Gracefully handles denied POST_NOTIFICATIONS on Android 13+ without throwing
 * - Provides deep-links into AppDetail / UpdatesScreen plus Update & Later action buttons
 */
class UpdateNotifier(
    private val context: Context,
    private val updateRepository: UpdateRepository,
) {
    fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ID,
                            "App Updates",
                            NotificationManager.IMPORTANCE_DEFAULT,
                        ).apply {
                            description = "Notifications when tracked ZENQ STORE apps have newer verified releases"
                        }
                    )
                }
            }
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    suspend fun notifyAvailableUpdates(
        updates: List<UpdateEntry>,
        forceNotify: Boolean = false,
    ): Int {
        ensureChannel()
        if (!hasNotificationPermission() || updates.isEmpty()) return 0

        val newlyNotified = mutableListOf<UpdateEntry>()
        for (entry in updates) {
            val pkg = entry.app.packageName.ifBlank { entry.installed.packageName }
            if (!forceNotify) {
                val lastNotified = updateRepository.getLastNotifiedVersion(pkg)
                if (lastNotified.equals(entry.release.version, ignoreCase = true)) {
                    continue
                }
            }
            if (postSingleUpdateNotification(entry)) {
                updateRepository.markNotifiedVersion(entry.app, entry.installed, entry.release.version)
                newlyNotified.add(entry)
            }
        }

        if (newlyNotified.size > 1) {
            postSummaryNotification(newlyNotified)
        }
        return newlyNotified.size
    }

    internal fun buildNotificationId(packageName: String): Int =
        BASE_NOTIF_ID + (packageName.hashCode() and 0x0FFF)

    private fun postSingleUpdateNotification(entry: UpdateEntry): Boolean {
        val pkg = entry.app.packageName.ifBlank { entry.installed.packageName }
        val notifId = buildNotificationId(pkg)
        val installedVer = entry.installed.versionName.ifBlank { "?" }
        val latestVer = entry.release.version

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ROUTE, ROUTE_UPDATES)
            putExtra(EXTRA_OPEN_APP_ID, entry.app.id)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentPi = PendingIntent.getActivity(context, notifId, openIntent, piFlags)

        val updateActionIntent = Intent(context, UpdateNotificationReceiver::class.java).apply {
            action = ACTION_NOTIFICATION_UPDATE
            putExtra(EXTRA_NOTIF_ID, notifId)
            putExtra(EXTRA_PACKAGE_NAME, pkg)
            putExtra(EXTRA_APP_ID, entry.app.id)
            putExtra(EXTRA_APP_NAME, entry.app.name)
            putExtra(EXTRA_VERSION, latestVer)
            putExtra(EXTRA_ASSET_URL, entry.recommendedAsset?.downloadUrl.orEmpty())
            putExtra(EXTRA_ASSET_NAME, entry.recommendedAsset?.name.orEmpty())
            putExtra(EXTRA_ASSET_SIZE, entry.recommendedAsset?.sizeBytes ?: 0L)
            putExtra(EXTRA_ASSET_SHA256, entry.recommendedAsset?.expectedSha256.orEmpty())
            putExtra(EXTRA_ICON_URL, entry.app.iconUrl)
        }
        val updatePi = PendingIntent.getBroadcast(context, notifId * 10 + 1, updateActionIntent, piFlags)

        val laterActionIntent = Intent(context, UpdateNotificationReceiver::class.java).apply {
            action = ACTION_NOTIFICATION_LATER
            putExtra(EXTRA_NOTIF_ID, notifId)
            putExtra(EXTRA_PACKAGE_NAME, pkg)
        }
        val laterPi = PendingIntent.getBroadcast(context, notifId * 10 + 2, laterActionIntent, piFlags)

        val summaryLine = "${entry.app.name} • Installed: v$installedVer • Available: v$latestVer"
        val bigText = "${entry.app.name}\nInstalled: v$installedVer\nAvailable: v$latestVer"

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ZENQ STORE — Update available")
            .setContentText(summaryLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .setGroup(GROUP_UPDATES)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .addAction(0, "Update", updatePi)
            .addAction(0, "Later", laterPi)

        return runCatching {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
            true
        }.getOrDefault(false)
    }

    private fun postSummaryNotification(entries: List<UpdateEntry>) {
        val openUpdatesIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ROUTE, ROUTE_UPDATES)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openPi = PendingIntent.getActivity(context, SUMMARY_NOTIF_ID, openUpdatesIntent, piFlags)

        val updateAllIntent = Intent(context, UpdateNotificationReceiver::class.java).apply {
            action = ACTION_NOTIFICATION_UPDATE_ALL
            putExtra(EXTRA_NOTIF_ID, SUMMARY_NOTIF_ID)
        }
        val updateAllPi = PendingIntent.getBroadcast(context, SUMMARY_NOTIF_ID + 1, updateAllIntent, piFlags)

        val namesPreview = entries.take(3).joinToString(", ") { it.app.name }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ZENQ STORE — ${entries.size} app updates available")
            .setContentText(namesPreview)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .setGroup(GROUP_UPDATES)
            .setGroupSummary(true)
            .addAction(0, "Update All", updateAllPi)

        runCatching {
            NotificationManagerCompat.from(context).notify(SUMMARY_NOTIF_ID, builder.build())
        }
    }

    companion object {
        const val CHANNEL_ID = "zenq_updates"
        const val GROUP_UPDATES = "com.zenq.store.UPDATES"
        const val BASE_NOTIF_ID = 4100
        const val SUMMARY_NOTIF_ID = 4099

        const val EXTRA_OPEN_ROUTE = "zenq_open_route"
        const val EXTRA_OPEN_APP_ID = "zenq_open_app_id"
        const val ROUTE_UPDATES = "updates"

        const val ACTION_NOTIFICATION_UPDATE = "com.zenq.store.ACTION_NOTIFICATION_UPDATE"
        const val ACTION_NOTIFICATION_LATER = "com.zenq.store.ACTION_NOTIFICATION_LATER"
        const val ACTION_NOTIFICATION_UPDATE_ALL = "com.zenq.store.ACTION_NOTIFICATION_UPDATE_ALL"

        const val EXTRA_NOTIF_ID = "notif_id"
        const val EXTRA_PACKAGE_NAME = "pkg_name"
        const val EXTRA_APP_ID = "app_id"
        const val EXTRA_APP_NAME = "app_name"
        const val EXTRA_VERSION = "version"
        const val EXTRA_ASSET_URL = "asset_url"
        const val EXTRA_ASSET_NAME = "asset_name"
        const val EXTRA_ASSET_SIZE = "asset_size"
        const val EXTRA_ASSET_SHA256 = "asset_sha256"
        const val EXTRA_ICON_URL = "icon_url"
    }
}
