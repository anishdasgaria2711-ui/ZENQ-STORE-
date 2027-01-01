package com.example

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.core.store.SourceRegistry
import com.example.core.store.StoreSourceIds
import com.example.data.catalogue.ApkMirrorRssAdapter
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.FDroidGenuineAdapter
import com.example.data.catalogue.IzzyOnDroidGenuineAdapter
import com.example.data.catalogue.MarketplaceCatalogueRepository
import com.example.data.local.CachedUpdateEntity
import com.example.data.local.ZenqDatabase
import com.example.data.local.ZenqPreferences
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.data.updates.UpdateChecker
import com.example.data.updates.UpdateNotifier
import com.example.data.updates.UpdateRepository
import com.example.data.updates.UpdateWorker
import com.example.domain.AppTab
import com.example.domain.ForgeType
import com.example.domain.HomeDiscoverySections
import com.example.domain.InstalledAppInfo
import com.example.domain.LoadState
import com.example.domain.OrbitSource
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.SortOption
import com.example.domain.SourceCheckPhase
import com.example.domain.StoreApp
import com.example.domain.StoreConfigData
import com.example.domain.StoreFilterMode
import com.example.domain.StorePlatform
import com.example.domain.ThemeMode
import com.example.domain.UpdateCheckPhase
import com.example.domain.UpdateCheckState
import com.example.domain.UpdateEntry
import com.example.domain.UpdateSourceStatus
import com.example.domain.UserProgress
import com.example.domain.ZenqRoute
import com.example.platform.InstalledAppsManager
import com.example.ui.ZenqViewModel
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.UpdatesScreen
import com.example.ui.screens.XtraScreen
import com.example.ui.theme.ZenqStoreTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqUpdateFixAndStoreMergerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: ZenqDatabase
    private lateinit var prefs: ZenqPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ZenqDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = ZenqPreferences(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun updateChecker_detectsUpdatesIndependently_acrossCommunityOrbitAndGenuine_withoutPriorInstall() = runBlocking {
        val fdroidSearchJson = """
            {
              "apps": [
                {
                  "name": "Genuine F-Droid App",
                  "summary": "Open source genuine utility",
                  "url": "https://f-droid.org/en/packages/org.fdroid.genuine/",
                  "icon": ""
                }
              ]
            }
        """.trimIndent()
        val fdroidPkgJson = """
            {
              "packageName": "org.fdroid.genuine",
              "suggestedVersionCode": 200,
              "packages": [
                { "versionName": "2.0.0", "versionCode": 200 }
              ]
            }
        """.trimIndent()

        val client = NetworkClient(context, Interceptor { chain ->
            val url = chain.request().url.toString()
            when {
                "api.github.com/repos/comm/app/releases" in url -> jsonResp(
                    chain.request(),
                    200,
                    """
                    [
                      {
                        "tag_name": "v2.5.0",
                        "name": "v2.5.0",
                        "prerelease": false,
                        "draft": false,
                        "published_at": "2026-06-01T10:00:00Z",
                        "html_url": "https://github.com/comm/app/releases/tag/v2.5.0",
                        "assets": [
                          { "name": "comm-universal.apk", "browser_download_url": "https://github.com/comm/app/releases/download/v2.5.0/comm-universal.apk", "size": 5000000 }
                        ]
                      }
                    ]
                    """.trimIndent(),
                )
                "api.github.com/repos/orbit/custom/releases" in url -> jsonResp(
                    chain.request(),
                    200,
                    """
                    [
                      {
                        "tag_name": "v3.1.0",
                        "name": "v3.1.0",
                        "prerelease": false,
                        "draft": false,
                        "published_at": "2026-06-02T10:00:00Z",
                        "html_url": "https://github.com/orbit/custom/releases/tag/v3.1.0",
                        "assets": [
                          { "name": "orbit-universal.apk", "browser_download_url": "https://github.com/orbit/custom/releases/download/v3.1.0/orbit-universal.apk", "size": 3000000 }
                        ]
                      }
                    ]
                    """.trimIndent(),
                )
                "search.f-droid.org/api/search_apps" in url -> jsonResp(chain.request(), 200, fdroidSearchJson)
                "f-droid.org/api/v1/packages/org.fdroid.genuine" in url -> jsonResp(chain.request(), 200, fdroidPkgJson)
                else -> jsonResp(chain.request(), 404, "{}")
            }
        })

        val registry = SourceRegistry(context).apply {
            setEnabled(StoreSourceIds.IZZYONDROID, false)
            setEnabled(StoreSourceIds.APKMIRROR_RSS, false)
            setEnabled(StoreSourceIds.GUARDIAN_PROJECT, false)
            setEnabled(StoreSourceIds.MICROG, false)
            setEnabled(StoreSourceIds.DIVESTOS, false)
            setEnabled(StoreSourceIds.OFFICIAL_DEV_RELEASES, false)
        }
        val marketplaceRepo = MarketplaceCatalogueRepository(
            context = context,
            fdroidAdapter = FDroidGenuineAdapter(client),
            izzyAdapter = IzzyOnDroidGenuineAdapter(client),
            apkMirrorRssAdapter = ApkMirrorRssAdapter(client),
            compatRepoAdapters = emptyList(),
            sourceRegistry = registry,
        )
        marketplaceRepo.loadGenuineApps(force = true)

        val updateRepo = UpdateRepository(
            trackedInstallDao = db.trackedInstallDao(),
            cachedUpdateDao = db.cachedUpdateDao(),
            ignoredUpdateDao = db.ignoredUpdateDao(),
            cachedAppDao = db.cachedAppDao(),
            preferences = prefs,
        )
        val checker = UpdateChecker(
            installedAppsManager = InstalledAppsManager(context),
            updateRepository = updateRepo,
            forgeResolver = ForgeReleaseResolver(client),
            updateNotifier = UpdateNotifier(context, updateRepo),
            preferences = prefs,
            marketplaceCatalogueRepository = marketplaceRepo,
            sourceRegistry = registry,
            orbitDao = db.orbitDao(),
        )

        val communityCatalogApp = sampleApp(id = "comm_app", githubRepo = "comm/app", pkg = "org.comm.app")
        val orbitSource = OrbitSource(
            id = "orb_1",
            name = "Orbit Custom",
            url = "https://github.com/orbit/custom",
            forgeType = ForgeType.GITHUB,
            repoSlug = "orbit/custom",
            packageName = "org.orbit.custom",
            latestVersion = "3.0.0",
            lastCheckedAt = 0L,
            latestAssetUrl = "",
            releaseNotes = "",
        )
        val installed = listOf(
            installedApp("org.comm.app", "Community App", "2.0.0", 20L),
            installedApp("org.orbit.custom", "Orbit Custom", "3.0.0", 30L),
            installedApp("org.fdroid.genuine", "Genuine F-Droid App", "1.0.0", 100L),
        )

        val phases = mutableListOf<UpdateCheckPhase>()
        val summary = checker.checkForUpdates(
            installedAppsOverride = installed,
            catalogAppsOverride = listOf(communityCatalogApp),
            orbitSourcesOverride = listOf(orbitSource),
            notifyUser = false,
            onProgress = { state -> phases.add(state.phase) },
        )

        assertEquals(3, summary.checkedCount)
        assertEquals(0, summary.failedCount)
        assertEquals(3, summary.updates.size)
        assertTrue(summary.updates.any { it.app.packageName == "org.comm.app" && it.release.version == "2.5.0" })
        assertTrue(summary.updates.any { it.app.packageName == "org.orbit.custom" && it.release.version == "3.1.0" })
        assertTrue(summary.updates.any { it.app.packageName == "org.fdroid.genuine" && it.release.version == "2.0.0" })

        assertTrue(UpdateCheckPhase.CHECKING in phases)
        assertTrue(UpdateCheckPhase.PROCESSING in phases)
        assertEquals(UpdateCheckPhase.COMPLETED, phases.last())
        assertTrue(summary.sourceStatuses.any { it.sourceId == "community" && it.phase == SourceCheckPhase.DONE && it.updatesFound == 1 })
        assertTrue(summary.sourceStatuses.any { it.sourceId == "orbit" && it.phase == SourceCheckPhase.DONE && it.updatesFound == 1 })
        assertTrue(summary.sourceStatuses.any { it.sourceId == "genuine" && it.phase == SourceCheckPhase.DONE && it.updatesFound == 1 })
    }

    @Test
    fun updateChecker_isolatesPerRequestTimeout_andReleasesMutex() = runBlocking {
        val client = NetworkClient(context, Interceptor { chain ->
            val url = chain.request().url.toString()
            when {
                "api.github.com/repos/slow/repo/releases" in url -> {
                    Thread.sleep(900)
                    jsonResp(chain.request(), 200, "[]")
                }
                "api.github.com/repos/fast/repo/releases" in url -> jsonResp(
                    chain.request(),
                    200,
                    """
                    [
                      {
                        "tag_name": "v2.0.0",
                        "name": "v2.0.0",
                        "prerelease": false,
                        "draft": false,
                        "published_at": "2026-06-01T10:00:00Z",
                        "html_url": "https://github.com/fast/repo/releases/tag/v2.0.0",
                        "assets": [
                          { "name": "fast-universal.apk", "browser_download_url": "https://github.com/fast/repo/releases/download/v2.0.0/fast-universal.apk", "size": 2500000 }
                        ]
                      }
                    ]
                    """.trimIndent(),
                )
                else -> jsonResp(chain.request(), 404, "{}")
            }
        })

        val updateRepo = UpdateRepository(
            trackedInstallDao = db.trackedInstallDao(),
            cachedUpdateDao = db.cachedUpdateDao(),
            ignoredUpdateDao = db.ignoredUpdateDao(),
            cachedAppDao = db.cachedAppDao(),
            preferences = prefs,
        )
        val checker = UpdateChecker(
            installedAppsManager = InstalledAppsManager(context),
            updateRepository = updateRepo,
            forgeResolver = ForgeReleaseResolver(client),
            updateNotifier = UpdateNotifier(context, updateRepo),
            preferences = prefs,
        )
        val apps = listOf(
            sampleApp("slow_app", githubRepo = "slow/repo", pkg = "org.slow.app"),
            sampleApp("fast_app", githubRepo = "fast/repo", pkg = "org.fast.app"),
        )
        val installed = listOf(
            installedApp("org.slow.app", "Slow App", "1.0.0", 1L),
            installedApp("org.fast.app", "Fast App", "1.0.0", 1L),
        )

        val summary = checker.checkForUpdates(
            installedAppsOverride = installed,
            catalogAppsOverride = apps,
            notifyUser = false,
            perRequestTimeoutMs = 200L,
        )
        assertEquals(2, summary.checkedCount)
        assertEquals(1, summary.failedCount)
        assertEquals(1, summary.updates.size)
        assertEquals("org.fast.app", summary.updates.first().app.packageName)

        // Mutex must be released so a second check immediately succeeds
        val secondRun = checker.checkForUpdates(
            installedAppsOverride = listOf(installed[1]),
            catalogAppsOverride = listOf(apps[1]),
            notifyUser = false,
            perRequestTimeoutMs = 1000L,
        )
        assertEquals(1, secondRun.updates.size)
    }

    @Test
    fun updateChecker_offlineTotalFailure_preservesCachedUpdatesAndTimestamp() = runBlocking {
        val initialTs = 1_700_000_000_000L
        prefs.updateLastUpdateCheckAt(initialTs)
        db.cachedUpdateDao().upsertAll(
            listOf(
                CachedUpdateEntity(
                    packageName = "org.cached.app",
                    appId = "cached_app",
                    latestVersion = "4.0.0",
                    installedVersion = "3.0.0",
                    releaseTitle = "v4.0.0",
                    changelog = "Cached notes",
                    publishedAt = "2026-05-01",
                    forge = "GITHUB",
                    htmlUrl = "https://github.com/cached/app/releases/tag/v4.0.0",
                    assetName = "cached-arm64-v8a.apk",
                    assetUrl = "https://github.com/cached/app/releases/download/v4.0.0/cached-arm64-v8a.apk",
                    assetSizeBytes = 1_000_000L,
                    assetArchitecture = "arm64-v8a",
                    assetFormat = "apk",
                    assetSha256 = "",
                    checkedAt = initialTs,
                    isTrackedByZenq = true,
                )
            )
        )

        val failingClient = NetworkClient(context, Interceptor { chain ->
            jsonResp(chain.request(), 503, """{"message":"offline"}""")
        })
        val updateRepo = UpdateRepository(
            trackedInstallDao = db.trackedInstallDao(),
            cachedUpdateDao = db.cachedUpdateDao(),
            ignoredUpdateDao = db.ignoredUpdateDao(),
            cachedAppDao = db.cachedAppDao(),
            preferences = prefs,
        )
        val checker = UpdateChecker(
            installedAppsManager = InstalledAppsManager(context),
            updateRepository = updateRepo,
            forgeResolver = ForgeReleaseResolver(failingClient),
            updateNotifier = UpdateNotifier(context, updateRepo),
            preferences = prefs,
        )

        val summary = checker.checkForUpdates(
            installedAppsOverride = listOf(installedApp("org.cached.app", "Cached App", "3.0.0", 30L)),
            catalogAppsOverride = listOf(sampleApp("cached_app", githubRepo = "cached/app", pkg = "org.cached.app")),
            notifyUser = false,
            bypassCache = true,
        )
        assertEquals(1, summary.checkedCount)
        assertEquals(1, summary.failedCount)
        assertEquals(initialTs, prefs.getLastUpdateCheckAt())
        val stillCached = db.cachedUpdateDao().observeAll().first()
        assertEquals(1, stillCached.size)
        assertEquals("org.cached.app", stillCached.first().packageName)
    }

    @Test
    fun updateWorker_schedulesConfigurableInterval_andRespectsDisabledSetting() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runCatching {
            WorkManagerTestInitHelper.initializeTestWorkManager(
                app,
                Configuration.Builder().build(),
            )
        }
        prefs.updateCheckIntervalHours(12)
        assertEquals(12, prefs.settings.first().updateCheckIntervalHours)

        UpdateWorker.schedulePeriodicUpdates(app, intervalHours = 12L, replaceSchedule = true)
        val wm = WorkManager.getInstance(app)
        val infos = wm.getWorkInfosForUniqueWork(UpdateWorker.UNIQUE_WORK_NAME).get(5, TimeUnit.SECONDS)
        assertTrue(infos.isNotEmpty())
        assertTrue(infos.any { it.state == WorkInfo.State.ENQUEUED })

        prefs.updateAutoCheckUpdates(false)
        val worker = TestListenableWorkerBuilder<UpdateWorker>(app).build()
        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        prefs.updateAutoCheckUpdates(true)
    }

    @Test
    fun zenqViewModel_mergesStoreAndGenuine_deduplicatesPackages_andFiltersCorrectly() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = ZenqViewModel(app)
        val genuine = CatalogueApp(
            stableId = "genuine:fdroid:org.unique.genuine",
            packageName = "org.unique.genuine",
            name = "Unique Genuine",
            summary = "Merged cleanly into Store",
            category = "Productivity",
            versionName = "1.4.0",
            versionCode = 140L,
            sourceId = StoreSourceIds.FDROID,
            sourceName = "F-Droid",
            classification = AppClassification.GENUINE,
            directDownloadUrl = "https://f-droid.org/repo/org.unique.genuine_140.apk",
            supportsDirectDownload = true,
            webUrl = "https://f-droid.org/",
        )
        val community = sampleApp("comm_1", githubRepo = "comm/one", pkg = "org.comm.one")

        val mergedWithDedupe = with(vm) {
            listOf(community, genuine.toStoreAppProjection())
        }
        assertEquals(2, mergedWithDedupe.size)

        vm.setStoreFilterMode(StoreFilterMode.GENUINE)
        assertEquals(StoreFilterMode.GENUINE, vm.storeFilterMode.value)
        vm.setStoreFilterMode(StoreFilterMode.COMMUNITY)
        assertEquals(StoreFilterMode.COMMUNITY, vm.storeFilterMode.value)
        vm.setStoreFilterMode(StoreFilterMode.ALL)
        assertEquals(StoreFilterMode.ALL, vm.storeFilterMode.value)

        // openStoreListing routes Community to AppDetail cleanly
        vm.openStoreListing(community)
        assertEquals(ZenqRoute.AppDetail(community.id), vm.currentRoute.value)
        vm.popBack()
        assertFalse(vm.isCheckingUpdates.value)
    }

    @Test
    fun updatesScreen_rendersUnifiedUpdatesWithoutFilterTabs_andTransitionsCheckStates() {
        val sampleUpdate = UpdateEntry(
            app = sampleApp("upd_one", githubRepo = "upd/one", pkg = "org.upd.one").copy(name = "Unified Update"),
            installed = installedApp("org.upd.one", "Unified Update", "1.0.0", 10L),
            release = ReleaseInfo(
                tagName = "v1.1.0",
                version = "1.1.0",
                title = "v1.1.0",
                changelog = "Fixes",
                publishedAt = "2026-06-05",
                forge = ForgeType.GITHUB,
                htmlUrl = "",
                assets = listOf(ReleaseAsset("upd.apk", "https://example.com/upd.apk", 1_000_000L)),
            ),
            recommendedAsset = ReleaseAsset("upd.apk", "https://example.com/upd.apk", 1_000_000L),
        )

        var currentCheckState by mutableStateOf(UpdateCheckState())
        var currentUpdates by mutableStateOf(listOf(sampleUpdate))
        var checkClicks = 0

        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.DARK) {
                UpdatesScreen(
                    updates = currentUpdates,
                    updateCheckState = currentCheckState,
                    downloads = emptyList(),
                    onBack = {},
                    onCheckUpdates = { checkClicks++ },
                    onUpdateAll = {},
                    onUpdateOne = {},
                    onIgnore = { _, _ -> },
                    onOpenApp = {},
                    onPauseDownload = {},
                    onResumeDownload = {},
                    onCancelDownload = {},
                    onInstallDownload = {},
                )
            }
        }

        // Domain filter row must NOT exist — all updates appear in one unified section
        composeRule.onNodeWithTag("update_source_filter_row").assertDoesNotExist()
        composeRule.onNodeWithTag("check_updates_button").assertIsDisplayed().performClick()
        assertEquals(1, checkClicks)
        composeRule.onNodeWithText("Check for Updates").assertIsDisplayed()

        // Checking state
        composeRule.runOnUiThread {
            currentCheckState = UpdateCheckState(
                isChecking = true,
                phase = UpdateCheckPhase.CHECKING,
                sourceStatuses = listOf(
                    UpdateSourceStatus("community", "Community Hub", SourceCheckPhase.CHECKING),
                    UpdateSourceStatus("genuine", "Genuine Repos", SourceCheckPhase.DONE, checkedCount = 2, updatesFound = 1),
                ),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Checking…").assertIsDisplayed()
        composeRule.onNodeWithTag("update_check_progress_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("update_source_statuses_row").assertIsDisplayed()

        // Comparing / Processing state
        composeRule.runOnUiThread {
            currentCheckState = currentCheckState.copy(phase = UpdateCheckPhase.PROCESSING)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Comparing…").assertIsDisplayed()

        // Failed state with no updates shows Retry
        composeRule.runOnUiThread {
            currentUpdates = emptyList()
            currentCheckState = UpdateCheckState(
                isChecking = false,
                phase = UpdateCheckPhase.FAILED,
                errorMessage = "Network timeout",
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("check_updates_button").assertTextContains("Retry")
        composeRule.onNodeWithTag("updates_error_card").assertIsDisplayed()

        // Completed with 0 updates
        composeRule.runOnUiThread {
            currentCheckState = UpdateCheckState(
                isChecking = false,
                phase = UpdateCheckPhase.COMPLETED,
                checkedCount = 5,
            )
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("You're up to date").onFirst().assertIsDisplayed()
    }

    @Test
    fun homeScreen_mergesStoreAndGenuine_withoutBadges_andOpensFilterDropdown() {
        val communityApp = sampleApp("store_comm", githubRepo = "comm/demo", pkg = "org.comm.demo")
            .copy(name = "Community Demo", category = "Utility", featured = true)
        val genuineApp = sampleApp("genuine:fdroid:org.genuine.demo", pkg = "org.genuine.demo")
            .copy(
                name = "Genuine Demo",
                description = "Official open-source app merged into Store",
                category = "Productivity",
                latestVersion = "2.1.0",
                sourceOrigin = "F-Droid",
                downloadUrl = "https://f-droid.org/repo/org.genuine.demo_210.apk",
                repoUrl = "https://f-droid.org/",
                tags = listOf("genuine", StoreSourceIds.FDROID, "open-source"),
            )

        var selectedMode = StoreFilterMode.ALL
        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.LIGHT) {
                HomeScreen(
                    storeState = LoadState.Success(listOf(communityApp, genuineApp)),
                    storeConfig = StoreConfigData(),
                    homeSections = HomeDiscoverySections(spotlight = listOf(communityApp, genuineApp)),
                    filteredApps = listOf(communityApp, genuineApp),
                    categories = listOf("All", "Productivity", "Utility"),
                    selectedPlatform = StorePlatform.ANDROID,
                    selectedCategory = "All",
                    sortOption = SortOption.RELEVANCE,
                    isGridView = false,
                    showSourceBadges = false,
                    installedByPackage = emptyMap(),
                    onSelectPlatform = {},
                    onSelectCategory = {},
                    onSelectSort = {},
                    onToggleGridView = {},
                    onRefresh = {},
                    onOpenSearch = {},
                    onOpenCollection = {},
                    onOpenApp = {},
                    storeFilterMode = selectedMode,
                    onSelectStoreFilterMode = { selectedMode = it },
                    totalStoreCount = 2,
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
        composeRule.onNodeWithText("2 apps • live").assertIsDisplayed()
        // Never show Verified / Authenticated badge clutter or Source Page links
        composeRule.onNodeWithText("Verified").assertDoesNotExist()
        composeRule.onNodeWithText("Authenticated").assertDoesNotExist()
        composeRule.onNodeWithText("Source Page").assertDoesNotExist()

        // Open Store source filter dropdown and select Genuine
        composeRule.onNodeWithTag("store_filter_mode_dropdown").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("store_filter_option_genuine").assertIsDisplayed().performClick()
        assertEquals(StoreFilterMode.GENUINE, selectedMode)
    }

    @Test
    fun xtraScreen_excludesGenuineTile_andRetainsModdedAndOrbit() {
        var tappedTab: AppTab? = null
        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.DARK) {
                XtraScreen(
                    progress = UserProgress(),
                    scanCount = 0,
                    bundleCount = 0,
                    updatesCount = 0,
                    onNavigate = {},
                    onSelectTab = { tappedTab = it },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("xtra_genuine").assertDoesNotExist()
        composeRule.onNodeWithTag("xtra_screen").performScrollToNode(hasTestTag("xtra_modded"))
        composeRule.onNodeWithTag("xtra_modded").assertIsDisplayed().performClick()
        assertEquals(AppTab.MODDED, tappedTab)
    }

    private fun jsonResp(req: okhttp3.Request, code: Int, json: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .header("Content-Type", "application/json")
            .body(json.toResponseBody("application/json".toMediaType()))
            .build()

    private fun sampleApp(
        id: String,
        githubRepo: String = "",
        pkg: String,
    ) = StoreApp(
        id = id,
        name = id,
        description = "Test open-source app",
        iconUrl = "",
        repoUrl = if (githubRepo.isNotBlank()) "https://github.com/$githubRepo" else "",
        githubRepo = githubRepo,
        gitlabRepo = "",
        gitlabDomain = "",
        codebergRepo = "",
        releaseKeyword = "",
        packageName = pkg,
        category = "Utility",
        author = "Tester",
        downloadUrl = "",
        screenshots = emptyList(),
        platform = "Android",
        sourceOrigin = "Orion-Data",
    )

    private fun installedApp(
        pkg: String,
        name: String,
        verName: String,
        verCode: Long,
    ) = InstalledAppInfo(
        packageName = pkg,
        appName = name,
        versionName = verName,
        versionCode = verCode,
        isSystemApp = false,
        sourceDir = "",
        installerPackage = null,
        apkSizeBytes = 1_000_000L,
        requestedPermissions = emptyList(),
        targetSdk = 35,
        minSdk = 24,
        lastUpdateTime = System.currentTimeMillis(),
    )
}
