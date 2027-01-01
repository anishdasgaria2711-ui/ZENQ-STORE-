package com.example

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.core.store.ConnectorCapability
import com.example.core.store.ConnectorSearchResult
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceStatus
import com.example.core.store.StoreConnector
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.core.store.UnifiedListing
import com.example.core.store.UnifiedSearchScope
import com.example.data.download.DownloadEngine
import com.example.data.local.MIGRATION_4_5
import com.example.data.local.UpdateEntity
import com.example.data.local.ZenqDatabase
import com.example.data.marketplace.ApkMirrorConnector
import com.example.data.marketplace.ApkPureConnector
import com.example.data.marketplace.MarketplaceDescriptors
import com.example.data.marketplace.OfficialDeveloperWebsiteConnector
import com.example.data.marketplace.UptodownConnector
import com.example.data.search.UnifiedSearchEngine
import com.example.data.updates.MarketplaceUpdateManager
import com.example.domain.InstalledAppInfo
import com.example.domain.StoreApp
import com.example.platform.CompatibilityIssueCode
import com.example.platform.PackageCompatibilityChecker
import com.example.platform.PostInstallVerification
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqNextGenArchitectureTest {

    @Test
    fun migration4To5_preservesExistingUserTablesAndCreatesNormalizedTables() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val dbName = "zenq_migration_test_${System.nanoTime()}.db"
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            // Create minimal v4 database containing user records
            val v4Helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`appId` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`appId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `orbit_sources` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `url` TEXT NOT NULL, `forgeType` TEXT NOT NULL, `repoSlug` TEXT NOT NULL, `packageName` TEXT NOT NULL, `latestVersion` TEXT NOT NULL, `lastCheckedAt` INTEGER NOT NULL, `latestAssetUrl` TEXT NOT NULL, `releaseNotes` TEXT NOT NULL, `checkError` TEXT, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `tracked_installs` (`packageName` TEXT NOT NULL, `storeAppId` TEXT NOT NULL, `appName` TEXT NOT NULL, `repoUrl` TEXT NOT NULL, `upstreamId` TEXT NOT NULL, `releaseSource` TEXT NOT NULL, `releaseKeyword` TEXT NOT NULL, `installedVersionName` TEXT NOT NULL, `installedVersionCode` INTEGER NOT NULL, `selectedArchitecture` TEXT NOT NULL, `lastSuccessfulCheckAt` INTEGER NOT NULL, `lastCheckedVersion` TEXT NOT NULL, `lastNotifiedVersion` TEXT NOT NULL, `installedThroughZenq` INTEGER NOT NULL, `lastError` TEXT, PRIMARY KEY(`packageName`))")
                            db.execSQL("INSERT INTO favorites VALUES ('org.example.kept', 12345)")
                            db.execSQL("INSERT INTO orbit_sources VALUES ('orb1', 'Custom Repo', 'https://github.com/a/b', 'GITHUB', 'a/b', 'org.a.b', '1.0', 999, '', '', NULL)")
                            db.execSQL("INSERT INTO tracked_installs VALUES ('org.example.kept', 'org.example.kept', 'Kept App', 'https://github.com/a/b', '', 'GITHUB', '', '1.0', 1, 'arm64-v8a', 0, '', '', 1, NULL)")
                        }
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            v4Helper.writableDatabase.use { db ->
                MIGRATION_4_5.migrate(db)
                val tables = mutableSetOf<String>()
                db.query("SELECT name FROM sqlite_master WHERE type='table'").use { cursor ->
                    while (cursor.moveToNext()) tables.add(cursor.getString(0))
                }
                val requiredNewTables = listOf(
                    "stores",
                    "sources",
                    "listings",
                    "releases",
                    "downloads_v2",
                    "installed_apps",
                    "updates_v2",
                    "source_health",
                )
                requiredNewTables.forEach { table ->
                    assertTrue("Expected migrated table '$table' to exist", table in tables)
                }
                // Verify user rows survived intact
                db.query("SELECT appId FROM favorites WHERE appId='org.example.kept'").use { c ->
                    assertTrue("Favorite row must survive migration", c.moveToFirst())
                }
                db.query("SELECT name FROM orbit_sources WHERE id='orb1'").use { c ->
                    assertTrue("Orbit source row must survive migration", c.moveToFirst())
                    assertEquals("Custom Repo", c.getString(0))
                }
                db.query("SELECT appName FROM tracked_installs WHERE packageName='org.example.kept'").use { c ->
                    assertTrue("Tracked install row must survive migration", c.moveToFirst())
                    assertEquals("Kept App", c.getString(0))
                }
            }
            v4Helper.close()
            dbFile.delete()
        }
    }

    @Test
    fun marketplaceConnectors_areHonestlyWebHandoffOnlyAndNeverFabricateDirectDownloads() = runBlocking {
        MarketplaceDescriptors.ALL.forEach { desc ->
            assertEquals(StoreId.APP_MARKETPLACE, desc.storeId)
            assertFalse("Marketplace connector ${desc.id} must not claim direct download", desc.supportsDirectDownload)
            assertFalse("Marketplace connector ${desc.id} must not claim official API", desc.isOfficialApi)
        }

        val mirror = ApkMirrorConnector().search("Signal App")
        assertEquals(SourceStatus.WEB_HANDOFF, mirror.status)
        assertEquals(1, mirror.listings.size)
        assertTrue(mirror.listings.first().externalHandoffOnly)
        assertFalse(mirror.listings.first().supportsDirectDownload)
        assertTrue(mirror.listings.first().webUrl.contains("apkmirror.com"))
        assertTrue(mirror.listings.first().webUrl.contains("Signal+App"))

        val pure = ApkPureConnector().search("org.thoughtcrime.securesms")
        assertEquals(SourceStatus.WEB_HANDOFF, pure.status)
        assertTrue(pure.listings.first().webUrl.startsWith("https://apkpure.com/search?q="))

        val upto = UptodownConnector().search("VLC")
        assertEquals(SourceStatus.WEB_HANDOFF, upto.status)
        assertTrue(upto.listings.first().webUrl.startsWith("https://en.uptodown.com/android/search?q="))

        val noSiteApp = sampleStoreApp(id = "a", name = "NoSite", packageName = "org.nosite", officialSite = "")
        val realSiteApp = sampleStoreApp(id = "b", name = "Signal", packageName = "org.thoughtcrime.securesms", officialSite = "https://signal.org")
        val officialRes = OfficialDeveloperWebsiteConnector { listOf(noSiteApp, realSiteApp) }.search("signal")
        assertEquals(1, officialRes.listings.size)
        assertEquals("https://signal.org", officialRes.listings.first().webUrl)
        assertTrue(officialRes.listings.first().externalHandoffOnly)
    }

    @Test
    fun unifiedSearch_emitsLocalFirst_isolatesFailingConnector_andPreservesStoreSeparation() = runBlocking {
        val localApp = sampleStoreApp(
            id = "orion_vlc",
            name = "VLC",
            packageName = "org.videolan.vlc",
            officialSite = "https://www.videolan.org/vlc/",
        )
        val okRemote = object : StoreConnector {
            override val descriptor = SourceDescriptor(
                id = StoreSourceIds.CODEBERG,
                storeId = StoreId.COMMUNITY_HUB,
                name = "Codeberg",
                description = "Codeberg test",
                baseUrl = "https://codeberg.org",
                capabilities = setOf(ConnectorCapability.REMOTE_SEARCH),
            )
            override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
                delay(20)
                return ConnectorSearchResult(
                    source = descriptor,
                    status = SourceStatus.AVAILABLE,
                    listings = listOf(
                        UnifiedListing(
                            stableId = "cb:vlc-helper",
                            storeId = StoreId.COMMUNITY_HUB,
                            sourceId = StoreSourceIds.CODEBERG,
                            sourceName = "Codeberg",
                            name = "VLC Remote Helper",
                            description = "Community helper",
                            webUrl = "https://codeberg.org/example/vlc-helper",
                        )
                    ),
                )
            }
        }
        val failingRemote = object : StoreConnector {
            override val descriptor = SourceDescriptor(
                id = StoreSourceIds.GITHUB,
                storeId = StoreId.COMMUNITY_HUB,
                name = "GitHub",
                description = "GitHub test",
                baseUrl = "https://github.com",
                capabilities = setOf(ConnectorCapability.REMOTE_SEARCH),
            )
            override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
                throw RuntimeException("Simulated rate limit failure")
            }
        }

        val engine = UnifiedSearchEngine(
            communityRemoteConnectors = listOf(okRemote, failingRemote),
            marketplaceConnectors = listOf(
                OfficialDeveloperWebsiteConnector { listOf(localApp) },
                ApkMirrorConnector(),
            ),
            perSourceTimeoutMs = 2_000L,
        )

        val emissions = engine.search(
            query = "vlc",
            scope = UnifiedSearchScope.ALL,
            localCommunityApps = listOf(localApp),
            enableRemote = true,
        ).toList()

        assertTrue("Expected immediate local emission followed by remote emission", emissions.size >= 2)
        val first = emissions.first()
        assertTrue("First emission must include local Community Hub hit", first.communityResults.isNotEmpty())
        assertTrue(first.isRemoteLoading)

        val finalSnap = emissions.last()
        assertFalse(finalSnap.isRemoteLoading)
        assertTrue(finalSnap.communityResults.any { it.packageName == "org.videolan.vlc" && it.storeId == StoreId.COMMUNITY_HUB && it.sourceId == StoreSourceIds.GITHUB })
        assertTrue("Healthy Codeberg result must survive GitHub failure", finalSnap.communityResults.any { it.sourceId == StoreSourceIds.CODEBERG })
        assertTrue("Marketplace results stay separated", finalSnap.marketplaceResults.all { it.storeId == StoreId.APP_MARKETPLACE })
        assertTrue(finalSnap.sourceStatuses.any { it.source.id == StoreSourceIds.GITHUB && it.status == SourceStatus.DEGRADED })
    }

    @Test
    fun unifiedSearch_conservativeDeduplicationNeverMergesAcrossStoresOrSources() {
        val communityOrion = UnifiedListing(
            stableId = "1",
            storeId = StoreId.COMMUNITY_HUB,
            sourceId = StoreSourceIds.ORION_DATA,
            sourceName = "Orion-Data",
            name = "Signal",
            description = "Orion listing",
            packageName = "org.thoughtcrime.securesms",
        )
        val duplicateOrion = communityOrion.copy(stableId = "2")
        val communityGitHub = communityOrion.copy(
            stableId = "3",
            sourceId = StoreSourceIds.GITHUB,
            sourceName = "GitHub",
        )
        val marketplaceOfficial = communityOrion.copy(
            stableId = "4",
            storeId = StoreId.APP_MARKETPLACE,
            sourceId = StoreSourceIds.OFFICIAL_DEVELOPER,
            sourceName = "Official Site",
        )

        val deduped = UnifiedSearchEngine.deduplicateConservative(
            listOf(communityOrion, duplicateOrion, communityGitHub, marketplaceOfficial)
        )
        assertEquals(3, deduped.size)
        assertTrue(deduped.any { it.sourceId == StoreSourceIds.ORION_DATA })
        assertTrue(deduped.any { it.sourceId == StoreSourceIds.GITHUB })
        assertTrue(deduped.any { it.storeId == StoreId.APP_MARKETPLACE })
    }

    @Test
    fun downloadEngine_promotesPartFileAtomicallyAndSeparatesReleaseKeys() {
        val tmpDir = Files.createTempDirectory("zenq_dl_test").toFile()
        val target = File(tmpDir, "app.apk")
        val part = File(tmpDir, "app.apk.part")
        part.writeText("PK\u0003\u0004verified-apk-content")

        assertTrue(DownloadEngine.promoteAtomically(part, target))
        assertFalse("Staging .part file should be removed after promotion", part.exists())
        assertTrue("Final target file must exist after promotion", target.exists())
        assertTrue(target.length() > 0L)

        val keyA = DownloadEngine.buildReleaseKey(
            StoreId.COMMUNITY_HUB.name,
            StoreSourceIds.GITHUB,
            "org.example.app",
            "1.2.3",
            "https://example.com/a.apk",
        )
        val keyB = DownloadEngine.buildReleaseKey(
            StoreId.COMMUNITY_HUB.name,
            StoreSourceIds.CODEBERG,
            "org.example.app",
            "1.2.3",
            "https://example.com/a.apk",
        )
        assertNotEquals("Different sources must produce distinct release keys", keyA, keyB)
        tmpDir.deleteRecursively()
    }

    @Test
    fun packageCompatibilityChecker_blocksUnsafeInstallsAndVerifiesPostInstall() {
        val mismatch = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "com.evil.spoof",
            expectedPackageName = "org.legit.app",
        )
        assertFalse(mismatch.isCompatible)
        assertEquals(CompatibilityIssueCode.PACKAGE_MISMATCH, mismatch.blockingIssues.first().code)

        val certMismatch = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "org.legit.app",
            archiveCertSha256 = "aaaa",
            installedCertSha256 = "bbbb",
        )
        assertFalse(certMismatch.isCompatible)
        assertEquals(CompatibilityIssueCode.SIGNATURE_MISMATCH, certMismatch.blockingIssues.first().code)

        val downgrade = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "org.legit.app",
            archiveVersionCode = 10L,
            installedVersionCode = 20L,
        )
        assertFalse(downgrade.isCompatible)
        assertEquals(CompatibilityIssueCode.DOWNGRADE_BLOCKED, downgrade.blockingIssues.first().code)

        val apiTooLow = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "org.legit.app",
            minSdk = 36,
            deviceSdk = 30,
        )
        assertFalse(apiTooLow.isCompatible)
        assertEquals(CompatibilityIssueCode.MIN_SDK_TOO_HIGH, apiTooLow.blockingIssues.first().code)

        val abiMismatch = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "org.legit.app",
            archiveAbis = setOf("x86_64"),
            deviceAbis = listOf("arm64-v8a"),
        )
        assertFalse(abiMismatch.isCompatible)
        assertEquals(CompatibilityIssueCode.ABI_MISMATCH, abiMismatch.blockingIssues.first().code)

        val lowStorage = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "org.legit.app",
            requiredBytes = 50L * 1024L * 1024L,
            availableBytes = 10L * 1024L * 1024L,
        )
        assertFalse(lowStorage.isCompatible)
        assertEquals(CompatibilityIssueCode.INSUFFICIENT_STORAGE, lowStorage.blockingIssues.first().code)

        val ok = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "org.legit.app",
            expectedPackageName = "org.legit.app",
            archiveVersionCode = 21L,
            installedVersionCode = 20L,
            archiveCertSha256 = "same",
            installedCertSha256 = "same",
            minSdk = 24,
            deviceSdk = 35,
            archiveAbis = setOf("arm64-v8a", "armeabi-v7a"),
            deviceAbis = listOf("arm64-v8a"),
            requiredBytes = 10L * 1024L * 1024L,
            availableBytes = 500L * 1024L * 1024L,
        )
        assertTrue(ok.isCompatible)

        assertTrue(
            PackageCompatibilityChecker.verifyPostInstall("org.legit.app", 21L, 21L)
                is PostInstallVerification.Verified
        )
        assertTrue(
            PackageCompatibilityChecker.verifyPostInstall("org.legit.app", 21L, 20L)
                is PostInstallVerification.VersionMismatch
        )
        assertTrue(
            PackageCompatibilityChecker.verifyPostInstall("org.legit.app", 21L, null)
                is PostInstallVerification.NotInstalled
        )
    }

    @Test
    fun updateManagers_stayStrictlyIsolatedInUpdatesV2() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ZenqDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.updateRecordDao()
            // Seed Community Hub and Self-Update domain records
            dao.replaceForManager(
                MarketplaceUpdateManager.COMMUNITY_MANAGER_DOMAIN,
                listOf(
                    UpdateEntity(
                        updateKey = "comm_1",
                        managerDomain = MarketplaceUpdateManager.COMMUNITY_MANAGER_DOMAIN,
                        storeId = StoreId.COMMUNITY_HUB.name,
                        sourceId = StoreSourceIds.GITHUB,
                        packageName = "org.community.app",
                        appId = "comm_app",
                        appName = "Community App",
                        installedVersion = "1.0",
                        latestVersion = "2.0",
                        latestVersionCode = 2L,
                        releaseUrl = "https://github.com/a/b/releases/tag/v2.0",
                        assetUrl = "https://github.com/a/b/releases/download/v2.0/app.apk",
                        expectedSha256 = "",
                        isExternalOnly = false,
                        lastNotifiedVersion = "",
                        checkedAt = 1L,
                    )
                ),
            )
            dao.replaceForManager(
                MarketplaceUpdateManager.SELF_UPDATE_MANAGER_DOMAIN,
                listOf(
                    UpdateEntity(
                        updateKey = "self_1",
                        managerDomain = MarketplaceUpdateManager.SELF_UPDATE_MANAGER_DOMAIN,
                        storeId = StoreId.COMMUNITY_HUB.name,
                        sourceId = StoreSourceIds.ZENQ_SELF_UPDATE,
                        packageName = "com.zenq.store",
                        appId = "zenq",
                        appName = "ZENQ STORE",
                        installedVersion = "1.0.26",
                        latestVersion = "1.0.27",
                        latestVersionCode = 27L,
                        releaseUrl = "https://github.com/zenq/store/releases/tag/v1.0.27",
                        assetUrl = "",
                        expectedSha256 = "",
                        isExternalOnly = false,
                        lastNotifiedVersion = "",
                        checkedAt = 2L,
                    )
                ),
            )

            // Refresh Marketplace update manager (#2)
            val mktManager = MarketplaceUpdateManager(dao)
            val installed = InstalledAppInfo(
                packageName = "org.thoughtcrime.securesms",
                appName = "Signal",
                versionName = "7.0",
                versionCode = 700L,
                isSystemApp = false,
                sourceDir = "",
                installerPackage = null,
                apkSizeBytes = 100L,
                requestedPermissions = emptyList(),
                targetSdk = 35,
                minSdk = 24,
                lastUpdateTime = 0L,
            )
            val catApp = sampleStoreApp(
                id = "signal",
                name = "Signal",
                packageName = "org.thoughtcrime.securesms",
                officialSite = "https://signal.org",
            )
            val state = mktManager.refreshManualCheckLinks(listOf(installed), listOf(catApp))
            assertEquals(1, state.manualCheckLinks.size)

            // Verify all three domains remain completely separated
            assertEquals(1, dao.getByManagerOnce(MarketplaceUpdateManager.COMMUNITY_MANAGER_DOMAIN).size)
            assertEquals(1, dao.getByManagerOnce(MarketplaceUpdateManager.SELF_UPDATE_MANAGER_DOMAIN).size)
            val mktRows = dao.getByManagerOnce(MarketplaceUpdateManager.MANAGER_DOMAIN)
            assertEquals(1, mktRows.size)
            assertTrue(mktRows.first().isExternalOnly)
            assertEquals(StoreId.APP_MARKETPLACE.name, mktRows.first().storeId)
            assertNotNull(mktRows.first().releaseUrl)
            assertNull(MarketplaceUpdateManager.buildExternalSearchUrl("unknown", "foo"))
        } finally {
            db.close()
        }
    }

    private fun sampleStoreApp(
        id: String,
        name: String,
        packageName: String,
        officialSite: String,
    ) = StoreApp(
        id = id,
        name = name,
        description = "$name open source app",
        iconUrl = "",
        repoUrl = "https://github.com/example/$id",
        githubRepo = "example/$id",
        gitlabRepo = "",
        gitlabDomain = "https://gitlab.com",
        codebergRepo = "",
        releaseKeyword = "",
        packageName = packageName,
        category = "Utilities",
        author = "Example",
        downloadUrl = "",
        screenshots = emptyList(),
        platform = "Android",
        isShizuku = false,
        latestVersion = "1.0.0",
        featured = false,
        isNew = false,
        sourceOrigin = "Orion-Data",
        officialSite = officialSite,
    )
}
