package com.example.data.updates

import com.example.branding.BrandConfig
import com.example.core.store.SourceRegistry
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.MarketplaceCatalogueRepository
import com.example.data.local.ZenqPreferences
import com.example.data.network.ForgeReleaseResolver
import com.example.domain.ForgeType
import com.example.domain.InstalledAppInfo
import com.example.domain.ReleaseAsset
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
 * Coordinates live upstream release checks for ZENQ-tracked, Orion-matched, and Genuine repository
 * (F-Droid, IzzyOnDroid, Guardian Project, microG, DivestOS, Official Developer Releases)
 * installed apps. Deduplicates repo requests, bounds concurrent calls, enforces anti-downgrade &
 * ABI rules, persists results via [UpdateRepository], and publishes deduplicated notifications.
 */
class UpdateChecker(
    private val installedAppsManager: InstalledAppsManager,
    private val updateRepository: UpdateRepository,
    private val forgeResolver: ForgeReleaseResolver,
    private val updateNotifier: UpdateNotifier,
    private val preferences: ZenqPreferences,
    private val marketplaceCatalogueRepository: MarketplaceCatalogueRepository? = null,
    private val sourceRegistry: SourceRegistry? = null,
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
            val installedByPkg = installed.associateBy { it.packageName }
            val coveredPkgs = candidates.mapTo(HashSet()) { it.second.packageName }

            // Discover installed apps present in Genuine repositories when catalogue is loaded or override is absent
            val genuineCandidates: List<Pair<CatalogueApp, InstalledAppInfo>> = buildList {
                val repo = marketplaceCatalogueRepository ?: return@buildList
                var genuinePool = repo.genuineState.value.apps
                if (genuinePool.isEmpty() && catalogAppsOverride == null) {
                    genuinePool = runCatching { repo.loadGenuineApps(force = false).apps }.getOrDefault(emptyList())
                }
                for (catApp in genuinePool) {
                    val pkg = catApp.packageName.trim()
                    if (pkg.isBlank() || pkg == BrandConfig.APPLICATION_ID) continue
                    if (pkg in coveredPkgs) continue
                    if (!catApp.canDownloadDirectly) continue
                    if (sourceRegistry?.isEnabled(catApp.sourceId) == false) continue
                    val inst = installedByPkg[pkg] ?: continue
                    coveredPkgs.add(pkg)
                    add(catApp to inst)
                }
            }

            val totalChecked = candidates.size + genuineCandidates.size
            if (totalChecked == 0) {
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
                val communityJobs = candidates.map { (app, inst, isTracked) ->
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
                }

                val repo = marketplaceCatalogueRepository
                val genuineJobs = if (repo != null) {
                    genuineCandidates.map { (catApp, inst) ->
                        async {
                            var failure: Throwable? = null
                            var entry: UpdateEntry? = null
                            val resolvedRes = concurrency.withPermit {
                                repo.resolveGenuineDownload(catApp, currentSettings.preferredAbi)
                            }
                            resolvedRes
                                .onSuccess { resolved ->
                                    trackedResults[inst.packageName] = resolved.versionName to null
                                    val isIgnored = ignored[inst.packageName]?.equals(resolved.versionName, ignoreCase = true) == true
                                    val versionCodeNewer = resolved.versionCode > 0L &&
                                        inst.versionCode > 0L &&
                                        resolved.versionCode > inst.versionCode
                                    val versionCodeNotDowngrade = resolved.versionCode <= 0L ||
                                        inst.versionCode <= 0L ||
                                        resolved.versionCode >= inst.versionCode
                                    val versionNameNewer = VersionUtils.isUpdateAvailable(
                                        installedVersion = inst.versionName,
                                        latestVersion = resolved.versionName,
                                        allowDowngrade = false,
                                    )
                                    val hasAbiConflict = resolved.nativeAbis.isNotEmpty() &&
                                        VersionUtils.deviceAbis().none { dev ->
                                            resolved.nativeAbis.any { it.equals(dev, ignoreCase = true) }
                                        }
                                    val hasMinSdkConflict = resolved.minSdkVersion > 0 &&
                                        resolved.minSdkVersion > android.os.Build.VERSION.SDK_INT

                                    if (!isIgnored &&
                                        !hasAbiConflict &&
                                        !hasMinSdkConflict &&
                                        versionCodeNotDowngrade &&
                                        (versionCodeNewer || versionNameNewer)
                                    ) {
                                        val asset = ReleaseAsset(
                                            name = resolved.directApkUrl.substringAfterLast('/').ifBlank { "${catApp.packageName}.apk" },
                                            downloadUrl = resolved.directApkUrl,
                                            sizeBytes = resolved.sizeBytes,
                                            architecture = resolved.nativeAbis.firstOrNull() ?: "universal",
                                            packageFormat = resolved.fileFormat.ifBlank { "APK" },
                                            isCompatible = true,
                                            expectedSha256 = resolved.sha256,
                                        )
                                        val storeWrapper = catApp.backingStoreApp ?: StoreApp(
                                            id = catApp.stableId,
                                            name = catApp.name,
                                            description = catApp.summary,
                                            iconUrl = catApp.iconUrl,
                                            repoUrl = catApp.webUrl,
                                            githubRepo = "",
                                            gitlabRepo = "",
                                            gitlabDomain = "",
                                            codebergRepo = "",
                                            releaseKeyword = "",
                                            packageName = catApp.packageName,
                                            category = catApp.category.ifBlank { "Utility" },
                                            author = catApp.developer.ifBlank { catApp.sourceName },
                                            downloadUrl = resolved.directApkUrl,
                                            screenshots = catApp.screenshots,
                                            platform = "Android",
                                            latestVersion = resolved.versionName,
                                            sourceOrigin = catApp.sourceName,
                                            developer = catApp.developer,
                                            license = catApp.license,
                                            officialSite = catApp.originalProjectUrl,
                                            tags = listOf("genuine", catApp.sourceId),
                                        )
                                        val releaseInfo = ReleaseInfo(
                                            tagName = "v${resolved.versionName}",
                                            version = resolved.versionName,
                                            title = "${catApp.name} v${resolved.versionName} (${catApp.sourceName})",
                                            changelog = resolved.whatsNew.ifBlank { catApp.changelog },
                                            publishedAt = catApp.lastUpdatedLabel,
                                            forge = ForgeType.DIRECT,
                                            htmlUrl = catApp.webUrl,
                                            assets = listOf(asset),
                                        )
                                        entry = UpdateEntry(
                                            app = storeWrapper,
                                            installed = inst,
                                            release = releaseInfo,
                                            recommendedAsset = asset,
                                            lastCheckedAt = checkedAt,
                                            isTrackedByZenq = false,
                                        )
                                    }
                                }
                                .onFailure { err ->
                                    failure = err
                                    trackedResults[inst.packageName] = "" to (err.localizedMessage ?: "Check failed")
                                }
                            entry to failure
                        }
                    }
                } else emptyList()

                (communityJobs + genuineJobs).awaitAll()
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

            val errorMsg = if (failures.size == totalChecked && totalChecked > 0) {
                failures.firstOrNull()?.localizedMessage ?: "Unable to reach upstream release servers."
            } else if (failures.isNotEmpty()) {
                "${failures.size} of $totalChecked upstream checks failed (${failures.firstOrNull()?.localizedMessage ?: "network"})."
            } else null

            UpdateCheckSummary(
                updates = updates,
                checkedCount = totalChecked,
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
