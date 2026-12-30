package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppContainer
import com.example.data.ai.AiChatMessage
import com.example.data.local.FavoriteEntity
import com.example.data.local.IgnoredUpdateEntity
import com.example.data.local.LocalBundleEntity
import com.example.data.local.OrbitSourceEntity
import com.example.data.local.UserProgressEntity
import com.example.data.network.ForgeReleaseResolver
import com.example.domain.Achievement
import com.example.domain.AppTab
import com.example.domain.DownloadTask
import com.example.domain.ForgeType
import com.example.domain.InstallState
import com.example.domain.InstalledAppInfo
import com.example.domain.InstallerMethod
import com.example.domain.LoadState
import com.example.domain.LocalBundle
import com.example.domain.MagiskModule
import com.example.domain.OrbitSource
import com.example.domain.PalettePreset
import com.example.domain.RateLimitInfo
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.ReleaseNoteEntry
import com.example.domain.SentinelScanReport
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.ThemeMode
import com.example.domain.UserProgress
import com.example.domain.VersionUtils
import com.example.domain.ZenqRoute
import com.example.domain.ZenqSettings
import com.example.platform.InstallStatusBus
import com.example.platform.PrivilegedEnvironmentStatus
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "ZenqViewModel"

class ZenqViewModel(application: Application) : AndroidViewModel(application) {
    val container = AppContainer(application)

