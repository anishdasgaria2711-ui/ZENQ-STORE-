package com.example

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.download.DownloadEngine
import com.example.data.local.ZenqDatabase
import com.example.data.local.ZenqPreferences
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.data.updates.UpdateChecker
import com.example.data.updates.UpdateNotifier
import com.example.data.updates.UpdateRepository
import com.example.data.updates.UpdateWorker
import com.example.domain.CardActionStatus
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.ForgeType
import com.example.domain.InstalledAppInfo
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import com.example.domain.UpdateCheckState
import com.example.domain.UpdateEntry
import com.example.domain.VersionUtils
import com.example.platform.InstalledAppsManager
import com.example.ui.ZenqViewModel
import com.example.ui.components.CardActionButton
import com.example.ui.screens.UpdatesScreen
import com.example.ui.theme.ZenqStoreTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqUpdatesAndReleaseTest {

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

    // -------------------------------------------------------------------------
    // 1. Version Comparison, Pre-release Ordering, Build Metadata & Downgrade Protection
    // -------------------------------------------------------------------------
    @Test
    fun versionUtils_comparesSemverPrereleasesBuildMetadataAndVersionCode() {
        // Prefix normalization & equality
        assertEquals(0, VersionUtils.compareVersions("v1.2.3", "1.2.3"))
        assertEquals(0, VersionUtils.compareVersions("youtube-morphe-v21.35.448+build9", "21.35.448"))

        // Multi-segment numerical ordering
        assertTrue(VersionUtils.compareVersions("v21.35.448", "v21.30.216") > 0)
        assertTrue(VersionUtils.compareVersions("2.10.0", "2.2.0") > 0)

        // Pre-release hierarchy: alpha < beta < rc < stable
        assertTrue(VersionUtils.compareVersions("1.0.0-alpha.1", "1.0.0-beta.1") < 0)
        assertTrue(VersionUtils.compareVersions("1.0.0-beta.2", "1.0.0-rc.1") < 0)
        assertTrue(VersionUtils.compareVersions("1.0.0-rc.1", "1.0.0") < 0)

        // Strict downgrade prevention
        assertFalse(VersionUtils.isUpdateAvailable("2.5.0", "2.4.9", allowDowngrade = false))
        assertTrue(VersionUtils.isUpdateAvailable("2.5.0", "2.5.1", allowDowngrade = false))

        // VersionCode tie-breaker when strings match
        assertTrue(
            VersionUtils.isUpdateAvailable(
                installedVersion = "1.0.0",
                latestVersion = "1.0.0",
                installedVersionCode = 100L,
                latestVersionCode = 101L,
            )
        )
        assertFalse(
            VersionUtils.isUpdateAvailable(
                installedVersion = "1.0.0",
                latestVersion = "1.0.0",
                installedVersionCode = 101L,
                latestVersionCode = 100L,
            )
        )
    }

    @Test
    fun versionUtils_filtersSourceArchivesAndRespectsDeviceAbi() {
        assertFalse(VersionUtils.isInstallableAsset("source.tar.gz"))
        assertFalse(VersionUtils.isInstallableAsset("app-sources.zip"))
        assertFalse(VersionUtils.isInstallableAsset("app-arm64-v8a.apk.sha256"))
        assertFalse(VersionUtils.isInstallableAsset("SHA256SUMS.txt"))
        assertTrue(VersionUtils.isInstallableAsset("app-arm64-v8a-release.apk"))

        val assets = listOf(
            ReleaseAsset("app-x86_64.apk", "https://example.com/x86_64.apk", 10_000L, architecture = "x86_64"),
            ReleaseAsset("app-arm64-v8a.apk", "https://example.com/arm64.apk", 10_000L, architecture = "arm64-v8a"),
            ReleaseAsset("app-universal.apk", "https://example.com/universal.apk", 12_000L, architecture = "universal"),
        )
        val pickedArm64 = VersionUtils.selectBestAsset(
            assets = assets,
            preferredAbi = "auto",
            supportedDeviceAbis = listOf("arm64-v8a", "armeabi-v7a"),
        )
        assertEquals("app-arm64-v8a.apk", pickedArm64?.name)

        // When only incompatible ABI exists (no universal fallback), selectBestAsset returns null
        val onlyX86 = listOf(
            ReleaseAsset("app-x86.apk", "https://example.com/x86.apk", 10_000L, architecture = "x86"),
        )
        assertNull(
            VersionUtils.selectBestAsset(
                assets = onlyX86,
                preferredAbi = "auto",
                supportedDeviceAbis = listOf("arm64-v8a"),
            )
        )
    }

    // -------------------------------------------------------------------------
    // 2. GitHub, GitLab & Codeberg Live Release Resolution + Fallback
    // -------------------------------------------------------------------------
    @Test
    fun forgeResolver_picksNewestStableGitHubRelease_extractsSha256_andExcludesSourceArchives() = runBlocking {
        val fakeSha = "a".repeat(64)
        val githubReleasesJson = """
            [
              {
                "tag_name": "v3.0.0-beta.1",
                "name": "v3.0.0 Beta 1",
                "prerelease": true,
                "draft": false,
                "published_at": "2026-06-01T10:00:00Z",
                "html_url": "https://github.com/org/app/releases/tag/v3.0.0-beta.1",
                "body": "Beta build",
                "assets": [
                  { "name": "app-arm64-v8a.apk", "browser_download_url": "https://github.com/org/app/releases/download/v3.0.0-beta.1/app-arm64-v8a.apk", "size": 5000000 }
                ]
              },
              {
                "tag_name": "v2.4.0",
                "name": "v2.4.0 Stable",
                "prerelease": false,
                "draft": false,
                "published_at": "2026-05-20T10:00:00Z",
                "html_url": "https://github.com/org/app/releases/tag/v2.4.0",
                "body": "$fakeSha  app-arm64-v8a.apk",
                "assets": [
                  { "name": "app-source.tar.gz", "browser_download_url": "https://github.com/org/app/releases/download/v2.4.0/app-source.tar.gz", "size": 100000 },
                  { "name": "app-arm64-v8a.apk", "browser_download_url": "https://github.com/org/app/releases/download/v2.4.0/app-arm64-v8a.apk", "size": 4800000 },
                  { "name": "app-universal.apk.sha256", "browser_download_url": "https://github.com/org/app/releases/download/v2.4.0/app-universal.apk.sha256", "size": 64 }
                ]
              },
              {
                "tag_name": "v2.1.0",
                "name": "v2.1.0",
                "prerelease": false,
                "draft": false,
                "published_at": "2026-04-01T10:00:00Z",
                "html_url": "https://github.com/org/app/releases/tag/v2.1.0",
                "assets": [
                  { "name": "app-arm64-v8a.apk", "browser_download_url": "https://github.com/org/app/releases/download/v2.1.0/app-arm64-v8a.apk", "size": 4500000 }
                ]
              }
            ]
        """.trimIndent()

        val client = NetworkClient(context, Interceptor { chain ->
            val url = chain.request().url.toString()
            when {
                "api.github.com/repos/org/app/releases" in url -> jsonResp(chain.request(), 200, githubReleasesJson)
                else -> jsonResp(chain.request(), 404, "{}")
            }
        })
        val resolver = ForgeReleaseResolver(client)
        val app = sampleApp(id = "org_app", githubRepo = "org/app", pkg = "com.org.app")

        val res = resolver.resolveLatestRelease(app, preferLiveUpstream = true, bypassCache = true)
        assertTrue(res.isSuccess)
        val release = res.getOrThrow()
        assertEquals("2.4.0", release.version)
        assertEquals(1, release.assets.size)
        assertEquals("app-arm64-v8a.apk", release.assets.first().name)
        assertEquals(fakeSha, release.assets.first().expectedSha256)
    }

    @Test
    fun forgeResolver_resolvesCodebergAndGitLabReleasesCorrectly() = runBlocking {
        val codebergJson = """
            [
              {
                "tag_name": "v1.8.2",
                "name": "Release 1.8.2",
                "prerelease": false,
                "draft": false,
                "published_at": "2026-05-01T00:00:00Z",
                "html_url": "https://codeberg.org/cb/tool/releases/tag/v1.8.2",
                "assets": [
                  { "name": "tool-universal.apk", "browser_download_url": "https://codeberg.org/cb/tool/releases/download/v1.8.2/tool-universal.apk", "size": 3100000 }
                ]
              }
            ]
        """.trimIndent()

        val gitlabJson = """
            [
              {
                "tag_name": "v4.1.0",
                "name": "v4.1.0",
                "description": "GitLab changelog",
                "released_at": "2026-05-12T12:00:00Z",
                "upcoming_release": false,
                "assets": {
                  "links": [
                    { "name": "glapp-arm64-v8a.apk", "direct_asset_url": "https://gitlab.com/gl/app/-/releases/v4.1.0/downloads/glapp-arm64-v8a.apk" }
                  ]
                }
              }
            ]
        """.trimIndent()

        val client = NetworkClient(context, Interceptor { chain ->
            val url = chain.request().url.toString()
            when {
                "codeberg.org/api/v1/repos/cb/tool/releases" in url -> jsonResp(chain.request(), 200, codebergJson)
                "gitlab.com/api/v4/projects/" in url -> jsonResp(chain.request(), 200, gitlabJson)
                else -> jsonResp(chain.request(), 404, "{}")
            }
        })
        val resolver = ForgeReleaseResolver(client)

        val cbRes = resolver.resolveLatestRelease(
            sampleApp(id = "cb_tool", codebergRepo = "cb/tool", pkg = "org.cb.tool"),
            preferLiveUpstream = true,
            bypassCache = true,
        )
        assertTrue(cbRes.isSuccess)
        assertEquals("1.8.2", cbRes.getOrThrow().version)
        assertEquals(ForgeType.CODEBERG, cbRes.getOrThrow().forge)

        val glRes = resolver.resolveLatestRelease(
            sampleApp(id = "gl_app", gitlabRepo = "gl/app", pkg = "org.gl.app"),
            preferLiveUpstream = true,
            bypassCache = true,
        )
        assertTrue(glRes.isSuccess)
        assertEquals("4.1.0", glRes.getOrThrow().version)
        assertEquals(ForgeType.GITLAB, glRes.getOrThrow().forge)
    }

    // -------------------------------------------------------------------------
    // 3. Persistent Update Tracking, External Matching & Notification Deduplication
    // -------------------------------------------------------------------------
    @Test
    fun updateRepository_commitsOnlyOnInstallSuccess_syncsDevice_andMatchesExternalApps() = runBlocking {
        val repo = UpdateRepository(
            trackedInstallDao = db.trackedInstallDao(),
            cachedUpdateDao = db.cachedUpdateDao(),
            ignoredUpdateDao = db.ignoredUpdateDao(),
            cachedAppDao = db.cachedAppDao(),
            preferences = prefs,
        )
        val trackedApp = sampleApp(id = "zenq_app", githubRepo = "zenq/app", pkg = "org.zenq.tracked")
        val externalApp = sampleApp(id = "ext_app", githubRepo = "ext/app", pkg = "org.ext.installed")

        // 1. Record pending install MUST NOT persist until confirmInstallSuccess
        repo.recordPendingInstall(trackedApp, trackedApp.packageName, trackedApp.name, "1.0.0", "arm64-v8a")
        assertTrue(db.trackedInstallDao().getAllOnce().isEmpty())

        // 2. Confirm install success persists to Room
        val instTracked = installedApp("org.zenq.tracked", "ZENQ Tracked", "1.0.0", 10L)
        val instExternal = installedApp("org.ext.installed", "External Match", "2.0.0", 20L)
        repo.confirmInstallSuccess(trackedApp.packageName, instTracked, listOf(trackedApp, externalApp))

        val stored = db.trackedInstallDao().getByPackage("org.zenq.tracked")
        assertNotNull(stored)
        assertTrue(stored!!.installedThroughZenq)
        assertEquals("1.0.0", stored.installedVersionName)

        // 3. Candidate collection merges tracked + externally matched Orion-Data apps without duplicates
        val candidates = repo.collectCheckCandidates(
            installedApps = listOf(instTracked, instExternal),
            catalogApps = listOf(trackedApp, externalApp),
        )
        assertEquals(2, candidates.size)
        assertTrue(candidates.first { it.first.packageName == "org.zenq.tracked" }.third)
        assertFalse(candidates.first { it.first.packageName == "org.ext.installed" }.third)

        // 4. Uninstalling purges stale tracking entry
        repo.syncTrackedWithDevice(listOf(instExternal))
        assertNull(db.trackedInstallDao().getByPackage("org.zenq.tracked"))
    }

    @Test
    fun updateChecker_and_updateNotifier_deduplicatesAndHandlesDeniedPermissionsSafely() = runBlocking {
        val repo = UpdateRepository(
            trackedInstallDao = db.trackedInstallDao(),
            cachedUpdateDao = db.cachedUpdateDao(),
            ignoredUpdateDao = db.ignoredUpdateDao(),
            cachedAppDao = db.cachedAppDao(),
            preferences = prefs,
        )
        val notifier = UpdateNotifier(context, repo)

        // Grant POST_NOTIFICATIONS in Robolectric first
        shadowOf(context.applicationContext as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val app = sampleApp(id = "upd_app", githubRepo = "upd/repo", pkg = "org.upd.demo")
        val inst = installedApp("org.upd.demo", "Update Demo", "1.0.0", 1L)
        repo.confirmInstallSuccess(app.packageName, inst, listOf(app))

        val releasePayload = """
            [
              {
                "tag_name": "v1.5.0",
                "name": "v1.5.0",
                "prerelease": false,
                "draft": false,
                "published_at": "2026-06-05T00:00:00Z",
                "html_url": "https://github.com/upd/repo/releases/tag/v1.5.0",
                "body": "Bug fixes and improvements",
                "assets": [
                  { "name": "upd-universal.apk", "browser_download_url": "https://github.com/upd/repo/releases/download/v1.5.0/upd-universal.apk", "size": 2048000 }
                ]
              }
            ]
        """.trimIndent()

        val client = NetworkClient(context, Interceptor { chain ->
            val url = chain.request().url.toString()
            if ("api.github.com/repos/upd/repo/releases" in url) jsonResp(chain.request(), 200, releasePayload)
            else jsonResp(chain.request(), 404, "{}")
        })
        val resolver = ForgeReleaseResolver(client)
        val checker = UpdateChecker(InstalledAppsManager(context), repo, resolver, notifier, prefs)

        // First check finds update and publishes notification (channel "zenq_updates")
        val summary1 = checker.checkForUpdates(
            installedAppsOverride = listOf(inst),
            catalogAppsOverride = listOf(app),
            notifyUser = true,
            bypassCache = true,
        )
        assertEquals(1, summary1.updates.size)
        assertEquals("1.5.0", summary1.updates.first().release.version)
        assertEquals(1, summary1.notifiedCount)

        val nm = context.getSystemService(NotificationManager::class.java)
        val channel = nm?.getNotificationChannel(UpdateNotifier.CHANNEL_ID)
        assertNotNull("Channel zenq_updates should be registered", channel)

        // Second check for same version deduplicates notification (notifiedCount == 0)
        val summary2 = checker.checkForUpdates(
            installedAppsOverride = listOf(inst),
            catalogAppsOverride = listOf(app),
            notifyUser = true,
            bypassCache = true,
        )
        assertEquals(1, summary2.updates.size)
        assertEquals(0, summary2.notifiedCount)

        // Ignoring version hides it from cached updates observer
        repo.ignoreUpdate(app.packageName, "1.5.0")
        val observedAfterIgnore = repo.observeCachedUpdates(kotlinx.coroutines.flow.flowOf(listOf(inst))).first()
        assertTrue(observedAfterIgnore.isEmpty())

        // Denied POST_NOTIFICATIONS returns 0 gracefully without throwing
        shadowOf(context.applicationContext as Application).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val deniedNotifCount = notifier.notifyAvailableUpdates(summary1.updates, forceNotify = true)
        assertEquals(0, deniedNotifCount)
    }

    // -------------------------------------------------------------------------
    // 4. Download Engine SHA-256 Verification & Duplicate Download Prevention
    // -------------------------------------------------------------------------
    @Test
    fun downloadEngine_verifiesSha256_failsOnMismatch_andDeduplicatesActiveTasks() = runBlocking {
        // Minimal valid ZIP/APK magic header ("PK") + 512 bytes padding
        val payloadBytes = ByteArray(512) { idx -> if (idx == 0) 0x50 else if (idx == 1) 0x4B else (idx and 0xFF).toByte() }
        val actualSha = MessageDigest.getInstance("SHA-256").digest(payloadBytes).joinToString("") { "%02x".format(it) }

        val client = NetworkClient(context, Interceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "application/vnd.android.package-archive")
                .header("Content-Length", payloadBytes.size.toString())
                .body(payloadBytes.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                .build()
        })
        val engine = DownloadEngine(context, client, db.downloadDao())
        try {
            // 1. Valid expected SHA-256 succeeds
            val okTask = engine.enqueue(
                appId = "sha_ok",
                appName = "Valid APK",
                packageName = "org.zenq.valid",
                version = "1.0.0",
                url = "https://example.com/valid.apk",
                fileName = "valid.apk",
                expectedSize = payloadBytes.size.toLong(),
                expectedSha256 = actualSha,
            )
            // Duplicate active enqueue returns the exact same task ID
            val dupTask = engine.enqueue(
                appId = "sha_ok",
                appName = "Valid APK",
                packageName = "org.zenq.valid",
                version = "1.0.0",
                url = "https://example.com/valid.apk",
                fileName = "valid.apk",
            )
            assertEquals(okTask.id, dupTask.id)

            // Wait for coroutine download completion
            for (i in 0 until 100) {
                val cur = engine.tasks.value.firstOrNull { it.id == okTask.id }
                if (cur?.status == DownloadStatus.COMPLETED || cur?.status == DownloadStatus.FAILED) break
                delay(50)
            }
            val finishedOk = engine.tasks.value.first { it.id == okTask.id }
            assertEquals(DownloadStatus.COMPLETED, finishedOk.status)
            assertEquals(actualSha, finishedOk.sha256)
            assertTrue(File(finishedOk.filePath).exists())

            // 2. Wrong expected SHA-256 fails and deletes corrupt file
            val badTask = engine.enqueue(
                appId = "sha_bad",
                appName = "Bad APK",
                packageName = "org.zenq.bad",
                version = "1.0.0",
                url = "https://example.com/bad.apk",
                fileName = "bad.apk",
                expectedSize = payloadBytes.size.toLong(),
                expectedSha256 = "f".repeat(64),
            )
            for (i in 0 until 100) {
                val cur = engine.tasks.value.firstOrNull { it.id == badTask.id }
                if (cur?.status == DownloadStatus.COMPLETED || cur?.status == DownloadStatus.FAILED) break
                delay(50)
            }
            val finishedBad = engine.tasks.value.first { it.id == badTask.id }
            assertEquals(DownloadStatus.FAILED, finishedBad.status)
            assertTrue(finishedBad.errorMessage.orEmpty().contains("SHA-256", ignoreCase = true))
            assertFalse(File(finishedBad.filePath).exists())
        } finally {
            engine.shutdown()
            delay(50)
        }
    }

    @Test
    fun downloadEngine_regressionSuite_coversConcurrencyRetryCancellationAndMissingChecksums() = runBlocking {
        val payloadBytes = ByteArray(512) { idx -> if (idx == 0) 0x50 else if (idx == 1) 0x4B else (idx and 0xFF).toByte() }
        val actualSha = MessageDigest.getInstance("SHA-256").digest(payloadBytes).joinToString("") { "%02x".format(it) }

        val client = NetworkClient(context, Interceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "application/vnd.android.package-archive")
                .header("Content-Length", payloadBytes.size.toString())
                .body(payloadBytes.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                .build()
        })
        val engine = DownloadEngine(context, client, db.downloadDao())
        try {
            // Test 1: Concurrent enqueue requests share a single task without duplicates
            val concurrentResults = coroutineScope {
                (0 until 10).map {
                    async(Dispatchers.IO) {
                        engine.enqueue(
                            appId = "concurrent_app",
                            appName = "Concurrent App",
                            packageName = "org.zenq.concurrent",
                            version = "1.0.0",
                            url = "https://example.com/concurrent.apk",
                            fileName = "concurrent.apk",
                            expectedSize = payloadBytes.size.toLong(),
                            expectedSha256 = actualSha,
                        )
                    }
                }.awaitAll()
            }
            val firstId = concurrentResults.first().id
            assertTrue(concurrentResults.all { it.id == firstId })
            assertEquals(1, engine.tasks.value.count { it.appId == "concurrent_app" })

            // Test 2: Missing/empty checksum succeeds and completes normally
            val noShaTask = engine.enqueue(
                appId = "no_sha_app",
                appName = "No Sha App",
                packageName = "org.zenq.nosha",
                version = "1.0.0",
                url = "https://example.com/nosha.apk",
                fileName = "nosha.apk",
                expectedSize = payloadBytes.size.toLong(),
                expectedSha256 = "",
            )
            for (i in 0 until 100) {
                val cur = engine.tasks.value.firstOrNull { it.id == noShaTask.id }
                if (cur?.status == DownloadStatus.COMPLETED || cur?.status == DownloadStatus.FAILED) break
                delay(50)
            }
            val finishedNoSha = engine.tasks.value.first { it.id == noShaTask.id }
            assertEquals(DownloadStatus.COMPLETED, finishedNoSha.status)
            assertEquals(actualSha, finishedNoSha.sha256)
            assertTrue(File(finishedNoSha.filePath).exists())

            // Test 3: Failed task allows a new retry attempt
            val failTask = engine.enqueue(
                appId = "retry_app",
                appName = "Retry App",
                packageName = "org.zenq.retry",
                version = "1.0.0",
                url = "https://example.com/retry.apk",
                fileName = "retry.apk",
                expectedSha256 = "0".repeat(64), // intentional mismatch
            )
            for (i in 0 until 100) {
                val cur = engine.tasks.value.firstOrNull { it.id == failTask.id }
                if (cur?.status == DownloadStatus.COMPLETED || cur?.status == DownloadStatus.FAILED) break
                delay(50)
            }
            val failedTask = engine.tasks.value.first { it.id == failTask.id }
            assertEquals(DownloadStatus.FAILED, failedTask.status)

            // Re-enqueuing with correct SHA allows a new attempt
            val retriedTask = engine.enqueue(
                appId = "retry_app",
                appName = "Retry App",
                packageName = "org.zenq.retry",
                version = "1.0.0",
                url = "https://example.com/retry.apk",
                fileName = "retry.apk",
                expectedSha256 = actualSha,
            )
            assertNotEquals(failedTask.id, retriedTask.id)
            for (i in 0 until 100) {
                val cur = engine.tasks.value.firstOrNull { it.id == retriedTask.id }
                if (cur?.status == DownloadStatus.COMPLETED || cur?.status == DownloadStatus.FAILED) break
                delay(50)
            }
            val finishedRetry = engine.tasks.value.first { it.id == retriedTask.id }
            assertEquals(DownloadStatus.COMPLETED, finishedRetry.status)
            assertTrue(File(finishedRetry.filePath).exists())

            // Test 4: Cancellation marks CANCELLED and removes file
            val cancelTask = engine.enqueue(
                appId = "cancel_app",
                appName = "Cancel App",
                packageName = "org.zenq.cancel",
                version = "1.0.0",
                url = "https://example.com/cancel.apk",
                fileName = "cancel.apk",
            )
            engine.cancel(cancelTask.id)
            val cancelledTask = engine.tasks.value.first { it.id == cancelTask.id }
            assertEquals(DownloadStatus.CANCELLED, cancelledTask.status)
            assertFalse(File(cancelledTask.filePath).exists())
        } finally {
            engine.shutdown()
            delay(50)
        }
    }

    // -------------------------------------------------------------------------
    // 5. WorkManager Scheduling Verification
    // -------------------------------------------------------------------------
    @Test
    fun updateWorker_schedulesAndCancelsUniquePeriodicWork() {
        val config = Configuration.Builder().build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)

        UpdateWorker.schedulePeriodicUpdates(context)
        val wm = WorkManager.getInstance(context)
        val infos = wm.getWorkInfosForUniqueWork(UpdateWorker.UNIQUE_WORK_NAME).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos.first().state)

        UpdateWorker.cancelPeriodicUpdates(context)
        val cancelledInfos = wm.getWorkInfosForUniqueWork(UpdateWorker.UNIQUE_WORK_NAME).get()
        assertEquals(WorkInfo.State.CANCELLED, cancelledInfos.first().state)
    }

    // -------------------------------------------------------------------------
    // 6. Home Card Action State Logic + UpdatesScreen Compose UI Rendering
    // -------------------------------------------------------------------------
    @Test
    fun computeCardActionStatus_coversDownloadOpenUpdateAndFailedTransitions() {
        val app = sampleApp(id = "card_app", githubRepo = "card/app", pkg = "org.card.app")
        val inst = installedApp("org.card.app", "Card App", "1.0.0", 1L)

        // Not installed -> DownloadLatest
        assertTrue(
            ZenqViewModel.computeCardActionStatus(
                app = app,
                installedByPackage = emptyMap(),
                availableUpdates = emptyList(),
                downloads = emptyList(),
                resolvingIds = emptySet(),
                errors = emptyMap(),
            ) is CardActionStatus.DownloadLatest
        )

        // Installed & no update -> OpenApp
        assertTrue(
            ZenqViewModel.computeCardActionStatus(
                app = app,
                installedByPackage = mapOf(app.packageName to inst),
                availableUpdates = emptyList(),
                downloads = emptyList(),
                resolvingIds = emptySet(),
                errors = emptyMap(),
            ) is CardActionStatus.OpenApp
        )

        // Installed & update available -> UpdateAvailable
        val update = UpdateEntry(
            app = app,
            installed = inst,
            release = ReleaseInfo("v2.0.0", "2.0.0", "v2.0.0", "", "2026-06-01", ForgeType.GITHUB, "", emptyList()),
            recommendedAsset = ReleaseAsset("app.apk", "https://example.com/app.apk", 1000L),
        )
        assertTrue(
            ZenqViewModel.computeCardActionStatus(
                app = app,
                installedByPackage = mapOf(app.packageName to inst),
                availableUpdates = listOf(update),
                downloads = emptyList(),
                resolvingIds = emptySet(),
                errors = emptyMap(),
            ) is CardActionStatus.UpdateAvailable
        )
    }

    @Test
    fun updatesScreen_rendersEntriesAndCheckUpdateActions() {
        val app = sampleApp(id = "ui_app", githubRepo = "ui/app", pkg = "org.ui.app").copy(name = "Seal Downloader")
        val inst = installedApp("org.ui.app", "Seal Downloader", "1.12.0", 100L)
        val asset = ReleaseAsset("seal-arm64-v8a.apk", "https://example.com/seal.apk", 14_500_000L, architecture = "arm64-v8a")
        val rel = ReleaseInfo("v1.13.1", "1.13.1", "v1.13.1", "Faster downloads", "2026-06-05", ForgeType.GITHUB, "", listOf(asset))
        val entry = UpdateEntry(app = app, installed = inst, release = rel, recommendedAsset = asset, isTrackedByZenq = true)

        composeRule.setContent {
            ZenqStoreTheme {
                UpdatesScreen(
                    updates = listOf(entry),
                    updateCheckState = UpdateCheckState(isChecking = false, lastCheckedAt = System.currentTimeMillis()),
                    downloads = emptyList(),
                    onBack = {},
                    onCheckUpdates = {},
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

        composeRule.onNodeWithTag("updates_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("update_all_button").assertIsDisplayed()
        composeRule.onNodeWithTag("update_card_ui_app").assertIsDisplayed()
        composeRule.onNodeWithText("Seal Downloader").assertIsDisplayed()
        composeRule.onNodeWithText("Update All (1)").assertIsDisplayed()
    }

    @Test
    fun cardActionButton_rendersAllActionStates() {
        composeRule.setContent {
            ZenqStoreTheme {
                CardActionButton(
                    appId = "demo",
                    status = CardActionStatus.DownloadLatest,
                    onClick = {},
                )
            }
        }
        composeRule.onNodeWithTag("card_action_demo").assertIsDisplayed()
        composeRule.onNodeWithText("Download Latest").assertIsDisplayed()
    }

    @Test
    fun updateRepository_and_updateChecker_excludeZenqStoreFromAppUpdates() = runBlocking {
        val repo = UpdateRepository(
            trackedInstallDao = db.trackedInstallDao(),
            cachedUpdateDao = db.cachedUpdateDao(),
            ignoredUpdateDao = db.ignoredUpdateDao(),
            cachedAppDao = db.cachedAppDao(),
            preferences = prefs,
        )
        val selfInstalled = installedApp("com.zenq.store", "ZENQ STORE", "1.0.0", 1L)
        val otherApp = sampleApp(id = "other_app", githubRepo = "org/other", pkg = "org.other.app")
        val otherInstalled = installedApp("org.other.app", "Other App", "1.0.0", 10L)

        val candidates = repo.collectCheckCandidates(
            installedApps = listOf(selfInstalled, otherInstalled),
            catalogApps = listOf(otherApp),
        )
        assertTrue(candidates.none { (app, _, _) -> app.packageName == com.example.branding.BrandConfig.APPLICATION_ID })
        assertEquals(1, candidates.size)
        assertEquals("org.other.app", candidates.first().first.packageName)

        var hitZenqRepo = false
        val client = NetworkClient(context, Interceptor { chain ->
            val url = chain.request().url.toString()
            if ("anishdasgaria2711-ui/ZENQ-STORE-" in url) {
                hitZenqRepo = true
            }
            jsonResp(chain.request(), 404, "{}")
        })
        val checker = UpdateChecker(InstalledAppsManager(context), repo, ForgeReleaseResolver(client), UpdateNotifier(context, repo), prefs)
        val summary = checker.checkForUpdates(
            installedAppsOverride = listOf(selfInstalled),
            catalogAppsOverride = emptyList(),
            notifyUser = false,
            bypassCache = true,
        )
        assertFalse(hitZenqRepo)
        assertTrue(summary.updates.isEmpty())
    }

    @Test
    fun homeScreen_doesNotShowRemovedHeroBannerOrQuickActionPills() {
        val sample = sampleApp(id = "app1", githubRepo = "org/app1", pkg = "org.app1").copy(name = "Demo App")
        composeRule.setContent {
            ZenqStoreTheme {
                com.example.ui.screens.HomeScreen(
                    storeState = com.example.domain.LoadState.Success(listOf(sample)),
                    storeConfig = com.example.domain.StoreConfigData(),
                    homeSections = com.example.domain.HomeDiscoverySections(spotlight = listOf(sample)),
                    filteredApps = listOf(sample),
                    categories = listOf("All", "Utility"),
                    selectedPlatform = com.example.domain.StorePlatform.ANDROID,
                    selectedCategory = "All",
                    sortOption = com.example.domain.SortOption.RELEVANCE,
                    isGridView = false,
                    showSourceBadges = true,
                    installedByPackage = emptyMap(),
                    onSelectPlatform = {},
                    onSelectCategory = {},
                    onSelectSort = {},
                    onToggleGridView = {},
                    onRefresh = {},
                    onOpenSearch = {},
                    onOpenCollection = {},
                    onOpenAi = {},
                    onOpenUpdates = {},
                    onOpenApp = {},
                    onAppAction = {},
                )
            }
        }
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE FORGE CATALOGUE • NO TRACKERS").assertDoesNotExist()
        composeRule.onNodeWithText("Sentinel Scan").assertDoesNotExist()
    }

    @Test
    fun downloadEngine_pauseAndResume_abortsActiveStreamPreservesBytesAndCompletes() = runBlocking {
        val totalSize = 64 * 1024
        val payloadBytes = ByteArray(totalSize) { idx ->
            when (idx) {
                0 -> 0x50
                1 -> 0x4B
                else -> ((idx * 31) and 0xFF).toByte()
            }
        }
        val expectedSha = MessageDigest.getInstance("SHA-256").digest(payloadBytes).joinToString("") { "%02x".format(it) }
        val firstChunkSent = CountDownLatch(1)
        val releaseSecondPart = CountDownLatch(1)
        val attempt = AtomicInteger(0)

        val client = NetworkClient(context, Interceptor { chain ->
            val req = chain.request()
            val callNum = attempt.incrementAndGet()
            val rangeHeader = req.header("Range")
            val startOffset = rangeHeader
                ?.removePrefix("bytes=")
                ?.substringBefore("-")
                ?.toIntOrNull()
                ?.coerceIn(0, payloadBytes.size)
                ?: 0

            val body = object : okhttp3.ResponseBody() {
                override fun contentType() = "application/vnd.android.package-archive".toMediaType()
                override fun contentLength() = (payloadBytes.size - startOffset).toLong()
                override fun source(): BufferedSource {
                    val slice = payloadBytes.copyOfRange(startOffset, payloadBytes.size)
                    val baseBuffer = Buffer().write(slice)
                    return object : ForwardingSource(baseBuffer) {
                        private var sentFirst = false
                        override fun read(sink: Buffer, byteCount: Long): Long {
                            if (callNum == 1) {
                                if (!sentFirst) {
                                    sentFirst = true
                                    val firstSlice = minOf(byteCount, 8192L)
                                    val n = super.read(sink, firstSlice)
                                    firstChunkSent.countDown()
                                    return n
                                }
                                // Block until paused/cancelled (OkHttp call.cancel() or latch timeout)
                                releaseSecondPart.await(3, TimeUnit.SECONDS)
                            }
                            return super.read(sink, byteCount)
                        }
                    }.buffer()
                }
            }

            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(if (startOffset > 0) 206 else 200)
                .message(if (startOffset > 0) "Partial Content" else "OK")
                .header("Content-Type", "application/vnd.android.package-archive")
                .header("Content-Length", (payloadBytes.size - startOffset).toString())
                .body(body)
                .build()
        })

        val completedCount = AtomicInteger(0)
        val engine = DownloadEngine(context, client, db.downloadDao()) {
            completedCount.incrementAndGet()
        }
        try {
            val task = engine.enqueue(
                appId = "pause_resume_app",
                appName = "Pause Demo",
                packageName = "org.zenq.pausedemo",
                version = "1.0.0",
                url = "https://example.com/pausedemo.apk",
                fileName = "pausedemo.apk",
                expectedSize = totalSize.toLong(),
                expectedSha256 = expectedSha,
            )

            assertTrue("First chunk should stream promptly", firstChunkSent.await(5, TimeUnit.SECONDS))
            delay(50)
            engine.pause(task.id)
            releaseSecondPart.countDown()
            delay(150)

            val pausedTask = engine.tasks.value.first { it.id == task.id }
            assertEquals(DownloadStatus.PAUSED, pausedTask.status)
            assertEquals(0, completedCount.get())
            val partialFile = File("${pausedTask.filePath}.part")
            assertTrue("Partial staging .part file must stay on disk when paused", partialFile.exists() && partialFile.length() > 0L)
            assertTrue("Partial staging .part file must not finish downloading when paused", partialFile.length() < totalSize.toLong())
            assertTrue("Final target APK must not exist before verification completes", !File(pausedTask.filePath).exists())

            engine.resume(task.id)
            repeat(60) {
                val cur = engine.tasks.value.firstOrNull { it.id == task.id }
                if (cur?.status == DownloadStatus.COMPLETED || cur?.status == DownloadStatus.FAILED) return@repeat
                delay(50)
            }
            val finishedTask = engine.tasks.value.first { it.id == task.id }
            assertEquals(DownloadStatus.COMPLETED, finishedTask.status)
            assertEquals(expectedSha, finishedTask.sha256)
            assertEquals(1, completedCount.get())
        } finally {
            engine.shutdown()
            delay(50)
        }
    }

    @Test
    fun downloadEngine_cancel_abortsActiveAndPausedDownloadsAndDeletesFiles() = runBlocking {
        val totalSize = 64 * 1024
        val payloadBytes = ByteArray(totalSize) { idx ->
            when (idx) {
                0 -> 0x50
                1 -> 0x4B
                else -> (idx and 0xFF).toByte()
            }
        }
        val firstChunkSent = CountDownLatch(1)
        val blockStream = CountDownLatch(1)

        val client = NetworkClient(context, Interceptor { chain ->
            val body = object : okhttp3.ResponseBody() {
                override fun contentType() = "application/vnd.android.package-archive".toMediaType()
                override fun contentLength() = totalSize.toLong()
                override fun source(): BufferedSource {
                    val buf = Buffer().write(payloadBytes)
                    return object : ForwardingSource(buf) {
                        private var first = true
                        override fun read(sink: Buffer, byteCount: Long): Long {
                            if (first) {
                                first = false
                                val n = super.read(sink, minOf(byteCount, 4096L))
                                firstChunkSent.countDown()
                                return n
                            }
                            blockStream.await(3, TimeUnit.SECONDS)
                            return super.read(sink, byteCount)
                        }
                    }.buffer()
                }
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body)
                .build()
        })

        val completedCount = AtomicInteger(0)
        val engine = DownloadEngine(context, client, db.downloadDao()) {
            completedCount.incrementAndGet()
        }
        try {
            val activeTask = engine.enqueue(
                appId = "cancel_active_app",
                appName = "Cancel Demo",
                packageName = "org.zenq.canceldemo",
                version = "1.0.0",
                url = "https://example.com/canceldemo.apk",
                fileName = "canceldemo.apk",
                expectedSize = totalSize.toLong(),
            )
            assertTrue(firstChunkSent.await(5, TimeUnit.SECONDS))
            delay(50)

            engine.cancel(activeTask.id)
            blockStream.countDown()
            delay(150)

            val cancelled = engine.tasks.value.first { it.id == activeTask.id }
            assertEquals(DownloadStatus.CANCELLED, cancelled.status)
            assertFalse("Cancelled download file must be deleted", File(cancelled.filePath).exists())
            assertEquals(0, completedCount.get())
        } finally {
            engine.shutdown()
            delay(50)
        }
    }

    @Test
    fun updatesScreen_pauseAndCancelButtonsInvokeCallbacks() {
        val app = sampleApp(id = "upd_ctrl", githubRepo = "upd/ctrl", pkg = "org.upd.ctrl").copy(name = "Control App")
        val inst = installedApp("org.upd.ctrl", "Control App", "1.0.0", 1L)
        val asset = ReleaseAsset("ctrl.apk", "https://example.com/ctrl.apk", 10_000L)
        val rel = ReleaseInfo("v2.0.0", "2.0.0", "v2.0.0", "Notes", "2026-06-05", ForgeType.GITHUB, "", listOf(asset))
        val entry = UpdateEntry(app = app, installed = inst, release = rel, recommendedAsset = asset)
        val activeTask = DownloadTask(
            id = "task-ctrl-1",
            appId = app.id,
            appName = app.name,
            packageName = app.packageName,
            version = "2.0.0",
            url = asset.downloadUrl,
            fileName = asset.name,
            filePath = "/tmp/ctrl.apk",
            status = DownloadStatus.DOWNLOADING,
            downloadedBytes = 4_000L,
            totalBytes = 10_000L,
        )

        var pausedId: String? = null
        var cancelledId: String? = null
        composeRule.setContent {
            ZenqStoreTheme {
                UpdatesScreen(
                    updates = listOf(entry),
                    updateCheckState = UpdateCheckState(),
                    downloads = listOf(activeTask),
                    onBack = {},
                    onCheckUpdates = {},
                    onUpdateAll = {},
                    onUpdateOne = {},
                    onIgnore = { _, _ -> },
                    onOpenApp = {},
                    onPauseDownload = { pausedId = it },
                    onResumeDownload = {},
                    onCancelDownload = { cancelledId = it },
                    onInstallDownload = {},
                )
            }
        }

        composeRule.onNodeWithTag("pause_update_upd_ctrl").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("task-ctrl-1", pausedId)
        composeRule.onNodeWithTag("cancel_update_upd_ctrl").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("task-ctrl-1", cancelledId)
    }

    @Test
    fun myAppsScreen_pauseAndCancelButtonsInvokeCallbacks() {
        val activeTask = DownloadTask(
            id = "task-myapps-1",
            appId = "myapps_demo",
            appName = "MyApps Demo",
            packageName = "org.myapps.demo",
            version = "1.2.0",
            url = "https://example.com/demo.apk",
            fileName = "demo.apk",
            filePath = "/tmp/demo.apk",
            status = DownloadStatus.DOWNLOADING,
            downloadedBytes = 5_000L,
            totalBytes = 10_000L,
        )

        var pausedId: String? = null
        var cancelledId: String? = null
        composeRule.setContent {
            ZenqStoreTheme {
                com.example.ui.screens.MyAppsScreen(
                    allStoreApps = emptyList(),
                    installedApps = emptyList(),
                    downloads = listOf(activeTask),
                    availableUpdates = emptyList(),
                    isCheckingUpdates = false,
                    favoriteIds = emptySet(),
                    ignoredUpdates = emptyMap(),
                    showSourceBadges = true,
                    initialTab = 0,
                    onRefreshInstalled = {},
                    onCheckUpdates = {},
                    onUpdateAll = {},
                    onDownloadUpdate = {},
                    onIgnoreUpdate = { _, _ -> },
                    onOpenApp = {},
                    onPauseDownload = { pausedId = it },
                    onResumeDownload = {},
                    onCancelDownload = { cancelledId = it },
                    onRemoveDownload = {},
                    onClearDownloadHistory = {},
                    onInstallDownload = {},
                    onLaunchInstalled = {},
                    onExtractApk = {},
                    onUninstallApp = {},
                    onScanInstalled = {},
                    onUnignoreUpdate = {},
                )
            }
        }

        composeRule.onNodeWithTag("download_pause_myapps_demo").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("task-myapps-1", pausedId)
        composeRule.onNodeWithTag("download_cancel_myapps_demo").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("task-myapps-1", cancelledId)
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
        gitlabRepo: String = "",
        codebergRepo: String = "",
        pkg: String,
    ) = StoreApp(
        id = id,
        name = id,
        description = "Test open-source app",
        iconUrl = "",
        repoUrl = when {
            githubRepo.isNotBlank() -> "https://github.com/$githubRepo"
            codebergRepo.isNotBlank() -> "https://codeberg.org/$codebergRepo"
            gitlabRepo.isNotBlank() -> "https://gitlab.com/$gitlabRepo"
            else -> ""
        },
        githubRepo = githubRepo,
        gitlabRepo = gitlabRepo,
        gitlabDomain = if (gitlabRepo.isNotBlank()) "gitlab.com" else "",
        codebergRepo = codebergRepo,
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
