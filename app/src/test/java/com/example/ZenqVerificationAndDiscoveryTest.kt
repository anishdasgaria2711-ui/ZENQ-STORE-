package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.store.ConnectorCapability
import com.example.core.store.RegisteredSourceEntry
import com.example.core.store.SourceCategory
import com.example.core.store.SourceRegistry
import com.example.core.store.SourceStatus
import com.example.core.store.SourceTrustLevel
import com.example.core.store.StoreSourceIds
import com.example.data.catalogue.ApkMirrorRssAdapter
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.AppClassificationPolicy
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.CatalogueNormalizer
import com.example.data.catalogue.CatalogueSortMode
import com.example.data.catalogue.FDroidCompatRepoAdapter
import com.example.data.catalogue.FDroidGenuineAdapter
import com.example.data.catalogue.IzzyOnDroidGenuineAdapter
import com.example.data.catalogue.MarketplaceCatalogueRepository
import com.example.data.catalogue.MarketplaceCatalogueState
import com.example.data.catalogue.MarketplaceDiscoverySections
import com.example.data.catalogue.ModCollectionFilter
import com.example.data.catalogue.TrendingDiscoveryEngine
import com.example.data.download.DownloadSourceVerification
import com.example.data.download.VerificationTrustStatus
import com.example.data.local.ZenqDatabase
import com.example.data.local.ZenqPreferences
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.data.updates.UpdateChecker
import com.example.data.updates.UpdateNotifier
import com.example.data.updates.UpdateRepository
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.InstalledAppInfo
import com.example.domain.ThemeMode
import com.example.platform.InstalledAppsManager
import com.example.ui.screens.CatalogueAppDetailScreen
import com.example.ui.screens.GenuineAppsScreen
import com.example.ui.screens.ModdedAppsScreen
import com.example.ui.screens.SourceTransparencyScreen
import com.example.ui.theme.ZenqStoreTheme
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqVerificationAndDiscoveryTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: ZenqDatabase
    private lateinit var prefs: ZenqPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("zenq_source_registry_v1", Context.MODE_PRIVATE)
            .edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, ZenqDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = ZenqPreferences(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun fakeClient(handler: (String) -> Triple<Int, String, Map<String, String>>): NetworkClient {
        val interceptor = Interceptor { chain ->
            val url = chain.request().url.toString()
            val (code, body, headers) = handler(url)
            val builder = Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else if (code == 304) "Not Modified" else "HTTP $code")
                .body(body.toResponseBody("application/json".toMediaType()))
            headers.forEach { (k, v) -> builder.addHeader(k, v) }
            builder.build()
        }
        return NetworkClient(context, extraInterceptor = interceptor)
    }

    @Test
    fun sourceRegistry_persistsTogglesAndTracksHealth() {
        val reg1 = SourceRegistry(context)
        val entry = RegisteredSourceEntry(
            sourceId = StoreSourceIds.GUARDIAN_PROJECT,
            displayName = "Guardian Project",
            description = "Security repo",
            baseUrl = "https://guardianproject.info/fdroid/",
            category = SourceCategory.OPEN_SOURCE_REPO,
            trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
            supportedClassifications = setOf(AppClassification.GENUINE),
            capabilities = setOf(ConnectorCapability.CATALOGUE_SYNC, ConnectorCapability.DIRECT_DOWNLOAD),
            availabilityStatus = SourceStatus.AVAILABLE,
        )
        reg1.registerAll(listOf(entry))
        assertTrue(reg1.isEnabled(StoreSourceIds.GUARDIAN_PROJECT))

        reg1.setEnabled(StoreSourceIds.GUARDIAN_PROJECT, false)
        assertFalse(reg1.isEnabled(StoreSourceIds.GUARDIAN_PROJECT))

        reg1.updateRuntimeStatus(
            sourceId = StoreSourceIds.GUARDIAN_PROJECT,
            status = SourceStatus.AVAILABLE,
            itemCount = 18,
            timestampMs = 123456L,
        )
        assertEquals(18, reg1.get(StoreSourceIds.GUARDIAN_PROJECT)?.itemCount)

        // New registry instance reads persisted disabled state
        val reg2 = SourceRegistry(context)
        reg2.registerAll(listOf(entry))
        assertFalse(reg2.isEnabled(StoreSourceIds.GUARDIAN_PROJECT))
    }

    @Test
    fun fdroidCompatRepoAdapter_parsesIndexV2AndV1WithConditional304() {
        runBlocking {
            val v2Payload = """
                {
                  "packages": {
                    "org.torproject.android": {
                      "metadata": {
                        "name": { "en-US": "Orbot" },
                        "summary": { "en-US": "Proxy with Tor" },
                        "description": { "en-US": "Encrypt your internet traffic with Tor." },
                        "authorName": "Guardian Project",
                        "license": "BSD-3-Clause",
                        "categories": ["Security"],
                        "lastUpdated": 1735689600000,
                        "added": 1700000000000,
                        "icon": { "en-US": { "name": "/org.torproject.android/en-US/icon.png" } },
                        "screenshots": { "phone": { "en-US": [ { "name": "/org.torproject.android/en-US/phone1.png" } ] } }
                      },
                      "versions": {
                        "ver1": {
                          "manifest": {
                            "versionName": "17.5.0",
                            "versionCode": 17500100,
                            "usesSdk": { "minSdkVersion": 24 },
                            "nativecode": ["arm64-v8a", "armeabi-v7a"],
                            "signer": { "sha256": ["aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899"] }
                          },
                          "file": {
                            "name": "/org.torproject.android_17500100.apk",
                            "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                            "size": 14500000
                          },
                          "whatsNew": { "en-US": "Updated Tor daemon." }
                        }
                      }
                    }
                  }
                }
            """.trimIndent()

            val hits = AtomicInteger(0)
            val client = fakeClient { url ->
                hits.incrementAndGet()
                if (url.endsWith("index-v2.json")) {
                    if (hits.get() == 1) {
                        Triple(200, v2Payload, mapOf("ETag" to "\"etag-v2\""))
                    } else {
                        Triple(304, "", emptyMap())
                    }
                } else {
                    Triple(404, "{}", emptyMap())
                }
            }

            val adapter = FDroidCompatRepoAdapter.guardianProject(client)
            val first = adapter.fetchCatalogue(force = true).getOrThrow()
            assertEquals(1, first.size)
            val orbot = first.first()
            assertEquals("org.torproject.android", orbot.packageName)
            assertEquals("Orbot", orbot.name)
            assertEquals("17.5.0", orbot.versionName)
            assertEquals(17500100L, orbot.versionCode)
            assertEquals(14500000L, orbot.sizeBytes)
            assertEquals(24, orbot.minSdkVersion)
            assertEquals(listOf("arm64-v8a", "armeabi-v7a"), orbot.supportedAbis)
            assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", orbot.expectedSha256)
            assertEquals("aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899", orbot.expectedSignerSha256)
            assertEquals(VerificationTrustStatus.VERIFIED, orbot.verificationStatus)
            assertTrue(orbot.screenshots.first().contains("phone1.png"))

            // Conditional 304 retains cached entries
            val second = adapter.fetchCatalogue(force = true).getOrThrow()
            assertEquals(1, second.size)
            assertEquals("Orbot", second.first().name)
        }
    }

    @Test
    fun izzyOnDroidAdapter_prefersIndexV2AndFallsBackToNamesIndex() {
        runBlocking {
            val izzyClient = fakeClient { url ->
                when {
                    url.contains("apt.izzysoft.de/fdroid/repo/index-v2.json") -> Triple(404, "{}", emptyMap())
                    url.contains("apt.izzysoft.de/fdroid/api/v1/names") -> Triple(
                        200,
                        """{"org.izzy.first":"Izzy First","org.izzy.second":"Izzy Second"}""",
                        emptyMap(),
                    )
                    else -> Triple(404, "{}", emptyMap())
                }
            }
            val izzy = IzzyOnDroidGenuineAdapter(izzyClient)
            val fallbackPage = izzy.fetchPage(offset = 0, limit = 10, force = true).getOrThrow()
            assertEquals(2, fallbackPage.size)
            assertEquals("Izzy First", fallbackPage.first().name)
        }
    }

    @Test
    fun normalizer_rejectsArtifactsAndPlaceholders_and_discoveryNeverFabricates() {
        val valid = CatalogueApp(
            stableId = "genuine:fdroid:org.example.valid",
            packageName = "org.example.valid",
            name = "Valid App",
            summary = "Legitimate open-source utility",
            category = "utilities",
            sourceId = StoreSourceIds.FDROID,
            sourceName = "F-Droid",
            classification = AppClassification.GENUINE,
            directDownloadUrl = "https://f-droid.org/repo/org.example.valid_10.apk",
            supportsDirectDownload = true,
            lastUpdatedMs = 1_735_000_000_000L,
            addedAtMs = 1_730_000_000_000L,
        )
        val unknownPlaceholder = valid.copy(stableId = "bad1", name = "Unknown App")
        val ascArtifact = valid.copy(stableId = "bad2", name = "Release.apk.asc")
        val shaArtifact = valid.copy(stableId = "bad3", name = "checksum.sha256")
        val invalidPkg = valid.copy(stableId = "bad4", name = "Clean Name", packageName = "invalid package!")
        val missingUrls = valid.copy(stableId = "bad5", name = "No URLs", directDownloadUrl = "", webUrl = "")

        val cleaned = CatalogueNormalizer.normalizeList(
            listOf(valid, unknownPlaceholder, ascArtifact, shaArtifact, invalidPkg, missingUrls)
        )
        assertEquals(1, cleaned.size)
        assertEquals("Tools & Utilities", cleaned.first().category)

        // App without timestamps or star counts should not appear in popular/recentlyUpdated
        val unranked = valid.copy(
            stableId = "genuine:izzy:org.example.unranked",
            packageName = "org.example.unranked",
            name = "Unranked App",
            lastUpdatedMs = 0L,
            addedAtMs = 0L,
            stars = null,
            downloadCount = null,
        )
        val starred = valid.copy(
            stableId = "genuine:izzy:org.example.starred",
            packageName = "org.example.starred",
            name = "Starred App",
            stars = 420,
            downloadCount = null,
        )
        val sections = TrendingDiscoveryEngine.buildGenuineSections(listOf(valid, unranked, starred))
        assertEquals(listOf("org.example.valid", "org.example.starred"), sections.recentlyUpdated.map { it.packageName })
        assertEquals(listOf("org.example.valid", "org.example.starred"), sections.newlyAdded.map { it.packageName })
        assertEquals(listOf("org.example.starred"), sections.popularOrTrending.map { it.packageName })
    }

    @Test
    fun downloadSourceVerification_enforcesAllIntegrityRules() {
        // 1. Unsupported external handoff blocked from direct download
        val handoff = DownloadSourceVerification.verifyPreDownload(
            sourceId = StoreSourceIds.APKMIRROR_RSS,
            downloadUrl = "https://www.apkmirror.com/apk/signal/",
            externalHandoffOnly = true,
        )
        assertFalse(handoff.canProceed)
        assertEquals(VerificationTrustStatus.UNSUPPORTED, handoff.status)

        // 2. HTTP insecure URL blocked
        val httpBlocked = DownloadSourceVerification.verifyPreDownload(
            sourceId = StoreSourceIds.FDROID,
            downloadUrl = "http://f-droid.org/repo/app_1.apk",
            expectedPackageName = "org.example.app",
        )
        assertFalse(httpBlocked.canProceed)
        assertEquals(VerificationTrustStatus.VERIFICATION_FAILED, httpBlocked.status)

        // 3. Unauthorized host blocked for official source
        val rogueHost = DownloadSourceVerification.verifyPreDownload(
            sourceId = StoreSourceIds.FDROID,
            downloadUrl = "https://evil-mirror.example.net/app_1.apk",
            expectedPackageName = "org.example.app",
        )
        assertFalse(rogueHost.canProceed)
        assertEquals(VerificationTrustStatus.VERIFICATION_FAILED, rogueHost.status)

        // 4. Valid HTTPS + SHA-256 passes pre-download as VERIFIED
        val goodSha = "a".repeat(64)
        val validPre = DownloadSourceVerification.verifyPreDownload(
            sourceId = StoreSourceIds.FDROID,
            downloadUrl = "https://f-droid.org/repo/org.example.app_12.apk",
            expectedPackageName = "org.example.app",
            expectedSha256 = goodSha,
        )
        assertTrue(validPre.canProceed)
        assertEquals(VerificationTrustStatus.VERIFIED, validPre.status)

        // 5. Post-download checks: create dummy file > 256 bytes
        val apkFile = File(context.cacheDir, "verify_test.apk").apply {
            writeBytes(ByteArray(512) { 1 })
        }

        // Redirect host hijacking blocked
        val badRedirect = DownloadSourceVerification.verifyPostDownload(
            file = apkFile,
            sourceId = StoreSourceIds.FDROID,
            finalResolvedUrl = "https://untrusted-cdn.example.org/payload.apk",
            expectedPackageName = "org.example.app",
            expectedSha256 = goodSha,
            actualSha256 = goodSha,
        )
        assertFalse(badRedirect.canInstall)
        assertEquals(VerificationTrustStatus.VERIFICATION_FAILED, badRedirect.status)

        // SHA-256 mismatch blocked
        val badHash = DownloadSourceVerification.verifyPostDownload(
            file = apkFile,
            sourceId = StoreSourceIds.FDROID,
            finalResolvedUrl = "https://f-droid.org/repo/org.example.app_12.apk",
            expectedPackageName = "org.example.app",
            expectedSha256 = goodSha,
            actualSha256 = "b".repeat(64),
        )
        assertFalse(badHash.canInstall)
        assertTrue(badHash.detail.contains("SHA-256", ignoreCase = true))

        // Package ID mismatch blocked
        val badPkg = DownloadSourceVerification.verifyPostDownload(
            file = apkFile,
            sourceId = StoreSourceIds.FDROID,
            finalResolvedUrl = "https://f-droid.org/repo/org.example.app_12.apk",
            expectedPackageName = "org.example.app",
            expectedSha256 = goodSha,
            actualSha256 = goodSha,
            archivePackageName = "com.spoofed.pkg",
        )
        assertFalse(badPkg.canInstall)
        assertTrue(badPkg.detail.contains("Package ID mismatch"))

        // Signer mismatch blocked
        val badSigner = DownloadSourceVerification.verifyPostDownload(
            file = apkFile,
            sourceId = StoreSourceIds.GUARDIAN_PROJECT,
            finalResolvedUrl = "https://guardianproject.info/fdroid/repo/org.example.app_12.apk",
            expectedPackageName = "org.example.app",
            expectedSha256 = goodSha,
            actualSha256 = goodSha,
            expectedSignerSha256 = "11".repeat(32),
            archivePackageName = "org.example.app",
            archiveCertSha256 = "22".repeat(32),
        )
        assertFalse(badSigner.canInstall)

        // Missing checksum produces CHECKSUM_UNAVAILABLE instead of false VERIFIED
        val noChecksum = DownloadSourceVerification.verifyPostDownload(
            file = apkFile,
            sourceId = StoreSourceIds.OFFICIAL_DEV_RELEASES,
            finalResolvedUrl = "https://github.com/org/repo/releases/download/v1/app.apk",
            expectedPackageName = "org.example.app",
            expectedSha256 = "",
            actualSha256 = "c".repeat(64),
            archivePackageName = "org.example.app",
        )
        assertTrue(noChecksum.canInstall)
        assertEquals(VerificationTrustStatus.CHECKSUM_UNAVAILABLE, noChecksum.status)
        apkFile.delete()
    }

    @Test
    fun repository_multiFilterSortReset_and_genuineUpdateDetection() {
        runBlocking {
            val compatClient = fakeClient { url ->
                when {
                    url.contains("guardianproject.info/fdroid/repo/index-v2.json") -> Triple(
                        200,
                        """
                        {
                          "packages": {
                            "org.torproject.android": {
                              "metadata": {
                                "name": { "en-US": "Orbot" },
                                "summary": { "en-US": "Privacy proxy" },
                                "categories": ["Security"],
                                "lastUpdated": 1735689600000
                              },
                              "versions": {
                                "v2": {
                                  "manifest": { "versionName": "17.5.0", "versionCode": 17500100 },
                                  "file": {
                                    "name": "/org.torproject.android_17500100.apk",
                                    "sha256": "${"a".repeat(64)}",
                                    "size": 12000000
                                  }
                                }
                              }
                            }
                          }
                        }
                        """.trimIndent(),
                        emptyMap(),
                    )
                    url.contains("search.f-droid.org") -> Triple(503, "{}", emptyMap())
                    url.contains("apt.izzysoft.de") -> Triple(404, "{}", emptyMap())
                    url.contains("apkmirror.com/feed") -> Triple(
                        200,
                        """
                        <rss version="2.0"><channel><item>
                          <title>Signal 7.31.0 by Signal Foundation</title>
                          <link>https://www.apkmirror.com/apk/signal-foundation/signal-private-messenger/signal-7-31-0-release/</link>
                        </item></channel></rss>
                        """.trimIndent(),
                        emptyMap(),
                    )
                    else -> Triple(404, "{}", emptyMap())
                }
            }

            val guardian = FDroidCompatRepoAdapter.guardianProject(compatClient)
            val repo = MarketplaceCatalogueRepository(
                context = context,
                fdroidAdapter = FDroidGenuineAdapter(compatClient),
                izzyAdapter = IzzyOnDroidGenuineAdapter(compatClient),
                apkMirrorRssAdapter = ApkMirrorRssAdapter(compatClient),
                compatRepoAdapters = listOf(guardian),
            )

            val loaded = repo.loadGenuineApps(force = true)
            assertTrue(loaded.apps.any { it.packageName == "org.torproject.android" })
            assertTrue(loaded.apps.any { it.sourceId == StoreSourceIds.APKMIRROR_RSS })

            // Multi-filtering & sort + reset
            repo.toggleGenuineDirectOnly()
            repo.toggleGenuineVerifiedOnly()
            repo.selectGenuineSort(CatalogueSortMode.NAME)
            val filteredState = repo.genuineState.value
            assertTrue(filteredState.onlyDirectDownload)
            assertTrue(filteredState.onlyVerifiedProvenance)
            assertTrue(filteredState.filteredApps.none { it.sourceId == StoreSourceIds.APKMIRROR_RSS })
            assertTrue(filteredState.filteredApps.any { it.packageName == "org.torproject.android" })
            repo.resetGenuineFilters()
            assertFalse(repo.genuineState.value.hasActiveFilters)

            // UpdateChecker finds update for installed older Orbot from Guardian Project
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
                forgeResolver = ForgeReleaseResolver(compatClient),
                updateNotifier = UpdateNotifier(context, updateRepo),
                preferences = prefs,
                marketplaceCatalogueRepository = repo,
            )
            val installedOldOrbot = InstalledAppInfo(
                packageName = "org.torproject.android",
                appName = "Orbot",
                versionName = "17.4.0",
                versionCode = 17400000L,
                isSystemApp = false,
                sourceDir = "",
                installerPackage = context.packageName,
                apkSizeBytes = 10_000_000L,
                requestedPermissions = emptyList(),
                targetSdk = 35,
                minSdk = 24,
                lastUpdateTime = 1000L,
            )
            val summary = checker.checkForUpdates(
                installedAppsOverride = listOf(installedOldOrbot),
                catalogAppsOverride = emptyList(),
                notifyUser = false,
            )
            assertEquals(1, summary.updates.size)
            val upd = summary.updates.first()
            assertEquals("17.5.0", upd.release.version)
            assertEquals(AppClassification.GENUINE, AppClassificationPolicy.classifyStoreApp(upd.app))

            // Anti-downgrade check: newer installed versionCode blocks update
            val installedNewerOrbot = installedOldOrbot.copy(versionName = "17.6.0", versionCode = 17600000L)
            val noDowngrade = checker.checkForUpdates(
                installedAppsOverride = listOf(installedNewerOrbot),
                catalogAppsOverride = emptyList(),
                notifyUser = false,
            )
            assertTrue(noDowngrade.updates.isEmpty())
        }
    }

    @Test
    fun genuineAppsScreen_rendersWithoutBadgesOrSources_andUsesDropdownFilters() {
        val sampleGenuine = CatalogueApp(
            stableId = "genuine:fdroid:org.fdroid.fdroid",
            packageName = "org.fdroid.fdroid",
            name = "F-Droid",
            summary = "Official open-source repository client",
            category = "Tools & Utilities",
            versionName = "1.20.0",
            versionCode = 1020000L,
            sourceId = StoreSourceIds.FDROID,
            sourceName = "F-Droid",
            classification = AppClassification.GENUINE,
            expectedSha256 = "a".repeat(64),
            sizeBytes = 9_500_000L,
            minSdkVersion = 24,
            supportedAbis = listOf("arm64-v8a"),
            directDownloadUrl = "https://f-droid.org/repo/org.fdroid.fdroid_1020000.apk",
            supportsDirectDownload = true,
            webUrl = "https://f-droid.org/",
        )
        var selectedCategory = "All"
        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.LIGHT) {
                GenuineAppsScreen(
                    state = MarketplaceCatalogueState(
                        classification = AppClassification.GENUINE,
                        apps = listOf(sampleGenuine),
                        sections = MarketplaceDiscoverySections(),
                    ),
                    downloads = emptyList(),
                    resolvingIds = emptySet(),
                    downloadErrors = emptyMap(),
                    onRefresh = {},
                    onSearch = {},
                    onSelectSource = {},
                    onSelectCategory = { selectedCategory = it },
                    onLoadMore = {},
                    onOpenDetail = {},
                    onDownload = {},
                    onInstallTask = {},
                    onOpenExternalUrl = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genuine_apps_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("catalogue_app_${sampleGenuine.stableId}").assertIsDisplayed()
        // No Verified/Authenticated/classification badges or Source selectors/buttons on catalogue cards
        composeRule.onNodeWithText("Verified").assertDoesNotExist()
        composeRule.onNodeWithText("Authenticated").assertDoesNotExist()
        composeRule.onNodeWithText("GENUINE").assertDoesNotExist()
        composeRule.onNodeWithText("All Sources").assertDoesNotExist()
        composeRule.onNodeWithText("All").assertDoesNotExist()
        composeRule.onNodeWithTag("genuine_apps_screen_source_dropdown").assertDoesNotExist()
        composeRule.onNodeWithTag("genuine_apps_screen_sources_button").assertDoesNotExist()

        // Category dropdown opens without an "All" entry and selects Tools & Utilities
        composeRule.onNodeWithTag("genuine_apps_screen_category_dropdown").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genuine_apps_screen_category_tools_&_utilities").assertIsDisplayed().performClick()
        assertEquals("Tools & Utilities", selectedCategory)
    }

    @Test
    fun sourceTransparencyScreen_rendersAndTogglesInDarkTheme() {
        val sampleSources = listOf(
            RegisteredSourceEntry(
                sourceId = StoreSourceIds.FDROID,
                displayName = "F-Droid",
                description = "Official FOSS repository",
                baseUrl = "https://f-droid.org/",
                category = SourceCategory.OPEN_SOURCE_REPO,
                trustLevel = SourceTrustLevel.HIGH_OFFICIAL,
                supportedClassifications = setOf(AppClassification.GENUINE),
                capabilities = setOf(ConnectorCapability.CATALOGUE_SYNC, ConnectorCapability.DIRECT_DOWNLOAD),
                availabilityStatus = SourceStatus.AVAILABLE,
                itemCount = 42,
            ),
            RegisteredSourceEntry(
                sourceId = StoreSourceIds.APKPURE,
                displayName = "APKPure",
                description = "Blocked portal",
                baseUrl = "https://apkpure.com/",
                category = SourceCategory.RESTRICTED_PORTAL,
                trustLevel = SourceTrustLevel.UNSUPPORTED,
                supportedClassifications = setOf(AppClassification.GENUINE),
                capabilities = setOf(ConnectorCapability.EXTERNAL_PAGE_HANDOFF),
                availabilityStatus = SourceStatus.UNSUPPORTED,
                canToggleEnabled = false,
                limitations = "HTTP 403 / Cloudflare protection.",
            ),
        )
        var toggledSource = ""
        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.DARK) {
                SourceTransparencyScreen(
                    sources = sampleSources,
                    refreshingSourceIds = emptySet(),
                    onBack = {},
                    onToggleEnabled = { id, _ -> toggledSource = id },
                    onRefreshSource = {},
                    onRefreshAll = {},
                    onOpenExternalUrl = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("source_transparency_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("source_toggle_${StoreSourceIds.FDROID}").performClick()
        assertEquals(StoreSourceIds.FDROID, toggledSource)
        composeRule.onNodeWithTag("sources_lazy_list").performScrollToNode(hasText("APKPure"))
        composeRule.onNodeWithText("APKPure").assertIsDisplayed()
    }

    @Test
    fun moddedAppsScreen_and_catalogueDetailScreen_renderMetadataAndLiveProgress() {
        val sampleModded = CatalogueApp(
            stableId = "modded:revanced:app.revanced.youtube",
            packageName = "app.revanced.android.youtube",
            name = "YouTube ReVanced",
            summary = "Patched video client",
            versionName = "19.16.39",
            sourceId = StoreSourceIds.REVANCED_MORPHE,
            sourceName = "ReVanced • Orion-Data",
            classification = AppClassification.MODDED,
            patches = listOf("Video ads", "SponsorBlock"),
            supportsDirectDownload = true,
            directDownloadUrl = "https://github.com/example/revanced/releases/download/v1/yt.apk",
        )
        val activeTask = DownloadTask(
            id = "dl_1",
            appId = sampleModded.stableId,
            appName = sampleModded.name,
            packageName = sampleModded.packageName,
            version = "19.16.39",
            url = sampleModded.directDownloadUrl,
            fileName = "yt.apk",
            filePath = "/tmp/yt.apk",
            status = DownloadStatus.DOWNLOADING,
            downloadedBytes = 5_000_000L,
            totalBytes = 10_000_000L,
            speedBytesPerSec = 1_000_000L,
        )
        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.DARK) {
                CatalogueAppDetailScreen(
                    app = sampleModded,
                    downloadTask = activeTask,
                    isResolving = false,
                    errorText = null,
                    onBack = {},
                    onDownload = {},
                    onInstallTask = {},
                    onOpenExternalUrl = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("catalogue_app_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Source Page").assertDoesNotExist()
        composeRule.onNodeWithTag("detail_download_progress_card").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_lazy_list").performScrollToNode(hasText("Included Patches (2)"))
        composeRule.onNodeWithText("Included Patches (2)").assertIsDisplayed()
    }

    @Test
    fun moddedAppsScreen_usesCollectionDropdownWithoutBadges() {
        val sampleModded = CatalogueApp(
            stableId = "modded:revanced:app.revanced.youtube",
            packageName = "app.revanced.android.youtube",
            name = "YouTube ReVanced",
            summary = "Patched video client",
            versionName = "19.16.39",
            sourceId = StoreSourceIds.REVANCED_MORPHE,
            sourceName = "ReVanced • Orion-Data",
            classification = AppClassification.MODDED,
            patches = listOf("Video ads", "SponsorBlock"),
            supportsDirectDownload = true,
            directDownloadUrl = "https://github.com/example/revanced/releases/download/v1/yt.apk",
        )
        var selectedCollection: ModCollectionFilter? = null
        composeRule.setContent {
            ZenqStoreTheme(themeMode = ThemeMode.LIGHT) {
                ModdedAppsScreen(
                    state = MarketplaceCatalogueState(
                        classification = AppClassification.MODDED,
                        apps = listOf(sampleModded),
                    ),
                    downloads = emptyList(),
                    resolvingIds = emptySet(),
                    downloadErrors = emptyMap(),
                    onRefresh = {},
                    onSearch = {},
                    onSelectCategory = {},
                    onSelectModCollection = { selectedCollection = it },
                    onOpenDetail = {},
                    onDownload = {},
                    onInstallTask = {},
                    onOpenExternalUrl = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("modded_apps_screen").assertIsDisplayed()
        composeRule.onNodeWithText("YouTube ReVanced").assertIsDisplayed()
        composeRule.onNodeWithText("MODDED").assertDoesNotExist()
        composeRule.onNodeWithText("2 patches").assertDoesNotExist()
        composeRule.onNodeWithText("All Mods").assertDoesNotExist()

        composeRule.onNodeWithTag("modded_apps_screen_collection_dropdown").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("modded_apps_screen_collection_revanced").assertIsDisplayed().performClick()
        assertEquals(ModCollectionFilter.REVANCED, selectedCollection)
    }
}
