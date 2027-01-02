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
            val mainRes = container.catalogueRepository.fetchMainCatalogue()
            val mainOk = mainRes.getOrNull()?.isNotEmpty() == true
            val genuineState = container.marketplaceCatalogueRepository.loadGenuineApps(force = false)
            val genuineOk = genuineState.apps.isNotEmpty() &&
                genuineState.sources.any {
                    it.status == com.example.core.store.SourceStatus.AVAILABLE ||
                        it.status == com.example.core.store.SourceStatus.WEB_HANDOFF
                }
            mainRes.getOrNull()?.takeIf { it.isNotEmpty() }?.let { apps ->
                container.marketplaceCatalogueRepository.refreshModdedFromCommunity(apps)
            }
            runCatching {
                container.marketplaceCatalogueRepository.monitorModdedReleases(container.forgeResolver, force = false)
            }

            val now = System.currentTimeMillis()
            when {
                mainOk && genuineOk -> container.preferences.updateCatalogueRefreshMeta(
                    outcome = com.example.domain.CatalogueRefreshOutcome.SUCCESS.name,
                    summary = "Background refresh complete",
                    successfulTimestampMs = now,
                )
                mainOk || genuineOk -> container.preferences.updateCatalogueRefreshMeta(
                    outcome = com.example.domain.CatalogueRefreshOutcome.PARTIAL.name,
                    summary = "Partial background refresh — cached entries kept for unavailable sources",
                    successfulTimestampMs = now,
                )
                else -> container.preferences.updateCatalogueRefreshMeta(
                    outcome = com.example.domain.CatalogueRefreshOutcome.FAILED.name,
                    summary = "Background refresh failed — showing previously saved catalogue",
                    successfulTimestampMs = null,
                )
            }

            if (!mainOk && genuineState.apps.isEmpty() && genuineState.isOffline) {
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
