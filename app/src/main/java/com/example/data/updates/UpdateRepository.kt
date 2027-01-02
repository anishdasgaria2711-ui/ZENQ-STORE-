package com.example.data.updates

import com.example.branding.BrandConfig
import com.example.data.local.CachedAppDao
import com.example.data.local.CachedAppEntity
import com.example.data.local.CachedUpdateDao
import com.example.data.local.CachedUpdateEntity
import com.example.data.local.IgnoredUpdateDao
import com.example.data.local.IgnoredUpdateEntity
import com.example.data.local.TrackedInstallDao
import com.example.data.local.TrackedInstallEntity
import com.example.data.local.ZenqPreferences
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.ForgeType
import com.example.domain.InstalledAppInfo
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import com.example.domain.UpdateEntry
import com.example.domain.VersionUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap

data class PendingInstallMetadata(
    val packageName: String,
    val storeAppId: String,
    val appName: String,
    val repoUrl: String,
    val upstreamId: String,
    val releaseSource: String,
    val releaseKeyword: String,
    val expectedVersion: String,
    val selectedArchitecture: String,
)

/**
 * Persistent tracker & repository for ZENQ-installed apps, externally matched store apps,
 * cached update results, notification deduplication markers, and ignored updates.
 */
class UpdateRepository(
    private val trackedInstallDao: TrackedInstallDao,
    private val cachedUpdateDao: CachedUpdateDao,
    private val ignoredUpdateDao: IgnoredUpdateDao,
    private val cachedAppDao: CachedAppDao,
    private val preferences: ZenqPreferences,
) {
    private val pendingInstalls = ConcurrentHashMap<String, PendingInstallMetadata>()

    val trackedInstalls: Flow<List<TrackedInstallEntity>> = trackedInstallDao.observeAll()

    val ignoredUpdates: Flow<Map<String, String>> = ignoredUpdateDao.observeAll()
        .map { list -> list.associate { it.packageName to it.ignoredVersion } }

    val lastUpdateCheckAt: Flow<Long> = preferences.lastUpdateCheckAt

    fun observeCachedUpdates(
        installedAppsFlow: Flow<List<InstalledAppInfo>>,
    ): Flow<List<UpdateEntry>> {
        return combine(
            cachedUpdateDao.observeAll(),
            cachedAppDao.observeAll(),
            installedAppsFlow,
            ignoredUpdates,
        ) { cached, apps, installedList, ignored ->
            val appById = apps.associateBy { it.id }
            val appByPkg = apps.filter { it.packageName.isNotBlank() }.associateBy { it.packageName }
            val instByPkg = installedList.associateBy { it.packageName }

            cached.mapNotNull { row ->
                // Strictly isolate ZENQ STORE self-updates from catalogue App Updates.
                if (row.packageName.equals(BrandConfig.APPLICATION_ID, ignoreCase = true)) {
                    return@mapNotNull null
                }
                val inst = instByPkg[row.packageName] ?: return@mapNotNull null
                if (ignored[row.packageName] == row.latestVersion) return@mapNotNull null
                if (!VersionUtils.isUpdateAvailable(inst.versionName, row.latestVersion)) return@mapNotNull null
                val isGenuineId = row.appId.startsWith("genuine:", ignoreCase = true)
                val genuineOrigin = if (isGenuineId) {
                    val srcKey = row.appId.removePrefix("genuine:").substringBefore(':')
                    when (srcKey) {
                        com.example.core.store.StoreSourceIds.FDROID -> "F-Droid"
                        com.example.core.store.StoreSourceIds.IZZYONDROID -> "IzzyOnDroid"
                        com.example.core.store.StoreSourceIds.GUARDIAN_PROJECT -> "Guardian Project"
                        com.example.core.store.StoreSourceIds.MICROG -> "microG Official"
                        com.example.core.store.StoreSourceIds.DIVESTOS -> "DivestOS Official"
                        com.example.core.store.StoreSourceIds.OFFICIAL_DEV_RELEASES -> "Official Developer"
                        else -> "F-Droid"
                    }
                } else "Orion-Data"
                val storeApp = (appById[row.appId] ?: appByPkg[row.packageName])?.toDomain()
                    ?: StoreApp(
                            id = row.appId.ifBlank { row.packageName },
                            name = inst.appName,
                            description = "",
                            iconUrl = "",
                            repoUrl = row.htmlUrl,
                            githubRepo = "",
                            gitlabRepo = "",
                            gitlabDomain = "",
                            codebergRepo = "",
                            releaseKeyword = "",
                            packageName = row.packageName,
                            category = "Utility",
                            author = if (isGenuineId) genuineOrigin else "",
                            downloadUrl = row.assetUrl,
                            screenshots = emptyList(),
                            platform = "Android",
                            latestVersion = row.latestVersion,
                            sourceOrigin = genuineOrigin,
                            tags = if (isGenuineId) listOf("genuine") else emptyList(),
                        )
                val forge = runCatching { ForgeType.valueOf(row.forge) }.getOrDefault(storeApp.primaryForge)
                val asset = if (row.assetUrl.isNotBlank()) {
                    ReleaseAsset(
                        name = row.assetName,
                        downloadUrl = row.assetUrl,
                        sizeBytes = row.assetSizeBytes,
                        architecture = row.assetArchitecture.ifBlank { "universal" },
                        packageFormat = row.assetFormat.ifBlank { "APK" },
                        isCompatible = true,
                        expectedSha256 = row.assetSha256,
                    )
                } else null
                UpdateEntry(
                    app = storeApp,
                    installed = inst,
                    release = ReleaseInfo(
                        tagName = "v${row.latestVersion}",
                        version = row.latestVersion,
                        title = row.releaseTitle.ifBlank { "v${row.latestVersion}" },
                        changelog = row.changelog,
                        publishedAt = row.publishedAt,
                        forge = forge,
                        htmlUrl = row.htmlUrl,
                        assets = listOfNotNull(asset),
                    ),
                    recommendedAsset = asset,
                    lastCheckedAt = row.checkedAt,
                    isTrackedByZenq = row.isTrackedByZenq,
                )
            }
        }
    }

    /**
     * Records metadata about an APK installation initiated from ZENQ STORE.
     * This does NOT persist an installed version into Room yet; confirmation happens only after
     * Android PackageInstaller returns STATUS_SUCCESS and PackageManager verifies the package.
     */
    fun recordPendingInstall(
        app: StoreApp?,
        packageName: String,
        appName: String,
        version: String,
        selectedArchitecture: String = "universal",
    ) {
        if (packageName.isBlank()) return
        val repoUrl = app?.let { resolveRepoUrl(it) }.orEmpty()
        val upstreamId = app?.let { OrionCatalogProcessor.primaryRepoKey(it).orEmpty() }.orEmpty()
        pendingInstalls[packageName] = PendingInstallMetadata(
            packageName = packageName,
            storeAppId = app?.id ?: packageName,
            appName = app?.name ?: appName,
            repoUrl = repoUrl,
            upstreamId = upstreamId,
            releaseSource = (app?.primaryForge ?: ForgeType.UNKNOWN).name,
            releaseKeyword = app?.releaseKeyword.orEmpty(),
            expectedVersion = version,
            selectedArchitecture = selectedArchitecture,
        )
    }

    /**
     * Commits verified installed package state into Room ONLY after actual installation success.
     */
    suspend fun confirmInstallSuccess(
        packageName: String,
        verifiedInstalled: InstalledAppInfo?,
        catalogApps: List<StoreApp>,
    ) {
        if (packageName.isBlank() || verifiedInstalled == null) return
        val pending = pendingInstalls.remove(packageName)
        val matchedApp = catalogApps.firstOrNull {
            (pending != null && it.id == pending.storeAppId) ||
                it.packageName.equals(packageName, ignoreCase = true)
        }
        val existing = trackedInstallDao.getByPackage(packageName)
        val repoUrl = pending?.repoUrl?.ifBlank { null }
            ?: matchedApp?.let { resolveRepoUrl(it) }
            ?: existing?.repoUrl.orEmpty()
        val upstreamId = pending?.upstreamId?.ifBlank { null }
            ?: matchedApp?.let { OrionCatalogProcessor.primaryRepoKey(it) }
            ?: existing?.upstreamId.orEmpty()

        val entity = TrackedInstallEntity(
            packageName = packageName,
            storeAppId = pending?.storeAppId ?: matchedApp?.id ?: existing?.storeAppId ?: packageName,
            appName = verifiedInstalled.appName.ifBlank { pending?.appName ?: matchedApp?.name ?: packageName },
            repoUrl = repoUrl,
            upstreamId = upstreamId,
            releaseSource = pending?.releaseSource ?: matchedApp?.primaryForge?.name ?: existing?.releaseSource ?: ForgeType.UNKNOWN.name,
            releaseKeyword = pending?.releaseKeyword ?: matchedApp?.releaseKeyword ?: existing?.releaseKeyword.orEmpty(),
            installedVersionName = verifiedInstalled.versionName.ifBlank { pending?.expectedVersion.orEmpty() },
            installedVersionCode = verifiedInstalled.versionCode,
            selectedArchitecture = pending?.selectedArchitecture?.ifBlank { null }
                ?: existing?.selectedArchitecture ?: "universal",
            lastSuccessfulCheckAt = existing?.lastSuccessfulCheckAt ?: 0L,
            lastCheckedVersion = verifiedInstalled.versionName.ifBlank { existing?.lastCheckedVersion.orEmpty() },
            lastNotifiedVersion = existing?.lastNotifiedVersion.orEmpty(),
            installedThroughZenq = pending != null || existing?.installedThroughZenq == true,
            lastError = null,
        )
        trackedInstallDao.upsert(entity)
        // Clear any stale cached update entry if device now has >= that version
        val cached = cachedUpdateDao.getAllOnce().firstOrNull { it.packageName == packageName }
        if (cached != null && !VersionUtils.isUpdateAvailable(
                installedVersion = entity.installedVersionName,
                latestVersion = cached.latestVersion,
                installedVersionCode = entity.installedVersionCode.takeIf { it > 0L },
                latestVersionCode = null,
            )
        ) {
            cachedUpdateDao.delete(packageName)
        }
    }

    /**
     * Reconciles tracked installs against currently installed device packages (purges uninstalled apps
     * and refreshes installedVersionName/Code for externally updated apps).
     */
    suspend fun syncTrackedWithDevice(installedApps: List<InstalledAppInfo>) {
        val byPkg = installedApps.associateBy { it.packageName }
        val tracked = trackedInstallDao.getAllOnce()
        val toUpdate = mutableListOf<TrackedInstallEntity>()
        for (item in tracked) {
            val onDevice = byPkg[item.packageName]
            if (onDevice == null) {
                trackedInstallDao.delete(item.packageName)
                cachedUpdateDao.delete(item.packageName)
            } else if (
                onDevice.versionName != item.installedVersionName ||
                onDevice.versionCode != item.installedVersionCode
            ) {
                toUpdate.add(
                    item.copy(
                        appName = onDevice.appName.ifBlank { item.appName },
                        installedVersionName = onDevice.versionName,
                        installedVersionCode = onDevice.versionCode,
                    )
                )
            }
        }
        if (toUpdate.isNotEmpty()) {
            trackedInstallDao.upsertAll(toUpdate)
        }
    }

    /**
     * Builds the deduplicated list of candidate `(StoreApp, InstalledAppInfo, isTrackedByZenq)` pairs
     * combining apps explicitly tracked by ZENQ STORE + externally installed apps matched against
     * cached Orion-Data entries by `packageName`.
     */
    suspend fun collectCheckCandidates(
        installedApps: List<InstalledAppInfo>,
        catalogApps: List<StoreApp>,
    ): List<Triple<StoreApp, InstalledAppInfo, Boolean>> {
        val instByPkg = installedApps.associateBy { it.packageName.lowercase() }
        val catalogById = catalogApps.associateBy { it.id }
        val catalogByPkg = LinkedHashMap<String, StoreApp>()
        catalogApps
            .filter { it.packageName.isNotBlank() && it.availableForges.isNotEmpty() }
            .sortedByDescending { it.sourceOrigin == "Orion-Data" }
            .forEach { app ->
                val pkgKey = app.packageName.lowercase()
                if (!catalogByPkg.containsKey(pkgKey)) {
                    catalogByPkg[pkgKey] = app
                }
            }

        val trackedList = trackedInstallDao.getAllOnce()
        val seenPkg = HashSet<String>()
        val result = mutableListOf<Triple<StoreApp, InstalledAppInfo, Boolean>>()

        for (tracked in trackedList) {
            val pkgKey = tracked.packageName.lowercase()
            val inst = instByPkg[pkgKey] ?: continue
            val matched = catalogById[tracked.storeAppId]
                ?: catalogByPkg[pkgKey]
                ?: tracked.toSyntheticStoreApp()
            if (matched.availableForges.isNotEmpty()) {
                seenPkg.add(pkgKey)
                result.add(Triple(matched, inst, tracked.installedThroughZenq))
            }
        }

        for ((pkgKey, storeApp) in catalogByPkg) {
            if (pkgKey in seenPkg) continue
            val inst = instByPkg[pkgKey] ?: continue
            if (storeApp.availableForges.isNotEmpty()) {
                seenPkg.add(pkgKey)
                result.add(Triple(storeApp, inst, false))
            }
        }

        // ZENQ STORE self-updates are handled exclusively by StoreUpdateRepository.
        val selfPkg = BrandConfig.APPLICATION_ID
        return result.filterNot { (app, inst, _) ->
            app.packageName.equals(selfPkg, ignoreCase = true) ||
                inst.packageName.equals(selfPkg, ignoreCase = true)
        }
    }

    suspend fun saveCheckResults(
        checkedAt: Long,
        updates: List<UpdateEntry>,
        trackedPackagesChecked: Map<String, Pair<String, String?>>,
        preservePreviousOnTotalFailure: Boolean = false,
    ) {
        if (!preservePreviousOnTotalFailure) {
            preferences.updateLastUpdateCheckAt(checkedAt)
            val entities = updates.map { entry ->
                CachedUpdateEntity(
                    packageName = entry.app.packageName.ifBlank { entry.installed.packageName },
                    appId = entry.app.id,
                    latestVersion = entry.release.version,
                    installedVersion = entry.installed.versionName,
                    releaseTitle = entry.release.title,
                    changelog = entry.release.changelog.take(2000),
                    publishedAt = entry.release.publishedAt,
                    forge = entry.release.forge.name,
                    htmlUrl = entry.release.htmlUrl,
                    assetName = entry.recommendedAsset?.name.orEmpty(),
                    assetUrl = entry.recommendedAsset?.downloadUrl.orEmpty(),
                    assetSizeBytes = entry.recommendedAsset?.sizeBytes ?: 0L,
                    assetArchitecture = entry.recommendedAsset?.architecture.orEmpty(),
                    assetFormat = entry.recommendedAsset?.packageFormat.orEmpty(),
                    assetSha256 = entry.recommendedAsset?.expectedSha256.orEmpty(),
                    checkedAt = checkedAt,
                    isTrackedByZenq = entry.isTrackedByZenq,
                )
            }
            cachedUpdateDao.clearAll()
            if (entities.isNotEmpty()) {
                cachedUpdateDao.upsertAll(entities)
            }
        }
        if (trackedPackagesChecked.isNotEmpty()) {
            val trackedByPkg = trackedInstallDao.getAllOnce().associateBy { it.packageName }
            val updatedTracked = trackedPackagesChecked.mapNotNull { (pkg, pair) ->
                val existing = trackedByPkg[pkg] ?: return@mapNotNull null
                existing.copy(
                    lastSuccessfulCheckAt = if (pair.second == null) checkedAt else existing.lastSuccessfulCheckAt,
                    lastCheckedVersion = pair.first.ifBlank { existing.lastCheckedVersion },
                    lastError = pair.second,
                )
            }
            if (updatedTracked.isNotEmpty()) {
                trackedInstallDao.upsertAll(updatedTracked)
            }
        }
    }

    suspend fun getLastNotifiedVersion(packageName: String): String {
        return trackedInstallDao.getByPackage(packageName)?.lastNotifiedVersion.orEmpty()
    }

    suspend fun markNotifiedVersion(
        app: StoreApp,
        installed: InstalledAppInfo,
        version: String,
    ) {
        val pkg = app.packageName.ifBlank { installed.packageName }
        val existing = trackedInstallDao.getByPackage(pkg)
        if (existing != null) {
            trackedInstallDao.upsert(existing.copy(lastNotifiedVersion = version))
        } else {
            trackedInstallDao.upsert(
                TrackedInstallEntity(
                    packageName = pkg,
                    storeAppId = app.id,
                    appName = app.name.ifBlank { installed.appName },
                    repoUrl = resolveRepoUrl(app),
                    upstreamId = OrionCatalogProcessor.primaryRepoKey(app).orEmpty(),
                    releaseSource = app.primaryForge.name,
                    releaseKeyword = app.releaseKeyword,
                    installedVersionName = installed.versionName,
                    installedVersionCode = installed.versionCode,
                    selectedArchitecture = "universal",
                    lastSuccessfulCheckAt = System.currentTimeMillis(),
                    lastCheckedVersion = version,
                    lastNotifiedVersion = version,
                    installedThroughZenq = false,
                )
            )
        }
    }

    suspend fun ignoreUpdate(packageName: String, version: String) {
        ignoredUpdateDao.ignore(IgnoredUpdateEntity(packageName, version))
        cachedUpdateDao.delete(packageName)
    }

    suspend fun unignoreUpdate(packageName: String) {
        ignoredUpdateDao.unignore(packageName)
    }

    suspend fun getAllCachedAppsOnce(): List<StoreApp> =
        cachedAppDao.observeAll().first().map { it.toDomain() }

    private fun resolveRepoUrl(app: StoreApp): String = when {
        app.repoUrl.isNotBlank() -> app.repoUrl
        app.githubRepo.isNotBlank() -> "https://github.com/${app.githubRepo}"
        app.codebergRepo.isNotBlank() -> "https://codeberg.org/${app.codebergRepo}"
        app.gitlabRepo.isNotBlank() -> "https://${app.gitlabDomain.ifBlank { "gitlab.com" }}/${app.gitlabRepo}"
        else -> app.downloadUrl
    }

    private fun TrackedInstallEntity.toSyntheticStoreApp(): StoreApp {
        val detected = VersionUtils.detectSourceFromUrl(repoUrl)
        val slug = upstreamId.ifBlank { detected.repoSlug }
        val forge = runCatching { ForgeType.valueOf(releaseSource) }.getOrDefault(detected.forgeType)
        return StoreApp(
            id = storeAppId.ifBlank { packageName },
            name = appName,
            description = "",
            iconUrl = "",
            repoUrl = repoUrl,
            githubRepo = if (forge == ForgeType.GITHUB) slug else "",
            gitlabRepo = if (forge == ForgeType.GITLAB) slug else "",
            gitlabDomain = if (forge == ForgeType.GITLAB) detected.domain.ifBlank { "gitlab.com" } else "",
            codebergRepo = if (forge == ForgeType.CODEBERG) slug else "",
            releaseKeyword = releaseKeyword,
            packageName = packageName,
            category = "Utility",
            author = slug.substringBefore('/', ""),
            downloadUrl = if (forge == ForgeType.DIRECT) repoUrl else "",
            screenshots = emptyList(),
            platform = "Android",
            latestVersion = lastCheckedVersion,
        )
    }

    private fun CachedAppEntity.toDomain() = StoreApp(
        id = id,
        name = name,
        description = description,
        iconUrl = iconUrl,
        repoUrl = repoUrl,
        githubRepo = githubRepo,
        gitlabRepo = gitlabRepo,
        gitlabDomain = gitlabDomain,
        codebergRepo = codebergRepo,
        releaseKeyword = releaseKeyword,
        packageName = packageName,
        category = category,
        author = author,
        downloadUrl = downloadUrl,
        screenshots = screenshotsJoined.split('\n').filter { it.isNotBlank() },
        platform = platform,
        isShizuku = isShizuku,
        latestVersion = latestVersion,
        featured = featured,
        isNew = isNew,
        sourceOrigin = sourceOrigin,
        requiresMicroG = requiresMicroG,
        dependencyHints = dependencyHintsJoined.split('\n').filter { it.isNotBlank() },
        developer = developer,
        license = license,
        officialSite = officialSite,
        telegram = telegram,
        patches = patchesJoined.split('\n').filter { it.isNotBlank() },
        stars = stars,
        downloadCount = downloadCount,
        sizeLabel = sizeLabel,
        isNonFree = isNonFree,
        tags = tagsJoined.split('\n').filter { it.isNotBlank() },
        aliases = aliasesJoined.split('\n').filter { it.isNotBlank() },
    )

    companion object {
        const val SELF_APP_ID = "zenq-store-self"

        fun selfStoreApp(): StoreApp = StoreApp(
            id = SELF_APP_ID,
            name = BrandConfig.APP_NAME,
            description = BrandConfig.TAGLINE,
            iconUrl = "",
            repoUrl = BrandConfig.ZENQ_REPO_URL,
            githubRepo = BrandConfig.ZENQ_GITHUB_REPO,
            gitlabRepo = "",
            gitlabDomain = "",
            codebergRepo = "",
            releaseKeyword = "",
            packageName = BrandConfig.APPLICATION_ID,
            category = "Utility",
            author = "ZENQ",
            downloadUrl = BrandConfig.ZENQ_LATEST_APK_URL,
            screenshots = emptyList(),
            platform = "Android",
            latestVersion = BrandConfig.VERSION_NAME,
            sourceOrigin = "GitHub",
        )
    }
}

typealias InstalledAppTracker = UpdateRepository
