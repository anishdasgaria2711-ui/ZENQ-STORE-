package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.CatalogueNormalizer
import com.example.data.catalogue.MajorAppAvailability
import com.example.data.catalogue.MajorAppsVerifier
import com.example.data.catalogue.TrendingDiscoveryEngine
import com.example.data.local.MIGRATION_5_6
import com.example.domain.CatalogueRefreshOutcome
import com.example.domain.CatalogueRefreshStatus
import com.example.domain.CardActionStatus
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.ForgeType
import com.example.domain.InstallState
import com.example.domain.InstalledAppInfo
import com.example.domain.LoadState
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import com.example.domain.StoreConfigData
import com.example.domain.StorePlatform
import com.example.ui.ZenqViewModel
import com.example.ui.components.MorpheEssentialsBundleCard
import com.example.ui.components.MorpheEssentialsDefaults
import com.example.ui.screens.AppDetailScreen
import com.example.ui.screens.CatalogueAppDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.ZenqStoreTheme
import com.example.domain.ThemeMode
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqMarketplaceVerificationAndBundleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext<Application>()

    private fun storeApp(
        id: String,
        name: String,
        pkg: String = "",
        category: String = "Tools & Utilities",
        stars: Int? = null,
        downloads: Long? = null,
        lastUpdatedMs: Long = 0L,
        addedAtMs: Long = 0L,
        author: String = "Dev",
        tags: List<String> = emptyList(),
    ) = StoreApp(
        id = id,
        name = name,
        description = "Genuine test description for $name with enough length to qualify.",
        iconUrl = "",
        repoUrl = "https://github.com/example/$id",
        githubRepo = "example/$id",
        gitlabRepo = "",
        gitlabDomain = "",
        codebergRepo = "",
        releaseKeyword = "",
        packageName = pkg,
        category = category,
        author = author,
        downloadUrl = "",
        screenshots = emptyList(),
        platform = "Android",
        stars = stars,
        downloadCount = downloads,
        lastUpdatedMs = lastUpdatedMs,
        addedAtMs = addedAtMs,
        tags = tags,
    )

    private fun installedApp(
        pkg: String,
        name: String,
        versionName: String,
        versionCode: Long,
    ) = InstalledAppInfo(
        packageName = pkg,
        appName = name,
        versionName = versionName,
        versionCode = versionCode,
        isSystemApp = false,
        sourceDir = "",
        installerPackage = null,
        apkSizeBytes = 1024L,
        requestedPermissions = emptyList(),
        targetSdk = 35,
        minSdk = 24,
        lastUpdateTime = 0L,
    )

    // -------------------------------------------------------------------------
    // 1. Morphe Essentials Bundle (logic + UI)
    // -------------------------------------------------------------------------

    @Test
    fun morpheEssentialsDefaultsResolveAllEightSlotsWithBadges() {
        val apps = listOf(
            storeApp("yt_morphe", "YouTube Morphe", pkg = "app.morphe.android.youtube", category = "Media"),
            storeApp("ytm_morphe", "YT Music Morphe", pkg = "app.morphe.android.apps.youtube.music", category = "Music"),
            storeApp("photos_morphe", "Photos Morphe", pkg = "app.morphe.android.apps.photos", category = "Media"),
            storeApp("reddit_morphe", "Reddit Morphe", pkg = "app.morphe.reddit", category = "Social"),
            storeApp("tiktok_morphe", "TikTok Morphe", pkg = "app.morphe.tiktok", category = "Social"),
            storeApp("ig_morphe", "Instagram Morphe", pkg = "app.morphe.instagram", category = "Social"),
            storeApp("x_piko", "X Piko", pkg = "com.twitter.android", category = "Social"),
            storeApp("microg_re", "Morphe MicroG", pkg = "app.morphe.android.gms", category = "Utility"),
            storeApp("extra_app", "LocalSend", pkg = "org.localsend.localsend_app", category = "Tools & Utilities"),
        )
        val installed = mapOf(
            "app.morphe.android.youtube" to installedApp("app.morphe.android.youtube", "YouTube Morphe", "20.14.43", 100L),
            "app.morphe.android.gms" to installedApp("app.morphe.android.gms", "Morphe MicroG", "8.0.0", 80L),
        )

        val entries = MorpheEssentialsDefaults.resolveEntries(
            allApps = apps,
            installedByPackage = installed,
            customAddedIds = listOf("extra_app"),
        )

        assertEquals(9, entries.size)
        val yt = entries.first { it.displayTitle == "YouTube Morphe" }
        assertTrue(yt.isInstalled)
        assertFalse(yt.isAutoAddedCompanion)

        val microg = entries.first { it.displayTitle == "Morphe MicroG" }
        assertTrue(microg.isInstalled)
        assertTrue(microg.isAutoAddedCompanion)

        val extra = entries.first { it.displayTitle == "LocalSend" }
        assertTrue(extra.isCustomAdded)
        assertFalse(extra.isInstalled)
    }

    @Test
    fun morpheEssentialsCardRendersRecordingLayoutAndActions() {
        val apps = listOf(
            storeApp("yt_morphe", "YouTube Morphe", pkg = "app.morphe.android.youtube", category = "Media"),
            storeApp("microg_re", "Morphe MicroG", pkg = "app.morphe.android.gms", category = "Utility"),
        )
        val installed = mapOf(
            "app.morphe.android.youtube" to installedApp("app.morphe.android.youtube", "YouTube Morphe", "20.14.43", 100L),
        )
        val entries = MorpheEssentialsDefaults.resolveEntries(
            allApps = apps,
            installedByPackage = installed,
            customAddedIds = emptyList(),
        )

        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.LIGHT) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    MorpheEssentialsBundleCard(
                        entries = entries,
                        allApps = apps,
                        onDownloadBundle = {},
                        onOpenApp = {},
                        onAddCustomApp = {},
                        onRemoveCustomApp = {},
                        onResetBundle = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("morphe_essentials_bundle_card").assertIsDisplayed()
        composeRule.onNodeWithText("RECOMMENDED BUNDLE").assertIsDisplayed()
        composeRule.onNodeWithText("Morphe Essentials").assertIsDisplayed()
        composeRule.onNodeWithText("8 apps • Hot").assertIsDisplayed()
        composeRule.onNodeWithTag("morphe_bundle_download_button").assertIsDisplayed()
        composeRule.onNodeWithTag("morphe_bundle_add_button").assertIsDisplayed()
        composeRule.onNodeWithTag("morphe_bundle_reset_button").assertIsDisplayed()
        composeRule.onNodeWithText("YouTube Morphe").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Installed").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Morphe MicroG").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Added").performScrollTo().assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 2. AppDetailScreen & CatalogueAppDetailScreen (No duplicate buttons + Uninstall + InstallState)
    // -------------------------------------------------------------------------

    @Test
    fun appDetailScreenShowsSinglePrimaryButtonAndUninstallWhenInstalled() {
        val app = storeApp(
            id = "vlc",
            name = "VLC Media Player",
            pkg = "org.videolan.vlc",
            category = "Media",
            stars = 15200,
        )
        val release = ReleaseInfo(
            tagName = "v3.6.0",
            version = "3.6.0",
            title = "VLC 3.6.0",
            changelog = "Bug fixes and improvements",
            publishedAt = "2026-12-20T10:00:00Z",
            forge = ForgeType.GITHUB,
            htmlUrl = "https://github.com/videolan/vlc/releases/tag/v3.6.0",
            assets = listOf(
                ReleaseAsset(
                    name = "vlc-arm64.apk",
                    downloadUrl = "https://example.com/vlc-arm64.apk",
                    sizeBytes = 42_000_000L,
                    architecture = "arm64-v8a",
                    packageFormat = "APK",
                    isCompatible = true,
                ),
            ),
        )
        val installed = installedApp("org.videolan.vlc", "VLC Media Player", "3.6.0", 3060000L)

        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.DARK) {
                AppDetailScreen(
                    app = app,
                    installedInfo = installed,
                    isFavorite = false,
                    activeRelease = LoadState.Success(release),
                    lockedVariant = null,
                    downloads = emptyList(),
                    dependencies = emptyList(),
                    resolvingCompanionId = null,
                    onBack = {},
                    onLoadRelease = {},
                    onToggleFavorite = {},
                    onAddToOrbit = {},
                    onDownloadAsset = { _, _ -> },
                    onPauseDownload = {},
                    onResumeDownload = {},
                    onCancelDownload = {},
                    onInstallDownload = {},
                    onInstallCompanion = {},
                    onRecheckDependencies = {},
                    onLockVariant = {},
                    onIgnoreUpdate = { _, _ -> },
                    onLaunchInstalled = {},
                    onScanInstalled = {},
                    onUninstallInstalled = {},
                    installState = InstallState.Idle,
                )
            }
        }

        // Duplicate buttons inside release card and inline download panel MUST be removed
        assertEquals(0, composeRule.onAllNodesWithTag("detail_download_button").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("inline_install_button").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("detail_sticky_action_button").assertIsDisplayed()
        composeRule.onNodeWithText("Open").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_app_info_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_uninstall_button").assertIsDisplayed()
    }

    @Test
    fun catalogueAppDetailScreenShowsWaitingStateAndUninstallWhenInstalled() {
        val catApp = CatalogueApp(
            stableId = "fdroid:org.videolan.vlc",
            packageName = "org.videolan.vlc",
            name = "VLC",
            summary = "Open-source multimedia player",
            versionName = "3.6.0",
            versionCode = 3060000L,
            category = "Media",
            sourceId = "fdroid",
            sourceName = "F-Droid",
            classification = AppClassification.GENUINE,
            directDownloadUrl = "https://f-droid.org/repo/org.videolan.vlc_3060000.apk",
            supportsDirectDownload = true,
        )
        val installed = installedApp("org.videolan.vlc", "VLC", "3.6.0", 3060000L)

        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.DARK) {
                CatalogueAppDetailScreen(
                    app = catApp,
                    downloadTask = null,
                    isResolving = false,
                    errorText = null,
                    onBack = {},
                    onDownload = {},
                    onInstallTask = {},
                    onOpenExternalUrl = {},
                    installedInfo = installed,
                    onLaunchInstalled = {},
                    onUninstallInstalled = {},
                    installState = InstallState.PendingUserAction(
                        packageName = "org.videolan.vlc",
                        appName = "VLC",
                        confirmationId = 1L,
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("catalogue_detail_uninstall_button").assertIsDisplayed()
        composeRule.onNodeWithTag("catalogue_detail_sticky_action_button").assertIsDisplayed()
        composeRule.onNodeWithText("Waiting for Android confirmation…").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 3. HomeScreen Refresh Status Truthfulness
    // -------------------------------------------------------------------------

    @Test
    fun homeScreenShowsRefreshingAndFailedStatusTruthfullyWithoutClearingList() {
        val apps = listOf(storeApp("a1", "Alpha App"), storeApp("a2", "Beta App"))

        composeRule.setContent {
            MaterialTheme {
                HomeScreen(
                    storeState = LoadState.Success(apps, isFromCache = true),
                    storeConfig = StoreConfigData(),
                    homeSections = com.example.domain.HomeDiscoverySections(),
                    filteredApps = apps,
                    categories = listOf("All"),
                    selectedPlatform = StorePlatform.ANDROID,
                    selectedCategory = "All",
                    sortOption = com.example.domain.SortOption.RELEVANCE,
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
                    isRefreshingCatalogue = false,
                    lastCatalogueRefreshAt = System.currentTimeMillis() - 120_000L,
                    catalogueRefreshStatus = CatalogueRefreshStatus(
                        outcome = CatalogueRefreshOutcome.FAILED,
                        lastSuccessfulRefreshAtMs = System.currentTimeMillis() - 120_000L,
                        message = "offline",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("home_refresh_status_text").assertIsDisplayed()
        composeRule.onNodeWithText("Refresh failed — showing saved catalogue (saved 2m ago)").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 4. MajorAppsVerifier (9 Major Apps + Strict Genuine/Modded Separation)
    // -------------------------------------------------------------------------

    @Test
    fun majorAppsVerifierCoversAllNineTargetsAndSeparatesModdedFromGenuine() {
        val genuine = listOf(
            CatalogueApp(
                stableId = "fdroid:org.videolan.vlc",
                packageName = "org.videolan.vlc",
                name = "VLC",
                summary = "Open-source multimedia player",
                versionName = "3.6.0",
                sourceId = "fdroid",
                sourceName = "F-Droid",
                classification = AppClassification.GENUINE,
                directDownloadUrl = "https://f-droid.org/repo/org.videolan.vlc_1.apk",
                supportsDirectDownload = true,
            ),
            CatalogueApp(
                stableId = "fdroid:org.mozilla.firefox",
                packageName = "org.mozilla.firefox",
                name = "Firefox",
                summary = "Mozilla Firefox browser",
                versionName = "134.0",
                sourceId = "fdroid",
                sourceName = "F-Droid",
                classification = AppClassification.GENUINE,
                webUrl = "https://www.mozilla.org/firefox/",
                supportsDirectDownload = false,
            ),
        )
        val modded = listOf(
            CatalogueApp(
                stableId = "mod:yt_morphe",
                packageName = "app.morphe.android.youtube",
                name = "YouTube Morphe",
                summary = "Patched YouTube build",
                sourceId = "orion-mod",
                sourceName = "Orion Modded",
                classification = AppClassification.MODDED,
                supportsDirectDownload = true,
            ),
        )

        val reports = MajorAppsVerifier.verifyAll(
            genuineCatalogue = genuine,
            storeApps = emptyList(),
            moddedCatalogue = modded,
        )

        assertEquals(9, reports.size)
        val names = reports.map { it.target.displayName }.toSet()
        assertTrue(names.containsAll(setOf(
            "YouTube", "YouTube Music", "Netflix", "Spotify",
            "VLC", "Telegram", "Firefox", "WhatsApp", "Google Chrome",
        )))

        val vlc = reports.first { it.target.displayName == "VLC" }
        assertEquals(MajorAppAvailability.DIRECT_DOWNLOAD, vlc.availability)

        val firefox = reports.first { it.target.displayName == "Firefox" }
        assertEquals(MajorAppAvailability.METADATA_HANDOFF, firefox.availability)

        val yt = reports.first { it.target.displayName == "YouTube" }
        assertEquals(MajorAppAvailability.MODDED_ONLY, yt.availability)
        assertNull(yt.matchedGenuineListing)
        assertEquals(1, yt.matchedModdedCount)

        val netflix = reports.first { it.target.displayName == "Netflix" }
        assertEquals(MajorAppAvailability.UNAVAILABLE_DIRECT, netflix.availability)
        assertNull(netflix.matchedGenuineListing)
        assertTrue(netflix.target.officialWebUrl.startsWith("https://"))
    }

    // -------------------------------------------------------------------------
    // 5. CatalogueNormalizer & TrendingDiscoveryEngine
    // -------------------------------------------------------------------------

    @Test
    fun catalogueNormalizerCoversCategoriesMultiCategoryAndPlaceholderVersions() {
        assertEquals("Media", CatalogueNormalizer.normalizeCategory("Video Player"))
        assertEquals("Anime", CatalogueNormalizer.normalizeCategory("Manga & Anime"))
        assertEquals("File Management", CatalogueNormalizer.normalizeCategory("File Manager"))
        assertEquals("Health", CatalogueNormalizer.normalizeCategory("Fitness Tracker"))
        assertEquals("Other", CatalogueNormalizer.normalizeCategory("zxq-unknown-xyz"))

        val multi = CatalogueNormalizer.normalizeCategories(
            raw = "Media, Music",
            fallbackTags = listOf("privacy"),
        )
        assertTrue(multi.containsAll(listOf("Media", "Music", "Privacy")))

        assertTrue(CatalogueNormalizer.isPlaceholderVersion("Latest"))
        assertTrue(CatalogueNormalizer.isPlaceholderVersion("vLatest"))
        assertFalse(CatalogueNormalizer.isPlaceholderVersion("2.4.1"))
    }

    @Test
    fun trendingDiscoveryEngineDistinguishesDownloadsFromGitHubStars() {
        val withDownloads = storeApp("a", "DownApp", downloads = 15_000L, stars = 200)
        val withStarsOnly = storeApp("b", "StarApp", downloads = null, stars = 4_500)
        val withNeither = storeApp("c", "PlainApp", downloads = null, stars = 0)

        assertEquals("15k downloads", TrendingDiscoveryEngine.getPopularityLabel(withDownloads))
        assertEquals("4.5k GitHub stars", TrendingDiscoveryEngine.getPopularityLabel(withStarsOnly))
        assertNull(TrendingDiscoveryEngine.getPopularityLabel(withNeither))
    }

    @Test
    fun trendingDiscoveryEngineAvoidsPreviousDayFeaturedAndDistributesReleases() {
        val now = System.currentTimeMillis()
        val apps = (1..20).map { i ->
            storeApp(
                id = "app_$i",
                name = "Discovery App $i",
                category = listOf("Media", "Music", "Privacy", "Productivity", "Games")[i % 5],
                stars = 100 + i * 25,
                lastUpdatedMs = now - (i * 3_600_000L),
            )
        }
        val day1 = TrendingDiscoveryEngine.buildHomeSections(
            apps = apps,
            platform = StorePlatform.ANDROID,
            config = StoreConfigData(),
            dailySeed = 1001,
            previousFeaturedIds = emptySet(),
        )
        val day2 = TrendingDiscoveryEngine.buildHomeSections(
            apps = apps,
            platform = StorePlatform.ANDROID,
            config = StoreConfigData(),
            dailySeed = 1002,
            previousFeaturedIds = day1.trendingNow.map { it.id }.toSet(),
        )

        assertTrue(day1.trendingNow.isNotEmpty())
        assertTrue(day2.trendingNow.isNotEmpty())
        val overlap = day1.trendingNow.map { it.id }.toSet() intersect day2.trendingNow.map { it.id }.toSet()
        assertTrue("Expected day 2 featured apps to rotate away from day 1", overlap.size < day1.trendingNow.size)
        assertTrue(day1.categoryCounts.isNotEmpty())
        assertTrue(day1.categoryCounts.all { it.second > 0 })
    }

    // -------------------------------------------------------------------------
    // 6. Card Action Status with versionCode (Never Stuck on Install!)
    // -------------------------------------------------------------------------

    @Test
    fun computeCardActionStatusReturnsOpenAppWhenIdenticalVersionInstalled() {
        val tempApk = File.createTempFile("zenq_same_ver", ".apk").apply {
            writeBytes(ByteArray(128) { 7 })
            deleteOnExit()
        }
        val app = storeApp("vlc", "VLC", pkg = "org.videolan.vlc")
        val installed = mapOf(
            "org.videolan.vlc" to installedApp("org.videolan.vlc", "VLC", "3.6.0", 30600L),
        )
        val completedTask = DownloadTask(
            id = "t1",
            appId = "vlc",
            appName = "VLC",
            packageName = "org.videolan.vlc",
            version = "3.6.0",
            versionCode = 30600L,
            url = "https://example.com/vlc.apk",
            fileName = "vlc.apk",
            filePath = tempApk.absolutePath,
            downloadedBytes = 128L,
            totalBytes = 128L,
            speedBytesPerSec = 0L,
            status = DownloadStatus.COMPLETED,
        )

        val status = ZenqViewModel.computeCardActionStatus(
            app = app,
            installedByPackage = installed,
            availableUpdates = emptyList(),
            downloads = listOf(completedTask),
            resolvingIds = emptySet(),
            errors = emptyMap(),
        )
        assertEquals(CardActionStatus.OpenApp, status)
        tempApk.delete()
    }

    // -------------------------------------------------------------------------
    // 7. Room Migration 5 -> 6 Smoke Test
    // -------------------------------------------------------------------------

    @Test
    fun roomMigration5To6AddsVersionCodeColumnWithoutLosingRows() {
        val dbName = "migration_5_6_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS download_records (
                                id TEXT PRIMARY KEY NOT NULL,
                                appId TEXT NOT NULL,
                                appName TEXT NOT NULL,
                                packageName TEXT NOT NULL,
                                version TEXT NOT NULL,
                                url TEXT NOT NULL,
                                fileName TEXT NOT NULL,
                                filePath TEXT NOT NULL,
                                downloadedBytes INTEGER NOT NULL,
                                totalBytes INTEGER NOT NULL,
                                status TEXT NOT NULL,
                                errorMessage TEXT,
                                sha256 TEXT NOT NULL,
                                iconUrl TEXT NOT NULL,
                                createdAt INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            "INSERT INTO download_records VALUES ('d1','app1','App One','com.example.one','1.0','https://x/a.apk','a.apk','/tmp/a.apk',100,100,'COMPLETED',NULL,'','',1234)"
                        )
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }).build()
        )
        val db = helper.writableDatabase
        MIGRATION_5_6.migrate(db)
        val cursor = db.query("SELECT id, versionCode FROM download_records WHERE id = 'd1'")
        assertTrue(cursor.moveToFirst())
        assertEquals("d1", cursor.getString(0))
        assertEquals(0L, cursor.getLong(1))
        cursor.close()
        helper.close()
        context.deleteDatabase(dbName)
    }
}
