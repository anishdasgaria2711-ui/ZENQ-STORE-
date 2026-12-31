package com.example.data.selfupdate

import androidx.compose.runtime.Immutable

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
) {
    val displayVersion: String
        get() = versionName.ifBlank { tagName.removePrefix("v").removePrefix("V") }

    val uniqueKey: String
        get() = "${versionCode ?: 0L}:$displayVersion:$tagName"
}

sealed interface StoreUpdateCheckStatus {
    data object Idle : StoreUpdateCheckStatus
    data object Checking : StoreUpdateCheckStatus
    data class UpToDate(
        val installedVersionName: String,
        val installedVersionCode: Long,
        val checkedAt: Long,
    ) : StoreUpdateCheckStatus

    data class UpdateAvailable(
        val release: StoreReleaseInfo,
        val installedVersionName: String,
        val installedVersionCode: Long,
        val checkedAt: Long,
        val isDismissed: Boolean,
    ) : StoreUpdateCheckStatus

    data class Error(
        val message: String,
        val checkedAt: Long,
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

    data class Failed(
        val message: String,
        val canRetry: Boolean = true,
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
