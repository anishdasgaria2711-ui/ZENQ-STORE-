package com.example.data.updates

import com.example.branding.BrandConfig
import com.example.core.store.SourceRegistry
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.MarketplaceCatalogueRepository
import com.example.data.local.OrbitDao
import com.example.data.local.OrbitSourceEntity
import com.example.data.local.ZenqPreferences
import com.example.data.network.ForgeReleaseResolver
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.ForgeType
import com.example.domain.InstalledAppInfo
import com.example.domain.OrbitSource
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.SourceCheckPhase
import com.example.domain.StoreApp
import com.example.domain.UpdateCheckPhase
import com.example.domain.UpdateCheckState
import com.example.domain.UpdateEntry
import com.example.domain.UpdateSourceStatus
import com.example.domain.VersionUtils
import com.example.platform.InstalledAppsManager
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

data class UpdateCheckSummary(
    val updates: List<UpdateEntry>,
    val checkedCount: Int,
    val failedCount: Int,
    val notifiedCount: Int,
    val checkedAt: Long,
    val errorMessage: String? = null,
    val sourceStatuses: List<UpdateSourceStatus> = emptyList(),
)

/**
 * Coordinates live upstream release checks for ZENQ-tracked, Orion-matched, Orbit custom repos,
 * and Genuine repository (F-Droid, IzzyOnDroid, Guardian Project, microG, DivestOS,
 * Official Developer Releases) installed apps. Bounds every network request with timeouts,
 * isolates per-source failures, prevents concurrent/stuck runs, and publishes deduplicated notifications.
 */
