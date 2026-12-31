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
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
            prefs.updateDismissedStoreUpdateKey("")
            prefs.updateLastNotifiedStoreUpdateKey("")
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
        val repo = StoreUpdateRepository(context, client, prefs, notifier, validator)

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
}
