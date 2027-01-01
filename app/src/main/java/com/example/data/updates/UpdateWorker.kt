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
import com.example.data.selfupdate.StoreUpdateCheckStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager job independently checking installed/tracked apps (Community Hub, Orbit, Genuine)
 * and ZENQ STORE self-updates for upstream releases with exponential backoff on transient failures.
 */
class UpdateWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer.getInstance(applicationContext)
        val settings = container.preferences.settings.first()
        if (!settings.autoCheckUpdates) {
            return Result.success()
        }

        val appCheckRes = runCatching {
            container.updateChecker.checkForUpdates(
                notifyUser = true,
                bypassCache = false,
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }

        // Coordinate ZENQ STORE self-update check independently without blocking app update results.
        runCatching {
            container.storeUpdateRepository.initialize()
            container.storeUpdateRepository.checkForUpdate(
                notifyUser = true,
                bypassCache = false,
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }

        return appCheckRes.fold(
            onSuccess = { summary ->
                if (summary.checkedCount > 0 && summary.failedCount == summary.checkedCount) {
                    Result.retry()
                } else {
                    Result.success()
                }
            },
            onFailure = {
                val storeErr = container.storeUpdateRepository.status.value is StoreUpdateCheckStatus.Error
                if (storeErr) Result.retry() else Result.retry()
            },
        )
    }

    companion object {
        const val UNIQUE_WORK_NAME = "zenq_periodic_update_check"
        const val DEFAULT_INTERVAL_HOURS = 6L

        fun schedulePeriodicUpdates(
            context: Context,
            intervalHours: Long = DEFAULT_INTERVAL_HOURS,
            replaceSchedule: Boolean = false,
        ) {
            runCatching {
                val safeHours = intervalHours.coerceIn(1L, 24L)
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val request = PeriodicWorkRequestBuilder<UpdateWorker>(safeHours, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .build()

                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    if (replaceSchedule) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }.onFailure { err ->
                android.util.Log.w("UpdateWorker", "Failed to schedule periodic updates", err)
            }
        }

        fun cancelPeriodicUpdates(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            }.onFailure { err ->
                android.util.Log.w("UpdateWorker", "Failed to cancel periodic updates", err)
            }
        }
    }
}
