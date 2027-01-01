package com.example.data

import android.content.Context
import com.example.core.store.StoreId
import com.example.data.ai.ZenqAiRepository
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

    val fdroidAdapter: com.example.data.catalogue.FDroidGenuineAdapter by lazy {
        com.example.data.catalogue.FDroidGenuineAdapter(networkClient = networkClient)
    }
    val izzyOnDroidAdapter: com.example.data.catalogue.IzzyOnDroidGenuineAdapter by lazy {
        com.example.data.catalogue.IzzyOnDroidGenuineAdapter(networkClient = networkClient)
    }
    val apkMirrorRssAdapter: com.example.data.catalogue.ApkMirrorRssAdapter by lazy {
        com.example.data.catalogue.ApkMirrorRssAdapter(networkClient = networkClient)
    }
    val marketplaceCatalogueRepository: com.example.data.catalogue.MarketplaceCatalogueRepository by lazy {
        com.example.data.catalogue.MarketplaceCatalogueRepository(
            context = appContext,
            fdroidAdapter = fdroidAdapter,
            izzyAdapter = izzyOnDroidAdapter,
            apkMirrorRssAdapter = apkMirrorRssAdapter,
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
            ),
        )
    }

    // Update Manager #1: Community Hub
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
                        description = "Official developer sites and transparent web-handoff links for APKMirror, APKPure, and Uptodown.",
                        isEnabled = true,
                        updatedAt = now,
                    ),
                )
                val allDescriptors = CommunityHubDescriptors.ALL + MarketplaceDescriptors.ALL
                val sources = allDescriptors.map { d ->
                    SourceEntity(
                        sourceId = d.id,
                        storeId = d.storeId.name,
                        name = d.name,
                        baseUrl = d.baseUrl,
                        capabilitiesCsv = d.capabilities.joinToString(",") { it.name },
                        isOfficialApi = d.isOfficialApi,
                        isEnabled = true,
                        updatedAt = now,
                    )
                }
                database.storeRegistryDao().seedRegistry(stores, sources)
            }
        }
    }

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