class UpdateChecker(
    private val installedAppsManager: InstalledAppsManager,
    private val updateRepository: UpdateRepository,
    private val forgeResolver: ForgeReleaseResolver,
    private val updateNotifier: UpdateNotifier,
    private val preferences: ZenqPreferences,
    private val marketplaceCatalogueRepository: MarketplaceCatalogueRepository? = null,
    private val sourceRegistry: SourceRegistry? = null,
    private val orbitDao: OrbitDao? = null,
) {
    private val checkMutex = Mutex()

    suspend fun checkForUpdates(
        installedAppsOverride: List<InstalledAppInfo>? = null,
        catalogAppsOverride: List<StoreApp>? = null,
        orbitSourcesOverride: List<OrbitSource>? = null,
        notifyUser: Boolean = true,
        bypassCache: Boolean = true,
        perRequestTimeoutMs: Long = DEFAULT_REQUEST_TIMEOUT_MS,
        onProgress: (UpdateCheckState) -> Unit = {},
    ): UpdateCheckSummary = checkMutex.withLock {
        withContext(Dispatchers.IO) {
            val previousCheckedAt = preferences.getLastUpdateCheckAt()
            val installed = installedAppsOverride
                ?: installedAppsManager.loadInstalledApps(includeSystem = true)
            updateRepository.syncTrackedWithDevice(installed)

            val catalog = catalogAppsOverride ?: updateRepository.getAllCachedAppsOnce()
            val candidates = updateRepository.collectCheckCandidates(installed, catalog)
            val checkedAt = System.currentTimeMillis()
            val installedByPkg = installed.associateBy { it.packageName.lowercase() }
            val coveredPkgs = candidates.mapTo(HashSet()) { it.second.packageName.lowercase() }

            val sourceMap = LinkedHashMap<String, UpdateSourceStatus>().apply {
                put(
                    SOURCE_COMMUNITY,
                    UpdateSourceStatus(
                        sourceId = SOURCE_COMMUNITY,
                        sourceName = "Community Hub",
                        phase = SourceCheckPhase.CHECKING,
                    ),
                )
                if (marketplaceCatalogueRepository != null) {
                    put(
                        SOURCE_GENUINE,
                        UpdateSourceStatus(
                            sourceId = SOURCE_GENUINE,
                            sourceName = "Genuine Repos",
                            phase = SourceCheckPhase.CHECKING,
                        ),
                    )
                }
            }

            fun emitProgress(
                phase: UpdateCheckPhase,
                checkedCount: Int = 0,
                updatesFound: Int = 0,
                failedCount: Int = 0,
                errorMessage: String? = null,
                isChecking: Boolean = true,
                effectiveCheckedAt: Long = previousCheckedAt,
            ) {
                onProgress(
                    UpdateCheckState(
                        isChecking = isChecking,
                        lastCheckedAt = effectiveCheckedAt,
                        checkedCount = checkedCount,
                        errorMessage = errorMessage,
                        phase = phase,
                        updatesFoundCount = updatesFound,
                        failedCount = failedCount,
                        sourceStatuses = sourceMap.values.toList(),
                    )
                )
            }

            emitProgress(phase = UpdateCheckPhase.CHECKING)

            // 1. Collect installed apps backed by Orbit repositories
            val orbitEntitiesById = ConcurrentHashMap<String, OrbitSourceEntity>()
            val orbitPool: List<OrbitSource> = orbitSourcesOverride ?: runCatching {
                orbitDao?.observeAll()?.first().orEmpty().also { list ->
                    list.forEach { orbitEntitiesById[it.id] = it }
                }.map {
                    OrbitSource(
                        id = it.id,
                        name = it.name,
                        url = it.url,
                        forgeType = runCatching { ForgeType.valueOf(it.forgeType) }.getOrDefault(ForgeType.UNKNOWN),
                        repoSlug = it.repoSlug,
                        packageName = it.packageName,
                        latestVersion = it.latestVersion,
                        lastCheckedAt = it.lastCheckedAt,
                        latestAssetUrl = it.latestAssetUrl,
                        releaseNotes = it.releaseNotes,
                        checkError = it.checkError,
                    )
                }
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                emptyList()
            }

            val orbitCandidates = buildList<Pair<OrbitSource, InstalledAppInfo>> {
                if (orbitPool.isEmpty()) return@buildList
                val catalogBySlug = catalog.mapNotNull { app ->
                    OrionCatalogProcessor.primaryRepoKey(app)?.let { it to app }
                }.toMap()
                for (src in orbitPool) {
                    val directPkg = src.packageName.trim().lowercase()
                    val matchedCatalog = if (directPkg.isBlank() && src.repoSlug.isNotBlank()) {
                        catalogBySlug[src.repoSlug.lowercase()]
                    } else null
                    val targetPkg = directPkg.ifBlank {
                        matchedCatalog?.packageName?.trim()?.lowercase().orEmpty()
                    }
                    if (targetPkg.isBlank() || targetPkg == BrandConfig.APPLICATION_ID.lowercase()) continue
                    if (targetPkg in coveredPkgs) continue
                    val inst = installedByPkg[targetPkg] ?: continue
                    coveredPkgs.add(targetPkg)
                    add(src to inst)
                }
            }
            if (orbitPool.isNotEmpty() || orbitCandidates.isNotEmpty()) {
                sourceMap[SOURCE_ORBIT] = UpdateSourceStatus(
                    sourceId = SOURCE_ORBIT,
                    sourceName = "Orbit Repos",
                    phase = SourceCheckPhase.CHECKING,
                )
                emitProgress(phase = UpdateCheckPhase.CHECKING)
            }

            // 2. Discover installed apps present in Genuine repositories (bounded with timeout)
            var genuineLoadError: String? = null
            val genuineCandidates: List<Pair<CatalogueApp, InstalledAppInfo>> = buildList {
                val repo = marketplaceCatalogueRepository ?: return@buildList
                var genuinePool = repo.genuineState.value.apps
                if (genuinePool.isEmpty() && catalogAppsOverride == null) {
                    val loadRes = runCatching {
                        withTimeoutOrNull(GENUINE_CATALOG_TIMEOUT_MS) {
                            repo.loadGenuineApps(force = false)
                        }
                    }.getOrElse { err ->
                        if (err is CancellationException) throw err
                        genuineLoadError = err.localizedMessage ?: "Genuine repository sync failed"
                        null
                    }
                    if (loadRes == null && genuineLoadError == null) {
                        genuineLoadError = "Genuine repository sync timed out"
                    }
                    genuinePool = loadRes?.apps.orEmpty()
                    if (genuinePool.isEmpty() && loadRes?.errorMessage != null && genuineLoadError == null) {
                        genuineLoadError = loadRes.errorMessage
                    }
                }
                for (catApp in genuinePool) {
                    val pkg = catApp.packageName.trim().lowercase()
                    if (pkg.isBlank() || pkg == BrandConfig.APPLICATION_ID.lowercase()) continue
                    if (pkg in coveredPkgs) continue
                    if (!catApp.canDownloadDirectly) continue
                    if (sourceRegistry?.isEnabled(catApp.sourceId) == false) continue
                    val inst = installedByPkg[pkg] ?: continue
                    coveredPkgs.add(pkg)
                    add(catApp to inst)
                }
            }

            val totalChecked = candidates.size + orbitCandidates.size + genuineCandidates.size
            if (totalChecked == 0) {
                if (genuineLoadError != null) {
                    sourceMap[SOURCE_GENUINE] = sourceMap[SOURCE_GENUINE]?.copy(
                        phase = SourceCheckPhase.FAILED,
                        errorMessage = genuineLoadError,
                    ) ?: UpdateSourceStatus(SOURCE_GENUINE, "Genuine Repos", SourceCheckPhase.FAILED, errorMessage = genuineLoadError)
                } else {
                    sourceMap[SOURCE_GENUINE]?.let {
                        sourceMap[SOURCE_GENUINE] = it.copy(phase = SourceCheckPhase.DONE)
                    }
                }
                sourceMap[SOURCE_COMMUNITY] = sourceMap[SOURCE_COMMUNITY]!!.copy(phase = SourceCheckPhase.DONE)
                sourceMap[SOURCE_ORBIT]?.let {
                    sourceMap[SOURCE_ORBIT] = it.copy(phase = SourceCheckPhase.DONE)
                }

                val preserveCache = genuineLoadError != null
                updateRepository.saveCheckResults(
                    checkedAt = checkedAt,
                    updates = emptyList(),
                    trackedPackagesChecked = emptyMap(),
                    preservePreviousOnTotalFailure = preserveCache,
                )
                val finalPhase = if (preserveCache) UpdateCheckPhase.FAILED else UpdateCheckPhase.COMPLETED
                val finalTs = if (preserveCache) previousCheckedAt else checkedAt
                emitProgress(
                    phase = finalPhase,
                    checkedCount = 0,
                    updatesFound = 0,
                    failedCount = if (preserveCache) 1 else 0,
                    errorMessage = genuineLoadError,
                    isChecking = false,
                    effectiveCheckedAt = finalTs,
                )
                return@withContext UpdateCheckSummary(
                    updates = emptyList(),
                    checkedCount = 0,
                    failedCount = if (preserveCache) 1 else 0,
                    notifiedCount = 0,
                    checkedAt = finalTs,
                    errorMessage = genuineLoadError,
                    sourceStatuses = sourceMap.values.toList(),
                )
            }

            val currentSettings = preferences.settings.first()
            val ignored = updateRepository.ignoredUpdates.first()
            val lockedVariants = preferences.getLockedVariantsMap()
            val concurrency = Semaphore(8)
            val releaseMemo = ConcurrentHashMap<String, Result<ReleaseInfo>>()
            val trackedResults = ConcurrentHashMap<String, Pair<String, String?>>()

            val outcomes: List<Triple<String, UpdateEntry?, Throwable?>> = coroutineScope {
                val communityJobs = candidates.map { (app, inst, isTracked) ->
                    async {
                        val memoKey = buildMemoKey(app, currentSettings.preferredAbi)
                        val relResult = releaseMemo[memoKey] ?: concurrency.withPermit {
                            val resolved = withTimeoutOrNull(perRequestTimeoutMs) {
                                forgeResolver.resolveLatestRelease(
                                    app = app,
                                    preferredForge = null,
                                    preferredAbi = currentSettings.preferredAbi,
                                    preferLiveUpstream = bypassCache,
                                    bypassCache = bypassCache,
                                )
                            } ?: Result.failure(IllegalStateException("Timed out checking ${app.name}"))
                            if (resolved.isSuccess) {
                                releaseMemo[memoKey] = resolved
                            }
                            resolved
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
                                        installedVersionCode = inst.versionCode,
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
                                if (err is CancellationException) throw err
                                failure = err
                                trackedResults[inst.packageName] = "" to (err.localizedMessage ?: "Check failed")
                            }
                        Triple(SOURCE_COMMUNITY, entry, failure)
                    }
                }

                val orbitJobs = orbitCandidates.map { (src, inst) ->
                    async {
                        val relResult = concurrency.withPermit {
                            withTimeoutOrNull(perRequestTimeoutMs) {
                                forgeResolver.resolveForOrbit(src, currentSettings.preferredAbi)
                            } ?: Result.failure(IllegalStateException("Timed out checking Orbit source ${src.name}"))
                        }
                        var failure: Throwable? = null
                        var entry: UpdateEntry? = null
                        relResult
                            .onSuccess { rel ->
                                trackedResults[inst.packageName] = rel.version to null
                                val topAsset = rel.assets.firstOrNull {
                                    VersionUtils.isInstallableAsset(it.name) && it.isCompatible
                                } ?: rel.assets.firstOrNull()
                                if (orbitDao != null) {
                                    runCatching {
                                        val existingEntity = orbitEntitiesById[src.id]
                                        orbitDao.upsert(
                                            OrbitSourceEntity(
                                                id = src.id,
                                                name = src.name,
                                                url = src.url,
                                                forgeType = src.forgeType.name,
                                                repoSlug = src.repoSlug,
                                                packageName = src.packageName.ifBlank { inst.packageName },
                                                latestVersion = rel.version,
                                                lastCheckedAt = checkedAt,
                                                latestAssetUrl = topAsset?.downloadUrl.orEmpty(),
                                                releaseNotes = rel.changelog.take(400),
                                                checkError = null,
                                            )
                                        )
                                    }
                                }
                                val isIgnored = ignored[inst.packageName]?.equals(rel.version, ignoreCase = true) == true
                                if (!isIgnored &&
                                    topAsset != null &&
                                    VersionUtils.isUpdateAvailable(
                                        installedVersion = inst.versionName,
                                        latestVersion = rel.version,
                                        installedVersionCode = inst.versionCode,
                                        allowDowngrade = false,
                                    )
                                ) {
                                    val orbitStoreApp = StoreApp(
                                        id = "orbit:${src.id}",
                                        name = src.name.ifBlank { inst.appName },
                                        description = "Tracked via Orbit repository",
                                        iconUrl = "",
                                        repoUrl = src.url,
                                        githubRepo = if (src.forgeType == ForgeType.GITHUB) src.repoSlug else "",
                                        gitlabRepo = if (src.forgeType == ForgeType.GITLAB) src.repoSlug else "",
                                        gitlabDomain = if (src.forgeType == ForgeType.GITLAB) VersionUtils.detectSourceFromUrl(src.url).domain else "",
                                        codebergRepo = if (src.forgeType == ForgeType.CODEBERG) src.repoSlug else "",
                                        releaseKeyword = "",
                                        packageName = inst.packageName,
                                        category = "Utility",
                                        author = src.repoSlug.substringBefore('/', "Orbit"),
                                        downloadUrl = topAsset.downloadUrl,
                                        screenshots = emptyList(),
                                        platform = "Android",
                                        latestVersion = rel.version,
                                        sourceOrigin = "Orbit",
                                        tags = listOf("orbit"),
                                    )
                                    entry = UpdateEntry(
                                        app = orbitStoreApp,
                                        installed = inst,
                                        release = rel,
                                        recommendedAsset = topAsset,
                                        lastCheckedAt = checkedAt,
                                        isTrackedByZenq = true,
                                    )
                                }
                            }
                            .onFailure { err ->
                                if (err is CancellationException) throw err
                                failure = err
                                trackedResults[inst.packageName] = "" to (err.localizedMessage ?: "Orbit check failed")
                            }
                        Triple(SOURCE_ORBIT, entry, failure)
                    }
                }

                val repo = marketplaceCatalogueRepository
                val genuineJobs = if (repo != null) {
                    genuineCandidates.map { (catApp, inst) ->
                        async {
                            var failure: Throwable? = null
                            var entry: UpdateEntry? = null
                            val resolvedRes = concurrency.withPermit {
                                withTimeoutOrNull(perRequestTimeoutMs) {
                                    repo.resolveGenuineDownload(catApp, currentSettings.preferredAbi)
                                } ?: Result.failure(IllegalStateException("Timed out checking ${catApp.name}"))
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
                                        installedVersionCode = inst.versionCode,
                                        latestVersionCode = resolved.versionCode,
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
                                    if (err is CancellationException) throw err
                                    failure = err
                                    trackedResults[inst.packageName] = "" to (err.localizedMessage ?: "Check failed")
                                }
                            Triple(SOURCE_GENUINE, entry, failure)
                        }
                    }
                } else emptyList()

                (communityJobs + orbitJobs + genuineJobs).awaitAll()
            }

            // Update per-source status summaries before comparing & persisting
            for (sourceId in sourceMap.keys.toList()) {
                val srcOutcomes = outcomes.filter { it.first == sourceId }
                val srcUpdates = srcOutcomes.count { it.second != null }
                val srcFailures = srcOutcomes.mapNotNull { it.third }
                val errNote = if (sourceId == SOURCE_GENUINE && genuineLoadError != null && srcOutcomes.isEmpty()) {
                    genuineLoadError
                } else {
                    srcFailures.firstOrNull()?.localizedMessage
                }
                val phase = when {
                    sourceId == SOURCE_GENUINE && genuineLoadError != null && srcOutcomes.isEmpty() -> SourceCheckPhase.FAILED
                    srcOutcomes.isNotEmpty() && srcFailures.size == srcOutcomes.size -> SourceCheckPhase.FAILED
                    else -> SourceCheckPhase.DONE
                }
                sourceMap[sourceId] = sourceMap[sourceId]!!.copy(
                    phase = phase,
                    checkedCount = srcOutcomes.size,
                    updatesFound = srcUpdates,
                    errorMessage = errNote,
                )
            }

            val updates = outcomes.mapNotNull { it.second }
                .distinctBy { it.app.packageName.ifBlank { it.app.id }.lowercase() }
                .sortedBy { it.app.name.lowercase() }
            val failures = outcomes.mapNotNull { it.third }

            emitProgress(
                phase = UpdateCheckPhase.PROCESSING,
                checkedCount = totalChecked,
                updatesFound = updates.size,
                failedCount = failures.size,
            )

            val allUpstreamFailed = totalChecked > 0 && failures.size == totalChecked
            updateRepository.saveCheckResults(
                checkedAt = checkedAt,
                updates = updates,
                trackedPackagesChecked = trackedResults,
                preservePreviousOnTotalFailure = allUpstreamFailed,
            )

            val notifiedCount = if (notifyUser && updates.isNotEmpty()) {
                updateNotifier.notifyAvailableUpdates(updates)
            } else 0

            val errorMsg = when {
                allUpstreamFailed -> failures.firstOrNull()?.localizedMessage ?: "Unable to reach upstream release servers."
                failures.isNotEmpty() -> "${failures.size} of $totalChecked upstream checks failed (${failures.firstOrNull()?.localizedMessage ?: "network"})."
                genuineLoadError != null -> genuineLoadError
                else -> null
            }
            val effectiveTs = if (allUpstreamFailed) previousCheckedAt else checkedAt
            val finalPhase = if (allUpstreamFailed) UpdateCheckPhase.FAILED else UpdateCheckPhase.COMPLETED

            emitProgress(
                phase = finalPhase,
                checkedCount = totalChecked,
                updatesFound = updates.size,
                failedCount = failures.size,
                errorMessage = errorMsg,
                isChecking = false,
                effectiveCheckedAt = effectiveTs,
            )

            UpdateCheckSummary(
                updates = updates,
                checkedCount = totalChecked,
                failedCount = failures.size,
                notifiedCount = notifiedCount,
                checkedAt = effectiveTs,
                errorMessage = errorMsg,
                sourceStatuses = sourceMap.values.toList(),
            )
        }
    }

    private fun buildMemoKey(app: StoreApp, preferredAbi: String): String {
        val repoKey = app.githubRepo.ifBlank { app.gitlabRepo }.ifBlank { app.codebergRepo }.ifBlank { app.repoUrl }
        return "${repoKey.lowercase()}:${app.releaseKeyword.lowercase()}:$preferredAbi"
    }

    companion object {
        const val DEFAULT_REQUEST_TIMEOUT_MS = 12_000L
        const val GENUINE_CATALOG_TIMEOUT_MS = 15_000L
        const val SOURCE_COMMUNITY = "community"
        const val SOURCE_GENUINE = "genuine"
        const val SOURCE_ORBIT = "orbit"
    }
}
