package com.example.data.updates

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.data.AppContainer
import com.example.domain.VersionUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles [Update] / [Update All] / [Later] actions directly from ZENQ STORE update notifications.
 */
class UpdateNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(UpdateNotifier.EXTRA_NOTIF_ID, -1)
        if (notifId > 0) {
            runCatching { NotificationManagerCompat.from(context).cancel(notifId) }
        }

        when (intent.action) {
            UpdateNotifier.ACTION_NOTIFICATION_LATER -> {
                // Notification dismissed gracefully; version remains marked notified so it won't spam
                return
            }
            UpdateNotifier.ACTION_NOTIFICATION_UPDATE -> {
                val appId = intent.getStringExtra(UpdateNotifier.EXTRA_APP_ID).orEmpty()
                val pkg = intent.getStringExtra(UpdateNotifier.EXTRA_PACKAGE_NAME).orEmpty()
                val appName = intent.getStringExtra(UpdateNotifier.EXTRA_APP_NAME).orEmpty().ifBlank { pkg }
                val version = intent.getStringExtra(UpdateNotifier.EXTRA_VERSION).orEmpty()
                val assetUrl = intent.getStringExtra(UpdateNotifier.EXTRA_ASSET_URL).orEmpty()
                val assetName = intent.getStringExtra(UpdateNotifier.EXTRA_ASSET_NAME).orEmpty()
                val assetSize = intent.getLongExtra(UpdateNotifier.EXTRA_ASSET_SIZE, 0L)
                val expectedSha = intent.getStringExtra(UpdateNotifier.EXTRA_ASSET_SHA256).orEmpty()
                val iconUrl = intent.getStringExtra(UpdateNotifier.EXTRA_ICON_URL).orEmpty()

                if (assetUrl.isBlank()) {
                    val openIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(UpdateNotifier.EXTRA_OPEN_ROUTE, UpdateNotifier.ROUTE_UPDATES)
                        putExtra(UpdateNotifier.EXTRA_OPEN_APP_ID, appId)
                    }
                    runCatching { context.startActivity(openIntent) }
                    return
                }

                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val container = AppContainer.getInstance(context.applicationContext)
                        val cachedApp = container.updateRepository.getAllCachedAppsOnce()
                            .firstOrNull { it.id == appId || (pkg.isNotBlank() && it.packageName == pkg) }
                        container.updateRepository.recordPendingInstall(
                            app = cachedApp,
                            packageName = pkg,
                            appName = appName,
                            version = version,
                            selectedArchitecture = VersionUtils.detectArchitecture(assetName),
                        )
                        container.downloadEngine.enqueue(
                            appId = appId.ifBlank { pkg },
                            appName = appName,
                            packageName = pkg,
                            version = version,
                            url = assetUrl,
                            fileName = assetName.ifBlank { "${appId.ifBlank { pkg }}.apk" },
                            expectedSize = assetSize,
                            iconUrl = iconUrl,
                            expectedSha256 = expectedSha,
                        )
                    } finally {
                        pending.finish()
                    }
                }
            }
            UpdateNotifier.ACTION_NOTIFICATION_UPDATE_ALL -> {
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val container = AppContainer.getInstance(context.applicationContext)
                        val updates = container.database.cachedUpdateDao().getAllOnce()
                        val cachedApps = container.updateRepository.getAllCachedAppsOnce().associateBy { it.id }
                        updates.forEach { row ->
                            if (row.packageName.equals(com.example.branding.BrandConfig.APPLICATION_ID, ignoreCase = true)) {
                                return@forEach
                            }
                            if (row.assetUrl.isNotBlank()) {
                                val storeApp = cachedApps[row.appId]
                                container.updateRepository.recordPendingInstall(
                                    app = storeApp,
                                    packageName = row.packageName,
                                    appName = storeApp?.name ?: row.packageName,
                                    version = row.latestVersion,
                                    selectedArchitecture = row.assetArchitecture.ifBlank { "universal" },
                                )
                                container.downloadEngine.enqueue(
                                    appId = row.appId,
                                    appName = storeApp?.name ?: row.packageName,
                                    packageName = row.packageName,
                                    version = row.latestVersion,
                                    url = row.assetUrl,
                                    fileName = row.assetName.ifBlank { "${row.appId}.apk" },
                                    expectedSize = row.assetSizeBytes,
                                    iconUrl = storeApp?.iconUrl.orEmpty(),
                                    expectedSha256 = row.assetSha256,
                                )
                            }
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
