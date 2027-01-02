package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.AppContainer
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.AppClassificationPolicy
import com.example.data.catalogue.CatalogueApp
import com.example.data.local.CachedAppEntity
import com.example.data.local.MIGRATION_4_5
import com.example.data.local.MIGRATION_5_6
import com.example.data.local.ZenqDatabase
import com.example.data.selfupdate.StoreUpdateWorker
import com.example.data.updates.UpdateWorker
import com.example.domain.AppTab
import com.example.domain.ZenqRoute
import com.example.ui.ZenqViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqStartupCrashReproTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun ensureTestWorkManager(app: Application) {
        try {
            WorkManagerTestInitHelper.initializeTestWorkManager(
                app,
                Configuration.Builder().build(),
            )
        } catch (_: Exception) {
        }
    }

    @Test
    fun workManagerGuards_doNotThrowEvenIfWorkManagerUnavailableOrUninitialized() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Must never crash startup even before WorkManager initialization completes
        UpdateWorker.schedulePeriodicUpdates(app)
        UpdateWorker.cancelPeriodicUpdates(app)
        StoreUpdateWorker.schedulePeriodicChecks(app)
        StoreUpdateWorker.cancelPeriodicChecks(app)
    }

    @Test
    fun roomUpgradeFromVersion4To5_validatesFullSchemaAndPreservesAllUserData() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "zenq_full_v4_to_v5_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v4Helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `cached_apps` (
                                `id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL,
                                `iconUrl` TEXT NOT NULL, `repoUrl` TEXT NOT NULL, `githubRepo` TEXT NOT NULL,
                                `gitlabRepo` TEXT NOT NULL, `gitlabDomain` TEXT NOT NULL, `codebergRepo` TEXT NOT NULL,
                                `releaseKeyword` TEXT NOT NULL, `packageName` TEXT NOT NULL, `category` TEXT NOT NULL,
                                `author` TEXT NOT NULL, `downloadUrl` TEXT NOT NULL, `screenshotsJoined` TEXT NOT NULL,
                                `platform` TEXT NOT NULL, `isShizuku` INTEGER NOT NULL, `latestVersion` TEXT NOT NULL,
                                `featured` INTEGER NOT NULL, `isNew` INTEGER NOT NULL, `sourceOrigin` TEXT NOT NULL,
                                `requiresMicroG` INTEGER NOT NULL, `dependencyHintsJoined` TEXT NOT NULL,
                                `developer` TEXT NOT NULL, `license` TEXT NOT NULL, `officialSite` TEXT NOT NULL,
                                `telegram` TEXT NOT NULL, `patchesJoined` TEXT NOT NULL, `stars` INTEGER,
                                `downloadCount` INTEGER, `sizeLabel` TEXT NOT NULL, `isNonFree` INTEGER NOT NULL,
                                `tagsJoined` TEXT NOT NULL, `aliasesJoined` TEXT NOT NULL, `cachedAt` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`appId` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`appId`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ignored_updates` (`packageName` TEXT NOT NULL, `ignoredVersion` TEXT NOT NULL, `ignoredAt` INTEGER NOT NULL, PRIMARY KEY(`packageName`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `orbit_sources` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `url` TEXT NOT NULL, `forgeType` TEXT NOT NULL, `repoSlug` TEXT NOT NULL, `packageName` TEXT NOT NULL, `latestVersion` TEXT NOT NULL, `lastCheckedAt` INTEGER NOT NULL, `latestAssetUrl` TEXT NOT NULL, `releaseNotes` TEXT NOT NULL, `checkError` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `download_records` (`id` TEXT NOT NULL, `appId` TEXT NOT NULL, `appName` TEXT NOT NULL, `packageName` TEXT NOT NULL, `version` TEXT NOT NULL, `url` TEXT NOT NULL, `fileName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `status` TEXT NOT NULL, `downloadedBytes` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL, `sha256` TEXT NOT NULL, `expectedSha256` TEXT NOT NULL, `errorMessage` TEXT, `iconUrl` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `tracked_installs` (`packageName` TEXT NOT NULL, `storeAppId` TEXT NOT NULL, `appName` TEXT NOT NULL, `repoUrl` TEXT NOT NULL, `upstreamId` TEXT NOT NULL, `releaseSource` TEXT NOT NULL, `releaseKeyword` TEXT NOT NULL, `installedVersionName` TEXT NOT NULL, `installedVersionCode` INTEGER NOT NULL, `selectedArchitecture` TEXT NOT NULL, `lastSuccessfulCheckAt` INTEGER NOT NULL, `lastCheckedVersion` TEXT NOT NULL, `lastNotifiedVersion` TEXT NOT NULL, `installedThroughZenq` INTEGER NOT NULL, `lastError` TEXT, PRIMARY KEY(`packageName`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `cached_updates` (`packageName` TEXT NOT NULL, `appId` TEXT NOT NULL, `latestVersion` TEXT NOT NULL, `installedVersion` TEXT NOT NULL, `releaseTitle` TEXT NOT NULL, `changelog` TEXT NOT NULL, `publishedAt` TEXT NOT NULL, `forge` TEXT NOT NULL, `htmlUrl` TEXT NOT NULL, `assetName` TEXT NOT NULL, `assetUrl` TEXT NOT NULL, `assetSizeBytes` INTEGER NOT NULL, `assetArchitecture` TEXT NOT NULL, `assetFormat` TEXT NOT NULL, `assetSha256` TEXT NOT NULL, `checkedAt` INTEGER NOT NULL, `isTrackedByZenq` INTEGER NOT NULL, PRIMARY KEY(`packageName`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `scan_results` (`id` TEXT NOT NULL, `targetName` TEXT NOT NULL, `packageName` TEXT NOT NULL, `version` TEXT NOT NULL, `filePath` TEXT NOT NULL, `sha256` TEXT NOT NULL, `sha1` TEXT NOT NULL, `certSha256` TEXT NOT NULL, `certSubject` TEXT NOT NULL, `verdict` TEXT NOT NULL, `riskScore` INTEGER NOT NULL, `permissionCount` INTEGER NOT NULL, `suspiciousPermissionsJoined` TEXT NOT NULL, `findingsJson` TEXT NOT NULL, `virusTotalSummary` TEXT, `scannedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `local_bundles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `appIdsJoined` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `user_progress` (`id` INTEGER NOT NULL, `displayName` TEXT NOT NULL, `xp` INTEGER NOT NULL, `appsViewed` INTEGER NOT NULL, `downloadsCompleted` INTEGER NOT NULL, `scansCompleted` INTEGER NOT NULL, `orbitCount` INTEGER NOT NULL, `dinoHighScore` INTEGER NOT NULL, `bundlesCreated` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("INSERT INTO favorites VALUES ('org.example.v4fav', 42)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        v4Helper.writableDatabase.close()
        v4Helper.close()

        val upgraded = Room.databaseBuilder(context, ZenqDatabase::class.java, dbName)
            .addMigrations(MIGRATION_4_5, MIGRATION_5_6)
            .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3)
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()
        try {
            val favs = upgraded.favoriteDao().observeIds().first()
            assertEquals(listOf("org.example.v4fav"), favs)
            assertTrue(upgraded.storeRegistryDao().observeSources().first().isEmpty())
        } finally {
            upgraded.close()
            dbFile.delete()
        }
    }

    @Test
    fun roomUpgradeFromVersion1To5_recoversCleanlyWithoutCrashing() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "zenq_legacy_v1_to_v5_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v1Helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`appId` TEXT NOT NULL, PRIMARY KEY(`appId`))")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        v1Helper.writableDatabase.close()
        v1Helper.close()

        val upgraded = Room.databaseBuilder(context, ZenqDatabase::class.java, dbName)
            .addMigrations(MIGRATION_4_5, MIGRATION_5_6)
            .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3)
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()
        try {
            assertTrue(upgraded.favoriteDao().observeIds().first().isEmpty())
            assertTrue(upgraded.storeRegistryDao().observeStores().first().isEmpty())
        } finally {
            upgraded.close()
            dbFile.delete()
        }
    }

    @Test
    fun deduplicate_enforcesUniqueStableIdsForComposeLazyKeys() {
        val a = CatalogueApp(
            stableId = "dup_key",
            packageName = "com.one.app",
            name = "One",
            summary = "First",
            sourceId = AppClassificationPolicy.SOURCE_FDROID,
            sourceName = "F-Droid",
            classification = AppClassification.GENUINE,
        )
        val b = a.copy(packageName = "com.two.app", name = "Two")
        val deduped = AppClassificationPolicy.deduplicate(listOf(a, b))
        assertEquals(1, deduped.size)
        assertEquals("dup_key", deduped.first().stableId)
    }

    @Test
    fun mainActivity_launchesWithSeededCatalogueAndNavigatesAllMainTabsAndRoutes() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ensureTestWorkManager(app)

        val container = AppContainer.getInstance(app)
        val now = System.currentTimeMillis()
        container.database.cachedAppDao().upsertAll(
            listOf(
                CachedAppEntity(
                    id = "seed_generic_1",
                    name = "NewPipe",
                    description = "Lightweight streaming frontend",
                    iconUrl = "",
                    repoUrl = "https://github.com/TeamNewPipe/NewPipe",
                    githubRepo = "TeamNewPipe/NewPipe",
                    gitlabRepo = "",
                    gitlabDomain = "",
                    codebergRepo = "",
                    releaseKeyword = "",
                    packageName = "org.schabi.newpipe",
                    category = "Media",
                    author = "TeamNewPipe",
                    downloadUrl = "",
                    screenshotsJoined = "",
                    platform = "Android",
                    isShizuku = false,
                    latestVersion = "0.27.5",
                    featured = true,
                    isNew = true,
                    sourceOrigin = "Orion-Data",
                    stars = 32000,
                    cachedAt = now,
                ),
                CachedAppEntity(
                    id = "seed_modded_1",
                    name = "YouTube ReVanced",
                    description = "Patched community build",
                    iconUrl = "",
                    repoUrl = "https://github.com/ReVanced/revanced-patches",
                    githubRepo = "ReVanced/revanced-patches",
                    gitlabRepo = "",
                    gitlabDomain = "",
                    codebergRepo = "",
                    releaseKeyword = "",
                    packageName = "app.revanced.android.youtube",
                    category = "Media",
                    author = "ReVanced",
                    downloadUrl = "",
                    screenshotsJoined = "",
                    platform = "Android",
                    isShizuku = false,
                    latestVersion = "19.47.53",
                    featured = true,
                    isNew = false,
                    sourceOrigin = "Orion-Data",
                    requiresMicroG = true,
                    patchesJoined = "SponsorBlock|Return YouTube Dislike",
                    tagsJoined = "revanced|patched",
                    stars = 18000,
                    cachedAt = now,
                ),
            )
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(1000L)
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_tab_store").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_modded").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_my_apps").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_xtra").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_genuine").assertDoesNotExist()

            val tabs = listOf(
                AppTab.MODDED,
                AppTab.SEARCH,
                AppTab.MY_APPS,
                AppTab.ORBIT,
                AppTab.XTRA,
                AppTab.STORE,
            )
            tabs.forEach { tab ->
                scenario.onActivity { activity ->
                    ViewModelProvider(activity)[ZenqViewModel::class.java].switchTab(tab)
                }
                composeRule.waitForIdle()
            }

            val routes = listOf(
                ZenqRoute.Updates,
                ZenqRoute.StoreUpdates,
                ZenqRoute.Settings,
                ZenqRoute.AppDetail("missing_id_should_safely_pop"),
            )
            routes.forEach { route ->
                scenario.onActivity { activity ->
                    ViewModelProvider(activity)[ZenqViewModel::class.java].navigateTo(route)
                }
                composeRule.waitForIdle()
                scenario.onActivity { activity ->
                    ViewModelProvider(activity)[ZenqViewModel::class.java].popBack()
                }
                composeRule.waitForIdle()
            }
        }
    }
}
