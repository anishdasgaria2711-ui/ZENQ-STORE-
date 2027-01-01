package com.example.data.selfupdate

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
 * Independent periodic WorkManager job strictly for checking ZENQ STORE self-updates
 * from GitHub Releases without mixing with catalogue app updates.
 */
class StoreUpdateWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer.getInstance(applicationContext)
        val settings = container.preferences.settings.first()
        if (!settings.autoCheckUpdates) return Result.success()

        return try {
            container.storeUpdateRepository.initialize()
            val result = container.storeUpdateRepository.checkForUpdate(notifyUser = true, bypassCache = false)
            when {
                result is StoreUpdateCheckStatus.Error && result.isRateLimited -> Result.success()
                result is StoreUpdateCheckStatus.Error -> Result.retry()
                else -> Result.success()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "zenq_store_self_update_check"

        fun schedulePeriodicChecks(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val request = PeriodicWorkRequestBuilder<StoreUpdateWorker>(12, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                    .build()

                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }.onFailure { err ->
                android.util.Log.w("StoreUpdateWorker", "Failed to schedule periodic self-update checks", err)
            }
        }

        fun cancelPeriodicChecks(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            }.onFailure { err ->
                android.util.Log.w("StoreUpdateWorker", "Failed to cancel periodic self-update checks", err)
            }
        }
    }
}
