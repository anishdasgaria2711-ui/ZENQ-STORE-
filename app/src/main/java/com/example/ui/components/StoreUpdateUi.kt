package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.branding.BrandConfig
import com.example.data.selfupdate.StoreApkValidator
import com.example.data.selfupdate.StoreDownloadState
import com.example.data.selfupdate.StoreReleaseInfo
import com.example.data.selfupdate.StoreUpdateCheckStatus
import com.example.domain.VersionUtils
import com.example.ui.motion.ZenqAnimatedProgressBar
import com.example.ui.screens.formatLastChecked
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSafe

/**
 * Dedicated ZENQ STORE self-update tab inside Update Center.
 * Completely independent from catalogue App Updates.
 */
@Composable
fun StoreUpdateSectionContent(
    status: StoreUpdateCheckStatus,
    downloadState: StoreDownloadState,
    lastCheckedAt: Long,
    installedVersionName: String,
    installedVersionCode: Long,
    onCheckNow: () -> Unit,
    onDownloadAndInstall: (StoreReleaseInfo) -> Unit,
    onInstallReady: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUnknownAppsSettings: () -> Unit,
) {
    val isChecking = status is StoreUpdateCheckStatus.Checking
    val activeRetryAtMs = (status as? StoreUpdateCheckStatus.Error)
        ?.takeIf { it.isRateLimited }
        ?.retryAtMs ?: 0L
    var nowMs by remember(activeRetryAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activeRetryAtMs) {
        if (activeRetryAtMs > System.currentTimeMillis()) {
            while (System.currentTimeMillis() < activeRetryAtMs) {
                nowMs = System.currentTimeMillis()
                val remaining = activeRetryAtMs - nowMs
                delay(remaining.coerceIn(1_000L, 15_000L))
            }
            nowMs = System.currentTimeMillis()
        }
    }
    val isInRateLimitCooldown = activeRetryAtMs > nowMs
    val remainingCooldownMin = if (isInRateLimitCooldown) {
        (((activeRetryAtMs - nowMs) + 59_999L) / 60_000L).coerceAtLeast(1L)
    } else 0L
    val effectiveLastSuccessAt = when (status) {
        is StoreUpdateCheckStatus.Error -> status.lastSuccessfulCheckAt.takeIf { it > 0L } ?: lastCheckedAt
        else -> lastCheckedAt
    }
    val refreshStatusLabel = when (status) {
        is StoreUpdateCheckStatus.Checking -> "Status: Checking for updates…"
        is StoreUpdateCheckStatus.Error -> if (status.isRateLimited) {
            if (isInRateLimitCooldown) "Status: Rate limited (retry in ${remainingCooldownMin}m)"
            else "Status: Rate limit window expired — ready to retry"
        } else {
            "Status: Refresh failed"
        }
        is StoreUpdateCheckStatus.UpToDate -> if (status.isFromCache) "Status: Up to date (cached)" else "Status: Up to date"
        is StoreUpdateCheckStatus.UpdateAvailable -> if (status.isFromCache) "Status: Update available (cached)" else "Status: Update available"
        is StoreUpdateCheckStatus.Idle -> null
    }
    val latestKnownRelease = when (status) {
        is StoreUpdateCheckStatus.UpdateAvailable -> status.release
        is StoreUpdateCheckStatus.Error -> status.cachedRelease
        else -> null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("store_updates_tab_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val previewLogo = if (LocalInspectionMode.current) {
                            painterResource(BrandConfig.LogoDrawableRes)
                        } else null
                        AsyncImage(
                            model = BrandConfig.LogoDrawableRes,
                            contentDescription = "${BrandConfig.APP_NAME} icon",
                            placeholder = previewLogo,
                            error = previewLogo,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = BrandConfig.APP_NAME,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Installed: v$installedVersionName (build $installedVersionCode)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Last successful check: ${formatLastChecked(effectiveLastSuccessAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("store_last_successful_check_text"),
                            )
                            if (latestKnownRelease != null) {
                                val knownVer = buildString {
                                    append("v${latestKnownRelease.displayVersion}")
                                    latestKnownRelease.versionCode?.let { append(" (build $it)") }
                                }
                                Text(
                                    text = "Latest known: $knownVer",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("store_latest_known_version_text"),
                                )
                            }
                            if (refreshStatusLabel != null) {
                                Text(
                                    text = refreshStatusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (status is StoreUpdateCheckStatus.Error) StatusDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("store_refresh_status_text"),
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onCheckNow,
                        enabled = !isChecking &&
                            !isInRateLimitCooldown &&
                            downloadState !is StoreDownloadState.Downloading &&
                            downloadState !is StoreDownloadState.Verifying,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("store_check_update_button"),
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                isChecking -> "Checking for updates…"
                                isInRateLimitCooldown -> "Retry available in ${remainingCooldownMin}m"
                                else -> "Check for Updates"
                            }
                        )
                    }
                }
            }
        }

        item {
            when (status) {
                is StoreUpdateCheckStatus.Idle -> {
                    StatusBannerCard(
                        icon = Icons.Rounded.SystemUpdate,
                        tint = MaterialTheme.colorScheme.primary,
                        title = "Ready to check for ZENQ STORE updates",
                        body = "Updates use cached release metadata and verify package & signing compatibility.",
                    )
                }
                is StoreUpdateCheckStatus.Checking -> {
                    StatusBannerCard(
                        icon = Icons.Rounded.SystemUpdate,
                        tint = MaterialTheme.colorScheme.primary,
                        title = "Checking for updates…",
                        body = "Checking cached release metadata for the newest signed ZENQ STORE build.",
                    )
                }
                is StoreUpdateCheckStatus.UpToDate -> {
                    StatusBannerCard(
                        icon = Icons.Rounded.CheckCircle,
                        tint = StatusSafe,
                        title = "You are using the latest version",
                        body = "ZENQ STORE v${status.installedVersionName} (build ${status.installedVersionCode}) is up to date" +
                            if (status.isFromCache) " (cached metadata)." else ".",
                    )
                }
                is StoreUpdateCheckStatus.Error -> {
                    val retryClock = if (isInRateLimitCooldown) {
                        runCatching {
                            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                                .format(java.util.Date(activeRetryAtMs))
                        }.getOrDefault("")
                    } else ""
                    val bannerBody = buildString {
                        append(status.message)
                        if (isInRateLimitCooldown && retryClock.isNotBlank() && !status.message.contains(retryClock)) {
                            append("\nNext check allowed around $retryClock.")
                        }
                        if (status.cachedRelease != null) {
                            append("\nShowing cached release v${status.cachedRelease.displayVersion}.")
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatusBannerCard(
                            icon = Icons.Rounded.Warning,
                            tint = StatusDanger,
                            title = if (status.isRateLimited) "Rate limit reached" else "Unable to check for updates",
                            body = bannerBody,
                            actionLabel = if (isInRateLimitCooldown) "Wait ${remainingCooldownMin}m" else "Retry",
                            onAction = onCheckNow,
                            actionEnabled = !isInRateLimitCooldown && !isChecking,
                        )
                        val cached = status.cachedRelease
                        if (cached != null && com.example.data.selfupdate.StoreUpdateRepository.isNewerRelease(
                                installedVersionName,
                                installedVersionCode,
                                cached,
                            )
                        ) {
                            CachedUpdateAvailableCard(
                                release = cached,
                                installedVersionName = installedVersionName,
                                downloadState = downloadState,
                                onDownloadAndInstall = onDownloadAndInstall,
                                onInstallReady = onInstallReady,
                                onCancelDownload = onCancelDownload,
                                onOpenUnknownAppsSettings = onOpenUnknownAppsSettings,
                            )
                        }
                    }
                }
                is StoreUpdateCheckStatus.UpdateAvailable -> {
                    val release = status.release
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                            .testTag("store_update_available_card"),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                        ),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "A new update is available",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            val latestVersionLabel = buildString {
                                append("v${release.displayVersion}")
                                release.versionCode?.let { append(" (build $it)") }
                            }
                            Text(
                                text = "Installed: v${status.installedVersionName} → Latest: $latestVersionLabel",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = StatusSafe,
                            )

                            val metaParts = buildList {
                                if (release.sizeBytes > 0L) add(VersionUtils.formatBytes(release.sizeBytes))
                                if (release.publishedAt.isNotBlank()) add(release.publishedAt.take(10))
                                add(release.assetName)
                            }
                            Text(
                                text = metaParts.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (release.releaseNotes.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text(
                                        text = release.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                    )
                                }
                            }

                            StoreDownloadControls(
                                release = release,
                                downloadState = downloadState,
                                onDownloadAndInstall = { onDownloadAndInstall(release) },
                                onInstallReady = onInstallReady,
                                onCancelDownload = onCancelDownload,
                                onOpenUnknownAppsSettings = onOpenUnknownAppsSettings,
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Self-updates verify package name, versionCode, SHA-256 checksum, and signing certificate compatibility before opening Android's installer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun CachedUpdateAvailableCard(
    release: StoreReleaseInfo,
    installedVersionName: String,
    downloadState: StoreDownloadState,
    onDownloadAndInstall: (StoreReleaseInfo) -> Unit,
    onInstallReady: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUnknownAppsSettings: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("store_cached_update_available_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Last known update (cached)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            val latestVersionLabel = buildString {
                append("v${release.displayVersion}")
                release.versionCode?.let { append(" (build $it)") }
            }
            Text(
                text = "Installed: v$installedVersionName → Cached latest: $latestVersionLabel",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = StatusSafe,
            )
            StoreDownloadControls(
                release = release,
                downloadState = downloadState,
                onDownloadAndInstall = { onDownloadAndInstall(release) },
                onInstallReady = onInstallReady,
                onCancelDownload = onCancelDownload,
                onOpenUnknownAppsSettings = onOpenUnknownAppsSettings,
            )
        }
    }
}

@Composable
private fun StatusBannerCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionEnabled: Boolean = true,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (actionLabel != null && onAction != null) {
                OutlinedButton(
                    onClick = onAction,
                    enabled = actionEnabled,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun StoreDownloadControls(
    release: StoreReleaseInfo,
    downloadState: StoreDownloadState,
    onDownloadAndInstall: () -> Unit,
    onInstallReady: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUnknownAppsSettings: () -> Unit,
) {
    when (downloadState) {
        is StoreDownloadState.Idle -> {
            Button(
                onClick = onDownloadAndInstall,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("store_download_install_button"),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Download & Install Update")
            }
        }
        is StoreDownloadState.Downloading -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (downloadState.totalBytes > 0L) {
                    ZenqAnimatedProgressBar(progress = downloadState.progress, height = 8.dp)
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                val label = buildString {
                    if (downloadState.totalBytes > 0L) {
                        append("${(downloadState.progress * 100f).toInt()}% • ")
                        append("${VersionUtils.formatBytes(downloadState.downloadedBytes)} / ${VersionUtils.formatBytes(downloadState.totalBytes)}")
                    } else {
                        append("Downloading… ${VersionUtils.formatBytes(downloadState.downloadedBytes)}")
                    }
                    if (downloadState.speedBytesPerSec > 0L) {
                        append(" • ${VersionUtils.formatSpeed(downloadState.speedBytesPerSec)}")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusDanger)
                        Spacer(Modifier.width(4.dp))
                        Text("Cancel", color = StatusDanger)
                    }
                }
            }
        }
        is StoreDownloadState.Verifying -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Verifying APK integrity, versionCode & signing certificate…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        is StoreDownloadState.ReadyToInstall -> {
            Button(
                onClick = { onInstallReady(downloadState.filePath) },
                colors = ButtonDefaults.buttonColors(containerColor = StatusSafe),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("store_install_ready_button"),
            ) {
                Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Install v${release.displayVersion}")
            }
        }
        is StoreDownloadState.InstallerOpened -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Opening Android installer…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("store_installer_opened_button"),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Installer Open…")
                }
            }
        }
        is StoreDownloadState.InstallationPending -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = downloadState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (downloadState.wasCancelled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
                Button(
                    onClick = { onInstallReady(downloadState.filePath) },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusSafe),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("store_retry_install_pending_button"),
                ) {
                    Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (downloadState.wasCancelled) "Install Update" else "Retry Install")
                }
            }
        }
        is StoreDownloadState.Installed -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .testTag("store_update_installed_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = StatusSafe,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Installed v${downloadState.release.displayVersion}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = StatusSafe,
                )
            }
        }
        is StoreDownloadState.Failed -> {
            val context = LocalContext.current
            val needsPerm = downloadState.message.contains("unknown apps", ignoreCase = true)
            val isCertMismatch = downloadState.message.contains("Signing certificate mismatch", ignoreCase = true)
            val hasCachedApk = downloadState.cachedFilePath.isNotBlank()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = downloadState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusDanger,
                )
                if (isCertMismatch) {
                    Text(
                        text = "One-time switch required: Android cannot update an app signed with a different key (such as an older test or preview build). Uninstall this copy once and install the latest release from GitHub — future updates will then install automatically inside ZENQ STORE.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (needsPerm) {
                        Button(
                            onClick = onOpenUnknownAppsSettings,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Text("Open Settings")
                        }
                        OutlinedButton(
                            onClick = {
                                if (hasCachedApk) {
                                    onInstallReady(downloadState.cachedFilePath)
                                } else {
                                    onDownloadAndInstall()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("store_retry_install_button"),
                        ) {
                            Text("Retry Install")
                        }
                    } else if (isCertMismatch) {
                        val releaseUrl = release.htmlUrl.ifBlank { BrandConfig.ZENQ_LATEST_RELEASE_URL }
                        Button(
                            onClick = {
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(releaseUrl))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(intent)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("store_open_release_page_button"),
                        ) {
                            Text("Open Release Page")
                        }
                    } else if (downloadState.canRetry) {
                        Button(
                            onClick = {
                                if (hasCachedApk) {
                                    onInstallReady(downloadState.cachedFilePath)
                                } else {
                                    onDownloadAndInstall()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("store_retry_failed_button"),
                        ) {
                            Text(if (hasCachedApk) "Retry Install" else "Retry Download")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Separate, prominent banner shown on HomeScreen strictly when ZENQ STORE itself has a newer
 * verified GitHub release (never mixed with normal App Updates).
 */
@Composable
fun HomeStoreUpdateBanner(
    release: StoreReleaseInfo,
    installedVersionName: String,
    onOpenStoreUpdate: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onOpenStoreUpdate,
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_store_update_banner"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ZENQ STORE v${release.displayVersion} available",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Installed: v$installedVersionName • Tap to download & install",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onDismiss) {
                Text("Later")
            }
        }
    }
}

/**
 * Clean Material 3 self-update dialog presented when a newer ZENQ STORE GitHub Release is detected.
 */
@Composable
fun StoreUpdateDialog(
    update: StoreUpdateCheckStatus.UpdateAvailable,
    downloadState: StoreDownloadState,
    onDownloadAndInstall: () -> Unit,
    onInstallReady: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUnknownAppsSettings: () -> Unit,
    onLater: () -> Unit,
) {
    val release = update.release
    AlertDialog(
        onDismissRequest = {
            if (downloadState !is StoreDownloadState.Downloading && downloadState !is StoreDownloadState.Verifying) {
                onLater()
            }
        },
        icon = {
            Icon(
                Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp),
            )
        },
        title = {
            Text(
                text = "New Update Available!",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Your ${BrandConfig.APP_NAME} has a newer version available.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Installed version: v${update.installedVersionName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val latestLabel = buildString {
                            append("v${release.displayVersion}")
                            release.versionCode?.let { append(" (build $it)") }
                        }
                        Text(
                            text = "Latest version: $latestLabel",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = StatusSafe,
                        )
                        if (release.sizeBytes > 0L) {
                            Text(
                                text = "Update size: ${VersionUtils.formatBytes(release.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (release.releaseNotes.isNotBlank()) {
                    Text(
                        text = release.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (downloadState !is StoreDownloadState.Idle) {
                    StoreDownloadControls(
                        release = release,
                        downloadState = downloadState,
                        onDownloadAndInstall = onDownloadAndInstall,
                        onInstallReady = onInstallReady,
                        onCancelDownload = onCancelDownload,
                        onOpenUnknownAppsSettings = onOpenUnknownAppsSettings,
                    )
                }
            }
        },
        confirmButton = {
            when (downloadState) {
                is StoreDownloadState.Idle -> {
                    Button(
                        onClick = onDownloadAndInstall,
                        modifier = Modifier.testTag("store_dialog_download_install"),
                    ) {
                        Text("Download & Install")
                    }
                }
                is StoreDownloadState.ReadyToInstall -> {
                    Button(
                        onClick = { onInstallReady(downloadState.filePath) },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusSafe),
                    ) {
                        Text("Install Update")
                    }
                }
                is StoreDownloadState.InstallationPending -> {
                    Button(
                        onClick = { onInstallReady(downloadState.filePath) },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusSafe),
                        modifier = Modifier.testTag("store_dialog_retry_install"),
                    ) {
                        Text(if (downloadState.wasCancelled) "Install Update" else "Retry Install")
                    }
                }
                is StoreDownloadState.Installed -> {
                    Button(onClick = onLater) {
                        Text("Done")
                    }
                }
                is StoreDownloadState.Failed -> {
                    val isCertMismatch = downloadState.message.contains("Signing certificate mismatch", ignoreCase = true)
                    if (downloadState.canRetry && !isCertMismatch) {
                        val hasCachedApk = downloadState.cachedFilePath.isNotBlank()
                        Button(
                            onClick = {
                                if (hasCachedApk) {
                                    onInstallReady(downloadState.cachedFilePath)
                                } else {
                                    onDownloadAndInstall()
                                }
                            },
                            modifier = Modifier.testTag("store_dialog_retry_button"),
                        ) {
                            Text(if (hasCachedApk) "Retry Install" else "Retry Download")
                        }
                    }
                }
                else -> Unit
            }
        },
        dismissButton = {
            if (downloadState is StoreDownloadState.Downloading || downloadState is StoreDownloadState.Verifying) {
                TextButton(onClick = onCancelDownload) {
                    Text("Cancel")
                }
            } else {
                TextButton(
                    onClick = onLater,
                    modifier = Modifier.testTag("store_dialog_later"),
                ) {
                    Text("Later")
                }
            }
        },
    )
}
