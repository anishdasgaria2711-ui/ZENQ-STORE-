package com.example.data.updates

import com.example.data.local.ZenqPreferences
import com.example.data.network.ForgeReleaseResolver
import com.example.domain.InstalledAppInfo
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import com.example.domain.UpdateEntry
import com.example.domain.VersionUtils
import com.example.platform.InstalledAppsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class UpdateCheckSummary(
    val updates: List<UpdateEntry>,
    val checkedCount: Int,
    val failedCount: Int,
    val notifiedCount: Int,
    val checkedAt: Long,
    val errorMessage: String? = null,
)

/**
 * Coordinates live upstream release checks for ZENQ-tracked and Orion-matched installed apps.
 * Deduplicates repo requests, bounds concurrent forge API calls, enforces downgrade/ABI rules,
 * persists results via [UpdateRepository], and publishes deduplicated notifications via [UpdateNotifier].
 */
class UpdateChecker(
    private val installedAppsManager: InstalledAppsManager,
    private val updateRepository: UpdateRepository,
    private val forgeResolver: ForgeReleaseResolver,
    private val updateNotifier: UpdateNotifier,
    private val preferences: ZenqPreferences,
) {
    private val checkMutex = Mutex()

    suspend fun checkForUpdates(
        installedAppsOverride: List<InstalledAppInfo>? = null,
        catalogAppsOverride: List<StoreApp>? = null,
        notifyUser: Boolean = true,
        bypassCache: Boolean = true,
    ): UpdateCheckSummary = checkMutex.withLock {
        withContext(Dispatchers.IO) {
            val installed = installedAppsOverride
                ?: installedAppsManager.loadInstalledApps(includeSystem = true)
            updateRepository.syncTrackedWithDevice(installed)

            val catalog = catalogAppsOverride ?: updateRepository.getAllCachedAppsOnce()
            val candidates = updateRepository.collectCheckCandidates(installed, catalog)
            val checkedAt = System.currentTimeMillis()
            if (candidates.isEmpty()) {
                updateRepository.saveCheckResults(checkedAt, emptyList(), emptyMap())
                return@withContext UpdateCheckSummary(
                    updates = emptyList(),
                    checkedCount = 0,
                    failedCount = 0,
                    notifiedCount = 0,
                    checkedAt = checkedAt,
                )
            }

            val currentSettings = preferences.settings.first()
            val ignored = updateRepository.ignoredUpdates.first()
            val lockedVariants = preferences.getLockedVariantsMap()
            val concurrency = Semaphore(8)
            val releaseMemo = ConcurrentHashMap<String, Result<ReleaseInfo>>()
            val trackedResults = ConcurrentHashMap<String, Pair<String, String?>>()

            val outcomes: List<Pair<UpdateEntry?, Throwable?>> = coroutineScope {
                candidates.map { (app, inst, isTracked) ->
                    async {
                        val memoKey = buildMemoKey(app, currentSettings.preferredAbi)
                        val relResult = releaseMemo[memoKey] ?: concurrency.withPermit {
                            forgeResolver.resolveLatestRelease(
                                app = app,
                                preferredForge = null,
                                preferredAbi = currentSettings.preferredAbi,
                                preferLiveUpstream = bypassCache,
                                bypassCache = bypassCache,
                            ).also { releaseMemo[memoKey] = it }
                        }

                        var failure: Throwable? = null
                        var entry: UpdateEntry? = null
                        relResult
                            .onSuccess { rel ->
                                trackedResults[inst.packageName] = rel.version to null
                                val lockedVariant = lockedVariants[app.id]
                                val bestAsset = forgeResolver.selectBestCompatibleAsset(
                                    release = rel,
                                    app = app,
                                    preferredAbi = currentSettings.preferredAbi,
                                    lockedVariant = lockedVariant,
                                )
                                val isIgnored = ignored[inst.packageName]?.equals(rel.version, ignoreCase = true) == true
                                if (!isIgnored &&
                                    bestAsset != null &&
                                    VersionUtils.isUpdateAvailable(
                                        installedVersion = inst.versionName,
                                        latestVersion = rel.version,
                                        allowDowngrade = false,
                                    )
                                ) {
                                    entry = UpdateEntry(
                                        app = app,
                                        installed = inst,
                                        release = rel,
                                        recommendedAsset = bestAsset,
                                        lastCheckedAt = checkedAt,
                                        isTrackedByZenq = isTracked,
                                    )
                                }
                            }
                            .onFailure { err ->
                                failure = err
                                trackedResults[inst.packageName] = "" to (err.localizedMessage ?: "Check failed")
                            }
                        entry to failure
                    }
                }.awaitAll()
            }

            val updates = outcomes.mapNotNull { it.first }
                .distinctBy { it.app.packageName.ifBlank { it.app.id } }
                .sortedBy { it.app.name.lowercase() }
            val failures = outcomes.mapNotNull { it.second }

            updateRepository.saveCheckResults(
                checkedAt = checkedAt,
                updates = updates,
                trackedPackagesChecked = trackedResults,
            )

            val notifiedCount = if (notifyUser && updates.isNotEmpty()) {
                updateNotifier.notifyAvailableUpdates(updates)
            } else 0

            val errorMsg = if (failures.size == candidates.size && candidates.isNotEmpty()) {
                failures.firstOrNull()?.localizedMessage ?: "Unable to reach upstream release servers."
            } else if (failures.isNotEmpty()) {
                "${failures.size} of ${candidates.size} upstream checks failed (${failures.firstOrNull()?.localizedMessage ?: "network"})."
            } else null

            UpdateCheckSummary(
                updates = updates,
                checkedCount = candidates.size,
                failedCount = failures.size,
                notifiedCount = notifiedCount,
                checkedAt = checkedAt,
                errorMessage = errorMsg,
            )
        }
    }

    private fun buildMemoKey(app: StoreApp, preferredAbi: String): String {
        val repoKey = app.githubRepo.ifBlank { app.gitlabRepo }.ifBlank { app.codebergRepo }.ifBlank { app.repoUrl }
        return "${repoKey.lowercase()}:${app.releaseKeyword.lowercase()}:$preferredAbi"
    }
}
