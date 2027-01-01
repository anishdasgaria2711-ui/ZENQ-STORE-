package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.catalogue.ApkMirrorRssAdapter
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.CatalogueSortMode
import com.example.data.catalogue.FDroidGenuineAdapter
import com.example.data.catalogue.IzzyOnDroidGenuineAdapter
import com.example.data.catalogue.MarketplaceCatalogueRepository
import com.example.data.catalogue.MarketplaceCatalogueState
import com.example.data.catalogue.ModCollectionFilter
import com.example.data.catalogue.TrendingDiscoveryEngine
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.domain.ForgeType
import com.example.domain.LoadState
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreConfigData
import com.example.domain.StoreFilterMode
import com.example.domain.StorePlatform
import com.example.domain.ThemeMode
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ModdedAppsScreen
import com.example.ui.theme.ZenqStoreTheme
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqDiscoveryAndTrendingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleStoreApp(
        id: String,
        name: String,
        category: String = "Tools",
        stars: Int = 10,
        downloads: Long? = null,
        addedAtMs: Long = 0L,
        lastUpdatedMs: Long = 0L,
        isOpenSource: Boolean = true,
        source: String = "F-Droid",
        packageId: String = "com.sample.$id",
        repoUrl: String = "",
    ) = StoreApp(
        id = id,
        name = name,
        description = "Description for $name",
        category = category,
        iconUrl = "https://example.com/$id.png",
        stars = stars,
        downloadCount = downloads,
        addedAtMs = addedAtMs,
        lastUpdatedMs = lastUpdatedMs,
        isOpenSource = isOpenSource,
        source = source,
        packageName = packageId,
        author = "Author $id",
        license = "GPL-3.0",
        platform = "Android",
        version = "1.0.0",
        repoUrl = repoUrl,
    )

    private fun sampleModdedApp(
        id: String,
        name: String,
        category: String = "Multimedia",
        versionCode: Long = 100L,
        lastUpdatedMs: Long = 1_000_000L,
        stars: Int? = null,
        downloadCount: Long? = null,
        patches: List<String> = emptyList(),
        developer: String = "Community",
        backing: StoreApp? = null,
    ) = CatalogueApp(
        stableId = id,
        packageName = "com.modded.$id",
        name = name,
        summary = "Summary for $name",
        description = "Description for $name",
        versionName = "2.0.0",
        versionCode = versionCode,
        category = category,
        sourceId = "orion",
        sourceName = "Orion-Data",
        classification = AppClassification.MODDED,
        lastUpdatedMs = lastUpdatedMs,
        stars = stars,
        downloadCount = downloadCount,
        patches = patches,
        developer = developer,
        supportsDirectDownload = true,
        backingStoreApp = backing,
    )

    @Test
    fun trendingDiscoveryEngine_buildHomeSections_deduplicationAndMostDownloadedIntegrity() {
        val now = System.currentTimeMillis()
        val apps = listOf(
            sampleStoreApp("app1", "Alpha Productivity", category = "Productivity", stars = 500, downloads = null, addedAtMs = now - 50_000L),
            sampleStoreApp("app2", "Beta Security", category = "Security & Privacy", stars = 200, downloads = 15_000L, lastUpdatedMs = now - 10_000L),
            sampleStoreApp("app3", "Gamma Player", category = "Entertainment", stars = 1200, downloads = 100_000L, addedAtMs = now - 200_000L),
            sampleStoreApp("app4", "Delta Chat", category = "Communication", stars = 80, downloads = null, lastUpdatedMs = now - 5_000L),
            sampleStoreApp("app5", "Epsilon Camera", category = "Photography", stars = 350, downloads = 25_000L, addedAtMs = now - 1_000L),
            sampleStoreApp("app6", "Zeta Utils", category = "Tools & Utilities", stars = 50, downloads = null),
            sampleStoreApp("app7", "Eta Theme", category = "Customization", stars = 40, downloads = null),
            sampleStoreApp("app8", "Theta Lib", category = "Productivity", stars = 30, downloads = null, isOpenSource = true),
        )

        val sections = TrendingDiscoveryEngine.buildHomeSections(apps, StoreConfigData(), StorePlatform.ALL)

        // 1. Trending should contain high scoring / starred apps
        assertFalse("Trending section should not be empty", sections.trendingNow.isEmpty())
        assertTrue("Top trending app should be high scoring", sections.trendingNow.any { it.id == "app3" || it.id == "app1" })

        // 2. Most Downloaded MUST ONLY contain apps with downloadCount > 0 (Never invent downloads!)
        assertFalse("Most downloaded should not be empty when downloads exist", sections.mostDownloaded.isEmpty())
        assertTrue("All apps in mostDownloaded must have downloadCount > 0", sections.mostDownloaded.all { (it.downloadCount ?: 0L) > 0L })
        assertFalse("App with null downloadCount must NOT be in mostDownloaded", sections.mostDownloaded.any { it.id == "app1" })

        // 3. New & Rising & Newly Added
        assertFalse("Newly added should contain recently added apps", sections.newlyAdded.isEmpty())

        // 4. Category shelves
        assertFalse("Productivity shelf should not be empty", sections.productivity.isEmpty())
        assertFalse("Entertainment shelf should not be empty", sections.entertainment.isEmpty())
        assertFalse("Communication shelf should not be empty", sections.communication.isEmpty())
        assertFalse("Photography shelf should not be empty", sections.photography.isEmpty())
        assertFalse("Tools shelf should not be empty", sections.toolsAndUtilities.isEmpty())
        assertFalse("Security shelf should not be empty", sections.securityAndPrivacy.isEmpty())
        assertFalse("Customization shelf should not be empty", sections.customization.isEmpty())
        assertFalse("Open source shelf should not be empty", sections.openSourceDiscoveries.isEmpty())
    }

    @Test
    fun trendingDiscoveryEngine_buildHomeSections_mostDownloadedOmittedWhenNoDownloadStats() {
        val apps = listOf(
            sampleStoreApp("app1", "App One", stars = 100, downloads = null),
            sampleStoreApp("app2", "App Two", stars = 200, downloads = null),
            sampleStoreApp("app3", "App Three", stars = 50, downloads = null),
        )

        val sections = TrendingDiscoveryEngine.buildHomeSections(apps, StoreConfigData(), StorePlatform.ALL)

        // When no apps have download stats, mostDownloaded shelf must remain empty
        assertTrue("Most downloaded shelf must be empty when downloadCount is null or 0", sections.mostDownloaded.isEmpty())
    }

    @Test
    fun trendingDiscoveryEngine_getPopularityLabel_honestLabelsOnly() {
        val now = System.currentTimeMillis()
        val appWithDownloads = sampleStoreApp("d1", "Downloaded App", downloads = 50_000L)
        val appWithStars = sampleStoreApp("s1", "Starred App", stars = 1500)
        val newApp = sampleStoreApp("n1", "New App", addedAtMs = now - 1000L)
        val updatedApp = sampleStoreApp("u1", "Updated App", lastUpdatedMs = now - 1000L)
        val plainApp = sampleStoreApp("p1", "Plain App", stars = 0, downloads = null, addedAtMs = 0L, lastUpdatedMs = 0L)

        val labelDownloads = TrendingDiscoveryEngine.getPopularityLabel(appWithDownloads)
        val labelStars = TrendingDiscoveryEngine.getPopularityLabel(appWithStars)
        val labelNew = TrendingDiscoveryEngine.getPopularityLabel(newApp)
        val labelUpdated = TrendingDiscoveryEngine.getPopularityLabel(updatedApp)
        val labelPlain = TrendingDiscoveryEngine.getPopularityLabel(plainApp)

        assertEquals("Most Downloaded", labelDownloads)
        assertEquals("Popular", labelStars)
        assertEquals("New Discovery", labelNew)
        assertEquals("Recently Updated", labelUpdated)
        assertNull(labelPlain)
    }

    @Test
    fun trendingDiscoveryEngine_buildModdedSections_strictlyNewestReleasesFirstInLatestMods() {
        val now = System.currentTimeMillis()
        val mod1 = sampleModdedApp("m1", "YouTube ReVanced", versionCode = 200L, lastUpdatedMs = now - 50_000L, patches = listOf("ReVanced AdBlock"))
        val mod2 = sampleModdedApp("m2", "Spotify Morphe", versionCode = 300L, lastUpdatedMs = now - 5_000L, patches = listOf("Morphe Dark"))
        val mod3 = sampleModdedApp("m3", "Older Patched App", versionCode = 100L, lastUpdatedMs = now - 500_000L, patches = listOf("Mini Patch"))
        val mod4 = sampleModdedApp("m4", "Community Build", versionCode = 150L, lastUpdatedMs = now - 100_000L)

        val sections = TrendingDiscoveryEngine.buildModdedSections(listOf(mod1, mod2, mod3, mod4))

        assertFalse("Latest mods shelf should not be empty", sections.latestMods.isEmpty())
        // Strictly newest release must be first in latestMods!
        assertEquals("Newest release must be first in latestMods", "m2", sections.latestMods.first().stableId)

        // Verify specific modded shelves
        assertFalse("ReVanced shelf should contain ReVanced apps", sections.revancedPicks.isEmpty())
        assertTrue("ReVanced shelf contains m1", sections.revancedPicks.any { it.stableId == "m1" })

        assertFalse("Morphe shelf should contain Morphe apps", sections.morphePicks.isEmpty())
        assertTrue("Morphe shelf contains m2", sections.morphePicks.any { it.stableId == "m2" })

        // Popular mods must be empty since none of the apps have stars or downloads
        assertTrue("Popular mods shelf must be empty when no stars or downloads", sections.popularMods.isEmpty())
    }

    @Test
    fun marketplaceCatalogueRepository_loadGenuineApps_preservesCacheWhenSourceFails() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Initial fetch: both F-Droid and IzzyOnDroid succeed
        var izzyFails = false
        val client = NetworkClient(
            context,
            extraInterceptor = Interceptor { chain ->
                val url = chain.request().url.toString()
                if (url.contains("gitlab.com") || url.contains("izzysoft")) {
                    if (izzyFails) {
                        return@Interceptor Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("Service Unavailable")
                            .body("{}".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    val json = """
                        {
                          "packages": {
                            "com.izzy.test": {
                              "metadata": {
                                "name": "Izzy Test App",
                                "summary": "Useful test app",
                                "added": 1700000000000,
                                "lastUpdated": 1710000000000
                              },
                              "packages": [{ "versionName": "1.0", "versionCode": 10 }]
                            }
                          }
                        }
                    """.trimIndent()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(json.toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    // F-Droid or other
                    val json = """
                        {
                          "repo": { "timestamp": 1700000000 },
                          "packages": {
                            "org.fdroid.test": {
                              "metadata": {
                                "name": { "en-US": "FDroid Test App" },
                                "summary": { "en-US": "FDroid summary" }
                              },
                              "packages": [{ "versionName": "2.0", "versionCode": 20 }]
                            }
                          }
                        }
                    """.trimIndent()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(json.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            },
        )

        val fdroidAdapter = FDroidGenuineAdapter(client)
        val izzyAdapter = IzzyOnDroidGenuineAdapter(client)
        val apkMirrorRssAdapter = ApkMirrorRssAdapter(client)
        val repo = MarketplaceCatalogueRepository(context, fdroidAdapter, izzyAdapter, apkMirrorRssAdapter)

        // First load
        val firstResult = repo.loadGenuineApps(force = true)
        assertTrue("First result should contain apps", firstResult.apps.isNotEmpty())
        val hasIzzyInitially = firstResult.apps.any { it.stableId.contains("izzy") || it.packageName == "com.izzy.test" }
        assertTrue("Initially contains Izzy app", hasIzzyInitially)

        // Second load: Izzy fails with 503, but cached Izzy apps must be preserved!
        izzyFails = true
        val secondResult = repo.loadGenuineApps(force = true)
        assertTrue("Second load preserves previously cached apps even when Izzy fails", secondResult.apps.isNotEmpty())
        val stillHasIzzy = secondResult.apps.any { it.stableId.contains("izzy") || it.packageName == "com.izzy.test" }
        assertTrue("Preserved Izzy app in cache despite source failure", stillHasIzzy)
    }

    @Test
    fun marketplaceCatalogueRepository_monitorModdedReleases_updatesReleaseInfo() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = NetworkClient(context)
        val fdroidAdapter = FDroidGenuineAdapter(client)
        val izzyAdapter = IzzyOnDroidGenuineAdapter(client)
        val apkMirrorRssAdapter = ApkMirrorRssAdapter(client)
        val repo = MarketplaceCatalogueRepository(context, fdroidAdapter, izzyAdapter, apkMirrorRssAdapter)

        val backingApp = sampleStoreApp(
            id = "youtube-revanced",
            name = "YouTube ReVanced",
            repoUrl = "https://github.com/revanced/revanced-patches",
        )

        val modApp = sampleModdedApp(
            id = "youtube-revanced",
            name = "YouTube ReVanced",
            backing = backingApp,
        )

        // Seed modded state with the app
        repo.refreshModdedFromCommunity(listOf(modApp))

        val fakeResolver = object : ForgeReleaseResolver(client) {
            override suspend fun resolveLatestRelease(app: StoreApp, preferredAbi: String): Result<ReleaseInfo> {
                return Result.success(
                    ReleaseInfo(
                        tagName = "v3.1.0-mod",
                        version = "v3.1.0-mod",
                        title = "Release 3.1.0",
                        changelog = "Added new speed patch and UI polish",
                        publishedAt = "2027-01-01T00:00:00Z",
                        forge = ForgeType.GITHUB,
                        htmlUrl = "https://github.com/revanced/revanced-patches/releases/tag/v3.1.0-mod",
                        assets = listOf(
                            ReleaseAsset(
                                name = "test-mod-universal.apk",
                                downloadUrl = "https://github.com/revanced/revanced-patches/releases/download/v3.1.0-mod/test-mod-universal.apk",
                                sizeBytes = 25_000_000L,
                                architecture = "universal",
                            ),
                        ),
                    ),
                )
            }
        }

        val updated = repo.monitorModdedReleases(fakeResolver, force = true)
        assertTrue("Monitored releases returned apps", updated.isNotEmpty())
        val youtubeMod = updated.firstOrNull { it.stableId == "youtube-revanced" }
        assertNotNull("YouTube mod should exist", youtubeMod)
        assertEquals("Version should be updated from forge release", "3.1.0-mod", youtubeMod?.versionName)
        assertEquals("Changelog should be populated", "Added new speed patch and UI polish", youtubeMod?.changelog)
    }

    @Test
    fun homeScreen_filterChips_popularTrendingNewTriggersCallback() {
        var selectedMode = StoreFilterMode.ALL
        val app1 = sampleStoreApp("app1", "Alpha One", stars = 100)
        val app2 = sampleStoreApp("app2", "Beta Two", stars = 200)
        val apps = listOf(app1, app2)

        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.DARK) {
                HomeScreen(
                    storeState = LoadState.Success(apps),
                    storeConfig = StoreConfigData(),
                    homeSections = HomeDiscoverySections(spotlight = apps),
                    filteredApps = apps,
                    categories = listOf("All", "Tools"),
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

        // Click "Popular" chip
        composeRule.onNodeWithTag("store_filter_chip_popular").assertIsDisplayed().performClick()
        assertEquals("Selecting Popular chip updates storeFilterMode", StoreFilterMode.POPULAR, selectedMode)

        // Click "New" chip
        composeRule.onNodeWithTag("store_filter_chip_new").assertIsDisplayed().performClick()
        assertEquals("Selecting New chip updates storeFilterMode", StoreFilterMode.NEW, selectedMode)

        // Click "Trending" chip
        composeRule.onNodeWithTag("store_filter_chip_trending").assertIsDisplayed().performClick()
        assertEquals("Selecting Trending chip updates storeFilterMode", StoreFilterMode.TRENDING, selectedMode)

        // Verify no Verified or Authenticated badges exist on the screen
        composeRule.onNodeWithText("Verified").assertDoesNotExist()
        composeRule.onNodeWithText("Authenticated").assertDoesNotExist()
    }

    @Test
    fun moddedAppsScreen_filterChips_latestAndReVancedTriggersCallback() {
        var selectedSort = CatalogueSortMode.DISCOVERY
        var selectedCollection = ModCollectionFilter.ALL

        val modApp = sampleModdedApp("m1", "ReVanced YouTube", patches = listOf("ReVanced"))

        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.DARK) {
                ModdedAppsScreen(
                    state = MarketplaceCatalogueState(
                        classification = AppClassification.MODDED,
                        apps = listOf(modApp),
                        sortMode = selectedSort,
                        selectedModCollection = selectedCollection,
                    ),
                    downloads = emptyList(),
                    resolvingIds = emptySet(),
                    downloadErrors = emptyMap(),
                    onRefresh = {},
                    onSearch = {},
                    onSelectCategory = {},
                    onSelectModCollection = { selectedCollection = it },
                    onSelectSort = { selectedSort = it },
                    onToggleDirectOnly = {},
                    onResetFilters = {},
                    onOpenDetail = {},
                    onDownload = {},
                    onInstallTask = {},
                    onOpenExternalUrl = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("modded_apps_screen").assertIsDisplayed()

        // Click "Latest" chip -> triggers sort mode NEWEST
        composeRule.onNodeWithTag("modded_chip_latest").assertIsDisplayed().performClick()
        assertEquals("Latest chip sets sortMode to NEWEST", CatalogueSortMode.NEWEST, selectedSort)

        // Click "ReVanced" chip -> triggers selectedModCollection REVANCED
        composeRule.onNodeWithTag("modded_chip_revanced").assertIsDisplayed().performClick()
        assertEquals("ReVanced chip sets collection to REVANCED", ModCollectionFilter.REVANCED, selectedCollection)

        // Verify no Verified or Authenticated badges exist
        composeRule.onNodeWithText("Verified").assertDoesNotExist()
        composeRule.onNodeWithText("Authenticated").assertDoesNotExist()
    }
}
