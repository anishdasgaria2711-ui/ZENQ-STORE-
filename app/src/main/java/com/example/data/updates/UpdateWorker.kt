package com.example.data.updates

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.AppContainer
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager job checking installed/tracked apps for upstream updates and notifying
 * the user cleanly with exponential backoff on transient failures.
 */
class UpdateWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer(applicationContext)
        val settings = container.preferences.settings.first()
        if (!settings.autoCheckUpdates) {
            return Result.success()
        }

        return try {
            val summary = container.updateChecker.checkForUpdates(
                notifyUser = true,
                bypassCache = true,
            )
            if (settings.autoInstallUpdates && summary.updates.isNotEmpty()) {
                container.downloadEngine.updateLimits(settings.concurrentDownloads, settings.wifiOnlyDownloads)
                if (container.downloadEngine.canAutoDownloadNow()) {
                    summary.updates
                        .sortedByDescending { it.app.packageName == com.example.branding.BrandConfig.APPLICATION_ID }
                        .forEach { entry ->
                            val asset = entry.recommendedAsset ?: return@forEach
                            val pkg = entry.app.packageName.ifBlank { entry.installed.packageName }
                            container.updateRepository.recordPendingInstall(
                                app = entry.app,
                                packageName = pkg,
                                appName = entry.app.name,
                                version = entry.release.version,
                                selectedArchitecture = asset.architecture,
                            )
                            container.downloadEngine.enqueue(
                                appId = entry.app.id,
                                appName = entry.app.name,
                                packageName = pkg,
                                version = entry.release.version,
                                url = asset.downloadUrl,
                                fileName = asset.name,
                                expectedSize = asset.sizeBytes,
                                iconUrl = entry.app.iconUrl,
                                expectedSha256 = asset.expectedSha256,
                            )
                        }
                }
            }
            if (summary.checkedCount > 0 && summary.failedCount == summary.checkedCount) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "zenq_periodic_update_check"

        fun schedulePeriodicUpdates(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancelPeriodicUpdates(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
