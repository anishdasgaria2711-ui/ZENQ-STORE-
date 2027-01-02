package com.example.data

import android.content.Context
import com.example.core.store.ConnectorCapability
import com.example.core.store.RegisteredSourceEntry
import com.example.core.store.SourceCategory
import com.example.core.store.SourceRegistry
import com.example.core.store.SourceStatus
import com.example.core.store.SourceTrustLevel
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.data.ai.ZenqAiRepository
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.ApkMirrorRssAdapter
import com.example.data.catalogue.FDroidCompatRepoAdapter
import com.example.data.catalogue.FDroidGenuineAdapter
import com.example.data.catalogue.IzzyOnDroidGenuineAdapter
import com.example.data.catalogue.MarketplaceCatalogueRepository
import com.example.data.catalogue.OfficialDeveloperReleaseAdapter
import com.example.data.community.CodebergCommunitySearchConnector
import com.example.data.community.CommunityHubDescriptors
import com.example.data.community.GitHubCommunitySearchConnector
import com.example.data.community.OrbitCustomCommunityConnector
import com.example.data.community.OrionDataCommunityConnector
import com.example.data.community.SourceHealthTracker
import com.example.data.download.DownloadEngine
import com.example.data.local.SourceEntity
import com.example.data.local.StoreEntity
import com.example.data.local.ZenqDatabase
import com.example.data.local.ZenqPreferences
import com.example.data.marketplace.ApkMirrorConnector
import com.example.data.marketplace.ApkPureConnector
import com.example.data.marketplace.MarketplaceDescriptors
import com.example.data.marketplace.OfficialDeveloperWebsiteConnector
import com.example.data.marketplace.UptodownConnector
import com.example.data.network.CatalogueRepository
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.data.search.UnifiedSearchEngine
import com.example.data.selfupdate.StoreUpdateNotifier
import com.example.data.selfupdate.StoreUpdateRepository
import com.example.data.updates.MarketplaceUpdateManager
import com.example.data.updates.UpdateChecker
import com.example.data.updates.UpdateNotifier
import com.example.data.updates.UpdateRepository
import com.example.domain.DownloadTask
import com.example.domain.OrbitSource
import com.example.domain.StoreApp
import com.example.platform.AppInstaller
import com.example.platform.InstalledAppsManager
import com.example.platform.PrivilegedToolsDetector
import com.example.platform.SentinelScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: ZenqDatabase by lazy { ZenqDatabase.getInstance(appContext) }
    val preferences: ZenqPreferences by lazy { ZenqPreferences(appContext) }
    val networkClient: NetworkClient by lazy { NetworkClient(appContext) }
    val catalogueRepository: CatalogueRepository by lazy {
        CatalogueRepository(networkClient, database.cachedAppDao())
    }
    val forgeResolver: ForgeReleaseResolver by lazy { ForgeReleaseResolver(networkClient) }
    val appInstaller: AppInstaller by lazy { AppInstaller(appContext) }
    val installedAppsManager: InstalledAppsManager by lazy { InstalledAppsManager(appContext) }
    val privilegedToolsDetector: PrivilegedToolsDetector by lazy { PrivilegedToolsDetector(appContext) }
    val sentinelScanner: SentinelScanner by lazy {
        SentinelScanner(appContext, networkClient, database.scanResultDao())
    }
    val aiRepository: ZenqAiRepository by lazy { ZenqAiRepository() }

    val sourceHealthTracker: SourceHealthTracker by lazy {
        SourceHealthTracker(database.sourceHealthDao())
    }

    val sourceRegistry: SourceRegistry by lazy {
        SourceRegistry(appContext).apply {
            registerAll(buildInitialRegistryEntries())
        }
    }

    @Volatile
    private var cachedAppsSnapshotProvider: () -> List<StoreApp> = { emptyList() }

    @Volatile
    private var orbitSourcesSnapshotProvider: () -> List<OrbitSource> = { emptyList() }

    fun bindCatalogueProviders(
        appsProvider: () -> List<StoreApp>,
        orbitProvider: () -> List<OrbitSource>,
    ) {
        cachedAppsSnapshotProvider = appsProvider
        orbitSourcesSnapshotProvider = orbitProvider
    }

    val orionDataConnector: OrionDataCommunityConnector by lazy {
        OrionDataCommunityConnector(
            cachedAppsProvider = { cachedAppsSnapshotProvider() },
            forgeResolver = forgeResolver,
        )
    }

    val gitHubCommunityConnector: GitHubCommunitySearchConnector by lazy {
        GitHubCommunitySearchConnector(
            networkClient = networkClient,
            forgeResolver = forgeResolver,
            healthTracker = sourceHealthTracker,
        )
    }

    val codebergCommunityConnector: CodebergCommunitySearchConnector by lazy {
        CodebergCommunitySearchConnector(
            networkClient = networkClient,
            forgeResolver = forgeResolver,
            healthTracker = sourceHealthTracker,
        )
    }

    val orbitCustomConnector: OrbitCustomCommunityConnector by lazy {
        OrbitCustomCommunityConnector(
            orbitSourcesProvider = { orbitSourcesSnapshotProvider() },
            forgeResolver = forgeResolver,
        )
    }

    val fdroidAdapter: FDroidGenuineAdapter by lazy {
        FDroidGenuineAdapter(networkClient = networkClient)
    }
    val izzyOnDroidAdapter: IzzyOnDroidGenuineAdapter by lazy {
        IzzyOnDroidGenuineAdapter(networkClient = networkClient)
    }
    val guardianProjectAdapter: FDroidCompatRepoAdapter by lazy {
        FDroidCompatRepoAdapter.guardianProject(networkClient)
    }
    val microGAdapter: FDroidCompatRepoAdapter by lazy {
        FDroidCompatRepoAdapter.microG(networkClient)
    }
    val divestOsAdapter: FDroidCompatRepoAdapter by lazy {
        FDroidCompatRepoAdapter.divestOs(networkClient)
    }
    val compatRepoAdapters: List<FDroidCompatRepoAdapter> by lazy {
        listOf(guardianProjectAdapter, microGAdapter, divestOsAdapter)
    }
    val officialDeveloperReleaseAdapter: OfficialDeveloperReleaseAdapter by lazy {
        OfficialDeveloperReleaseAdapter(forgeResolver = forgeResolver)
    }
    val apkMirrorRssAdapter: ApkMirrorRssAdapter by lazy {
        ApkMirrorRssAdapter(networkClient = networkClient)
    }
    val marketplaceCatalogueRepository: MarketplaceCatalogueRepository by lazy {
        MarketplaceCatalogueRepository(
            context = appContext,
            fdroidAdapter = fdroidAdapter,
            izzyAdapter = izzyOnDroidAdapter,
            apkMirrorRssAdapter = apkMirrorRssAdapter,
            sourceRegistry = sourceRegistry,
            compatRepoAdapters = compatRepoAdapters,
            officialDevAdapter = officialDeveloperReleaseAdapter,
            izzyPageSize = 500,
        )
    }

    val apkMirrorConnector: ApkMirrorConnector by lazy { ApkMirrorConnector() }
    val apkPureConnector: ApkPureConnector by lazy { ApkPureConnector() }
    val uptodownConnector: UptodownConnector by lazy { UptodownConnector() }
    val officialDeveloperConnector: OfficialDeveloperWebsiteConnector by lazy {
        OfficialDeveloperWebsiteConnector(cachedAppsProvider = { cachedAppsSnapshotProvider() })
    }

    val unifiedSearchEngine: UnifiedSearchEngine by lazy {
        UnifiedSearchEngine(
            communityRemoteConnectors = listOf(
                orbitCustomConnector,
                gitHubCommunityConnector,
                codebergCommunityConnector,
            ),
            marketplaceConnectors = listOf(
                officialDeveloperConnector,
            ),
            genuineRemoteConnectors = listOf(
                fdroidAdapter,
                izzyOnDroidAdapter,
                guardianProjectAdapter,
                microGAdapter,
                divestOsAdapter,
                officialDeveloperReleaseAdapter,
            ),
            isSourceEnabled = { sourceRegistry.isEnabled(it) },
        )
    }

    // Update Manager #1: Community Hub & Genuine Repositories
    val updateRepository: UpdateRepository by lazy {
        UpdateRepository(
            trackedInstallDao = database.trackedInstallDao(),
            cachedUpdateDao = database.cachedUpdateDao(),
            ignoredUpdateDao = database.ignoredUpdateDao(),
            cachedAppDao = database.cachedAppDao(),
            preferences = preferences,
        )
    }

    val updateNotifier: UpdateNotifier by lazy {
        UpdateNotifier(appContext, updateRepository)
    }

    val updateChecker: UpdateChecker by lazy {
        UpdateChecker(
            installedAppsManager = installedAppsManager,
            updateRepository = updateRepository,
            forgeResolver = forgeResolver,
            updateNotifier = updateNotifier,
            preferences = preferences,
            marketplaceCatalogueRepository = marketplaceCatalogueRepository,
            sourceRegistry = sourceRegistry,
            orbitDao = database.orbitDao(),
        )
    }

    // Update Manager #2: App Marketplace (manual/official links only; zero fabricated APIs)
    val marketplaceUpdateManager: MarketplaceUpdateManager by lazy {
        MarketplaceUpdateManager(updateRecordDao = database.updateRecordDao())
    }

    // Update Manager #3: ZENQ STORE Self-Update
    val storeUpdateNotifier: StoreUpdateNotifier by lazy {
        StoreUpdateNotifier(appContext)
    }

    val storeUpdateRepository: StoreUpdateRepository by lazy {
        StoreUpdateRepository(
            context = appContext,
            networkClient = networkClient,
            preferences = preferences,
            notifier = storeUpdateNotifier,
            appInstaller = appInstaller,
        )
    }

    @Volatile
    var onDownloadCompleteCallback: (suspend (DownloadTask) -> Unit)? = null

    val downloadEngine: DownloadEngine by lazy {
        DownloadEngine(
            context = appContext,
            networkClient = networkClient,
            downloadDao = database.downloadDao(),
            onDownloadCompleted = { task -> onDownloadCompleteCallback?.invoke(task) },
            downloadProvenanceDao = database.downloadProvenanceDao(),
        )
    }

    init {
        containerScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val stores = listOf(
                    StoreEntity(
                        storeId = StoreId.COMMUNITY_HUB.name,
                        displayName = StoreId.COMMUNITY_HUB.displayName,
                        description = "Open-source apps, community projects, and configurable repositories from Orion-Data, GitHub, GitLab, Codeberg, and Orbit.",
                        isEnabled = true,
                        updatedAt = now,
                    ),
                    StoreEntity(
                        storeId = StoreId.APP_MARKETPLACE.name,
                        displayName = StoreId.APP_MARKETPLACE.displayName,
                        description = "Verified FOSS & official developer repositories plus transparent external handoff links.",
                        isEnabled = true,
                        updatedAt = now,
                    ),
                )
                val allDescriptors = CommunityHubDescriptors.ALL +
                    MarketplaceDescriptors.ALL +
                    listOf(
                        fdroidAdapter.descriptor,
                        izzyOnDroidAdapter.descriptor,
                        guardianProjectAdapter.descriptor,
                        microGAdapter.descriptor,
                        divestOsAdapter.descriptor,
                        officialDeveloperReleaseAdapter.descriptor,
                    )
                val sources = allDescriptors.distinctBy { it.id }.map { d ->
                    SourceEntity(
                        sourceId = d.id,
                        storeId = d.storeId.name,
                        name = d.name,
                        baseUrl = d.baseUrl,
                        capabilitiesCsv = d.capabilities.joinToString(",") { it.name },
                        isOfficialApi = d.isOfficialApi,
                        isEnabled = sourceRegistry.isEnabled(d.id),
                        updatedAt = now,
                    )
                }
                database.storeRegistryDao().seedRegistry(stores, sources)
            }
        }
    }

    private fun buildInitialRegistryEntries(): List<RegisteredSourceEntry> = listOf(
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.FDROID,
            displayName = "F-Droid",
            description = "Official free & open-source Android repository with reproducible/official builds and SHA-256 checksums.",
            baseUrl = "https://f-droid.org/",
            category = SourceCategory.OPEN_SOURCE_REPO,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = fdroidAdapter.descriptor.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.IZZYONDROID,
            displayName = "IzzyOnDroid",
            description = "Trusted F-Droid repository hosting upstream developer-signed APKs with index-v2 & SHA-256 verification.",
            baseUrl = "https://apt.izzysoft.de/fdroid/",
            category = SourceCategory.OPEN_SOURCE_REPO,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = izzyOnDroidAdapter.descriptor.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.GUARDIAN_PROJECT,
            displayName = "Guardian Project",
            description = "Official Guardian Project F-Droid repository for privacy & security apps (Orbot, ObscuraCam, ProofMode).",
            baseUrl = "https://guardianproject.info/fdroid/",
            category = SourceCategory.OPEN_SOURCE_REPO,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = guardianProjectAdapter.descriptor.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.MICROG,
            displayName = "microG Official",
            description = "Official microG Services Core & GmsCore open-source F-Droid repository.",
            baseUrl = "https://microg.org/fdroid/",
            category = SourceCategory.OPEN_SOURCE_REPO,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = microGAdapter.descriptor.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.DIVESTOS,
            displayName = "DivestOS Official",
            description = "Official DivestOS hardened security & FOSS Android repository (Mulch, Hypatia, Extirpater).",
            baseUrl = "https://divestos.org/fdroid/official/",
            category = SourceCategory.OPEN_SOURCE_REPO,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = divestOsAdapter.descriptor.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.OFFICIAL_DEV_RELEASES,
            displayName = "Official Developer Releases",
            description = "Unmodified APK releases resolved directly from official upstream GitHub and Codeberg developer repositories.",
            baseUrl = "https://github.com/",
            category = SourceCategory.OFFICIAL_DEVELOPER,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = officialDeveloperReleaseAdapter.descriptor.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.APKMIRROR_RSS,
            displayName = "APKMirror RSS",
            description = "Official APKMirror recent releases RSS feed. Metadata-only; opens APKMirror in your browser.",
            baseUrl = "https://www.apkmirror.com/",
            category = SourceCategory.THIRD_PARTY_METADATA,
            trustLevel = SourceTrustLevel.EXTERNAL_METADATA_ONLY,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = setOf(
                ConnectorCapability.CATALOGUE_SYNC,
                ConnectorCapability.RELEASE_METADATA,
                ConnectorCapability.EXTERNAL_PAGE_HANDOFF,
            ),
            availabilityStatus = SourceStatus.WEB_HANDOFF,
            limitations = "No official public search or direct APK API; browser handoff only.",
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.ORION_DATA,
            displayName = "Orion-Data",
            description = "Curated community & open-source catalogue powering Discovery and Community Hub.",
            baseUrl = "https://github.com/RookieEnough/Orion-Data",
            category = SourceCategory.COMMUNITY_MOD,
            trustLevel = SourceTrustLevel.MODERATE_COMMUNITY,
            supportedClassifications = setOf(AppClassification.UNKNOWN, AppClassification.MODDED),
            capabilities = CommunityHubDescriptors.ORION_DATA.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
            canToggleEnabled = false,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.REVANCED_MORPHE,
            displayName = "ReVanced / Morphe (Modded)",
            description = "Explicitly tagged community-patched and modded builds with transparent patch attribution.",
            baseUrl = "https://revanced.app/",
            category = SourceCategory.COMMUNITY_MOD,
            trustLevel = SourceTrustLevel.MODERATE_COMMUNITY,
            supportedClassifications = setOf(AppClassification.MODDED),
            capabilities = setOf(
                ConnectorCapability.CATALOGUE_SYNC,
                ConnectorCapability.DIRECT_DOWNLOAD,
                ConnectorCapability.RELEASE_METADATA,
                ConnectorCapability.UPDATE_CHECK,
            ),
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.GITHUB,
            displayName = "GitHub Repositories",
            description = "Live GitHub release & repository discovery for direct open-source and community APK assets.",
            baseUrl = "https://api.github.com/",
            category = SourceCategory.OFFICIAL_DEVELOPER,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.UNKNOWN),
            capabilities = CommunityHubDescriptors.GITHUB.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.CODEBERG,
            displayName = "Codeberg Repositories",
            description = "Live Codeberg FOSS forge discovery and release asset resolver.",
            baseUrl = "https://codeberg.org/",
            category = SourceCategory.OFFICIAL_DEVELOPER,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.UNKNOWN),
            capabilities = CommunityHubDescriptors.CODEBERG.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.ORBIT_CUSTOM,
            displayName = "Orbit Custom Repos",
            description = "User-added GitHub, GitLab, Codeberg, and direct APK sources tracked inside ZENQ STORE.",
            baseUrl = "",
            category = SourceCategory.OFFICIAL_DEVELOPER,
            trustLevel = SourceTrustLevel.MODERATE_COMMUNITY,
            supportedClassifications = setOf(AppClassification.UNKNOWN),
            capabilities = CommunityHubDescriptors.ORBIT_CUSTOM.capabilities,
            availabilityStatus = SourceStatus.AVAILABLE,
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.APKPURE,
            displayName = "APKPure",
            description = "Third-party Android portal without an authorized public API.",
            baseUrl = "https://apkpure.com/",
            category = SourceCategory.RESTRICTED_PORTAL,
            trustLevel = SourceTrustLevel.UNSUPPORTED,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = setOf(ConnectorCapability.EXTERNAL_PAGE_HANDOFF),
            availabilityStatus = SourceStatus.UNSUPPORTED,
            canToggleEnabled = false,
            isEnabled = false,
            limitations = "Direct access blocked (HTTP 403 / Cloudflare). Secondary web link handoff only.",
        ),
        RegisteredSourceEntry(
            sourceId = StoreSourceIds.UPTODOWN,
            displayName = "Uptodown",
            description = "Third-party Android portal without an authorized public API.",
            baseUrl = "https://en.uptodown.com/android",
            category = SourceCategory.RESTRICTED_PORTAL,
            trustLevel = SourceTrustLevel.UNSUPPORTED,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = setOf(ConnectorCapability.EXTERNAL_PAGE_HANDOFF),
            availabilityStatus = SourceStatus.UNSUPPORTED,
            canToggleEnabled = false,
            isEnabled = false,
            limitations = "Search endpoint unavailable (HTTP 410). Secondary web link handoff only.",
        ),
    )

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun getInstance(context: Context): AppContainer {
            return instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
        }
    }
}
