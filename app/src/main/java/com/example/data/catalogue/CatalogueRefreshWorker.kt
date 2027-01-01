package com.example.data.catalogue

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
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager job keeping the Genuine & Compat repository indexes fresh in the background
 * using conditional ETag / Last-Modified caching without wasting battery or bandwidth.
 */
class CatalogueRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer.getInstance(applicationContext)
        return try {
            val state = container.marketplaceCatalogueRepository.loadGenuineApps(force = false)
            container.marketplaceCatalogueRepository.monitorModdedReleases(container.forgeResolver, force = false)
            if (state.apps.isEmpty() && state.isOffline) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "zenq_periodic_catalogue_refresh"

        fun schedulePeriodicRefresh(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<CatalogueRefreshWorker>(12, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }.onFailure { err ->
                android.util.Log.w("CatalogueRefreshWorker", "Failed to schedule periodic catalogue refresh", err)
            }
        }

        fun cancelPeriodicRefresh(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            }.onFailure { err ->
                android.util.Log.w("CatalogueRefreshWorker", "Failed to cancel periodic catalogue refresh", err)
            }
        }
    }
}
