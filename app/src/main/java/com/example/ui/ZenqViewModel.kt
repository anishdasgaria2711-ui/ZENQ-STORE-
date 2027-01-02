package com.example.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.branding.BrandConfig
import com.example.core.store.RegisteredSourceEntry
import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceHealth
import com.example.core.store.UnifiedSearchScope
import com.example.core.store.UnifiedSearchSnapshot
import com.example.data.AppContainer
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.AppClassificationPolicy
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.CatalogueRefreshWorker
import com.example.data.catalogue.CatalogueSortMode
import com.example.data.catalogue.MajorAppVerificationReport
import com.example.data.catalogue.MajorAppsVerifier
import com.example.data.catalogue.MarketplaceCatalogueState
import com.example.data.catalogue.ModCollectionFilter
import com.example.data.catalogue.TrendingDiscoveryEngine
import com.example.data.download.DownloadSourceVerification
import com.example.data.updates.MarketplaceUpdateState
import com.example.data.ai.AiChatMessage
import com.example.data.local.FavoriteEntity
import com.example.data.local.IgnoredUpdateEntity
import com.example.data.local.LocalBundleEntity
import com.example.data.local.OrbitSourceEntity
import com.example.data.local.UserProgressEntity
import com.example.data.network.ForgeReleaseResolver
import com.example.data.orion.OrionCatalogProcessor
import com.example.data.selfupdate.StoreApkValidator
import com.example.data.selfupdate.StoreDownloadState
import com.example.data.selfupdate.StoreReleaseInfo
import com.example.data.selfupdate.StoreUpdateCheckStatus
import com.example.data.selfupdate.StoreUpdateRepository
import com.example.data.selfupdate.StoreUpdateStage
import com.example.data.selfupdate.StoreUpdateWorker
import com.example.data.updates.UpdateWorker
import com.example.domain.Achievement
import com.example.domain.AnimationMode
import com.example.domain.AppTab
import com.example.domain.CardActionStatus
import com.example.domain.CatalogueRefreshOutcome
import com.example.domain.CatalogueRefreshStatus
import com.example.domain.DependencyRegistry
import com.example.domain.DependencyRule
import com.example.domain.DependencyStatusKind
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.EvaluatedDependency
import com.example.domain.ForgeType
import com.example.domain.HomeDiscoverySections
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
import com.example.domain.StoreCollectionFilter
import com.example.domain.StoreConfigData
import com.example.domain.StoreFilterMode
import com.example.domain.StorePlatform
import com.example.domain.ThemeMode
import com.example.domain.UpdateCheckPhase
import com.example.domain.UpdateCheckState
import com.example.domain.UpdateEntry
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
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "ZenqViewModel"

class ZenqViewModel(application: Application) : AndroidViewModel(application) {
    val container = AppContainer.getInstance(application)

    // Navigation state
    private val _currentTab = MutableStateFlow(AppTab.STORE)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _openedSearchFromHome = MutableStateFlow(false)
    val openedSearchFromHome: StateFlow<Boolean> = _openedSearchFromHome.asStateFlow()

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

    private val _storeConfig = MutableStateFlow(StoreConfigData())
    val storeConfig: StateFlow<StoreConfigData> = _storeConfig.asStateFlow()

    private val _releaseNotes = MutableStateFlow<List<ReleaseNoteEntry>>(emptyList())
    val releaseNotes: StateFlow<List<ReleaseNoteEntry>> = _releaseNotes.asStateFlow()

    val genuineCatalogueState: StateFlow<MarketplaceCatalogueState> =
        container.marketplaceCatalogueRepository.genuineState
    val moddedCatalogueState: StateFlow<MarketplaceCatalogueState> =
        container.marketplaceCatalogueRepository.moddedState
    val registeredSources: StateFlow<List<RegisteredSourceEntry>> =
        container.sourceRegistry.sources

    private val _refreshingSourceIds = MutableStateFlow<Set<String>>(emptySet())
    val refreshingSourceIds: StateFlow<Set<String>> = _refreshingSourceIds.asStateFlow()

    private val _isRefreshingCatalogue = MutableStateFlow(false)
    val isRefreshingCatalogue: StateFlow<Boolean> = _isRefreshingCatalogue.asStateFlow()

