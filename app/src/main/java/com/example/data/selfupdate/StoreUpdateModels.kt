package com.example.data.selfupdate

import androidx.compose.runtime.Immutable

enum class StoreUpdateStage {
    IDLE,
    CHECKING,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    INSTALLER_OPENED,
    INSTALLATION_PENDING,
    INSTALLED,
    FAILED,
}

@Immutable
data class StoreReleaseInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Long?,
    val releaseName: String,
    val releaseNotes: String,
    val publishedAt: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val expectedSha256: String,
    val htmlUrl: String,
    val etag: String = "",
    val lastModified: String = "",
) {
    val displayVersion: String
        get() = versionName.ifBlank { tagName.removePrefix("v").removePrefix("V") }

    val uniqueKey: String
        get() = "${versionCode ?: 0L}:$displayVersion:$tagName"
}

@Immutable
data class VerifiedApkMeta(
    val releaseKey: String,
    val filePath: String,
    val fileSize: Long,
    val lastModifiedMs: Long,
    val sha256: String,
    val versionCode: Long,
    val versionName: String,
)

@Immutable
data class PendingStoreInstall(
    val releaseKey: String,
    val targetVersionCode: Long,
    val targetVersionName: String,
    val filePath: String,
    val stage: String,
    val openedAt: Long,
    val release: StoreReleaseInfo,
)

sealed interface StoreUpdateCheckStatus {
    data object Idle : StoreUpdateCheckStatus
    data object Checking : StoreUpdateCheckStatus
    data class UpToDate(
        val installedVersionName: String,
        val installedVersionCode: Long,
        val checkedAt: Long,
        val isFromCache: Boolean = false,
    ) : StoreUpdateCheckStatus

    data class UpdateAvailable(
        val release: StoreReleaseInfo,
        val installedVersionName: String,
        val installedVersionCode: Long,
        val checkedAt: Long,
        val isDismissed: Boolean,
        val isFromCache: Boolean = false,
    ) : StoreUpdateCheckStatus

    data class Error(
        val message: String,
        val checkedAt: Long,
        val isRateLimited: Boolean = false,
        val retryAtMs: Long = 0L,
        val cachedRelease: StoreReleaseInfo? = null,
        val lastSuccessfulCheckAt: Long = 0L,
    ) : StoreUpdateCheckStatus
}

sealed interface StoreDownloadState {
    data object Idle : StoreDownloadState
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
        val progress: Float,
    ) : StoreDownloadState

    data object Verifying : StoreDownloadState
    data class ReadyToInstall(
        val filePath: String,
        val release: StoreReleaseInfo,
    ) : StoreDownloadState

    data class InstallerOpened(
        val filePath: String,
        val release: StoreReleaseInfo,
    ) : StoreDownloadState

    data class InstallationPending(
        val filePath: String,
        val release: StoreReleaseInfo,
        val message: String,
        val wasCancelled: Boolean = false,
    ) : StoreDownloadState

    data class Installed(
        val release: StoreReleaseInfo,
        val installedVersionCode: Long,
    ) : StoreDownloadState

    data class Failed(
        val message: String,
        val canRetry: Boolean = true,
        val cachedFilePath: String = "",
        val release: StoreReleaseInfo? = null,
    ) : StoreDownloadState
}

sealed interface StoreApkValidationResult {
    data class Valid(
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val filePath: String,
    ) : StoreApkValidationResult

    data class Invalid(val reason: String) : StoreApkValidationResult
}
