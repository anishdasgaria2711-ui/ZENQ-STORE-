package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import com.example.branding.BrandConfig
import com.example.data.local.ZenqPreferences
import com.example.data.network.NetworkClient
import com.example.data.selfupdate.StoreApkValidator
import com.example.data.selfupdate.StoreDownloadState
import com.example.data.selfupdate.StoreReleaseInfo
import com.example.data.selfupdate.StoreUpdateNotifier
import com.example.data.selfupdate.StoreUpdateRepository
import com.example.domain.InstallState
import com.example.platform.InstallResultReceiver
import com.example.platform.InstallStatusBus
import com.example.platform.PackageCompatibilityChecker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqInstallationFlowTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Application>()
        InstallStatusBus.resetAllForTests()
        tempDir = File(context.cacheDir, "zenq_install_test").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @Test
    fun singleInstallRequestAcquiresOneActiveSession() {
        val acquired = InstallStatusBus.tryAcquireActiveInstall(
            filePath = "/tmp/app.apk",
            packageName = "org.example.app",
            iconUrl = "https://example.com/icon.png",
        )
        assertTrue(acquired)
        assertEquals("https://example.com/icon.png", InstallStatusBus.currentActiveIconUrl())
        InstallStatusBus.updateActiveIdentity(sessionId = 42, packageName = "org.example.app")
        assertEquals(42, InstallStatusBus.currentActiveSessionId())
        assertTrue(InstallStatusBus.hasActiveOrPendingSession())
    }

    @Test
    fun rapidRepeatedTapsForSamePackageOrFileAreRejected() {
        val first = InstallStatusBus.tryAcquireActiveInstall(
            filePath = "/tmp/app_v1.apk",
            packageName = "org.example.rapid",
            iconUrl = "",
        )
        assertTrue(first)
        InstallStatusBus.emit(
            InstallState.Installing(
                packageName = "org.example.rapid",
                appName = "Rapid App",
                message = "Processing installation…",
                progress = -1f,
                stageLabel = "Processing installation",
                filePath = "/tmp/app_v1.apk",
            )
        )

        val duplicateSamePkg = InstallStatusBus.tryAcquireActiveInstall(
            filePath = "/tmp/app_v2.apk",
            packageName = "ORG.EXAMPLE.RAPID",
            iconUrl = "",
        )
        val duplicateSameFile = InstallStatusBus.tryAcquireActiveInstall(
            filePath = "/tmp/app_v1.apk",
            packageName = "org.example.other",
            iconUrl = "",
        )

        assertFalse(duplicateSamePkg)
        assertFalse(duplicateSameFile)
    }

    @Test
    fun singleFlightGuardRemainsActiveAcrossInstallingAndPendingUserAction() {
        assertTrue(
            InstallStatusBus.tryAcquireActiveInstall(
                filePath = "/tmp/single.apk",
                packageName = "org.example.single",
                iconUrl = "",
            )
        )
        InstallStatusBus.updateActiveIdentity(sessionId = 101, packageName = "org.example.single")
        InstallStatusBus.emit(
            InstallState.Installing(
                packageName = "org.example.single",
                appName = "Single",
                message = "Processed — ready for Android installation.",
                progress = 1f,
                stageLabel = "Processed",
                filePath = "/tmp/single.apk",
            )
        )
        assertTrue(InstallStatusBus.hasActiveOrPendingSession())
        assertFalse(
            InstallStatusBus.tryAcquireActiveInstall(
                filePath = "/tmp/another.apk",
                packageName = "org.example.another",
                iconUrl = "",
            )
        )

        val confirmId = InstallStatusBus.registerPendingConfirmIntent(Intent("android.content.pm.action.CONFIRM_INSTALL"))
        InstallStatusBus.emit(
            InstallState.PendingUserAction(
                packageName = "org.example.single",
                appName = "Single",
                confirmationId = confirmId,
                handedOffToSystem = false,
            )
        )
        assertTrue(InstallStatusBus.hasActiveOrPendingSession())
        assertFalse(
            InstallStatusBus.tryAcquireActiveInstall(
                filePath = "/tmp/single.apk",
                packageName = "org.example.single",
                iconUrl = "",
            )
        )
    }

    @Test
    fun pendingConfirmationIntentIsConsumedOnlyOnce() {
        val confirmIntent = Intent("android.content.pm.action.CONFIRM_INSTALL")
        val confirmId = InstallStatusBus.registerPendingConfirmIntent(confirmIntent)
        assertTrue(confirmId > 0L)

        val firstConsume = InstallStatusBus.consumeConfirmIntentOnce(confirmId)
        val secondConsume = InstallStatusBus.consumeConfirmIntentOnce(confirmId)
        val wrongIdConsume = InstallStatusBus.consumeConfirmIntentOnce(confirmId + 1L)

        assertNotNull(firstConsume)
        assertNull(secondConsume)
        assertNull(wrongIdConsume)
    }

    @Test
    fun duplicatePendingBroadcastAfterHandoffDoesNotRelaunchOrResetIntent() {
        val receiver = InstallResultReceiver()
        val firstConfirm = Intent("android.content.pm.action.CONFIRM_INSTALL").putExtra("seq", 1)
        val firstBroadcast = Intent().apply {
            putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
            putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "org.example.handoff")
            putExtra(InstallResultReceiver.EXTRA_APP_NAME, "Handoff App")
            putExtra(Intent.EXTRA_INTENT, firstConfirm)
        }
        receiver.onReceive(context, firstBroadcast)

        val pendingState = InstallStatusBus.state.value as InstallState.PendingUserAction
        assertFalse(pendingState.handedOffToSystem)
        assertNotNull(InstallStatusBus.consumeConfirmIntentOnce(pendingState.confirmationId))
        InstallStatusBus.markConfirmationHandedOff(pendingState.confirmationId)

        val handedOffState = InstallStatusBus.state.value as InstallState.PendingUserAction
        assertTrue(handedOffState.handedOffToSystem)

        // Simulate duplicate STATUS_PENDING_USER_ACTION broadcast after Activity recreation
        val secondConfirm = Intent("android.content.pm.action.CONFIRM_INSTALL").putExtra("seq", 2)
        val duplicateBroadcast = Intent().apply {
            putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
            putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "org.example.handoff")
            putExtra(InstallResultReceiver.EXTRA_APP_NAME, "Handoff App")
            putExtra(Intent.EXTRA_INTENT, secondConfirm)
        }
        receiver.onReceive(context, duplicateBroadcast)

        val afterDuplicate = InstallStatusBus.state.value as InstallState.PendingUserAction
        assertEquals(pendingState.confirmationId, afterDuplicate.confirmationId)
        assertTrue(afterDuplicate.handedOffToSystem)
        assertNull(InstallStatusBus.consumeConfirmIntentOnce(afterDuplicate.confirmationId))
    }

    @Test
    fun statusSuccessClearsActiveSessionAndEmitsSuccess() {
        assertTrue(
            InstallStatusBus.tryAcquireActiveInstall("/tmp/ok.apk", "org.example.ok", "")
        )
        InstallStatusBus.updateActiveIdentity(sessionId = 7, packageName = "org.example.ok")

        InstallResultReceiver().onReceive(
            context,
            Intent().apply {
                putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
                putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "org.example.ok")
                putExtra(InstallResultReceiver.EXTRA_APP_NAME, "OK App")
            }
        )

        val state = InstallStatusBus.state.value
        assertTrue(state is InstallState.Success)
        assertEquals("org.example.ok", (state as InstallState.Success).packageName)
        assertFalse(InstallStatusBus.hasActiveOrPendingSession())
        assertEquals(-1, InstallStatusBus.currentActiveSessionId())
    }

    @Test
    fun statusAbortedClearsSessionMarksRetryableAndPreservesApkFile() {
        val apkFile = File(tempDir, "preserved.apk").apply {
            writeBytes(ByteArray(1024) { 1 })
        }
        assertTrue(
            InstallStatusBus.tryAcquireActiveInstall(apkFile.absolutePath, "org.example.abort", "")
        )
        InstallStatusBus.updateActiveIdentity(sessionId = 19, packageName = "org.example.abort")

        InstallResultReceiver().onReceive(
            context,
            Intent().apply {
                putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED)
                putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "org.example.abort")
                putExtra(InstallResultReceiver.EXTRA_APP_NAME, "Abort App")
                putExtra(InstallResultReceiver.EXTRA_FILE_PATH, apkFile.absolutePath)
            }
        )

        val cancelled = InstallStatusBus.state.value as InstallState.Cancelled
        assertTrue(cancelled.canRetry)
        assertEquals(apkFile.absolutePath, cancelled.filePath)
        assertTrue(apkFile.exists())
        assertFalse(InstallStatusBus.hasActiveOrPendingSession())
    }

    @Test
    fun retryAfterFailureReacquiresSameNativeInstallPath() {
        val apkFile = File(tempDir, "retry.apk").apply {
            writeBytes(ByteArray(512) { 2 })
        }
        assertTrue(
            InstallStatusBus.tryAcquireActiveInstall(apkFile.absolutePath, "org.example.retry", "")
        )
        InstallStatusBus.clearActiveSession(
            InstallState.Failed(
                packageName = "org.example.retry",
                reason = "Cancelled",
                appName = "Retry App",
                filePath = apkFile.absolutePath,
                canRetry = true,
            )
        )

        val retryAcquired = InstallStatusBus.tryAcquireActiveInstall(
            filePath = apkFile.absolutePath,
            packageName = "org.example.retry",
            iconUrl = "",
        )
        assertTrue(retryAcquired)
    }

    @Test
    fun splitApkInvalidFailureProducesClearExplanationAndRetryFlag() {
        val bundleFile = File(tempDir, "split_app.apks").apply {
            writeBytes(ByteArray(512) { 3 })
        }

        InstallResultReceiver().onReceive(
            context,
            Intent().apply {
                putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_INVALID)
                putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, "org.example.split")
                putExtra(InstallResultReceiver.EXTRA_APP_NAME, "Split App")
                putExtra(InstallResultReceiver.EXTRA_FILE_PATH, bundleFile.absolutePath)
                putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "MISSING_SPLIT")
            }
        )

        val failed = InstallStatusBus.state.value as InstallState.Failed
        assertTrue(failed.reason.contains("Split APK installation failed", ignoreCase = true))
        assertTrue(failed.reason.contains("MISSING_SPLIT"))
        assertTrue(failed.canRetry)
    }

    @Test
    fun standardCompatibilityChecksDetectPackageMismatchAndAcceptValidUpgrade() {
        val valid = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "org.example.valid",
            expectedPackageName = "org.example.valid",
            archiveVersionCode = 20L,
            installedVersionCode = 10L,
            archiveCertSha256 = "ABC123",
            installedCertSha256 = "ABC123",
            minSdk = 24,
            deviceSdk = 36,
            requiredBytes = 10L * 1024L * 1024L,
            availableBytes = 200L * 1024L * 1024L,
        )
        assertTrue(valid.isCompatible)

        val mismatch = PackageCompatibilityChecker.verifyCompatibility(
            archivePackageName = "org.evil.impostor",
            expectedPackageName = "org.example.valid",
            archiveVersionCode = 20L,
            installedVersionCode = 10L,
        )
        assertFalse(mismatch.isCompatible)
    }

    @Test
    fun actionViewInstallerFallbackIsDisabledOnStoreUpdateRepository() {
        val repo = StoreUpdateRepository(
            context = context,
            networkClient = NetworkClient(context),
            preferences = ZenqPreferences(context),
            notifier = StoreUpdateNotifier(context),
            validator = StoreApkValidator(context),
        )
        val apkFile = File(tempDir, "zenq_update.apk").apply {
            writeBytes(ByteArray(1024) { 4 })
        }

        val result = repo.launchInstaller(apkFile.absolutePath)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun selfUpdateUsesSingleInstallerAuthorityWithoutActionViewFallback() {
        runBlocking {
            val prefs = ZenqPreferences(context)
            prefs.updatePendingStoreInstallJson("")
            val launchCount = AtomicInteger(0)
            val apkFile = File(tempDir, "zenq_store_update.apk").apply {
                writeBytes(ByteArray(2048) { 5 })
            }
            val release = StoreReleaseInfo(
                tagName = "v1.0.30",
                versionName = "1.0.30",
                versionCode = 999_999L,
                releaseName = "ZENQ STORE v1.0.30",
                releaseNotes = "Update",
                publishedAt = "2027-01-01T00:00:00Z",
                assetName = "zenq-store.apk",
                downloadUrl = "https://github.com/anishdas/zenq-store/releases/download/v1.0.30/zenq-store.apk",
                sizeBytes = apkFile.length(),
                expectedSha256 = "",
                htmlUrl = BrandConfig.ZENQ_LATEST_RELEASE_URL,
            )
            val repo = StoreUpdateRepository(
                context = context,
                networkClient = NetworkClient(context),
                preferences = prefs,
                notifier = StoreUpdateNotifier(context),
                validator = StoreApkValidator(context),
                installedVersionProvider = { "1.0.26" to 26L },
                canRequestPackageInstallsProvider = { true },
                installerLauncher = { file ->
                    assertEquals(apkFile.absolutePath, file.absolutePath)
                    launchCount.incrementAndGet()
                    Result.success(Unit)
                },
            )

            val res = repo.installUpdate(
                filePath = apkFile.absolutePath,
                forceRetry = true,
                targetRelease = release,
            )
            assertTrue(res.isSuccess)
            assertEquals(1, launchCount.get())
            assertTrue(repo.downloadState.value is StoreDownloadState.InstallerOpened)
        }
    }
}