    val lastCatalogueRefreshAt: StateFlow<Long> = container.preferences.lastCatalogueRefreshAt
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    private val _liveRefreshStatus = MutableStateFlow(CatalogueRefreshStatus())
    val catalogueRefreshStatus: StateFlow<CatalogueRefreshStatus> = combine(
        _liveRefreshStatus,
        container.preferences.lastCatalogueRefreshAt,
        container.preferences.lastCatalogueRefreshOutcome,
        container.preferences.lastCatalogueRefreshSummary,
    ) { live, persistedTs, persistedOutcomeRaw, persistedSummary ->
        val effectiveLastSuccess = maxOf(live.lastSuccessfulRefreshAtMs, persistedTs)
        if (live.outcome == CatalogueRefreshOutcome.REFRESHING) {
            live.copy(lastSuccessfulRefreshAtMs = effectiveLastSuccess)
        } else if (live.outcome != CatalogueRefreshOutcome.IDLE) {
            live.copy(lastSuccessfulRefreshAtMs = effectiveLastSuccess)
        } else {
            val persistedOutcome = runCatching {
                CatalogueRefreshOutcome.valueOf(persistedOutcomeRaw)
            }.getOrDefault(CatalogueRefreshOutcome.IDLE)
            CatalogueRefreshStatus(
                outcome = persistedOutcome,
                startedAtMs = 0L,
                lastSuccessfulRefreshAtMs = effectiveLastSuccess,
                completedAtMs = effectiveLastSuccess,
                message = persistedSummary,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, CatalogueRefreshStatus())

    // Morphe Essentials recommended bundle user-added app IDs
    val morpheBundleAddedIds: StateFlow<List<String>> = container.preferences.morpheBundleAddedIds
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _dailyFeaturedSeed = MutableStateFlow(OrionCatalogProcessor.dailySeed())
    private val _previousFeaturedIds = MutableStateFlow<Set<String>>(emptySet())
    private var refreshCatalogueJob: Job? = null
    private var moddedMonitorJob: Job? = null
    @Volatile
    private var activeReleaseAppId: String? = null
    @Volatile
    private var pendingUninstallPackage: String? = null
    private var packageReceiverRegistered = false

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val pkg = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return
            when (action) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REPLACED -> {
                    viewModelScope.launch {
                        val fastInfo = withContext(Dispatchers.IO) {
                            container.installedAppsManager.loadInstalledPackageFast(pkg)
                        }
                        if (fastInfo != null) {
                            _installedApps.value = (_installedApps.value.filterNot { it.packageName == pkg } + fastInfo)
                                .sortedBy { it.appName.lowercase() }
                            lastInstalledRefreshAtMs = System.currentTimeMillis()
                            container.updateRepository.confirmInstallSuccess(
                                packageName = pkg,
                                verifiedInstalled = fastInfo,
                                catalogApps = allApps.value,
                            )
                        } else {
                            refreshInstalledApps(force = true)
                        }
                    }
                }
                Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_FULLY_REMOVED -> {
                    val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                    if (!isReplacing) {
                        val removedName = _installedApps.value.firstOrNull { it.packageName == pkg }?.appName
                            ?.takeIf { it.isNotBlank() }
                            ?: allApps.value.firstOrNull { it.packageName == pkg }?.name?.takeIf { it.isNotBlank() }
                            ?: pkg
                        _installedApps.value = _installedApps.value.filterNot { it.packageName == pkg }
                        lastInstalledRefreshAtMs = System.currentTimeMillis()
                        if (pendingUninstallPackage == pkg) {
                            pendingUninstallPackage = null
                            showBanner("$removedName uninstalled")
                        }
                        viewModelScope.launch {
                            container.updateRepository.syncTrackedWithDevice(_installedApps.value)
                        }
                    }
                }
            }
        }
    }

    private val _resolvingCatalogueAppIds = MutableStateFlow<Set<String>>(emptySet())
    val resolvingCatalogueAppIds: StateFlow<Set<String>> = _resolvingCatalogueAppIds.asStateFlow()

    private val _catalogueDownloadErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val catalogueDownloadErrors: StateFlow<Map<String, String>> = _catalogueDownloadErrors.asStateFlow()

    private val expectedSignerByTaskId = ConcurrentHashMap<String, String>()

    // Search & filter state (persisted recent searches via DataStore)
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val recentSearches: StateFlow<List<String>> = container.preferences.recentSearches
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _selectedPlatform = MutableStateFlow(StorePlatform.ANDROID)
    val selectedPlatform: StateFlow<StorePlatform> = _selectedPlatform.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _selectedCollection = MutableStateFlow(StoreCollectionFilter.ALL)
    val selectedCollection: StateFlow<StoreCollectionFilter> = _selectedCollection.asStateFlow()

    private val _selectedForgeFilter = MutableStateFlow<ForgeType?>(null)
    val selectedForgeFilter: StateFlow<ForgeType?> = _selectedForgeFilter.asStateFlow()

    private val _sortOption = MutableStateFlow(SortOption.RELEVANCE)
    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    private val _storeFilterMode = MutableStateFlow(StoreFilterMode.ALL)
    val storeFilterMode: StateFlow<StoreFilterMode> = _storeFilterMode.asStateFlow()

    // Installed apps
    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    val installedByPackage: StateFlow<Map<String, InstalledAppInfo>> = _installedApps
        .map { list -> list.associateBy { it.packageName } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // Update Centre state (backed persistently by Room + UpdateChecker)
    val availableUpdates: StateFlow<List<UpdateEntry>> = container.updateRepository
        .observeCachedUpdates(_installedApps)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _updateCheckState = MutableStateFlow(UpdateCheckState())
    val updateCheckState: StateFlow<UpdateCheckState> = combine(
        _updateCheckState,
        container.updateRepository.lastUpdateCheckAt,
    ) { state, persistedTs ->
        state.copy(lastCheckedAt = maxOf(state.lastCheckedAt, persistedTs))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UpdateCheckState())

    val isCheckingUpdates: StateFlow<Boolean> = _updateCheckState
        .map { it.isChecking }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var updateCheckJob: Job? = null

    // Independent ZENQ STORE self-update state (completely separate from catalogue App Updates)
    val storeUpdateStatus: StateFlow<StoreUpdateCheckStatus> = container.storeUpdateRepository.status
    val storeDownloadState: StateFlow<StoreDownloadState> = container.storeUpdateRepository.downloadState
    val isCheckingStoreUpdate: StateFlow<Boolean> = container.storeUpdateRepository.isChecking
    val storeUpdateStage: StateFlow<StoreUpdateStage> = container.storeUpdateRepository.updateStage
    val storeRateLimitUntilMs: StateFlow<Long> = container.storeUpdateRepository.rateLimitUntilMs
    val storeLastCheckAt: StateFlow<Long> = container.storeUpdateRepository.lastCheckAt
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)
    val installedStoreVersionName: String = StoreApkValidator.getInstalledVersionName(application)
    val installedStoreVersionCode: Long = StoreApkValidator.getInstalledVersionCode(application)

    // Independent Update Manager #2: App Marketplace (official sites & handoff-only status)
    val marketplaceUpdateState: StateFlow<MarketplaceUpdateState> = container.marketplaceUpdateManager.state

    // Independent per-source runtime health snapshots across both storefronts
    val sourceHealthSnapshots: StateFlow<Map<String, SourceHealth>> = container.sourceHealthTracker.healthSnapshots
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // Unified Search state (local-first + cancellable concurrent remote connector fan-out)
    private val _unifiedSearchScope = MutableStateFlow(UnifiedSearchScope.ALL)
    val unifiedSearchScope: StateFlow<UnifiedSearchScope> = _unifiedSearchScope.asStateFlow()

    private val _unifiedSearchSnapshot = MutableStateFlow(
        UnifiedSearchSnapshot(query = "", scope = UnifiedSearchScope.ALL)
    )
    val unifiedSearchSnapshot: StateFlow<UnifiedSearchSnapshot> = _unifiedSearchSnapshot.asStateFlow()

    private var unifiedSearchJob: Job? = null

    private val _resolvingCompanionId = MutableStateFlow<String?>(null)
    val resolvingCompanionId: StateFlow<String?> = _resolvingCompanionId.asStateFlow()

    // Per-card quick Download / Download Latest state
    private val _resolvingAppIds = MutableStateFlow<Set<String>>(emptySet())
    val resolvingAppIds: StateFlow<Set<String>> = _resolvingAppIds.asStateFlow()

    private val _quickDownloadErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val quickDownloadErrors: StateFlow<Map<String, String>> = _quickDownloadErrors.asStateFlow()

    private val _pendingQuickDepWarning = MutableStateFlow<StoreApp?>(null)
    val pendingQuickDepWarning: StateFlow<StoreApp?> = _pendingQuickDepWarning.asStateFlow()

    private val autoInstallTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val autoPromptedVersions = ConcurrentHashMap.newKeySet<String>()
    private var loadReleaseJob: Job? = null
    private var lockedVariantJob: Job? = null
    @Volatile
    private var lastInstalledRefreshAtMs: Long = 0L

    // All cached apps combined
    val allApps: StateFlow<List<StoreApp>> = container.catalogueRepository.cachedApps
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Honest verification reports for major requested apps (never fabricates URLs or mixes modded into genuine)
    val majorAppReports: StateFlow<List<MajorAppVerificationReport>> = combine(
        genuineCatalogueState,
        allApps,
        moddedCatalogueState,
    ) { genuine, store, modded ->
        MajorAppsVerifier.verifyAll(
            genuineCatalogue = genuine.apps,
            storeApps = store,
            moddedCatalogue = modded.apps,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Unified Store + Genuine projection (deduplicated; explicitly modded builds stay in the independent Modded tab)
    val mergedStoreApps: StateFlow<List<StoreApp>> = combine(
        allApps,
        genuineCatalogueState,
    ) { cachedList, genuineState ->
        val communityApps = cachedList.filter {
            it.sourceOrigin == "Orion-Data" &&
                AppClassificationPolicy.classifyStoreApp(it) != AppClassification.MODDED
        }
        val seenPkg = communityApps.mapNotNullTo(HashSet()) {
            it.packageName.trim().lowercase().takeIf(String::isNotBlank)
        }
        val seenIds = communityApps.mapTo(HashSet()) { it.id }
        val genuineProjected = genuineState.apps.mapNotNull { catApp ->
            val pkg = catApp.packageName.trim().lowercase()
            if (pkg.isNotBlank() && pkg in seenPkg) return@mapNotNull null
            if (catApp.stableId in seenIds) return@mapNotNull null
            if (pkg.isNotBlank()) seenPkg.add(pkg)
            seenIds.add(catApp.stableId)
            catApp.toStoreAppProjection()
        }
        communityApps + genuineProjected
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Favorites & Ignored updates
    val favoriteIds: StateFlow<Set<String>> = container.database.favoriteDao().observeIds()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val ignoredUpdates: StateFlow<Map<String, String>> = container.updateRepository.ignoredUpdates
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

    // Privileged tools status (inspected off the main thread in init / on navigation)
    private val _envStatus = MutableStateFlow(
        PrivilegedEnvironmentStatus(
            shizukuInstalled = false,
            dhizukuInstalled = false,
            magiskInstalled = false,
            kernelSuInstalled = false,
            rootBinaryPresent = false,
            canInstallUnknownApps = false,
        )
    )
    val envStatus: StateFlow<PrivilegedEnvironmentStatus> = _envStatus.asStateFlow()

    // Cached storage stats (HTTP cache bytes, downloaded APK bytes) computed on Dispatchers.IO
    private val _storageStats = MutableStateFlow(0L to 0L)
    val storageStats: StateFlow<Pair<Long, Long>> = _storageStats.asStateFlow()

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

    // Debounced query for search (instant when cleared so stale results never linger)
    @OptIn(FlowPreview::class)
    private val effectiveSearchQuery: StateFlow<String> = _searchQuery
        .debounce { q -> if (q.isBlank()) 0L else 140L }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    // Full weighted multi-field search results (primary matches strictly separated from description mentions)
    val searchResults: StateFlow<OrionCatalogProcessor.SearchResults> = combine(
        mergedStoreApps,
        effectiveSearchQuery,
        _selectedCategory,
        _selectedForgeFilter,
        _selectedCollection,
        _sortOption,
        installedByPackage,
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val apps = arr[0] as List<StoreApp>
        val q = arr[1] as String
        val cat = arr[2] as String
        val forge = arr[3] as ForgeType?
        val collection = arr[4] as StoreCollectionFilter
        val sort = arr[5] as SortOption
        @Suppress("UNCHECKED_CAST")
        val installed = arr[6] as Map<String, InstalledAppInfo>

        val raw = OrionCatalogProcessor.searchWithRelevance(
            query = q,
            apps = apps,
            platform = StorePlatform.ALL,
            category = cat,
            forge = forge,
            collection = collection,
            sort = if (sort == SortOption.INSTALLED_FIRST) SortOption.RELEVANCE else sort,
        )
        if (sort == SortOption.INSTALLED_FIRST) {
            raw.copy(
                primary = raw.primary.sortedWith(
                    compareByDescending<StoreApp> { it.packageName.isNotBlank() && installed.containsKey(it.packageName) }
                        .thenBy { it.name.lowercase() }
                )
            )
        } else raw
    }.flowOn(Dispatchers.Default).stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        OrionCatalogProcessor.SearchResults("", emptyList(), emptyList()),
    )

    // Storefront filtered apps (respects source mode, platform tabs, canonical categories, forge filters & sorting)
    val filteredStoreApps: StateFlow<List<StoreApp>> = combine(
        mergedStoreApps,
        genuineCatalogueState,
        _storeFilterMode,
        _selectedCategory,
        _sortOption,
        installedByPackage,
        _selectedPlatform,
        _selectedForgeFilter,
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val mergedApps = arr[0] as List<StoreApp>
        val genuineState = arr[1] as MarketplaceCatalogueState
        val filterMode = arr[2] as StoreFilterMode
        val cat = arr[3] as String
        val sort = arr[4] as SortOption
        @Suppress("UNCHECKED_CAST")
        val installed = arr[5] as Map<String, InstalledAppInfo>
        val platformFilter = arr[6] as StorePlatform
        val forgeFilter = arr[7] as ForgeType?

        val genuineLastUpdatedById = genuineState.apps.associate { it.stableId to it.lastUpdatedMs }
        val pool = when (filterMode) {
            StoreFilterMode.ALL -> mergedApps
            StoreFilterMode.GENUINE -> genuineState.apps.map { it.toStoreAppProjection() }
            StoreFilterMode.COMMUNITY -> mergedApps.filter { it.sourceOrigin == "Orion-Data" }
            StoreFilterMode.RECENTLY_UPDATED -> mergedApps.sortedWith(
                compareByDescending<StoreApp> { genuineLastUpdatedById[it.id] ?: it.lastUpdatedMs }
                    .thenByDescending { it.isNew }
            )
            StoreFilterMode.TRENDING -> mergedApps.sortedByDescending {
                (it.stars ?: 0).toLong() * 10L + (it.downloadCount ?: 0L)
            }
            StoreFilterMode.POPULAR -> mergedApps.filter { (it.stars ?: 0) > 0 || (it.downloadCount ?: 0L) > 0L }
                .sortedByDescending { (it.stars ?: 0).toLong() * 10L + (it.downloadCount ?: 0L) }
                .ifEmpty { mergedApps.sortedByDescending { it.stars ?: 0 } }
            StoreFilterMode.NEW -> mergedApps.filter { it.isNew || it.addedAtMs > 0L }
                .sortedByDescending { it.addedAtMs }
            StoreFilterMode.OPEN_SOURCE -> mergedApps.filter { !it.isNonFree }
        }

        val effectiveSort = when {
            filterMode == StoreFilterMode.RECENTLY_UPDATED && sort == SortOption.RELEVANCE -> SortOption.NEWEST
            filterMode == StoreFilterMode.TRENDING && sort == SortOption.RELEVANCE -> SortOption.MOST_STARRED
            filterMode == StoreFilterMode.POPULAR && sort == SortOption.RELEVANCE -> SortOption.MOST_STARRED
            filterMode == StoreFilterMode.NEW && sort == SortOption.RELEVANCE -> SortOption.NEWEST
            sort == SortOption.INSTALLED_FIRST -> SortOption.RELEVANCE
            else -> sort
        }

        val result = OrionCatalogProcessor.searchWithRelevance(
            query = "",
            apps = pool,
            platform = platformFilter,
            category = cat,
            forge = forgeFilter,
            collection = StoreCollectionFilter.ALL,
            sort = effectiveSort,
        ).primary
        if (sort == SortOption.INSTALLED_FIRST) {
            result.sortedWith(
                compareByDescending<StoreApp> { it.packageName.isNotBlank() && installed.containsKey(it.packageName) }
                    .thenBy { it.name.lowercase() }
            )
        } else result
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Precomputed discovery sections for HomeScreen (daily rotated seed, category diversity, modded excluded)
    val homeSections: StateFlow<HomeDiscoverySections> = combine(
        mergedStoreApps,
        _storeConfig,
        _selectedPlatform,
        _dailyFeaturedSeed,
        _previousFeaturedIds,
    ) { storeApps, config, platform, seed, prevIds ->
        if (storeApps.isEmpty()) return@combine HomeDiscoverySections()
        TrendingDiscoveryEngine.buildHomeSections(
            apps = storeApps,
            config = config,
            platform = platform,
            dailySeed = seed,
            previousFeaturedIds = prevIds,
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default).stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        HomeDiscoverySections(),
    )

    val categories: StateFlow<List<String>> = mergedStoreApps
        .map { list ->
            val cats = list
                .map { OrionCatalogProcessor.canonicalCategory(it.category) }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
            listOf("All") + cats
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, listOf("All"))

    init {
        container.bindCatalogueProviders(
            appsProvider = { allApps.value },
            orbitProvider = { orbitSources.value },
        )
        container.updateNotifier.ensureChannel()
        container.storeUpdateNotifier.ensureChannel()
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                getApplication(),
                packageChangeReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            packageReceiverRegistered = true
        }
        viewModelScope.launch {
            combine(
                effectiveSearchQuery,
                _unifiedSearchScope,
                allApps,
                _selectedCategory,
                _selectedForgeFilter,
                _selectedCollection,
                _sortOption,
            ) { arr ->
                val q = arr[0] as String
                val scope = arr[1] as UnifiedSearchScope
                @Suppress("UNCHECKED_CAST")
                val apps = (arr[2] as List<StoreApp>).filter { it.sourceOrigin == "Orion-Data" }
                val cat = arr[3] as String
                val forge = arr[4] as ForgeType?
                val collection = arr[5] as StoreCollectionFilter
                val sort = arr[6] as SortOption
                Triple(Triple(q, scope, apps), Triple(cat, forge, collection), sort)
            }.collect { (first, second, sort) ->
                val (q, scope, apps) = first
                val (cat, forge, collection) = second
                unifiedSearchJob?.cancel()
                unifiedSearchJob = viewModelScope.launch {
                    container.unifiedSearchEngine.search(
                        query = q,
                        scope = scope,
                        localCommunityApps = apps,
                        category = cat,
                        forge = forge,
                        collection = collection,
                        sort = sort,
                        enableRemote = q.trim().length >= 2,
                    ).collect { snapshot ->
                        _unifiedSearchSnapshot.value = snapshot
                    }
                }
            }
        }
        container.onDownloadCompleteCallback = { task ->
            // Free the download semaphore immediately while XP tracking and PackageInstaller staging run concurrently.
            viewModelScope.launch {
                incrementProgress(xpDelta = 30, downloadsDelta = 1)
                if (autoInstallTaskIds.remove(task.id)) {
                    container.appInstaller.installFile(
                        filePath = task.filePath,
                        appName = task.appName,
                        packageName = task.packageName,
                        iconUrl = task.iconUrl,
                        expectedSignerSha256 = expectedSignerByTaskId[task.id].orEmpty(),
                    )
                }
            }
        }
        viewModelScope.launch {
            settings.collect { s ->
                runCatching {
                    container.downloadEngine.updateLimits(s.concurrentDownloads, s.wifiOnlyDownloads)
                if (s.autoCheckUpdates) {
                        UpdateWorker.schedulePeriodicUpdates(
                            context = getApplication(),
                            intervalHours = s.updateCheckIntervalHours.toLong(),
                        )
                        StoreUpdateWorker.schedulePeriodicChecks(getApplication())
                        CatalogueRefreshWorker.schedulePeriodicRefresh(getApplication())
                    } else {
                        UpdateWorker.cancelPeriodicUpdates(getApplication())
                        StoreUpdateWorker.cancelPeriodicChecks(getApplication())
                        CatalogueRefreshWorker.cancelPeriodicRefresh(getApplication())
                    }
                }.onFailure { err ->
                    android.util.Log.w(TAG, "Failed to apply settings update", err)
                }
            }
        }
        // Observe Room + Genuine cache for instant offline/cold startup in Store
        viewModelScope.launch {
            combine(allApps, genuineCatalogueState) { list, genuineState ->
                list to genuineState.apps
            }.collect { (list, genuineApps) ->
                val main = list.filter { it.sourceOrigin == "Orion-Data" }
                if (main.isNotEmpty()) {
                    if (_storeState.value is LoadState.Loading) {
                        _storeState.value = LoadState.Success(main, isFromCache = true)
                    }
                    withContext(Dispatchers.Default) {
                        container.marketplaceCatalogueRepository.refreshModdedFromCommunity(main)
                    }
                } else if (genuineApps.isNotEmpty() && _storeState.value is LoadState.Loading) {
                    _storeState.value = LoadState.Success(genuineApps.map { it.toStoreAppProjection() }, isFromCache = true)
                }
                val shz = list.filter { it.sourceOrigin == "awesome-shizuku" }
                if (shz.isNotEmpty() && _shizukuState.value is LoadState.Loading) {
                    _shizukuState.value = LoadState.Success(shz, isFromCache = true)
                }
            }
        }
        // Commit verified installation versions into Room ONLY after PackageInstaller reports STATUS_SUCCESS
        viewModelScope.launch {
            InstallStatusBus.state.collect { state ->
                if (state is InstallState.Success) {
                    if (state.packageName.equals(BrandConfig.APPLICATION_ID, ignoreCase = true)) {
                        container.storeUpdateRepository.reconcileAfterReturn()
                        return@collect
                    }
                    val fastInfo = container.installedAppsManager.loadInstalledPackageFast(state.packageName)
                    if (fastInfo != null) {
                        val updatedList = (_installedApps.value.filterNot { it.packageName == fastInfo.packageName } + fastInfo)
                            .sortedBy { it.appName.lowercase() }
                        _installedApps.value = updatedList
                        lastInstalledRefreshAtMs = System.currentTimeMillis()
                        container.updateRepository.confirmInstallSuccess(
                            packageName = state.packageName,
                            verifiedInstalled = fastInfo,
                            catalogApps = allApps.value,
                        )
                    } else {
                        val fresh = withContext(Dispatchers.IO) {
                            container.installedAppsManager.loadInstalledApps(includeSystem = true)
                        }
                        _installedApps.value = fresh
                        lastInstalledRefreshAtMs = System.currentTimeMillis()
                        val verified = fresh.firstOrNull { it.packageName == state.packageName }
                        container.updateRepository.confirmInstallSuccess(
                            packageName = state.packageName,
                            verifiedInstalled = verified,
                            catalogApps = allApps.value,
                        )
                    }
                    // Auto-clean completed APK for this package once Android confirms install succeeded
                    val matchingCompleted = downloads.value.filter {
                        it.status == DownloadStatus.COMPLETED &&
                            state.packageName.isNotBlank() &&
                            it.packageName.equals(state.packageName, ignoreCase = true)
                    }
                    if (matchingCompleted.isNotEmpty()) {
                        matchingCompleted.forEach { task ->
                            autoInstallTaskIds.remove(task.id)
                            container.downloadEngine.remove(task.id)
                        }
                        showBanner("Installed. APK deleted")
                    } else if (state.appName.isNotBlank()) {
                        showBanner("${state.appName} installed")
                    }
                } else if (state is InstallState.Cancelled) {
                    if (state.packageName.equals(BrandConfig.APPLICATION_ID, ignoreCase = true)) {
                        container.storeUpdateRepository.notifyInstallCancelled()
                    }
                } else if (state is InstallState.Failed &&
                    state.packageName.equals(BrandConfig.APPLICATION_ID, ignoreCase = true) &&
                    state.reason.contains("cancel", ignoreCase = true)
                ) {
                    container.storeUpdateRepository.notifyInstallCancelled()
                }
            }
        }
        viewModelScope.launch {
            initDailyFeaturedRotation()
        }
        refreshStoreCatalogue()
        viewModelScope.launch {
            try {
                val freshInstalled = withContext(Dispatchers.IO) {
                    container.installedAppsManager.loadInstalledApps(includeSystem = true)
                }
                _installedApps.value = freshInstalled
                lastInstalledRefreshAtMs = System.currentTimeMillis()
                container.updateRepository.syncTrackedWithDevice(freshInstalled)
                checkForUpdatesIfDue(force = false, notifyUser = false)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Failed to refresh installed apps on startup", e)
            }
        }
        viewModelScope.launch {
            try {
                container.storeUpdateRepository.initialize()
                checkStoreUpdate(force = false, notifyUser = false)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Failed to initialize store update check on startup", e)
            }
        }
        refreshEnvironmentStatus()
        refreshReleaseNotes()
    }

    // Navigation actions
    fun switchTab(tab: AppTab) {
        if (tab != AppTab.SEARCH) {
            _openedSearchFromHome.value = false
        }
        _currentTab.value = tab
        _backStack.value = listOf(ZenqRoute.Main)
        if (tab == AppTab.STORE && genuineCatalogueState.value.apps.isEmpty() && !genuineCatalogueState.value.isLoading) {
            refreshGenuineCatalogue(force = false)
        }
    }

    fun refreshGenuineCatalogue(force: Boolean = false) {
        viewModelScope.launch {
            container.marketplaceCatalogueRepository.loadGenuineApps(force = force)
        }
    }

    fun loadMoreGenuineApps() {
        viewModelScope.launch {
            container.marketplaceCatalogueRepository.loadMoreGenuineApps()
        }
    }

    fun searchGenuineApps(query: String) {
        viewModelScope.launch {
            container.marketplaceCatalogueRepository.searchGenuineApps(query)
        }
    }

    fun selectGenuineSource(sourceId: String?) {
        container.marketplaceCatalogueRepository.selectGenuineSource(sourceId)
    }

    fun selectGenuineCategory(category: String) {
        container.marketplaceCatalogueRepository.selectGenuineCategory(category)
    }

    fun selectGenuineSort(sortMode: CatalogueSortMode) {
        container.marketplaceCatalogueRepository.selectGenuineSort(sortMode)
    }

    fun toggleGenuineDirectOnly() {
        container.marketplaceCatalogueRepository.toggleGenuineDirectOnly()
    }

    fun toggleGenuineVerifiedOnly() {
        container.marketplaceCatalogueRepository.toggleGenuineVerifiedOnly()
    }

    fun resetGenuineFilters() {
        container.marketplaceCatalogueRepository.resetGenuineFilters()
    }

    fun searchModdedApps(query: String) {
        container.marketplaceCatalogueRepository.searchModdedApps(query)
    }

    fun selectModdedCategory(category: String) {
        container.marketplaceCatalogueRepository.selectModdedCategory(category)
    }

    fun selectModdedCollection(collection: ModCollectionFilter) {
        container.marketplaceCatalogueRepository.selectModdedCollection(collection)
    }

    fun selectModdedSort(sortMode: CatalogueSortMode) {
        container.marketplaceCatalogueRepository.selectModdedSort(sortMode)
    }

    fun toggleModdedDirectOnly() {
        container.marketplaceCatalogueRepository.toggleModdedDirectOnly()
    }

    fun resetModdedFilters() {
        container.marketplaceCatalogueRepository.resetModdedFilters()
    }

    fun toggleSourceEnabled(sourceId: String, enabled: Boolean) {
        container.sourceRegistry.setEnabled(sourceId, enabled)
        val mainApps = allApps.value.filter { it.sourceOrigin == "Orion-Data" }
        if (mainApps.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.Default) {
                container.marketplaceCatalogueRepository.refreshModdedFromCommunity(mainApps)
            }
        }
        viewModelScope.launch {
            container.marketplaceCatalogueRepository.loadGenuineApps(force = enabled)
        }
    }

    fun refreshSingleSource(sourceId: String) {
        if (sourceId in _refreshingSourceIds.value) return
        viewModelScope.launch {
            _refreshingSourceIds.value = _refreshingSourceIds.value + sourceId
            try {
                val label = container.sourceRegistry.get(sourceId)?.displayName ?: sourceId
                container.marketplaceCatalogueRepository.refreshSingleSource(sourceId)
                    .onSuccess { count -> showBanner("$label synced ($count items)") }
                    .onFailure { err -> showBanner(err.localizedMessage ?: "Failed to refresh $label") }
            } finally {
                _refreshingSourceIds.value = _refreshingSourceIds.value - sourceId
            }
        }
    }

    fun findCatalogueApp(stableId: String): CatalogueApp? {
        return genuineCatalogueState.value.apps.firstOrNull { it.stableId == stableId }
            ?: moddedCatalogueState.value.apps.firstOrNull { it.stableId == stableId }
    }

    fun downloadCatalogueApp(app: CatalogueApp) {
        if (app.externalHandoffOnly || !app.supportsDirectDownload) {
            if (app.webUrl.isNotBlank()) openExternalUrl(app.webUrl)
            return
        }
        val backing = app.backingStoreApp
        if (backing != null && app.classification == AppClassification.MODDED) {
            onHomeCardPrimaryAction(backing)
            return
        }
        if (app.stableId in _resolvingCatalogueAppIds.value) return
        viewModelScope.launch {
            _resolvingCatalogueAppIds.value = _resolvingCatalogueAppIds.value + app.stableId
            _catalogueDownloadErrors.value = _catalogueDownloadErrors.value - app.stableId
            try {
                val res = container.marketplaceCatalogueRepository.resolveGenuineDownload(
                    app = app,
                    preferredAbi = settings.value.preferredAbi,
                )
                res.onSuccess { resolved ->
                    val effectiveSigner = resolved.signerSha256.ifBlank { app.expectedSignerSha256 }
                    val effectiveSha = resolved.sha256.ifBlank { app.expectedSha256 }
                    val preCheck = DownloadSourceVerification.verifyPreDownload(
                        sourceId = app.sourceId,
                        downloadUrl = resolved.directApkUrl,
                        expectedPackageName = resolved.packageName.ifBlank { app.packageName },
                        expectedSha256 = effectiveSha,
                        expectedSignerSha256 = effectiveSigner,
                        fileFormat = resolved.fileFormat,
                        externalHandoffOnly = false,
                    )
                    if (!preCheck.canProceed) {
                        _catalogueDownloadErrors.value = _catalogueDownloadErrors.value + (app.stableId to preCheck.summary)
                        showBanner(preCheck.summary)
                        return@onSuccess
                    }

                    val targetPkg = resolved.packageName.ifBlank { app.packageName }
                    if (targetPkg.isNotBlank()) {
                        val trackingApp = StoreApp(
                            id = app.stableId,
                            name = app.name,
                            description = app.summary.ifBlank { app.description },
                            iconUrl = app.iconUrl,
                            repoUrl = app.originalProjectUrl.ifBlank { app.webUrl },
                            githubRepo = "",
                            gitlabRepo = "",
                            gitlabDomain = "",
                            codebergRepo = "",
                            releaseKeyword = "",
                            packageName = targetPkg,
                            category = app.category.ifBlank { "Utility" },
                            author = app.developer.ifBlank { app.sourceName },
                            downloadUrl = preCheck.normalizedUrl,
                            screenshots = app.screenshots,
                            platform = "Android",
                            latestVersion = resolved.versionName,
                            sourceOrigin = app.sourceName,
                            developer = app.developer,
                            license = app.license,
                            officialSite = app.originalProjectUrl.ifBlank { app.webUrl },
                            tags = listOf("genuine"),
                        )
                        container.updateRepository.recordPendingInstall(
                            app = trackingApp,
                            packageName = targetPkg,
                            appName = app.name,
                            version = resolved.versionName,
                            selectedArchitecture = resolved.nativeAbis.firstOrNull() ?: settings.value.preferredAbi,
                        )
                    }

                    val fileName = "${targetPkg.ifBlank { app.name.lowercase().replace(Regex("[^a-z0-9]+"), "_") }}_${resolved.versionCode}.apk"
                    val task = container.downloadEngine.enqueue(
                        appId = app.stableId,
                        appName = app.name,
                        packageName = targetPkg,
                        version = resolved.versionName,
                        url = preCheck.normalizedUrl,
                        fileName = fileName,
                        expectedSize = resolved.sizeBytes.takeIf { it > 0L } ?: app.sizeBytes,
                        iconUrl = app.iconUrl,
                        expectedSha256 = preCheck.expectedSha256,
                        sourceId = app.sourceId,
                        storeId = com.example.core.store.StoreId.APP_MARKETPLACE.name,
                        expectedSignerSha256 = effectiveSigner,
                    )
                    if (effectiveSigner.isNotBlank()) {
                        expectedSignerByTaskId[task.id] = effectiveSigner
                    }
                    if (task.status == DownloadStatus.COMPLETED) {
                        installDownloadedTask(task)
                    } else {
                        autoInstallTaskIds.add(task.id)
                        showBanner("Queued ${app.name} v${resolved.versionName} (${preCheck.status.shortLabel})")
                    }
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Failed to resolve APK from ${app.sourceName}."
                    _catalogueDownloadErrors.value = _catalogueDownloadErrors.value + (app.stableId to msg)
                    showBanner(msg)
                }
            } finally {
                _resolvingCatalogueAppIds.value = _resolvingCatalogueAppIds.value - app.stableId
            }
        }
    }

    fun navigateTo(route: ZenqRoute) {
        _backStack.value = _backStack.value + route
        if (route is ZenqRoute.AppDetail) {
            viewModelScope.launch { incrementProgress(xpDelta = 5, viewsDelta = 1) }
        }
        if (route == ZenqRoute.AdvancedTools || route == ZenqRoute.Settings) {
            refreshEnvironmentStatus()
        }
        if (route == ZenqRoute.Settings) {
            refreshStorageStats()
        }
        if (route == ZenqRoute.ShizukuCatalog && _shizukuState.value is LoadState.Loading) {
            refreshShizukuCatalogue()
        }
        if (route == ZenqRoute.MagiskModules && _magiskState.value is LoadState.Loading) {
            refreshMagiskModules()
        }
        if (route == ZenqRoute.StoreUpdates || route == ZenqRoute.Updates) {
            refreshMarketplaceUpdateLinks()
            checkStoreUpdateIfStale()
        }
    }

    fun popBack(): Boolean {
        val stack = _backStack.value
        return if (stack.size > 1) {
            _backStack.value = stack.dropLast(1)
            true
        } else false
    }

    fun setUnifiedSearchScope(scope: UnifiedSearchScope) {
        _unifiedSearchScope.value = scope
    }

    fun refreshMarketplaceUpdateLinks() {
        viewModelScope.launch(Dispatchers.IO) {
            container.marketplaceUpdateManager.refreshManualCheckLinks(
                installedApps = _installedApps.value,
                catalogueApps = allApps.value,
            )
        }
    }

    fun openExternalUrl(rawUrl: String) {
        val safeUrl = SafeUrlValidator.sanitizeExternalUrl(rawUrl)
        if (safeUrl == null) {
            showBanner("Blocked invalid external URL.")
            return
        }
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(intent)
        }.onFailure {
            showBanner("No browser app found to open link.")
        }
    }

    fun showBanner(message: String) {
        _bannerMessage.value = message
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    // Search & filter setters
    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun submitSearch(q: String) {
        val clean = q.trim()
        _searchQuery.value = clean
        if (clean.length >= 2) {
            viewModelScope.launch { container.preferences.addRecentSearch(clean) }
        }
    }

    fun removeRecentSearch(q: String) {
        viewModelScope.launch { container.preferences.removeRecentSearch(q) }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { container.preferences.clearRecentSearches() }
    }

    fun setSelectedPlatform(platform: StorePlatform) {
        _selectedPlatform.value = platform
        _selectedCategory.value = "All"
    }

    fun setStoreFilterMode(mode: StoreFilterMode) {
        _storeFilterMode.value = mode
        if (mode == StoreFilterMode.GENUINE &&
            genuineCatalogueState.value.apps.isEmpty() &&
            !genuineCatalogueState.value.isLoading
        ) {
            refreshGenuineCatalogue(force = true)
        }
    }

    fun setSelectedCategory(cat: String) { _selectedCategory.value = cat }
    fun setSelectedCollection(col: StoreCollectionFilter) { _selectedCollection.value = col }
    fun setSelectedForgeFilter(forge: ForgeType?) { _selectedForgeFilter.value = forge }
    fun setSortOption(sort: SortOption) { _sortOption.value = sort }

    fun openCollectionFromHome(col: StoreCollectionFilter) {
        _searchQuery.value = ""
        _selectedCategory.value = "All"
        _selectedForgeFilter.value = null
        _selectedCollection.value = col
        _sortOption.value = SortOption.RELEVANCE
        _openedSearchFromHome.value = true
        switchTab(AppTab.SEARCH)
    }

    fun backFromSearchToStore() {
        _selectedCollection.value = StoreCollectionFilter.ALL
        _openedSearchFromHome.value = false
        switchTab(AppTab.STORE)
    }

    // Dependency evaluation & companion installation
    fun evaluateDependencies(app: StoreApp): List<EvaluatedDependency> =
        DependencyRegistry.evaluate(app, installedByPackage.value)

    fun downloadAndPrepareCompanion(rule: DependencyRule) {
        if (_resolvingCompanionId.value != null) return
        _resolvingCompanionId.value = rule.id
        viewModelScope.launch {
            try {
                val depApp = DependencyRegistry.toStoreApp(rule)
                container.forgeResolver.resolveLatestRelease(
                    app = depApp,
                    preferredForge = ForgeType.GITHUB,
                    preferredAbi = settings.value.preferredAbi,
                ).onSuccess { rel ->
                    val asset = rel.assets.firstOrNull()
                    if (asset != null) {
                        container.downloadEngine.enqueue(
                            appId = depApp.id,
                            appName = rule.displayName,
                            packageName = rule.packageName,
                            version = rel.version,
                            url = asset.downloadUrl,
                            fileName = asset.name,
                            expectedSize = asset.sizeBytes,
                            iconUrl = depApp.iconUrl,
                        )
                        showBanner("Downloading ${rule.displayName} v${rel.version} from GitHub…")
                    } else {
                        showBanner("No APK asset found on ${rule.officialRepoSlug} latest release.")
                    }
                }.onFailure { err ->
                    showBanner("Companion lookup failed: ${err.localizedMessage ?: "check network"}")
                }
            } finally {
                _resolvingCompanionId.value = null
            }
        }
    }

    // Deep link handler from update notifications
    fun handleNotificationIntent(openRoute: String?, openAppId: String?) {
        if (!openAppId.isNullOrBlank()) {
            loadLockedVariant(openAppId)
            navigateTo(ZenqRoute.AppDetail(openAppId))
            return
        }
        if (openRoute == com.example.data.updates.UpdateNotifier.ROUTE_UPDATES) {
            navigateTo(ZenqRoute.Updates)
        }
    }

    fun handleStoreUpdateNotification() {
        if (currentRoute.value != ZenqRoute.StoreUpdates) {
            navigateTo(ZenqRoute.StoreUpdates)
        }
    }

    // Independent ZENQ STORE self-update controls
    fun reconcileStoreUpdateOnResume() {
        viewModelScope.launch {
            container.storeUpdateRepository.reconcileAfterReturn()
        }
    }

    fun checkStoreUpdateIfStale(maxAgeMs: Long = StoreUpdateRepository.AUTO_CHECK_COOLDOWN_MS) {
        viewModelScope.launch {
            if (!settings.value.autoCheckUpdates) return@launch
            container.storeUpdateRepository.initialize()
            val now = System.currentTimeMillis()
            val rateLimitUntil = container.preferences.getStoreUpdateRateLimitUntilMs()
            if (rateLimitUntil > now) return@launch

            val current = storeUpdateStatus.value
            val lastSuccessAt = container.preferences.getLastStoreUpdateCheckAt()
            val lastAttemptAt = container.preferences.getLastStoreUpdateAttemptAt()
            val isStale = when (current) {
                is StoreUpdateCheckStatus.Idle -> now - lastSuccessAt >= maxAgeMs
                is StoreUpdateCheckStatus.Error -> !current.isRateLimited &&
                    now - lastAttemptAt >= StoreUpdateRepository.ERROR_BACKOFF_MS
                is StoreUpdateCheckStatus.Checking -> false
                is StoreUpdateCheckStatus.UpToDate,
                is StoreUpdateCheckStatus.UpdateAvailable -> now - lastSuccessAt >= maxAgeMs
            }
            if (isStale && !isCheckingStoreUpdate.value) {
                container.storeUpdateRepository.checkForUpdate(
                    notifyUser = false,
                    bypassCache = false,
                )
            }
        }
    }

    fun checkStoreUpdate(force: Boolean = true, notifyUser: Boolean = false) {
        viewModelScope.launch {
            if (!settings.value.autoCheckUpdates && !force) return@launch
            container.storeUpdateRepository.initialize()
            val result = container.storeUpdateRepository.checkForUpdate(
                notifyUser = notifyUser,
                bypassCache = force,
            )
            val dl = storeDownloadState.value
            if (result is StoreUpdateCheckStatus.UpdateAvailable) {
                val differentReady = dl is StoreDownloadState.ReadyToInstall &&
                    dl.release.uniqueKey != result.release.uniqueKey
                val differentPending = dl is StoreDownloadState.InstallationPending &&
                    dl.release.uniqueKey != result.release.uniqueKey
                if (differentReady || differentPending) {
                    container.storeUpdateRepository.resetDownloadState()
                }
            }
            if (force) {
                val msg = when (result) {
                    is StoreUpdateCheckStatus.UpToDate -> "You are using the latest version."
                    is StoreUpdateCheckStatus.UpdateAvailable -> "A new update is available: v${result.release.displayVersion}."
                    is StoreUpdateCheckStatus.Error -> result.message
                    else -> null
                }
                msg?.let(::showBanner)
            }
        }
    }

    fun downloadAndInstallStoreUpdate(release: StoreReleaseInfo) {
        viewModelScope.launch {
            val current = container.storeUpdateRepository.downloadState.value
            if (current is StoreDownloadState.Downloading ||
                current is StoreDownloadState.Verifying ||
                current is StoreDownloadState.InstallerOpened
            ) {
                return@launch
            }
            val result = container.storeUpdateRepository.downloadAndVerify(release)
            when (result) {
                is StoreDownloadState.ReadyToInstall -> {
                    container.storeUpdateRepository.installUpdate(
                        filePath = result.filePath,
                        forceRetry = true,
                        targetRelease = result.release,
                    ).onFailure { err ->
                        showBanner(err.localizedMessage ?: "Unable to launch Android installer.")
                    }
                }
                is StoreDownloadState.Installed -> {
                    showBanner("You are already on v${result.release.displayVersion}.")
                }
                is StoreDownloadState.Failed -> showBanner(result.message)
                else -> Unit
            }
        }
    }

    fun installReadyStoreUpdate(filePath: String) {
        viewModelScope.launch {
            container.storeUpdateRepository.installUpdate(
                filePath = filePath,
                forceRetry = true,
            ).onFailure { err ->
                showBanner(err.localizedMessage ?: "Unable to launch Android installer.")
            }
        }
    }

    fun cancelStoreUpdateDownload() {
        container.storeUpdateRepository.cancelDownload()
        showBanner("Store update download cancelled.")
    }

    fun dismissStoreUpdate(release: StoreReleaseInfo) {
        viewModelScope.launch {
            container.storeUpdateRepository.dismissUpdate(release)
        }
    }

    fun openUnknownAppsSettings() {
        container.storeUpdateRepository.openUnknownAppsSettings()
    }

    // Update Centre batch checker (foreground launch, resume with cooldown, or manual check)
    fun checkForUpdatesIfDue(force: Boolean = false, notifyUser: Boolean = true) {
        if (updateCheckJob?.isActive == true) return
        updateCheckJob = viewModelScope.launch {
            if (!settings.value.autoCheckUpdates && !force) return@launch
            if (!force) {
                val lastAt = container.preferences.getLastUpdateCheckAt()
                if (System.currentTimeMillis() - lastAt < AUTO_CHECK_COOLDOWN_MS) return@launch
            }
            runUpdateCheck(notifyUser = notifyUser, showResultBanner = force, bypassCache = force)
        }
    }

    fun checkAllUpdates() {
        if (updateCheckJob?.isActive == true && _updateCheckState.value.isChecking) return
        updateCheckJob = viewModelScope.launch {
            runUpdateCheck(notifyUser = false, showResultBanner = true, bypassCache = true)
        }
    }

    private suspend fun runUpdateCheck(
        notifyUser: Boolean,
        showResultBanner: Boolean,
        bypassCache: Boolean = true,
    ) {
        if (_updateCheckState.value.isChecking) return
        _updateCheckState.value = _updateCheckState.value.copy(
            isChecking = true,
            phase = UpdateCheckPhase.CHECKING,
            errorMessage = null,
        )
        try {
            val summary = container.updateChecker.checkForUpdates(
                notifyUser = notifyUser,
                bypassCache = bypassCache,
                onProgress = { progressState ->
                    _updateCheckState.value = progressState
                },
            )
            val allFailed = summary.checkedCount > 0 && summary.failedCount == summary.checkedCount
            _updateCheckState.value = UpdateCheckState(
                isChecking = false,
                lastCheckedAt = summary.checkedAt,
                checkedCount = summary.checkedCount,
                errorMessage = summary.errorMessage,
                phase = if (allFailed) UpdateCheckPhase.FAILED else UpdateCheckPhase.COMPLETED,
                updatesFoundCount = summary.updates.size,
                failedCount = summary.failedCount,
                sourceStatuses = summary.sourceStatuses,
            )
            if (showResultBanner) {
                val msg = when {
                    summary.errorMessage != null && summary.updates.isEmpty() -> summary.errorMessage
                    summary.updates.isEmpty() -> "Checked ${summary.checkedCount} installed apps — all up to date!"
                    else -> "Found ${summary.updates.size} update${if (summary.updates.size == 1) "" else "s"} available."
                }
                showBanner(msg)
            }
        } catch (ce: CancellationException) {
            _updateCheckState.value = _updateCheckState.value.copy(
                isChecking = false,
                phase = UpdateCheckPhase.IDLE,
            )
            throw ce
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Failed to check upstream updates."
            _updateCheckState.value = _updateCheckState.value.copy(
                isChecking = false,
                phase = UpdateCheckPhase.FAILED,
                errorMessage = msg,
            )
            if (showResultBanner) {
                showBanner(msg)
            }
        } finally {
            if (_updateCheckState.value.isChecking) {
                _updateCheckState.value = _updateCheckState.value.copy(isChecking = false)
            }
        }
    }

    private fun autoFetchAndInstallUpdates(updates: List<UpdateEntry>) {
        if (!container.downloadEngine.canAutoDownloadNow()) return
        val prioritized = updates.sortedByDescending {
            it.app.packageName == com.example.branding.BrandConfig.APPLICATION_ID
        }
        prioritized.forEach { entry ->
            val asset = entry.recommendedAsset ?: return@forEach
            val pkg = entry.app.packageName.ifBlank { entry.installed.packageName }
            val promptKey = "$pkg:${entry.release.version}"

            // If already downloaded & valid from a background worker run, trigger install once per version
            val completedTask = downloads.value.firstOrNull { task ->
                (task.appId == entry.app.id || (pkg.isNotBlank() && task.packageName == pkg)) &&
                    task.status == DownloadStatus.COMPLETED &&
                    VersionUtils.compareVersions(task.version, entry.release.version) >= 0 &&
                    File(task.filePath).exists()
            }
            if (completedTask != null) {
                if (autoPromptedVersions.add(promptKey)) {
                    installDownloadedTask(completedTask)
                }
                return@forEach
            }

            val alreadyActive = downloads.value.any { task ->
                (task.appId == entry.app.id || (pkg.isNotBlank() && task.packageName == pkg)) &&
                    (task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.DOWNLOADING)
            }
            if (!alreadyActive && autoPromptedVersions.add(promptKey)) {
                downloadAsset(entry.app, asset, entry.release.version, autoInstall = true)
            }
        }
    }

    fun updateAllAvailable() {
        var queued = 0
        availableUpdates.value.forEach { entry ->
            val asset = entry.recommendedAsset
            if (asset != null) {
                downloadAsset(entry.app, asset, entry.release.version, autoInstall = true)
                queued++
            }
        }
        if (queued > 0) showBanner("Downloading & installing $queued update${if (queued == 1) "" else "s"}…")
    }

    private suspend fun initDailyFeaturedRotation() {
        runCatching {
            val todayIso = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(java.util.Date())
            val savedDate = container.preferences.getDailyFeaturedDate()
            val savedSeed = container.preferences.getDailyFeaturedSeed()
            val prevIds = container.preferences.getPreviousFeaturedIds()
            val todaySeed = todayIso.replace("-", "").toIntOrNull() ?: OrionCatalogProcessor.dailySeed()
            if (savedDate == todayIso && savedSeed != 0) {
                _dailyFeaturedSeed.value = savedSeed
                _previousFeaturedIds.value = prevIds
            } else {
                val yesterdayIds = homeSections.value.trendingNow.mapTo(HashSet()) { it.id }.ifEmpty { prevIds }
                _dailyFeaturedSeed.value = todaySeed
                _previousFeaturedIds.value = yesterdayIds
                container.preferences.updateDailyFeaturedRotation(todayIso, todaySeed, yesterdayIds)
            }
        }
    }

    // Coordinated catalogue refresh (keeps existing catalogue visible with zero flicker until all sources settle)
    fun refreshStoreCatalogue() {
        if (refreshCatalogueJob?.isActive == true) return
        refreshCatalogueJob = viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            _isRefreshingCatalogue.value = true
            _liveRefreshStatus.value = _liveRefreshStatus.value.copy(
                outcome = CatalogueRefreshOutcome.REFRESHING,
                startedAtMs = startedAt,
                succeededSources = emptyList(),
                failedSources = emptyList(),
                message = "Refreshing catalogue…",
            )
            try {
                container.forgeResolver.clearShardCache()
                val existing = allApps.value.filter { it.sourceOrigin == "Orion-Data" }
                if (existing.isEmpty() && genuineCatalogueState.value.apps.isEmpty()) {
                    _storeState.value = LoadState.Loading
                }
                var mainOk = false
                var genuineOk = false
                val succeededSources = mutableListOf<String>()
                val failedSources = mutableListOf<String>()
                var mainErrorMsg: String? = null
                var genuineErrorMsg: String? = null

                coroutineScope {
                    val mainJob = async {
                        container.catalogueRepository.fetchMainCatalogue(existingCount = existing.size)
                    }
                    val configJob = async {
                        container.catalogueRepository.fetchStoreConfig()
                    }
                    val genuineJob = async {
                        container.marketplaceCatalogueRepository.loadGenuineApps(force = true)
                    }

                    val mainRes = mainJob.await()
                    mainRes
                        .onSuccess { apps ->
                            mainOk = apps.isNotEmpty()
                            if (apps.isNotEmpty()) {
                                succeededSources.add("Orion-Data")
                                _storeState.value = LoadState.Success(apps, isFromCache = false)
                                withContext(Dispatchers.Default) {
                                    container.marketplaceCatalogueRepository.refreshModdedFromCommunity(apps)
                                }
                            } else {
                                failedSources.add("Orion-Data")
                                mainErrorMsg = "Empty response from Orion-Data"
                                if (existing.isNotEmpty()) {
                                    _storeState.value = LoadState.Success(existing, isFromCache = true)
                                }
                            }
                        }
                        .onFailure { err ->
                            failedSources.add("Orion-Data")
                            mainErrorMsg = err.localizedMessage ?: "offline"
                            if (existing.isNotEmpty()) {
                                _storeState.value = LoadState.Success(existing, isFromCache = true)
                            } else if (genuineCatalogueState.value.apps.isNotEmpty()) {
                                _storeState.value = LoadState.Success(
                                    genuineCatalogueState.value.apps.map { it.toStoreAppProjection() },
                                    isFromCache = true,
                                )
                            } else {
                                _storeState.value = LoadState.Error(err.localizedMessage ?: "Unable to reach public catalogue.")
                            }
                        }

                    configJob.await().onSuccess { _storeConfig.value = it }

                    val genState = genuineJob.await()
                    genuineOk = genState.apps.isNotEmpty() && !genState.isOffline
                    if (genuineOk) {
                        succeededSources.add("FOSS Repositories")
                    } else if (!genState.errorMessage.isNullOrBlank()) {
                        failedSources.add("FOSS Repositories")
                        genuineErrorMsg = genState.errorMessage
                    } else if (genState.isOffline) {
                        failedSources.add("FOSS Repositories")
                        genuineErrorMsg = "offline"
                    }
                    if (!mainOk && existing.isEmpty() && genState.apps.isNotEmpty()) {
                        _storeState.value = LoadState.Success(
                            genState.apps.map { it.toStoreAppProjection() },
                            isFromCache = genState.isOffline,
                        )
                    }
                }

                // Determine honest refresh outcome (never mark total failure as fresh!)
                val completedAt = System.currentTimeMillis()
                val outcome = when {
                    mainOk && genuineOk && failedSources.isEmpty() -> CatalogueRefreshOutcome.SUCCESS
                    succeededSources.isNotEmpty() -> CatalogueRefreshOutcome.PARTIAL
                    else -> CatalogueRefreshOutcome.FAILED
                }
                val summaryMessage = when (outcome) {
                    CatalogueRefreshOutcome.SUCCESS -> "All catalogue sources synced"
                    CatalogueRefreshOutcome.PARTIAL -> {
                        val failedLabel = failedSources.joinToString(", ").ifBlank { "some sources" }
                        "Partially updated ($failedLabel unavailable — cached kept)"
                    }
                    CatalogueRefreshOutcome.FAILED -> {
                        val reason = mainErrorMsg ?: genuineErrorMsg ?: "Unable to reach sources"
                        "Refresh failed ($reason)"
                    }
                    else -> ""
                }
                val persistedSuccessTs = if (outcome == CatalogueRefreshOutcome.SUCCESS || outcome == CatalogueRefreshOutcome.PARTIAL) {
                    completedAt
                } else {
                    null
                }
                val currentLastSuccess = persistedSuccessTs ?: maxOf(
                    _liveRefreshStatus.value.lastSuccessfulRefreshAtMs,
                    lastCatalogueRefreshAt.value,
                )
                _liveRefreshStatus.value = CatalogueRefreshStatus(
                    outcome = outcome,
                    startedAtMs = startedAt,
                    lastSuccessfulRefreshAtMs = currentLastSuccess,
                    completedAtMs = completedAt,
                    succeededSources = succeededSources,
                    failedSources = failedSources,
                    message = summaryMessage,
                )
                container.preferences.updateCatalogueRefreshMeta(
                    outcome = outcome.name,
                    summary = summaryMessage,
                    successfulTimestampMs = persistedSuccessTs,
                )
                if (outcome == CatalogueRefreshOutcome.SUCCESS || outcome == CatalogueRefreshOutcome.PARTIAL) {
                    initDailyFeaturedRotation()
                }
                if (outcome == CatalogueRefreshOutcome.FAILED && existing.isNotEmpty()) {
                    showBanner("Showing saved catalogue — ${mainErrorMsg ?: genuineErrorMsg ?: "offline"}")
                }

                // Decouple slow modded release monitoring so core catalogue refresh completes promptly
                val latestCommunity = allApps.value.filter { it.sourceOrigin == "Orion-Data" }
                if (latestCommunity.isNotEmpty()) {
                    if (!mainOk) {
                        container.marketplaceCatalogueRepository.refreshModdedFromCommunity(latestCommunity)
                    }
                    if (moddedMonitorJob?.isActive != true) {
                        moddedMonitorJob = viewModelScope.launch {
                            runCatching {
                                container.marketplaceCatalogueRepository.monitorModdedReleases(
                                    container.forgeResolver,
                                    force = false,
                                )
                            }
                        }
                    }
                }
            } finally {
                _isRefreshingCatalogue.value = false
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

    // Release resolution for AppDetail (scoped by appId so switching apps never shows stale release data)
    fun loadReleaseForApp(app: StoreApp, overrideForge: ForgeType? = null) {
        if (activeReleaseAppId != app.id || overrideForge != null) {
            _activeRelease.value = LoadState.Loading
        }
        activeReleaseAppId = app.id
        loadReleaseJob?.cancel()
        loadReleaseJob = viewModelScope.launch {
            _activeRelease.value = LoadState.Loading
            if (overrideForge != null) {
                container.preferences.setPreferredForge(app.id, overrideForge.name)
            }
            val prefAbi = settings.value.preferredAbi
            container.forgeResolver.resolveLatestRelease(
                app = app,
                preferredForge = overrideForge,
                preferredAbi = prefAbi,
                preferLiveUpstream = true,
                bypassCache = overrideForge != null,
            )
                .onSuccess { release ->
                    if (activeReleaseAppId == app.id) {
                        _activeRelease.value = LoadState.Success(release)
                    }
                }
                .onFailure { e ->
                    if (e !is CancellationException && activeReleaseAppId == app.id) {
                        _activeRelease.value = LoadState.Error(e.localizedMessage ?: "Failed to fetch release metadata.")
                    }
                }
        }
    }

    // Morphe Essentials bundle actions
    fun addAppToMorpheBundle(appId: String) {
        viewModelScope.launch {
            container.preferences.addMorpheBundleAppId(appId)
        }
    }

    fun removeAppFromMorpheBundle(appId: String) {
        viewModelScope.launch {
            container.preferences.removeMorpheBundleAppId(appId)
        }
    }

    fun resetMorpheBundle() {
        viewModelScope.launch {
            container.preferences.clearMorpheBundleAddedIds()
            showBanner("Morphe Essentials bundle reset to defaults")
        }
    }

    fun downloadBundleApps(apps: List<StoreApp>) {
        if (apps.isEmpty()) return
        val queued = apps.filter { it.id !in _resolvingAppIds.value }
        if (queued.isEmpty()) return
        showBanner("Queueing ${queued.size} app${if (queued.size == 1) "" else "s"} from Morphe Essentials…")
        queued.forEach { app ->
            triggerDownloadLatest(app, skipDependencyCheck = true)
        }
    }

    fun loadLockedVariant(appId: String) {
        lockedVariantJob?.cancel()
        lockedVariantJob = viewModelScope.launch {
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
            container.updateRepository.ignoreUpdate(packageName, version)
            showBanner("Ignored update $version")
        }
    }

    fun unignoreUpdate(packageName: String) {
        viewModelScope.launch {
            container.updateRepository.unignoreUpdate(packageName)
            showBanner("Update restored")
            checkForUpdatesIfDue(force = true, notifyUser = false)
        }
    }

    // Home card quick Download / Open / Update / Install orchestration
    fun dismissQuickDepWarning() {
        _pendingQuickDepWarning.value = null
    }

    fun confirmQuickDownloadIgnoringDeps() {
        val app = _pendingQuickDepWarning.value ?: return
        _pendingQuickDepWarning.value = null
        triggerDownloadLatest(app, skipDependencyCheck = true)
    }

    fun openStoreListing(app: StoreApp) {
        val catApp = findCatalogueApp(app.id)
        if (catApp != null && app.sourceOrigin != "Orion-Data") {
            navigateTo(ZenqRoute.CatalogueAppDetail(catApp.stableId))
        } else {
            loadLockedVariant(app.id)
            navigateTo(ZenqRoute.AppDetail(app.id))
        }
    }

    fun onHomeCardPrimaryAction(app: StoreApp) {
        val status = computeCardActionStatus(
            app = app,
            installedByPackage = installedByPackage.value,
            availableUpdates = availableUpdates.value,
            downloads = downloads.value,
            resolvingIds = resolvingAppIds.value + resolvingCatalogueAppIds.value,
            errors = quickDownloadErrors.value + catalogueDownloadErrors.value,
        )
        val catApp = findCatalogueApp(app.id)?.takeIf { app.sourceOrigin != "Orion-Data" }
        when (status) {
            is CardActionStatus.OpenApp -> launchInstalledApp(app.packageName)
            is CardActionStatus.InstallReady -> installDownloadedTask(status.task)
            is CardActionStatus.Downloading -> {
                showBanner("${app.name}: downloading v${status.task.version}…")
            }
            is CardActionStatus.Resolving -> Unit
            is CardActionStatus.DownloadLatest,
            is CardActionStatus.UpdateAvailable,
            is CardActionStatus.Failed -> {
                if (catApp != null) downloadCatalogueApp(catApp)
                else triggerDownloadLatest(app, skipDependencyCheck = false)
            }
        }
    }

    fun triggerDownloadLatest(app: StoreApp, skipDependencyCheck: Boolean = false) {
        if (app.id in _resolvingAppIds.value) return
        val active = downloads.value.firstOrNull {
            (it.appId == app.id || (app.packageName.isNotBlank() && it.packageName == app.packageName)) &&
                (it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING)
        }
        if (active != null) {
            showBanner("${app.name} is already downloading (v${active.version}).")
            return
        }
        if (!skipDependencyCheck) {
            val missing = evaluateDependencies(app).filter {
                it.status == DependencyStatusKind.MISSING ||
                    it.status == DependencyStatusKind.INSTALLED_LEGACY ||
                    it.status == DependencyStatusKind.OUTDATED
            }
            if (missing.isNotEmpty()) {
                _pendingQuickDepWarning.value = app
                return
            }
        }

        val hadPriorError = _quickDownloadErrors.value.containsKey(app.id)
        _quickDownloadErrors.value = _quickDownloadErrors.value - app.id

        // Instant fast-path: if an UpdateEntry is already resolved with a compatible asset, start downloading immediately.
        if (!hadPriorError) {
            val cachedUpdate = availableUpdates.value.firstOrNull {
                it.app.id == app.id || (app.packageName.isNotBlank() && it.app.packageName == app.packageName)
            }
            val readyAsset = cachedUpdate?.recommendedAsset
            if (cachedUpdate != null && readyAsset != null) {
                val sizePart = readyAsset.sizeBytes.takeIf { it > 0L }
                    ?.let { " (${VersionUtils.formatBytes(it)})" }.orEmpty()
                showBanner("Downloading ${app.name} v${cachedUpdate.release.version}$sizePart…")
                downloadAsset(app, readyAsset, cachedUpdate.release.version, autoInstall = true)
                return
            }
        }

        _resolvingAppIds.value = _resolvingAppIds.value + app.id
        viewModelScope.launch {
            try {
                val prefAbi = settings.value.preferredAbi
                val locked = withContext(Dispatchers.IO) {
                    container.preferences.observeLockedVariant(app.id).first()
                }
                container.forgeResolver.resolveLatestRelease(
                    app = app,
                    preferredForge = null,
                    preferredAbi = prefAbi,
                    preferLiveUpstream = true,
                    bypassCache = hadPriorError,
                ).onSuccess { rel ->
                    val best = container.forgeResolver.selectBestCompatibleAsset(rel, app, prefAbi, locked)
                    if (best == null) {
                        val msg = "No compatible APK found for device ABI (${VersionUtils.deviceAbis().firstOrNull() ?: "arm64-v8a"})."
                        _quickDownloadErrors.value = _quickDownloadErrors.value + (app.id to msg)
                        showBanner("${app.name}: $msg")
                    } else {
                        val sizePart = best.sizeBytes.takeIf { it > 0L }
                            ?.let { " (${VersionUtils.formatBytes(it)})" }.orEmpty()
                        showBanner("Downloading ${app.name} v${rel.version}$sizePart…")
                        downloadAsset(app, best, rel.version, autoInstall = true)
                    }
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Failed to resolve latest release."
                    _quickDownloadErrors.value = _quickDownloadErrors.value + (app.id to msg)
                    showBanner("${app.name}: $msg")
                }
            } finally {
                _resolvingAppIds.value = _resolvingAppIds.value - app.id
            }
        }
    }

    // Downloads & Installation
    fun downloadAsset(app: StoreApp, asset: ReleaseAsset, version: String, autoInstall: Boolean = false) {
        val pkg = app.packageName
        if (pkg.isNotBlank()) {
            container.updateRepository.recordPendingInstall(
                app = app,
                packageName = pkg,
                appName = app.name,
                version = version,
                selectedArchitecture = asset.architecture,
            )
        }
        val task = container.downloadEngine.enqueue(
            appId = app.id,
            appName = app.name,
            packageName = app.packageName,
            version = version,
            url = asset.downloadUrl,
            fileName = asset.name,
            expectedSize = asset.sizeBytes,
            iconUrl = app.iconUrl,
            expectedSha256 = asset.expectedSha256,
        )
        if (autoInstall && task.status != DownloadStatus.COMPLETED) {
            autoInstallTaskIds.add(task.id)
        }
        if (task.status == DownloadStatus.COMPLETED) {
            installDownloadedTask(task)
        } else if (!autoInstall) {
            showBanner("Queued ${asset.name} (v$version)")
        }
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
    fun cancelDownload(id: String) {
        autoInstallTaskIds.remove(id)
        container.downloadEngine.remove(id)
    }
    fun removeDownload(id: String) {
        autoInstallTaskIds.remove(id)
        container.downloadEngine.remove(id)
    }
    fun clearDownloadHistory() = container.downloadEngine.clearHistory()

    fun installDownloadedTask(task: DownloadTask) {
        viewModelScope.launch {
            val currentInstall = InstallStatusBus.state.value
            val sameActiveTarget = when (currentInstall) {
                is InstallState.Installing ->
                    (task.packageName.isNotBlank() && currentInstall.packageName == task.packageName) ||
                        (task.filePath.isNotBlank() && currentInstall.filePath == task.filePath)
                is InstallState.PendingUserAction ->
                    task.packageName.isNotBlank() && currentInstall.packageName == task.packageName
                else -> false
            }
            if (sameActiveTarget || currentInstall is InstallState.PendingUserAction) {
                // Ignore rapid duplicate taps or unrelated starts while Android confirmation is active.
                return@launch
            }
            if (currentInstall is InstallState.Installing &&
                currentInstall.filePath.isNotBlank() &&
                currentInstall.filePath != task.filePath &&
                currentInstall.packageName != task.packageName
            ) {
                container.appInstaller.cancelActiveInstall()
            }
            val matchedApp = allApps.value.firstOrNull {
                it.id == task.appId || (task.packageName.isNotBlank() && it.packageName == task.packageName)
            }
            if (task.packageName.isNotBlank()) {
                container.updateRepository.recordPendingInstall(
                    app = matchedApp,
                    packageName = task.packageName,
                    appName = task.appName,
                    version = task.version,
                    selectedArchitecture = VersionUtils.detectArchitecture(task.fileName),
                )
            }
            container.appInstaller.installFile(
                filePath = task.filePath,
                appName = task.appName,
                packageName = task.packageName,
                iconUrl = task.iconUrl.ifBlank { matchedApp?.iconUrl.orEmpty() },
                expectedSignerSha256 = expectedSignerByTaskId[task.id].orEmpty(),
            )
        }
    }

    fun retryInstall(filePath: String, appName: String, packageName: String, iconUrl: String = "") {
        viewModelScope.launch {
            if (filePath.isBlank()) return@launch
            container.appInstaller.installFile(
                filePath = filePath,
                appName = appName,
                packageName = packageName,
                iconUrl = iconUrl,
            )
        }
    }

    fun cancelActiveInstall() = container.appInstaller.cancelActiveInstall()

    fun openInstallUnknownAppsSettings() = container.appInstaller.openInstallPermissionSettings()
    fun dismissInstallState() {
        val current = InstallStatusBus.state.value
        when (current) {
            is InstallState.Installing -> container.appInstaller.cancelActiveInstall()
            is InstallState.PendingUserAction -> {
                // Keep valid handed-off native installer sessions intact across unrelated UI dismissals.
                if (!current.handedOffToSystem) {
                    container.appInstaller.cancelActiveInstall()
                }
            }
            else -> InstallStatusBus.reset()
        }
    }

    // Installed apps (off main thread, throttled on resume unless forced)
    fun refreshInstalledApps() = refreshInstalledApps(force = true)

    fun refreshInstalledApps(force: Boolean) {
        val hadPendingUninstall = pendingUninstallPackage != null
        val now = System.currentTimeMillis()
        if (!force && !hadPendingUninstall && now - lastInstalledRefreshAtMs < 12_000L && _installedApps.value.isNotEmpty()) {
            return
        }
        viewModelScope.launch {
            val fresh = withContext(Dispatchers.IO) {
                container.installedAppsManager.loadInstalledApps(includeSystem = true)
            }
            _installedApps.value = fresh
            lastInstalledRefreshAtMs = System.currentTimeMillis()
            container.updateRepository.syncTrackedWithDevice(fresh)

            val pendingPkg = pendingUninstallPackage
            if (pendingPkg != null) {
                val stillInstalled = fresh.any { it.packageName == pendingPkg }
                val friendlyName = allApps.value.firstOrNull { it.packageName == pendingPkg }?.name
                    ?.takeIf { it.isNotBlank() } ?: pendingPkg
                pendingUninstallPackage = null
                if (!stillInstalled) {
                    showBanner("$friendlyName uninstalled")
                } else {
                    showBanner("Uninstall cancelled — app is still installed")
                }
            }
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

    fun uninstallApp(pkg: String) {
        if (pkg.isBlank()) {
            showBanner("Package name unavailable for uninstall.")
            return
        }
        container.installedAppsManager.requestUninstall(pkg)
            .onSuccess {
                pendingUninstallPackage = pkg
            }
            .onFailure { err ->
                pendingUninstallPackage = null
                showBanner(err.localizedMessage ?: "Unable to uninstall $pkg")
            }
    }

    override fun onCleared() {
        if (packageReceiverRegistered) {
            runCatching { getApplication<Application>().unregisterReceiver(packageChangeReceiver) }
            packageReceiverRegistered = false
        }
        super.onCleared()
    }

    // Environment tools (off main thread)
    fun refreshEnvironmentStatus() {
        viewModelScope.launch {
            _envStatus.value = withContext(Dispatchers.IO) {
                container.privilegedToolsDetector.inspect()
            }
        }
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
                val sources = orbitSources.value
                val prefAbi = settings.value.preferredAbi
                val concurrency = Semaphore(6)
                coroutineScope {
                    sources.map { src ->
                        async {
                            concurrency.withPermit {
                                container.forgeResolver.resolveForOrbit(src, prefAbi)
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
                        }
                    }.awaitAll()
                }
                showBanner("Finished checking ${sources.size} Orbit sources")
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
    fun setAnimationMode(mode: AnimationMode) = viewModelScope.launch { container.preferences.updateAnimationMode(mode) }
    fun setReducedMotion(enabled: Boolean) = viewModelScope.launch { container.preferences.updateReducedMotion(enabled) }
    fun setGridView(grid: Boolean) = viewModelScope.launch { container.preferences.updateGridView(grid) }
    fun setInstallerMethod(method: InstallerMethod) = viewModelScope.launch { container.preferences.updateInstallerMethod(method) }
    fun setConcurrentDownloads(limit: Int) = viewModelScope.launch { container.preferences.updateConcurrentDownloads(limit) }
    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch { container.preferences.updateWifiOnly(enabled) }
    fun setAutoCheckUpdates(enabled: Boolean) = viewModelScope.launch {
        container.preferences.updateAutoCheckUpdates(enabled)
        if (enabled) {
            UpdateWorker.schedulePeriodicUpdates(
                context = getApplication(),
                intervalHours = settings.value.updateCheckIntervalHours.toLong(),
            )
            StoreUpdateWorker.schedulePeriodicChecks(getApplication())
            CatalogueRefreshWorker.schedulePeriodicRefresh(getApplication())
        } else {
            UpdateWorker.cancelPeriodicUpdates(getApplication())
            StoreUpdateWorker.cancelPeriodicChecks(getApplication())
            CatalogueRefreshWorker.cancelPeriodicRefresh(getApplication())
        }
    }
    fun setUpdateCheckIntervalHours(hours: Int) = viewModelScope.launch {
        val safeHours = hours.coerceIn(1, 24)
        container.preferences.updateCheckIntervalHours(safeHours)
        if (settings.value.autoCheckUpdates) {
            UpdateWorker.schedulePeriodicUpdates(
                context = getApplication(),
                intervalHours = safeHours.toLong(),
                replaceSchedule = true,
            )
        }
        showBanner("Background update check interval set to every ${safeHours}h")
    }
    fun setAutoInstallUpdates(enabled: Boolean) = viewModelScope.launch {
        container.preferences.updateAutoInstallUpdates(enabled)
    }
    fun setShowSourceBadges(enabled: Boolean) = viewModelScope.launch { container.preferences.updateShowSourceBadges(enabled) }
    fun setPreferredAbi(abi: String) = viewModelScope.launch { container.preferences.updatePreferredAbi(abi) }
    fun setVirusTotalApiKey(key: String) = viewModelScope.launch {
        container.preferences.updateVirusTotalApiKey(key)
        showBanner(if (key.isBlank()) "VirusTotal API key cleared" else "VirusTotal API key saved locally")
    }
    fun setLanguageLabel(label: String) = viewModelScope.launch { container.preferences.updateLanguageLabel(label) }
    fun setDeveloperMode(enabled: Boolean) = viewModelScope.launch { container.preferences.updateDeveloperMode(enabled) }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = withContext(Dispatchers.IO) {
                val totalCache = container.networkClient.cacheSizeBytes() +
                    com.example.ui.icons.ZenqImageLoaderFactory.diskCacheSizeBytes(getApplication())
                totalCache to container.downloadEngine.totalDownloadedSizeBytes()
            }
        }
    }

    fun clearHttpCache() {
        viewModelScope.launch(Dispatchers.IO) {
            container.networkClient.clearCache()
            com.example.ui.icons.ZenqImageLoaderFactory.clearCaches(getApplication())
            refreshStorageStats()
            showBanner("Cleared HTTP image & metadata cache")
        }
    }

    fun clearAllDownloads() {
        viewModelScope.launch(Dispatchers.IO) {
            container.downloadEngine.clearDownloadedFiles()
            refreshStorageStats()
            showBanner("Cleared downloaded APK files")
        }
    }

    fun httpCacheSizeBytes(): Long = _storageStats.value.first
    fun downloadsDiskSizeBytes(): Long = _storageStats.value.second

    internal fun CatalogueApp.toStoreAppProjection(): StoreApp {
        backingStoreApp?.let { return it }
        val canonicalCat = OrionCatalogProcessor.canonicalCategory(category.ifBlank { "Utility" })
        return StoreApp(
            id = stableId,
            name = name,
            description = summary.ifBlank { description },
            iconUrl = iconUrl,
            repoUrl = originalProjectUrl.ifBlank { webUrl },
            githubRepo = "",
            gitlabRepo = "",
            gitlabDomain = "",
            codebergRepo = "",
            releaseKeyword = "",
            packageName = packageName,
            category = canonicalCat,
            author = developer.ifBlank { sourceName },
            downloadUrl = directDownloadUrl,
            screenshots = screenshots,
            platform = "Android",
            latestVersion = versionName,
            featured = isFeatured,
            isNew = addedAtMs > 0L,
            sourceOrigin = sourceName.ifBlank { "Genuine" },
            developer = developer,
            license = license,
            officialSite = originalProjectUrl,
            stars = stars,
            downloadCount = downloadCount,
            sizeLabel = if (sizeBytes > 0L) VersionUtils.formatBytes(sizeBytes) else "",
            tags = listOfNotNull(
                "genuine",
                sourceId.takeIf { it.isNotBlank() },
                if (license.isNotBlank()) "open-source" else null,
            ),
            lastUpdatedMs = lastUpdatedMs,
            addedAtMs = addedAtMs,
            changelog = changelog,
            supportedAndroidVersion = apiLevelToAndroidVersion(minSdkVersion),
            supportedArchitectures = supportedAbis,
        )
    }

    private fun apiLevelToAndroidVersion(apiLevel: Int): String = when (apiLevel) {
        in 1..20 -> "Android 4.x+"
        21 -> "Android 5.0+"
        22 -> "Android 5.1+"
        23 -> "Android 6.0+"
        24 -> "Android 7.0+"
        25 -> "Android 7.1+"
        26 -> "Android 8.0+"
        27 -> "Android 8.1+"
        28 -> "Android 9+"
        29 -> "Android 10+"
        30 -> "Android 11+"
        31 -> "Android 12+"
        32 -> "Android 12L+"
        33 -> "Android 13+"
        34 -> "Android 14+"
        35 -> "Android 15+"
        36 -> "Android 16+"
        else -> if (apiLevel > 36) "API $apiLevel+" else ""
    }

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

    companion object {
        private const val AUTO_CHECK_COOLDOWN_MS = 2 * 60 * 60 * 1000L

        fun computeCardActionStatus(
            app: StoreApp,
            installedByPackage: Map<String, InstalledAppInfo>,
            availableUpdates: List<UpdateEntry>,
            downloads: List<DownloadTask>,
            resolvingIds: Set<String>,
            errors: Map<String, String>,
        ): CardActionStatus {
            val matchingTasks = downloads.filter {
                it.appId == app.id || (app.packageName.isNotBlank() && it.packageName == app.packageName)
            }
            val activeTask = matchingTasks.firstOrNull {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
            }
            if (activeTask != null) return CardActionStatus.Downloading(activeTask)

            if (app.id in resolvingIds) return CardActionStatus.Resolving

            val installed = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
            val completedTask = matchingTasks.firstOrNull { task ->
                task.status == DownloadStatus.COMPLETED &&
                    File(task.filePath).exists() &&
                    (installed == null || VersionUtils.isUpdateAvailable(
                        installedVersion = installed.versionName,
                        latestVersion = task.version,
                        installedVersionCode = installed.versionCode.takeIf { it > 0L },
                        latestVersionCode = task.versionCode.takeIf { it > 0L },
                    ))
            }
            if (completedTask != null) return CardActionStatus.InstallReady(completedTask)

            val err = errors[app.id]
            if (!err.isNullOrBlank()) return CardActionStatus.Failed(err)

            val pendingUpdate = availableUpdates.firstOrNull {
                it.app.id == app.id || (app.packageName.isNotBlank() && it.app.packageName == app.packageName)
            }
            if (installed != null && pendingUpdate != null) {
                return CardActionStatus.UpdateAvailable(pendingUpdate.release.version)
            }
            if (installed != null) return CardActionStatus.OpenApp
            return CardActionStatus.DownloadLatest
        }
    }
}
