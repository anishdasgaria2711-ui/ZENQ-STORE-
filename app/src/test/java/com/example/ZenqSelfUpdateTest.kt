package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.branding.BrandConfig
import com.example.data.local.ZenqPreferences
import com.example.data.network.NetworkClient
import com.example.data.selfupdate.StoreApkValidationResult
import com.example.data.selfupdate.StoreApkValidator
import com.example.data.selfupdate.StoreDownloadState
import com.example.data.selfupdate.StoreReleaseInfo
import com.example.data.selfupdate.StoreUpdateCheckStatus
import com.example.data.selfupdate.StoreUpdateNotifier
import com.example.data.selfupdate.StoreUpdateRepository
import com.example.data.selfupdate.StoreUpdateWorker
import com.example.data.selfupdate.VerifiedApkMeta
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqSelfUpdateTest {

    private lateinit var context: Context
    private lateinit var prefs: ZenqPreferences
    private lateinit var notifier: StoreUpdateNotifier
    private lateinit var validator: StoreApkValidator

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Application>()
        prefs = ZenqPreferences(context)
        notifier = StoreUpdateNotifier(context)
        validator = StoreApkValidator(context)
        runBlocking {
            prefs.updateLastStoreUpdateCheckAt(0L)
            prefs.updateLastStoreUpdateAttemptAt(0L)
            prefs.updateStoreUpdateRateLimit(0L, "")
            prefs.updateStoreMetadataBranchMissingUntilMs(0L)
            prefs.updateDismissedStoreUpdateKey("")
            prefs.updateLastNotifiedStoreUpdateKey("")
            prefs.updateCachedStoreReleaseJson("")
            prefs.updateVerifiedStoreApkMetaJson("")
            prefs.updatePendingStoreInstallJson("")
        }
    }

    private fun response(
        request: okhttp3.Request,
        code: Int,
        body: String,
        contentType: String = "application/json",
    ): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 200..299) "OK" else "ERR")
        .header("Content-Type", contentType)
        .body(body.toResponseBody(contentType.toMediaType()))
        .build()

    private fun bytesResponse(
        request: okhttp3.Request,
        code: Int,
        bytes: ByteArray,
        contentType: String = "application/vnd.android.package-archive",
    ): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("OK")
        .header("Content-Type", contentType)
        .header("Content-Length", bytes.size.toString())
        .body(bytes.toResponseBody(contentType.toMediaType()))
        .build()

    @Test
    fun checkForUpdate_usesReleaseInfoJsonAndDetectsNewerVersionCode() = runBlocking {
        val sha = "a".repeat(64)
        val releaseJson = """
            {
              "tag_name": "v1.0.2",
              "name": "ZENQ STORE v1.0.2",
              "body": "Fallback body",
              "published_at": "2026-12-31T00:00:00Z",
              "html_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/tag/v1.0.2",
              "assets": [
                {
                  "name": "Zenq-Store-latest.apk",
                  "browser_download_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk",
                  "size": 12345678
                },
                {
                  "name": "release-info.json",
                  "browser_download_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/release-info.json",
                  "size": 450
                }
              ]
            }
        """.trimIndent()
        val infoJson = """
            {
              "schemaVersion": 1,
              "packageName": "${BrandConfig.APPLICATION_ID}",
              "versionName": "1.0.2",
              "versionCode": 42,
              "tag": "v1.0.2",
              "name": "ZENQ STORE v1.0.2",
              "publishedAt": "2026-12-31T00:00:00Z",
              "assetName": "Zenq-Store-latest.apk",
              "downloadUrl": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk",
              "sizeBytes": 12345678,
              "sha256": "$sha",
              "notes": "Improved self-update reliability."
            }
        """.trimIndent()

        val client = NetworkClient(context, Interceptor { chain ->
            val url = chain.request().url.toString()
            when {
                url.endsWith("release-info.json") -> response(chain.request(), 200, infoJson)
                else -> response(chain.request(), 200, releaseJson)
            }
        })
        val repo = StoreUpdateRepository(context, client, prefs, notifier, validator)

        val status = repo.checkForUpdate(
            notifyUser = false,
            bypassCache = true,
            installedVersionNameOverride = "1.0.0",
            installedVersionCodeOverride = 10L,
        )
        assertTrue(status is StoreUpdateCheckStatus.UpdateAvailable)
        val avail = status as StoreUpdateCheckStatus.UpdateAvailable
        assertEquals("1.0.2", avail.release.versionName)
        assertEquals(42L, avail.release.versionCode)
        assertEquals(sha, avail.release.expectedSha256)
        assertEquals("Improved self-update reliability.", avail.release.releaseNotes)
        assertFalse(avail.isDismissed)
    }

    @Test
    fun checkForUpdate_fallsBackToReleaseBodyVersionCodeAndSha() = runBlocking {
        val sha = "c".repeat(64)
        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "ZENQ STORE v1.0.1",
              "body": "**Version Code**: `25`\n$sha  Zenq-Store-latest.apk",
              "published_at": "2026-12-30T12:00:00Z",
              "assets": [
                {
                  "name": "Zenq-Store-latest.apk",
                  "browser_download_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk",
                  "size": 9000000
                }
              ]
            }
        """.trimIndent()
        val client = NetworkClient(context, Interceptor { chain ->
            response(chain.request(), 200, releaseJson)
        })
        val repo = StoreUpdateRepository(context, client, prefs, notifier, validator)

        val older = repo.checkForUpdate(
            bypassCache = true,
            installedVersionNameOverride = "1.0.0",
            installedVersionCodeOverride = 20L,
        )
        assertTrue(older is StoreUpdateCheckStatus.UpdateAvailable)
        val avail = older as StoreUpdateCheckStatus.UpdateAvailable
        assertEquals(25L, avail.release.versionCode)
        assertEquals(sha, avail.release.expectedSha256)

        val same = repo.checkForUpdate(
            bypassCache = true,
            installedVersionNameOverride = "1.0.1",
            installedVersionCodeOverride = 25L,
        )
        assertTrue(same is StoreUpdateCheckStatus.UpToDate)
    }

    @Test
    fun dismissUpdate_hidesCurrentReleaseButShowsNewerRelease() = runBlocking {
        var remoteCode = 20L
        var remoteVer = "1.0.2"
        val client = NetworkClient(context, Interceptor { chain ->
            val json = """
                {
                  "tag_name": "v$remoteVer",
                  "name": "ZENQ STORE v$remoteVer",
                  "body": "Version Code: $remoteCode",
                  "assets": [
                    {
                      "name": "Zenq-Store-latest.apk",
                      "browser_download_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk",
                      "size": 5000000
                    }
                  ]
                }
            """.trimIndent()
            response(chain.request(), 200, json)
        })
        val repo = StoreUpdateRepository(context, client, prefs, notifier, validator)

        val first = repo.checkForUpdate(bypassCache = true, installedVersionNameOverride = "1.0.0", installedVersionCodeOverride = 10L)
            as StoreUpdateCheckStatus.UpdateAvailable
        assertFalse(first.isDismissed)

        repo.dismissUpdate(first.release)
        val recheck = repo.checkForUpdate(bypassCache = true, installedVersionNameOverride = "1.0.0", installedVersionCodeOverride = 10L)
            as StoreUpdateCheckStatus.UpdateAvailable
        assertTrue(recheck.isDismissed)

        remoteCode = 21L
        remoteVer = "1.0.3"
        val newer = repo.checkForUpdate(bypassCache = true, installedVersionNameOverride = "1.0.0", installedVersionCodeOverride = 10L)
            as StoreUpdateCheckStatus.UpdateAvailable
        assertFalse(newer.isDismissed)
    }

    @Test
    fun checkForUpdate_returnsFriendlyErrorOnNetworkFailure() = runBlocking {
        val client = NetworkClient(context, Interceptor {
            throw IOException("offline")
        })
        val repo = StoreUpdateRepository(context, client, prefs, notifier, validator)
        val status = repo.checkForUpdate(bypassCache = true)
        assertTrue(status is StoreUpdateCheckStatus.Error)
        assertEquals("Unable to check for updates. Please try again.", (status as StoreUpdateCheckStatus.Error).message)
    }

    @Test
    fun trustedDownloadUrl_acceptsOnlyExpectedGitHubHostsAndRejectsOthers() = runBlocking {
        assertTrue(
            StoreUpdateRepository.isTrustedDownloadUrl(
                "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk"
            )
        )
        assertTrue(
            StoreUpdateRepository.isTrustedDownloadUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/12345"
            )
        )
        assertTrue(
            StoreUpdateRepository.isTrustedDownloadUrl(
                "https://release-assets.githubusercontent.com/github-production-release-asset/12345"
            )
        )
        assertFalse(
            StoreUpdateRepository.isTrustedDownloadUrl(
                "http://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk"
            )
        )
        assertFalse(
            StoreUpdateRepository.isTrustedDownloadUrl(
                "https://evil.example.com/Zenq-Store-latest.apk"
            )
        )
        assertFalse(
            StoreUpdateRepository.isTrustedDownloadUrl(
                "https://github.com/someone-else/other-repo/releases/latest/download/Zenq-Store-latest.apk"
            )
        )

        val client = NetworkClient(context, Interceptor { chain ->
            response(chain.request(), 200, "{}")
        })
        val repo = StoreUpdateRepository(context, client, prefs, notifier, validator)
        val untrusted = StoreReleaseInfo(
            tagName = "v9.9.9",
            versionName = "9.9.9",
            versionCode = 999L,
            releaseName = "Evil",
            releaseNotes = "",
            publishedAt = "",
            assetName = "Zenq-Store-latest.apk",
            downloadUrl = "https://evil.example.com/Zenq-Store-latest.apk",
            sizeBytes = 1024L,
            expectedSha256 = "",
            htmlUrl = "",
        )
        val result = repo.downloadAndVerify(untrusted)
        assertTrue(result is StoreDownloadState.Failed)
        assertFalse((result as StoreDownloadState.Failed).canRetry)
    }

    @Test
    fun downloadAndVerify_rejectsSha256MismatchAndCorruptZip() = runBlocking {
        val fakePayload = "not-a-valid-zip-apk".toByteArray()
        val client = NetworkClient(context, Interceptor { chain ->
            bytesResponse(chain.request(), 200, fakePayload)
        })
        val repo = StoreUpdateRepository(context, client, prefs, notifier, validator)

        val shaMismatchRelease = StoreReleaseInfo(
            tagName = "v2.0.0",
            versionName = "2.0.0",
            versionCode = 100L,
            releaseName = "v2.0.0",
            releaseNotes = "",
            publishedAt = "",
            assetName = "Zenq-Store-latest.apk",
            downloadUrl = "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk",
            sizeBytes = fakePayload.size.toLong(),
            expectedSha256 = "0".repeat(64),
            htmlUrl = "",
        )
        val shaRes = repo.downloadAndVerify(shaMismatchRelease)
        assertTrue(shaRes is StoreDownloadState.Failed)
        assertTrue((shaRes as StoreDownloadState.Failed).message.contains("SHA-256"))

        val corruptRes = repo.downloadAndVerify(shaMismatchRelease.copy(expectedSha256 = ""))
        assertTrue(corruptRes is StoreDownloadState.Failed)
        assertTrue((corruptRes as StoreDownloadState.Failed).message.contains("not a valid APK"))
    }

    @Test
    fun storeApkValidator_enforcesPackageVersionAndSigningCertCompatibility() {
        val validResult = validator.validateMetadata(
            expectedPackageName = BrandConfig.APPLICATION_ID,
            archivePackageName = BrandConfig.APPLICATION_ID,
            installedVersionCode = 10L,
            archiveVersionCode = 11L,
            installedCertDigests = setOf("certA"),
            archiveCertDigests = setOf("certA"),
            filePath = "/tmp/fake.apk",
            archiveVersionName = "1.0.2",
        )
        assertTrue(validResult is StoreApkValidationResult.Valid)

        val pkgMismatch = validator.validateMetadata(
            expectedPackageName = BrandConfig.APPLICATION_ID,
            archivePackageName = "com.evil.impostor",
            installedVersionCode = 10L,
            archiveVersionCode = 11L,
            installedCertDigests = setOf("certA"),
            archiveCertDigests = setOf("certA"),
            filePath = "/tmp/fake.apk",
        )
        assertTrue(pkgMismatch is StoreApkValidationResult.Invalid)
        assertTrue((pkgMismatch as StoreApkValidationResult.Invalid).reason.contains("Package mismatch"))

        val downgrade = validator.validateMetadata(
            expectedPackageName = BrandConfig.APPLICATION_ID,
            archivePackageName = BrandConfig.APPLICATION_ID,
            installedVersionCode = 10L,
            archiveVersionCode = 10L,
            installedCertDigests = setOf("certA"),
            archiveCertDigests = setOf("certA"),
            filePath = "/tmp/fake.apk",
        )
        assertTrue(downgrade is StoreApkValidationResult.Invalid)
        assertTrue((downgrade as StoreApkValidationResult.Invalid).reason.contains("not newer"))

        val certMismatch = validator.validateMetadata(
            expectedPackageName = BrandConfig.APPLICATION_ID,
            archivePackageName = BrandConfig.APPLICATION_ID,
            installedVersionCode = 10L,
            archiveVersionCode = 12L,
            installedCertDigests = setOf("certA"),
            archiveCertDigests = setOf("certB"),
            filePath = "/tmp/fake.apk",
        )
        assertTrue(certMismatch is StoreApkValidationResult.Invalid)
        assertTrue((certMismatch as StoreApkValidationResult.Invalid).reason.contains("Signing certificate mismatch"))

        val tmpZip = File.createTempFile("valid-structure", ".apk", context.cacheDir)
        try {
            ZipOutputStream(tmpZip.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(byteArrayOf(1, 2, 3, 4))
                zos.closeEntry()
            }
            assertTrue(validator.isValidApkZip(tmpZip))
        } finally {
            tmpZip.delete()
        }
    }

    @Test
    fun checkForUpdate_parsesMarkdownTableVersionCodeWithoutExtraMetadataFetch() = runBlocking {
        val sha = "d".repeat(64)
        var releaseInfoFetchCount = 0
        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "ZENQ STORE Latest (v1.0.18)",
              "body": "## ZENQ STORE v1.0.18\n\nFaster updates\n\n| Field | Value |\n| :--- | :--- |\n| **Version Code** | 18 |\n\n### SHA-256 Checksums\n```text\n$sha  Zenq-Store-latest.apk\n```",
              "published_at": "2026-12-31T08:00:00Z",
              "assets": [
                {
                  "name": "Zenq-Store-latest.apk",
                  "browser_download_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/download/latest/Zenq-Store-latest.apk",
                  "size": 14000000
                },
                {
                  "name": "release-info.json",
                  "browser_download_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/download/latest/release-info.json",
                  "size": 450
                }
              ]
            }
        """.trimIndent()

        val client = NetworkClient(context, Interceptor { chain ->
            if (chain.request().url.toString().endsWith("release-info.json")) {
                releaseInfoFetchCount++
            }
            response(chain.request(), 200, releaseJson)
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            releaseInfoEndpoints = emptyList(),
        )

        val status = repo.checkForUpdate(
            bypassCache = true,
            installedVersionNameOverride = "1.0.15",
            installedVersionCodeOverride = 15L,
        )
        assertTrue(status is StoreUpdateCheckStatus.UpdateAvailable)
        val avail = status as StoreUpdateCheckStatus.UpdateAvailable
        assertEquals("1.0.18", avail.release.versionName)
        assertEquals(18L, avail.release.versionCode)
        assertEquals(sha, avail.release.expectedSha256)
        assertEquals(0, releaseInfoFetchCount)
    }

    @Test
    fun downloadAndVerify_preservesPartialFileAndResumesViaRange() = runBlocking {
        assertTrue(
            StoreUpdateRepository.isTrustedDownloadUrl(
                "https://github-releases.githubusercontent.com/github-production-release-asset/12345"
            )
        )
        val updateDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "store-updates").apply { mkdirs() }
        val partFile = File(updateDir, "${StoreUpdateRepository.SAFE_APK_FILE_NAME}.part")
        val metaFile = File(updateDir, "${StoreUpdateRepository.SAFE_APK_FILE_NAME}.part.meta")
        val targetFile = File(updateDir, StoreUpdateRepository.SAFE_APK_FILE_NAME)
        partFile.delete()
        metaFile.delete()
        targetFile.delete()

        val fullPayload = ByteArray(1024) { (it % 127).toByte() }
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(fullPayload)
            .joinToString("") { "%02x".format(it) }
        val observedRanges = mutableListOf<String?>()
        var callCount = 0

        val client = NetworkClient(context, Interceptor { chain ->
            callCount++
            observedRanges += chain.request().header("Range")
            if (callCount == 1) {
                // Simulate interrupted first download delivering first 400 bytes
                val partial = fullPayload.copyOfRange(0, 400)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "application/vnd.android.package-archive")
                    .header("Content-Length", fullPayload.size.toString())
                    .body(partial.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                    .build()
            } else {
                val remainder = fullPayload.copyOfRange(400, fullPayload.size)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(206)
                    .message("Partial Content")
                    .header("Content-Type", "application/vnd.android.package-archive")
                    .header("Content-Length", remainder.size.toString())
                    .header("Content-Range", "bytes 400-${fullPayload.size - 1}/${fullPayload.size}")
                    .body(remainder.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                    .build()
            }
        })
        val repo = StoreUpdateRepository(context, client, prefs, notifier, validator)
        val release = StoreReleaseInfo(
            tagName = "v1.0.20",
            versionName = "1.0.20",
            versionCode = 20L,
            releaseName = "ZENQ STORE v1.0.20",
            releaseNotes = "",
            publishedAt = "",
            assetName = StoreUpdateRepository.EXPECTED_ASSET_NAME,
            downloadUrl = BrandConfig.ZENQ_LATEST_APK_URL,
            sizeBytes = fullPayload.size.toLong(),
            expectedSha256 = digest,
            htmlUrl = BrandConfig.ZENQ_LATEST_RELEASE_URL,
        )

        // Attempt 1 downloads 400 bytes, retries internally once via Range: bytes=400-, verifies SHA-256,
        // and proceeds to APK structure validation (which rejects synthetic bytes after SHA succeeds).
        val result = repo.downloadAndVerify(release)
        assertTrue(result is StoreDownloadState.Failed)
        assertFalse((result as StoreDownloadState.Failed).message.contains("SHA-256"))
        assertTrue(observedRanges.contains("bytes=400-"))
    }

    @Test
    fun storeUpdateWorker_schedulesAndCancelsIndependently() {
        val config = Configuration.Builder().build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        val wm = WorkManager.getInstance(context)

        StoreUpdateWorker.schedulePeriodicChecks(context)
        val scheduled = wm.getWorkInfosForUniqueWork(StoreUpdateWorker.UNIQUE_WORK_NAME).get()
        assertEquals(1, scheduled.size)
        assertEquals(WorkInfo.State.ENQUEUED, scheduled.first().state)

        StoreUpdateWorker.cancelPeriodicChecks(context)
        val cancelled = wm.getWorkInfosForUniqueWork(StoreUpdateWorker.UNIQUE_WORK_NAME).get()
        assertTrue(cancelled.isEmpty() || cancelled.first().state == WorkInfo.State.CANCELLED)
    }

    @Test
    fun checkForUpdate_usesETagAndHandles304NotModifiedFromCache() = runBlocking {
        val observedIfNoneMatch = mutableListOf<String?>()
        var nowMs = 1_000_000L
        val releaseJson = """
            {
              "tag_name": "v1.0.50",
              "name": "ZENQ STORE v1.0.50",
              "body": "Version Code: 50",
              "published_at": "2026-12-31T08:00:00Z",
              "assets": [
                {
                  "name": "Zenq-Store-latest.apk",
                  "browser_download_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/download/v1.0.50/Zenq-Store-latest.apk",
                  "size": 12000000
                }
              ]
            }
        """.trimIndent()
        val client = NetworkClient(context, Interceptor { chain ->
            val inm = chain.request().header("If-None-Match")
            observedIfNoneMatch += inm
            if (inm == "\"etag-v50\"") {
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(304)
                    .message("Not Modified")
                    .body("".toResponseBody(null))
                    .build()
            } else {
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "application/json")
                    .header("ETag", "\"etag-v50\"")
                    .body(releaseJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { "1.0.10" to 10L },
            clockMs = { nowMs },
            releaseInfoEndpoints = emptyList(),
        )

        val first = repo.checkForUpdate(bypassCache = true)
        assertTrue(first is StoreUpdateCheckStatus.UpdateAvailable)
        assertEquals("1.0.50", (first as StoreUpdateCheckStatus.UpdateAvailable).release.versionName)
        assertEquals(listOf<String?>(null), observedIfNoneMatch)

        // Advance past cooldown (30m) and recheck non-bypassed: should send If-None-Match and reuse cached release on 304
        nowMs += StoreUpdateRepository.AUTO_CHECK_COOLDOWN_MS + 60_000L
        val second = repo.checkForUpdate(bypassCache = false)
        assertTrue(second is StoreUpdateCheckStatus.UpdateAvailable)
        val secondAvail = second as StoreUpdateCheckStatus.UpdateAvailable
        assertEquals("1.0.50", secondAvail.release.versionName)
        assertEquals(50L, secondAvail.release.versionCode)
        assertTrue(secondAvail.isFromCache)
        assertEquals(listOf(null, "\"etag-v50\""), observedIfNoneMatch)
    }

    @Test
    fun checkForUpdate_coalescesConcurrentCallsIntoSingleRequest() = runBlocking {
        val hitCount = AtomicInteger(0)
        val releaseJson = """
            {
              "tag_name": "v1.0.60",
              "name": "ZENQ STORE v1.0.60",
              "body": "Version Code: 60",
              "assets": [
                {
                  "name": "Zenq-Store-latest.apk",
                  "browser_download_url": "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/download/v1.0.60/Zenq-Store-latest.apk",
                  "size": 10000000
                }
              ]
            }
        """.trimIndent()
        val client = NetworkClient(context, Interceptor { chain ->
            hitCount.incrementAndGet()
            Thread.sleep(80L)
            response(chain.request(), 200, releaseJson)
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { "1.0.10" to 10L },
            releaseInfoEndpoints = emptyList(),
        )

        val results = (1..3).map {
            async {
                repo.checkForUpdate(bypassCache = true)
            }
        }.awaitAll()

        assertEquals(1, hitCount.get())
        assertTrue(results.all { it is StoreUpdateCheckStatus.UpdateAvailable })
        assertTrue(results.all { (it as StoreUpdateCheckStatus.UpdateAvailable).release.versionCode == 60L })
    }

    @Test
    fun downloadAndVerify_reusesVerifiedApkMetaWithoutRedownload() = runBlocking {
        val updateDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "store-updates").apply { mkdirs() }
        val apkFile = File(updateDir, StoreUpdateRepository.SAFE_APK_FILE_NAME)
        val payload = ByteArray(512) { 0x42 }
        apkFile.writeBytes(payload)
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(payload)
            .joinToString("") { "%02x".format(it) }

        val release = StoreReleaseInfo(
            tagName = "v1.0.70",
            versionName = "1.0.70",
            versionCode = 70L,
            releaseName = "ZENQ STORE v1.0.70",
            releaseNotes = "",
            publishedAt = "",
            assetName = StoreUpdateRepository.EXPECTED_ASSET_NAME,
            downloadUrl = BrandConfig.ZENQ_LATEST_APK_URL,
            sizeBytes = payload.size.toLong(),
            expectedSha256 = sha,
            htmlUrl = BrandConfig.ZENQ_LATEST_RELEASE_URL,
        )
        val meta = VerifiedApkMeta(
            releaseKey = release.uniqueKey,
            filePath = apkFile.absolutePath,
            fileSize = apkFile.length(),
            lastModifiedMs = apkFile.lastModified(),
            sha256 = sha,
            versionCode = 70L,
            versionName = "1.0.70",
        )
        prefs.updateVerifiedStoreApkMetaJson(StoreUpdateRepository.encodeVerifiedApkMeta(meta))

        val networkHits = AtomicInteger(0)
        val client = NetworkClient(context, Interceptor { chain ->
            networkHits.incrementAndGet()
            bytesResponse(chain.request(), 200, payload)
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { "1.0.10" to 10L },
        )

        try {
            val result = repo.downloadAndVerify(
                release = release,
                installedVersionCodeOverride = 10L,
            )
            assertEquals(0, networkHits.get())
            assertTrue(result is StoreDownloadState.ReadyToInstall)
            assertEquals(apkFile.absolutePath, (result as StoreDownloadState.ReadyToInstall).filePath)
        } finally {
            apkFile.delete()
        }
    }

    @Test
    fun installStateMachine_preventsDuplicateLaunchesAndCleansUpAfterInstall() = runBlocking {
        val updateDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "store-updates").apply { mkdirs() }
        val apkFile = File(updateDir, StoreUpdateRepository.SAFE_APK_FILE_NAME)
        apkFile.writeBytes(ByteArray(256) { 1 })

        var installedVersion = "1.0.10" to 10L
        var launchCount = 0
        val release = StoreReleaseInfo(
            tagName = "v1.0.80",
            versionName = "1.0.80",
            versionCode = 80L,
            releaseName = "ZENQ STORE v1.0.80",
            releaseNotes = "",
            publishedAt = "",
            assetName = StoreUpdateRepository.EXPECTED_ASSET_NAME,
            downloadUrl = BrandConfig.ZENQ_LATEST_APK_URL,
            sizeBytes = apkFile.length(),
            expectedSha256 = "",
            htmlUrl = BrandConfig.ZENQ_LATEST_RELEASE_URL,
        )
        val client = NetworkClient(context, Interceptor { chain ->
            response(chain.request(), 200, "{}")
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { installedVersion },
            canRequestPackageInstallsProvider = { true },
            installerLauncher = {
                launchCount++
                Result.success(Unit)
            },
        )

        val firstLaunch = repo.installUpdate(apkFile.absolutePath, forceRetry = false, targetRelease = release)
        assertTrue(firstLaunch.isSuccess)
        assertEquals(1, launchCount)
        assertTrue(repo.downloadState.value is StoreDownloadState.InstallerOpened)

        // Calling installUpdate again without forceRetry must not open a duplicate installer
        val dupLaunch = repo.installUpdate(apkFile.absolutePath, forceRetry = false, targetRelease = release)
        assertTrue(dupLaunch.isSuccess)
        assertEquals(1, launchCount)

        // User cancels installer -> transitions to InstallationPending without deleting APK or relaunching
        repo.notifyInstallCancelled()
        val cancelledState = repo.downloadState.value
        assertTrue(cancelledState is StoreDownloadState.InstallationPending)
        assertTrue((cancelledState as StoreDownloadState.InstallationPending).wasCancelled)
        assertTrue(apkFile.exists())

        // Resuming without completing install must keep InstallationPending and not relaunch
        repo.reconcileAfterReturn()
        assertEquals(1, launchCount)
        assertTrue(repo.downloadState.value is StoreDownloadState.InstallationPending)

        // Device reports upgraded versionCode -> marks Installed, UpToDate, and deletes staged APK
        installedVersion = "1.0.80" to 80L
        repo.reconcileAfterReturn()
        assertTrue(repo.downloadState.value is StoreDownloadState.Installed)
        assertTrue(repo.status.value is StoreUpdateCheckStatus.UpToDate)
        assertFalse(apkFile.exists())
    }

    @Test
    fun checkForUpdate_prefersStaticReleaseInfoJsonAndCaches404OnMetadataBranch() = runBlocking {
        val hitUrls = mutableListOf<String>()
        var nowMs = 2_000_000L
        val validSha = "e".repeat(64)
        val staticInfoJson = """
            {
              "schemaVersion": 1,
              "packageName": "${BrandConfig.APPLICATION_ID}",
              "versionName": "1.0.30",
              "versionCode": 30,
              "tag": "v1.0.30",
              "name": "ZENQ STORE v1.0.30",
              "publishedAt": "2026-12-31T10:00:00Z",
              "assetName": "Zenq-Store-latest.apk",
              "downloadUrl": "${BrandConfig.ZENQ_LATEST_APK_URL}",
              "sizeBytes": 123456,
              "sha256": "$validSha",
              "notes": "Zero API quota check."
            }
        """.trimIndent()
        val client = NetworkClient(context, Interceptor { chain ->
            val url = chain.request().url.toString()
            hitUrls += url
            when (url) {
                BrandConfig.ZENQ_RELEASE_INFO_RAW_URL ->
                    response(chain.request(), 404, "Not Found", "text/plain")
                BrandConfig.ZENQ_RELEASE_INFO_ASSET_URL ->
                    response(chain.request(), 200, staticInfoJson)
                else -> error("Should not fall back to GitHub REST API: $url")
            }
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { "1.0.26" to 26L },
            clockMs = { nowMs },
        )

        val first = repo.checkForUpdate(bypassCache = true)
        assertTrue(first is StoreUpdateCheckStatus.UpdateAvailable)
        assertEquals(30L, (first as StoreUpdateCheckStatus.UpdateAvailable).release.versionCode)
        assertFalse(hitUrls.any { it.contains("api.github.com") })
        assertEquals(
            listOf(BrandConfig.ZENQ_RELEASE_INFO_RAW_URL, BrandConfig.ZENQ_RELEASE_INFO_ASSET_URL),
            hitUrls,
        )

        // Second check after cooldown skips the 404 raw branch during 6h TTL and hits asset endpoint directly.
        hitUrls.clear()
        nowMs += StoreUpdateRepository.AUTO_CHECK_COOLDOWN_MS + 1_000L
        val second = repo.checkForUpdate(bypassCache = false)
        assertTrue(second is StoreUpdateCheckStatus.UpdateAvailable)
        assertEquals(listOf(BrandConfig.ZENQ_RELEASE_INFO_ASSET_URL), hitUrls)
    }

    @Test
    fun checkForUpdate_repeatedOpeningsWithinCooldownReuseCacheWithoutNetworkCalls() = runBlocking {
        val hitCount = AtomicInteger(0)
        val staticInfoJson = """
            {
              "packageName": "${BrandConfig.APPLICATION_ID}",
              "versionName": "1.0.28",
              "versionCode": 28,
              "tag": "v1.0.28",
              "downloadUrl": "${BrandConfig.ZENQ_LATEST_APK_URL}",
              "sha256": "${"a".repeat(64)}"
            }
        """.trimIndent()
        var nowMs = 5_000_000L
        val client = NetworkClient(context, Interceptor { chain ->
            hitCount.incrementAndGet()
            response(chain.request(), 200, staticInfoJson)
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { "1.0.26" to 26L },
            clockMs = { nowMs },
        )

        val first = repo.checkForUpdate(bypassCache = false)
        assertTrue(first is StoreUpdateCheckStatus.UpdateAvailable)
        assertEquals(1, hitCount.get())

        // Simulate reopening Update Center multiple times within the 30-minute cooldown window
        repeat(5) {
            nowMs += 60_000L
            val res = repo.checkForUpdate(bypassCache = false)
            assertTrue(res is StoreUpdateCheckStatus.UpdateAvailable)
        }
        assertEquals(1, hitCount.get())

        // Verify a fresh repository instance also restores cached metadata immediately
        val restoredRepo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { "1.0.26" to 26L },
            clockMs = { nowMs },
        )
        restoredRepo.initialize()
        val restoredStatus = restoredRepo.status.value
        assertTrue(restoredStatus is StoreUpdateCheckStatus.UpdateAvailable)
        assertTrue((restoredStatus as StoreUpdateCheckStatus.UpdateAvailable).isFromCache)
        assertEquals(28L, restoredStatus.release.versionCode)
        assertEquals(1, hitCount.get())
    }

    @Test
    fun checkForUpdate_handles403RateLimitRespectsResetAndRecoversAutomatically() = runBlocking {
        var nowMs = 1_700_000_000_000L
        var return403 = false
        var apiHits = 0
        val releaseJson = """
            {
              "tag_name": "v1.0.29",
              "name": "ZENQ STORE v1.0.29",
              "body": "Version Code: 29",
              "assets": [
                {
                  "name": "Zenq-Store-latest.apk",
                  "browser_download_url": "${BrandConfig.ZENQ_LATEST_APK_URL}",
                  "size": 10000
                }
              ]
            }
        """.trimIndent()
        val client = NetworkClient(context, Interceptor { chain ->
            apiHits++
            if (return403) {
                val resetSec = (nowMs / 1000L) + 900L // 15 min from now
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("Forbidden")
                    .header("X-RateLimit-Remaining", "0")
                    .header("X-RateLimit-Reset", resetSec.toString())
                    .body("{\"message\":\"API rate limit exceeded\"}".toResponseBody("application/json".toMediaType()))
                    .build()
            } else {
                response(chain.request(), 200, releaseJson)
            }
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            latestReleaseApiUrl = "https://api.github.com/repos/${BrandConfig.ZENQ_GITHUB_REPO}/releases/latest",
            releaseInfoEndpoints = emptyList(),
            installedVersionProvider = { "1.0.26" to 26L },
            clockMs = { nowMs },
        )

        // Initial successful check caches v1.0.29 at t = 1_700_000_000_000L
        val initial = repo.checkForUpdate(bypassCache = true)
        assertTrue(initial is StoreUpdateCheckStatus.UpdateAvailable)
        val successTs = prefs.getLastStoreUpdateCheckAt()
        assertEquals(nowMs, successTs)

        // Next forced check hits 403 rate limit
        nowMs += 60_000L
        return403 = true
        val limited = repo.checkForUpdate(bypassCache = true)
        assertTrue(limited is StoreUpdateCheckStatus.Error)
        val limitedErr = limited as StoreUpdateCheckStatus.Error
        assertTrue(limitedErr.isRateLimited)
        assertTrue(limitedErr.retryAtMs > nowMs)
        assertEquals(successTs, limitedErr.lastSuccessfulCheckAt)
        assertEquals(successTs, prefs.getLastStoreUpdateCheckAt()) // Must NOT overwrite last successful check!
        assertEquals(29L, limitedErr.cachedRelease?.versionCode) // Cached release preserved!
        val hitsAfterLimit = apiHits

        // Repeated manual AND background checks during cooldown MUST make zero network requests
        nowMs += 60_000L
        val blockedManual = repo.checkForUpdate(bypassCache = true)
        val blockedBg = repo.checkForUpdate(bypassCache = false)
        assertTrue(blockedManual is StoreUpdateCheckStatus.Error && blockedManual.isRateLimited)
        assertTrue(blockedBg is StoreUpdateCheckStatus.Error && blockedBg.isRateLimited)
        assertEquals(hitsAfterLimit, apiHits)

        // Advance past reset timestamp -> recovers automatically!
        nowMs = limitedErr.retryAtMs + 5_000L
        return403 = false
        val recovered = repo.checkForUpdate(bypassCache = true)
        assertTrue(recovered is StoreUpdateCheckStatus.UpdateAvailable)
        assertEquals(0L, repo.rateLimitUntilMs.value)
        assertEquals(hitsAfterLimit + 1, apiHits)
    }

    @Test
    fun checkForUpdate_handles429RetryAfterWithoutRetryingDuringWindow() = runBlocking {
        var nowMs = 10_000_000L
        var hits = 0
        var return429 = true
        val client = NetworkClient(context, Interceptor { chain ->
            hits++
            if (return429) {
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(429)
                    .message("Too Many Requests")
                    .header("Retry-After", "120")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            } else {
                response(
                    chain.request(),
                    200,
                    """
                    {
                      "packageName": "${BrandConfig.APPLICATION_ID}",
                      "versionName": "1.0.35",
                      "versionCode": 35,
                      "tag": "v1.0.35",
                      "downloadUrl": "${BrandConfig.ZENQ_LATEST_APK_URL}",
                      "sha256": "${"f".repeat(64)}"
                    }
                    """.trimIndent(),
                )
            }
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { "1.0.26" to 26L },
            clockMs = { nowMs },
        )

        val err = repo.checkForUpdate(bypassCache = true) as StoreUpdateCheckStatus.Error
        assertTrue(err.isRateLimited)
        assertEquals(1, hits) // Must NOT retry internally on 429

        nowMs += 60_000L // Still inside 120s Retry-After window
        val stillBlocked = repo.checkForUpdate(bypassCache = true) as StoreUpdateCheckStatus.Error
        assertTrue(stillBlocked.isRateLimited)
        assertEquals(1, hits)

        nowMs += 65_000L // Past 120s Retry-After window
        return429 = false
        val recovered = repo.checkForUpdate(bypassCache = false)
        assertTrue(recovered is StoreUpdateCheckStatus.UpdateAvailable)
        assertEquals(35L, (recovered as StoreUpdateCheckStatus.UpdateAvailable).release.versionCode)
        assertEquals(2, hits)
    }

    @Test
    fun checkForUpdate_offlinePreservesCachedReleaseAndNeverUpdatesLastSuccess() = runBlocking {
        var nowMs = 20_000_000L
        var offline = false
        val infoJson = """
            {
              "packageName": "${BrandConfig.APPLICATION_ID}",
              "versionName": "1.0.31",
              "versionCode": 31,
              "tag": "v1.0.31",
              "downloadUrl": "${BrandConfig.ZENQ_LATEST_APK_URL}",
              "sha256": "${"b".repeat(64)}"
            }
        """.trimIndent()
        val client = NetworkClient(context, Interceptor { chain ->
            if (offline) throw IOException("No internet")
            response(chain.request(), 200, infoJson)
        })
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = client,
            preferences = prefs,
            notifier = notifier,
            validator = validator,
            installedVersionProvider = { "1.0.26" to 26L },
            clockMs = { nowMs },
        )

        val first = repo.checkForUpdate(bypassCache = true)
        assertTrue(first is StoreUpdateCheckStatus.UpdateAvailable)
        val firstSuccessAt = prefs.getLastStoreUpdateCheckAt()

        nowMs += StoreUpdateRepository.AUTO_CHECK_COOLDOWN_MS + 1_000L
        offline = true

        // Background check preserves cached UpdateAvailable with isFromCache = true
        val bgOffline = repo.checkForUpdate(bypassCache = false)
        assertTrue(bgOffline is StoreUpdateCheckStatus.UpdateAvailable)
        assertTrue((bgOffline as StoreUpdateCheckStatus.UpdateAvailable).isFromCache)
        assertEquals(firstSuccessAt, prefs.getLastStoreUpdateCheckAt())

        // Forced check surfaces Error while preserving cachedRelease and lastSuccessfulCheckAt
        val manualOffline = repo.checkForUpdate(bypassCache = true) as StoreUpdateCheckStatus.Error
        assertFalse(manualOffline.isRateLimited)
        assertEquals(firstSuccessAt, manualOffline.lastSuccessfulCheckAt)
        assertEquals(firstSuccessAt, prefs.getLastStoreUpdateCheckAt())
        assertEquals(31L, manualOffline.cachedRelease?.versionCode)
    }

    @Test
    fun parseReleaseInfoJson_rejectsInvalidMetadataAndDetectsValidNewRelease() {
        val validSha = "1".repeat(64)
        val valid = StoreUpdateRepository.parseReleaseInfoJson(
            """
            {
              "packageName": "${BrandConfig.APPLICATION_ID}",
              "versionName": "1.0.40",
              "versionCode": 40,
              "tag": "v1.0.40",
              "downloadUrl": "${BrandConfig.ZENQ_LATEST_APK_URL}",
              "sha256": "$validSha"
            }
            """.trimIndent()
        )
        assertEquals(40L, valid?.versionCode)
        assertEquals("1.0.40", valid?.versionName)

        // Wrong packageName
        assertEquals(
            null,
            StoreUpdateRepository.parseReleaseInfoJson(
                """{"packageName":"com.evil.fake","versionName":"1.0.40","versionCode":40,"downloadUrl":"${BrandConfig.ZENQ_LATEST_APK_URL}","sha256":"$validSha"}"""
            )
        )
        // Untrusted downloadUrl
        assertEquals(
            null,
            StoreUpdateRepository.parseReleaseInfoJson(
                """{"packageName":"${BrandConfig.APPLICATION_ID}","versionName":"1.0.40","versionCode":40,"downloadUrl":"https://evil.example/app.apk","sha256":"$validSha"}"""
            )
        )
        // Malformed sha256
        assertEquals(
            null,
            StoreUpdateRepository.parseReleaseInfoJson(
                """{"packageName":"${BrandConfig.APPLICATION_ID}","versionName":"1.0.40","versionCode":40,"downloadUrl":"${BrandConfig.ZENQ_LATEST_APK_URL}","sha256":"not-a-sha"}"""
            )
        )
        // Garbage JSON
        assertEquals(null, StoreUpdateRepository.parseReleaseInfoJson("{invalid"))
        // Missing version info
        assertEquals(
            null,
            StoreUpdateRepository.parseReleaseInfoJson(
                """{"packageName":"${BrandConfig.APPLICATION_ID}","downloadUrl":"${BrandConfig.ZENQ_LATEST_APK_URL}"}"""
            )
        )
    }
}