    // Navigation state
    private val _currentTab = MutableStateFlow(AppTab.STORE)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _backStack = MutableStateFlow<List<ZenqRoute>>(listOf(ZenqRoute.Main))
    val currentRoute: StateFlow<ZenqRoute> = _backStack
        .map { it.lastOrNull() ?: ZenqRoute.Main }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ZenqRoute.Main)

    // Settings
    val settings: StateFlow<ZenqSettings> = container.preferences.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ZenqSettings())

    // Snack/Toast banner messages
    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    // Catalogue states
    private val _storeState = MutableStateFlow<LoadState<List<StoreApp>>>(LoadState.Loading)
    val storeState: StateFlow<LoadState<List<StoreApp>>> = _storeState.asStateFlow()

    private val _shizukuState = MutableStateFlow<LoadState<List<StoreApp>>>(LoadState.Loading)
    val shizukuState: StateFlow<LoadState<List<StoreApp>>> = _shizukuState.asStateFlow()

    private val _magiskState = MutableStateFlow<LoadState<List<MagiskModule>>>(LoadState.Loading)
    val magiskState: StateFlow<LoadState<List<MagiskModule>>> = _magiskState.asStateFlow()

    private val _releaseNotes = MutableStateFlow<List<ReleaseNoteEntry>>(emptyList())
    val releaseNotes: StateFlow<List<ReleaseNoteEntry>> = _releaseNotes.asStateFlow()

    // Search & filter state
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _selectedForgeFilter = MutableStateFlow<ForgeType?>(null)
    val selectedForgeFilter: StateFlow<ForgeType?> = _selectedForgeFilter.asStateFlow()

    private val _sortOption = MutableStateFlow(SortOption.NAME_ASC)
    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    // All cached apps combined
    val allApps: StateFlow<List<StoreApp>> = container.catalogueRepository.cachedApps
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Favorites & Ignored updates
    val favoriteIds: StateFlow<Set<String>> = container.database.favoriteDao().observeIds()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val ignoredUpdates: StateFlow<Map<String, String>> = container.database.ignoredUpdateDao().observeAll()
        .map { list -> list.associate { it.packageName to it.ignoredVersion } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // Installed apps
    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    val installedByPackage: StateFlow<Map<String, InstalledAppInfo>> = _installedApps
        .map { list -> list.associateBy { it.packageName } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // Downloads & Installer
    val downloads: StateFlow<List<DownloadTask>> = container.downloadEngine.tasks
    val installState: StateFlow<InstallState> = InstallStatusBus.state
    val rateLimits: StateFlow<Map<ForgeType, RateLimitInfo>> = container.networkClient.rateLimits

    // Per-app release resolution cache
    private val _activeRelease = MutableStateFlow<LoadState<ReleaseInfo>?>(null)
    val activeRelease: StateFlow<LoadState<ReleaseInfo>?> = _activeRelease.asStateFlow()

    private val _lockedVariant = MutableStateFlow<String?>(null)
    val lockedVariant: StateFlow<String?> = _lockedVariant.asStateFlow()

    // Orbit sources
    val orbitSources: StateFlow<List<OrbitSource>> = container.database.orbitDao().observeAll()
        .map { list ->
            list.map {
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
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _isCheckingOrbit = MutableStateFlow(false)
    val isCheckingOrbit: StateFlow<Boolean> = _isCheckingOrbit.asStateFlow()

    // Sentinel security
    val scanHistory: StateFlow<List<SentinelScanReport>> = container.sentinelScanner.history
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _latestScanReport = MutableStateFlow<SentinelScanReport?>(null)
    val latestScanReport: StateFlow<SentinelScanReport?> = _latestScanReport.asStateFlow()

    // Privileged tools status
    private val _envStatus = MutableStateFlow(container.privilegedToolsDetector.inspect())
    val envStatus: StateFlow<PrivilegedEnvironmentStatus> = _envStatus.asStateFlow()

    // Bundles
    val bundles: StateFlow<List<LocalBundle>> = container.database.bundleDao().observeAll()
        .map { list ->
            list.map {
                LocalBundle(
                    id = it.id,
                    name = it.name,
                    description = it.description,
                    appIds = it.appIdsJoined.split(',').filter { id -> id.isNotBlank() },
                    createdAt = it.createdAt,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Local User Progress & Achievements
    val userProgress: StateFlow<UserProgress> = container.database.progressDao().observe()
        .map { e ->
            if (e == null) UserProgress()
            else UserProgress(
                displayName = e.displayName,
                xp = e.xp,
                appsViewed = e.appsViewed,
                downloadsCompleted = e.downloadsCompleted,
                scansCompleted = e.scansCompleted,
                orbitCount = e.orbitCount,
                dinoHighScore = e.dinoHighScore,
                bundlesCreated = e.bundlesCreated,
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserProgress())

    val achievements: StateFlow<List<Achievement>> = userProgress.map { p ->
        listOf(
            Achievement("first_explore", "First Signal", "Inspect your first app listing", 25, p.appsViewed >= 1),
            Achievement("explorer_5", "Catalog Scout", "Explore 5 app detail pages", 50, p.appsViewed >= 5),
            Achievement("first_dl", "Direct Fetch", "Complete a real APK download", 75, p.downloadsCompleted >= 1),
            Achievement("sentinel_guard", "Sentinel Watch", "Run a local APK security scan", 60, p.scansCompleted >= 1),
            Achievement("orbit_pilot", "Orbit Tracker", "Follow an upstream source in Orbit", 40, p.orbitCount >= 1),
            Achievement("bundle_maker", "Pack Builder", "Create a custom app bundle", 45, p.bundlesCreated >= 1),
            Achievement("dino_runner", "Void Jumper", "Score 250+ in Dino Run", 80, p.dinoHighScore >= 250),
            Achievement("zenq_veteran", "ZENQ Veteran", "Reach Pilot Level 5", 100, p.level >= 5),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Gemini AI Assistant state
    private val _aiMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiChatMessage>> = _aiMessages.asStateFlow()
    private val _isAiBusy = MutableStateFlow(false)
    val isAiBusy: StateFlow<Boolean> = _isAiBusy.asStateFlow()
    private val aiHistory = mutableListOf<Content>()

    // Derived filtered apps
    val filteredStoreApps: StateFlow<List<StoreApp>> = combine(
        allApps,
        _searchQuery,
        _selectedCategory,
        _selectedForgeFilter,
        _sortOption,
        installedByPackage,
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val apps = (arr[0] as List<StoreApp>).filter { it.sourceOrigin == "Orion-Data" }
        val q = (arr[1] as String).trim().lowercase()
        val cat = arr[2] as String
        val forge = arr[3] as ForgeType?
        val sort = arr[4] as SortOption
        @Suppress("UNCHECKED_CAST")
        val installed = arr[5] as Map<String, InstalledAppInfo>

        val filtered = apps.filter { app ->
            val matchCat = cat == "All" || app.category.equals(cat, ignoreCase = true)
            val matchForge = forge == null || forge in app.availableForges
            val matchQ = q.isEmpty() ||
                app.name.lowercase().contains(q) ||
                app.description.lowercase().contains(q) ||
                app.author.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q) ||
                app.category.lowercase().contains(q)
            matchCat && matchForge && matchQ
        }
        when (sort) {
            SortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            SortOption.NAME_DESC -> filtered.sortedByDescending { it.name.lowercase() }
            SortOption.CATEGORY -> filtered.sortedWith(compareBy({ it.category.lowercase() }, { it.name.lowercase() }))
            SortOption.SOURCE -> filtered.sortedWith(compareBy({ it.primaryForge.label }, { it.name.lowercase() }))
            SortOption.INSTALLED_FIRST -> filtered.sortedWith(
                compareByDescending<StoreApp> { it.packageName.isNotBlank() && installed.containsKey(it.packageName) }
                    .thenBy { it.name.lowercase() }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val categories: StateFlow<List<String>> = allApps
        .map { list ->
            val cats = list.filter { it.sourceOrigin == "Orion-Data" }
                .map { it.category }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
            listOf("All") + cats
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, listOf("All"))

    init {
        container.onDownloadCompleteCallback = {
            incrementProgress(xpDelta = 30, downloadsDelta = 1)
        }
        viewModelScope.launch {
            settings.collect { s ->
                container.downloadEngine.updateLimits(s.concurrentDownloads, s.wifiOnlyDownloads)
            }
        }
        // Observe Room cache first for instant offline/cold startup
        viewModelScope.launch {
            allApps.collect { list ->
                val main = list.filter { it.sourceOrigin == "Orion-Data" }
                if (main.isNotEmpty() && _storeState.value is LoadState.Loading) {
                    _storeState.value = LoadState.Success(main, isFromCache = true)
                }
                val shz = list.filter { it.sourceOrigin == "awesome-shizuku" }
                if (shz.isNotEmpty() && _shizukuState.value is LoadState.Loading) {
                    _shizukuState.value = LoadState.Success(shz, isFromCache = true)
                }
            }
        }
        refreshStoreCatalogue()
        refreshInstalledApps()
        refreshReleaseNotes()
    }

    // Navigation actions
    fun switchTab(tab: AppTab) {
        _currentTab.value = tab
        _backStack.value = listOf(ZenqRoute.Main)
    }

    fun navigateTo(route: ZenqRoute) {
        _backStack.value = _backStack.value + route
        if (route is ZenqRoute.AppDetail) {
            viewModelScope.launch { incrementProgress(xpDelta = 5, viewsDelta = 1) }
        }
        if (route == ZenqRoute.AdvancedTools || route == ZenqRoute.Settings) {
            refreshEnvironmentStatus()
        }
        if (route == ZenqRoute.ShizukuCatalog && _shizukuState.value is LoadState.Loading) {
            refreshShizukuCatalogue()
        }
        if (route == ZenqRoute.MagiskModules && _magiskState.value is LoadState.Loading) {
            refreshMagiskModules()
        }
    }

    fun popBack(): Boolean {
        val stack = _backStack.value
        return if (stack.size > 1) {
            _backStack.value = stack.dropLast(1)
            true
        } else false
    }

    fun showBanner(message: String) {
        _bannerMessage.value = message
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    // Search & filter setters
    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setSelectedCategory(cat: String) { _selectedCategory.value = cat }
    fun setSelectedForgeFilter(forge: ForgeType?) { _selectedForgeFilter.value = forge }
    fun setSortOption(sort: SortOption) { _sortOption.value = sort }

    // Catalogue loading
    fun refreshStoreCatalogue() {
        viewModelScope.launch {
            val existing = allApps.value.filter { it.sourceOrigin == "Orion-Data" }
            if (existing.isEmpty()) _storeState.value = LoadState.Loading
            container.catalogueRepository.fetchMainCatalogue()
                .onSuccess { apps ->
                    if (apps.isNotEmpty()) {
                        _storeState.value = LoadState.Success(apps, isFromCache = false)
                    } else if (existing.isNotEmpty()) {
                        _storeState.value = LoadState.Success(existing, isFromCache = true)
                    } else {
                        _storeState.value = LoadState.Error("Catalogue returned no app listings.")
                    }
                }
                .onFailure { err ->
                    if (existing.isNotEmpty()) {
                        _storeState.value = LoadState.Success(existing, isFromCache = true)
                        showBanner("Showing cached catalogue — ${err.localizedMessage ?: "offline"}")
                    } else {
                        _storeState.value = LoadState.Error(err.localizedMessage ?: "Unable to reach public catalogue.")
                    }
                }
        }
    }

    fun refreshShizukuCatalogue() {
        viewModelScope.launch {
            _shizukuState.value = LoadState.Loading
            container.catalogueRepository.fetchShizukuCatalogue()
                .onSuccess { _shizukuState.value = LoadState.Success(it) }
                .onFailure { e ->
                    val cached = allApps.value.filter { it.sourceOrigin == "awesome-shizuku" }
                    if (cached.isNotEmpty()) _shizukuState.value = LoadState.Success(cached, isFromCache = true)
                    else _shizukuState.value = LoadState.Error(e.localizedMessage ?: "Failed to load awesome-shizuku list.")
                }
        }
    }

    fun refreshMagiskModules() {
        viewModelScope.launch {
            _magiskState.value = LoadState.Loading
            container.catalogueRepository.fetchMagiskModules()
                .onSuccess { _magiskState.value = LoadState.Success(it) }
                .onFailure { e ->
                    _magiskState.value = LoadState.Error(e.localizedMessage ?: "Failed to load Magisk Alt Repo.")
                }
        }
    }

    private fun refreshReleaseNotes() {
        viewModelScope.launch {
            container.catalogueRepository.fetchReleaseNotes()
                .onSuccess { _releaseNotes.value = it }
        }
    }

    // Release resolution for AppDetail
    fun loadReleaseForApp(app: StoreApp, overrideForge: ForgeType? = null) {
        viewModelScope.launch {
            _activeRelease.value = LoadState.Loading
            if (overrideForge != null) {
                container.preferences.setPreferredForge(app.id, overrideForge.name)
            }
            val prefAbi = settings.value.preferredAbi
            container.forgeResolver.resolveLatestRelease(app, overrideForge, prefAbi)
                .onSuccess { release -> _activeRelease.value = LoadState.Success(release) }
                .onFailure { e -> _activeRelease.value = LoadState.Error(e.localizedMessage ?: "Failed to fetch release metadata.") }
        }
    }

    fun loadLockedVariant(appId: String) {
        viewModelScope.launch {
            container.preferences.observeLockedVariant(appId).collect { _lockedVariant.value = it }
        }
    }

    fun setLockedVariant(appId: String, keyword: String?) {
        viewModelScope.launch {
            container.preferences.setLockedVariant(appId, keyword)
            showBanner(if (keyword.isNullOrBlank()) "Variant lock cleared" else "Locked variant pattern: $keyword")
        }
    }

    // Favorites & Ignored updates
    fun toggleFavorite(appId: String) {
        viewModelScope.launch {
            if (appId in favoriteIds.value) {
                container.database.favoriteDao().remove(appId)
                showBanner("Removed from Favorites")
            } else {
                container.database.favoriteDao().add(FavoriteEntity(appId))
                showBanner("Saved to Favorites")
            }
        }
    }

    fun ignoreUpdate(packageName: String, version: String) {
        viewModelScope.launch {
            container.database.ignoredUpdateDao().ignore(IgnoredUpdateEntity(packageName, version))
            showBanner("Ignored update $version")
        }
    }

    fun unignoreUpdate(packageName: String) {
        viewModelScope.launch {
            container.database.ignoredUpdateDao().unignore(packageName)
            showBanner("Update restored")
        }
    }

    // Downloads & Installation
    fun downloadAsset(app: StoreApp, asset: ReleaseAsset, version: String) {
        container.downloadEngine.enqueue(
            appId = app.id,
            appName = app.name,
            packageName = app.packageName,
            version = version,
            url = asset.downloadUrl,
            fileName = asset.name,
            expectedSize = asset.sizeBytes,
            iconUrl = app.iconUrl,
        )
        showBanner("Queued ${asset.name}")
    }

    fun downloadDirectUrl(name: String, packageName: String, version: String, url: String) {
        val fileName = url.substringAfterLast('/').substringBefore('?').ifBlank { "$name.apk" }
        container.downloadEngine.enqueue(
            appId = name.lowercase().replace(Regex("[^a-z0-9]+"), "_"),
            appName = name,
            packageName = packageName,
            version = version,
            url = url,
            fileName = fileName,
        )
        showBanner("Queued $fileName")
    }

    fun pauseDownload(id: String) = container.downloadEngine.pause(id)
    fun resumeDownload(id: String) = container.downloadEngine.resume(id)
    fun cancelDownload(id: String) = container.downloadEngine.cancel(id)
    fun removeDownload(id: String) = container.downloadEngine.remove(id)
    fun clearDownloadHistory() = container.downloadEngine.clearHistory()

    fun installDownloadedTask(task: DownloadTask) {
        viewModelScope.launch {
            container.appInstaller.installFile(task.filePath, task.appName, task.packageName)
        }
    }

    fun openInstallUnknownAppsSettings() = container.appInstaller.openInstallPermissionSettings()
    fun dismissInstallState() = InstallStatusBus.reset()

    // Installed apps
    fun refreshInstalledApps() {
        viewModelScope.launch {
            _installedApps.value = container.installedAppsManager.loadInstalledApps(includeSystem = true)
        }
    }

    fun launchInstalledApp(pkg: String) {
        if (!container.installedAppsManager.launchApp(pkg)) {
            showBanner("This package has no launchable activity.")
        }
    }

    fun extractApk(app: InstalledAppInfo) {
        viewModelScope.launch {
            container.installedAppsManager.extractApk(app)
                .onSuccess { file -> showBanner("Extracted APK to ${file.name}") }
                .onFailure { e -> showBanner(e.localizedMessage ?: "APK extraction failed") }
        }
    }

    fun openAppInfo(pkg: String) = container.installedAppsManager.openAppDetailsSettings(pkg)
    fun uninstallApp(pkg: String) = container.installedAppsManager.requestUninstall(pkg)

    // Environment tools
    fun refreshEnvironmentStatus() {
        _envStatus.value = container.privilegedToolsDetector.inspect()
    }

    fun openDeveloperSettings() = container.privilegedToolsDetector.openDeveloperSettings()
    fun openExternalToolApp(pkg: String, label: String) {
        if (!container.privilegedToolsDetector.openAppOrFallback(pkg)) {
            showBanner("$label is not installed on this device.")
        }
    }

    // Orbit source management
    fun addOrbitSource(url: String, customName: String = "") {
        val cleanUrl = url.trim().let {
            if (!it.startsWith("http://") && !it.startsWith("https://")) "https://$it" else it
        }
        val detected = VersionUtils.detectSourceFromUrl(cleanUrl)
        val id = UUID.randomUUID().toString()
        val src = OrbitSource(
            id = id,
            name = customName.ifBlank { detected.displayName },
            url = cleanUrl,
            forgeType = detected.forgeType,
            repoSlug = detected.repoSlug,
            packageName = "",
            latestVersion = "",
            lastCheckedAt = 0L,
            latestAssetUrl = "",
            releaseNotes = "",
        )
        viewModelScope.launch {
            container.database.orbitDao().upsert(src.toEntity())
            incrementProgress(xpDelta = 15, orbitDelta = 1)
            showBanner("Added ${src.name} to Orbit")
            checkOrbitSource(src)
        }
    }

    fun addStoreAppToOrbit(app: StoreApp) {
        val url = when {
            app.repoUrl.isNotBlank() -> app.repoUrl
            app.githubRepo.isNotBlank() -> "https://github.com/${app.githubRepo}"
            app.codebergRepo.isNotBlank() -> "https://codeberg.org/${app.codebergRepo}"
            app.gitlabRepo.isNotBlank() -> "https://${app.gitlabDomain.ifBlank { "gitlab.com" }}/${app.gitlabRepo}"
            else -> app.downloadUrl
        }
        if (url.isBlank()) {
            showBanner("No upstream repository URL available for ${app.name}.")
            return
        }
        if (orbitSources.value.any { it.url.equals(url, ignoreCase = true) }) {
            showBanner("${app.name} is already tracked in Orbit.")
            return
        }
        addOrbitSource(url, app.name)
    }

    fun removeOrbitSource(id: String) {
        viewModelScope.launch {
            container.database.orbitDao().delete(id)
            showBanner("Removed source from Orbit")
        }
    }

    fun checkOrbitSource(source: OrbitSource) {
        viewModelScope.launch {
            container.forgeResolver.resolveForOrbit(source, settings.value.preferredAbi)
                .onSuccess { rel ->
                    val topAsset = rel.assets.firstOrNull()?.downloadUrl.orEmpty()
                    container.database.orbitDao().upsert(
                        source.copy(
                            latestVersion = rel.version,
                            lastCheckedAt = System.currentTimeMillis(),
                            latestAssetUrl = topAsset,
                            releaseNotes = rel.changelog.take(400),
                            checkError = null,
                        ).toEntity()
                    )
                }
                .onFailure { err ->
                    container.database.orbitDao().upsert(
                        source.copy(
                            lastCheckedAt = System.currentTimeMillis(),
                            checkError = err.localizedMessage ?: "Update check failed",
                        ).toEntity()
                    )
                }
        }
    }

    fun checkAllOrbitSources() {
        viewModelScope.launch {
            _isCheckingOrbit.value = true
            try {
                orbitSources.value.forEach { src ->
                    container.forgeResolver.resolveForOrbit(src, settings.value.preferredAbi)
                        .onSuccess { rel ->
                            container.database.orbitDao().upsert(
                                src.copy(
                                    latestVersion = rel.version,
                                    lastCheckedAt = System.currentTimeMillis(),
                                    latestAssetUrl = rel.assets.firstOrNull()?.downloadUrl.orEmpty(),
                                    releaseNotes = rel.changelog.take(400),
                                    checkError = null,
                                ).toEntity()
                            )
                        }
                        .onFailure { err ->
                            container.database.orbitDao().upsert(
                                src.copy(
                                    lastCheckedAt = System.currentTimeMillis(),
                                    checkError = err.localizedMessage ?: "Check failed",
                                ).toEntity()
                            )
                        }
                }
                showBanner("Finished checking ${orbitSources.value.size} Orbit sources")
            } finally {
                _isCheckingOrbit.value = false
            }
        }
    }

    fun importObtainiumJson(jsonText: String) {
        viewModelScope.launch {
            runCatching { ForgeReleaseResolver.parseObtainiumJson(jsonText) }
                .onSuccess { imported ->
                    if (imported.isEmpty()) {
                        showBanner("No valid apps found in Obtainium JSON.")
                    } else {
                        container.database.orbitDao().upsertAll(imported.map { it.toEntity() })
                        incrementProgress(xpDelta = 25, orbitDelta = imported.size)
                        showBanner("Imported ${imported.size} sources into Orbit")
                    }
                }
                .onFailure { e ->
                    showBanner("Invalid JSON: ${e.localizedMessage}")
                }
        }
    }

    fun buildObtainiumExportJson(): String = ForgeReleaseResolver.exportObtainiumJson(orbitSources.value)

    // Sentinel scanning
    fun scanInstalledApp(app: InstalledAppInfo) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val report = container.sentinelScanner.scanInstalledApp(app, settings.value.virusTotalApiKey)
                _latestScanReport.value = report
                incrementProgress(xpDelta = 20, scansDelta = 1)
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun scanPickedApk(uri: Uri, name: String) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                container.sentinelScanner.scanPickedApkOrReport(uri, name, settings.value.virusTotalApiKey)
                    .onSuccess { report ->
                        _latestScanReport.value = report
                        incrementProgress(xpDelta = 25, scansDelta = 1)
                    }
                    .onFailure { e -> showBanner(e.localizedMessage ?: "Failed to inspect APK file.") }
            } finally {
                _isScanning.value = false
            }
        }
    }

    private suspend fun com.example.platform.SentinelScanner.scanPickedApkOrReport(
        uri: Uri,
        name: String,
        vtKey: String,
    ) = scanPickedUri(uri, name, vtKey)

    fun deleteScanReport(id: String) {
        viewModelScope.launch { container.sentinelScanner.deleteReport(id) }
    }

    fun clearScanHistory() {
        viewModelScope.launch { container.sentinelScanner.clearHistory() }
    }

    fun clearLatestScanReport() { _latestScanReport.value = null }

    // Custom Bundles
    fun createBundle(name: String, description: String, appIds: List<String>) {
        if (name.isBlank()) return
        viewModelScope.launch {
            container.database.bundleDao().upsert(
                LocalBundleEntity(
                    id = UUID.randomUUID().toString(),
                    name = name.trim(),
                    description = description.trim(),
                    appIdsJoined = appIds.joinToString(","),
                    createdAt = System.currentTimeMillis(),
                )
            )
            incrementProgress(xpDelta = 30, bundlesDelta = 1)
            showBanner("Created bundle '$name'")
        }
    }

    fun deleteBundle(id: String) {
        viewModelScope.launch { container.database.bundleDao().delete(id) }
    }

    // Progression & Dino Run
    fun recordDinoScore(score: Int) {
        viewModelScope.launch {
            val current = container.database.progressDao().getOnce() ?: UserProgressEntity()
            val newBest = maxOf(current.dinoHighScore, score)
            val xpGain = (score / 15).coerceIn(0, 50)
            container.database.progressDao().save(current.copy(dinoHighScore = newBest, xp = current.xp + xpGain))
        }
    }

    fun updateDisplayName(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val current = container.database.progressDao().getOnce() ?: UserProgressEntity()
            container.database.progressDao().save(current.copy(displayName = name.trim().take(28)))
            showBanner("Profile name updated")
        }
    }

    private suspend fun incrementProgress(
        xpDelta: Int = 0,
        viewsDelta: Int = 0,
        downloadsDelta: Int = 0,
        scansDelta: Int = 0,
        orbitDelta: Int = 0,
        bundlesDelta: Int = 0,
    ) {
        val current = container.database.progressDao().getOnce() ?: UserProgressEntity()
        container.database.progressDao().save(
            current.copy(
                xp = current.xp + xpDelta,
                appsViewed = current.appsViewed + viewsDelta,
                downloadsCompleted = current.downloadsCompleted + downloadsDelta,
                scansCompleted = current.scansCompleted + scansDelta,
                orbitCount = current.orbitCount + orbitDelta,
                bundlesCreated = current.bundlesCreated + bundlesDelta,
            )
        )
    }

    // Gemini AI Assistant (real Firebase AI Logic streaming)
    fun sendAiMessage(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || _isAiBusy.value) return
        val userMsg = AiChatMessage(UUID.randomUUID().toString(), isUser = true, text = trimmed)
        val botId = UUID.randomUUID().toString()
        val loadingMsg = AiChatMessage(botId, isUser = false, text = "", isStreaming = true)
        _aiMessages.value = _aiMessages.value + userMsg + loadingMsg
        _isAiBusy.value = true

        viewModelScope.launch {
            try {
                val catalogSnapshot = allApps.value.filter { it.sourceOrigin == "Orion-Data" }
                val finalReply = container.aiRepository.streamReply(
                    history = aiHistory.toList(),
                    userQuery = trimmed,
                    catalogSnapshot = catalogSnapshot,
                    onChunk = { accumulated ->
                        _aiMessages.value = _aiMessages.value.map {
                            if (it.id == botId) it.copy(text = accumulated, isStreaming = true) else it
                        }
                    },
                )
                if (finalReply.isBlank()) {
                    _aiMessages.value = _aiMessages.value.map {
                        if (it.id == botId) it.copy(text = "Model returned an empty response.", isStreaming = false, isError = true) else it
                    }
                } else {
                    aiHistory.add(content("user") { text(trimmed) })
                    aiHistory.add(content("model") { text(finalReply) })
                    _aiMessages.value = _aiMessages.value.map {
                        if (it.id == botId) it.copy(text = finalReply, isStreaming = false) else it
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI Assistant error", e)
                val msg = e.localizedMessage ?: "AI request failed. Check network or Firebase AI Logic status."
                _aiMessages.value = _aiMessages.value.map {
                    if (it.id == botId) it.copy(text = msg, isStreaming = false, isError = true) else it
                }
            } finally {
                _isAiBusy.value = false
            }
        }
    }

    fun clearAiChat() {
        aiHistory.clear()
        _aiMessages.value = emptyList()
    }

    // Settings updates
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { container.preferences.updateThemeMode(mode) }
    fun setPalettePreset(preset: PalettePreset) = viewModelScope.launch { container.preferences.updatePalettePreset(preset) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { container.preferences.updateDynamicColor(enabled) }
    fun setReducedMotion(enabled: Boolean) = viewModelScope.launch { container.preferences.updateReducedMotion(enabled) }
    fun setGridView(grid: Boolean) = viewModelScope.launch { container.preferences.updateGridView(grid) }
    fun setInstallerMethod(method: InstallerMethod) = viewModelScope.launch { container.preferences.updateInstallerMethod(method) }
    fun setConcurrentDownloads(limit: Int) = viewModelScope.launch { container.preferences.updateConcurrentDownloads(limit) }
    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch { container.preferences.updateWifiOnly(enabled) }
    fun setAutoCheckUpdates(enabled: Boolean) = viewModelScope.launch { container.preferences.updateAutoCheckUpdates(enabled) }
    fun setShowSourceBadges(enabled: Boolean) = viewModelScope.launch { container.preferences.updateShowSourceBadges(enabled) }
    fun setPreferredAbi(abi: String) = viewModelScope.launch { container.preferences.updatePreferredAbi(abi) }
    fun setVirusTotalApiKey(key: String) = viewModelScope.launch {
        container.preferences.updateVirusTotalApiKey(key)
        showBanner(if (key.isBlank()) "VirusTotal API key cleared" else "VirusTotal API key saved locally")
    }
    fun setLanguageLabel(label: String) = viewModelScope.launch { container.preferences.updateLanguageLabel(label) }
    fun setDeveloperMode(enabled: Boolean) = viewModelScope.launch { container.preferences.updateDeveloperMode(enabled) }

    fun clearHttpCache() {
        viewModelScope.launch(Dispatchers.IO) {
            container.networkClient.clearCache()
            showBanner("Cleared HTTP image & metadata cache")
        }
    }

    fun clearAllDownloads() {
        viewModelScope.launch(Dispatchers.IO) {
            container.downloadEngine.clearDownloadedFiles()
            showBanner("Cleared downloaded APK files")
        }
    }

    fun httpCacheSizeBytes(): Long = container.networkClient.cacheSizeBytes()
    fun downloadsDiskSizeBytes(): Long = container.downloadEngine.totalDownloadedSizeBytes()

    private fun OrbitSource.toEntity() = OrbitSourceEntity(
        id = id,
        name = name,
        url = url,
        forgeType = forgeType.name,
        repoSlug = repoSlug,
        packageName = packageName,
        latestVersion = latestVersion,
        lastCheckedAt = lastCheckedAt,
        latestAssetUrl = latestAssetUrl,
        releaseNotes = releaseNotes,
        checkError = checkError,
    )
}
