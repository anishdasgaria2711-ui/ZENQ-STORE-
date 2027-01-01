package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.branding.BrandConfig
import com.example.data.selfupdate.StoreDownloadState
import com.example.data.selfupdate.StoreReleaseInfo
import com.example.data.selfupdate.StoreUpdateCheckStatus
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.StoreApp
import com.example.domain.UpdateCheckState
import com.example.domain.UpdateEntry
import com.example.domain.VersionUtils
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.StoreUpdateSectionContent
import com.example.ui.components.SubScreenTopBar
import com.example.ui.components.ZenqAppIcon
import com.example.ui.motion.ZenqAnimatedProgressBar
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun UpdatesScreen(
    updates: List<UpdateEntry>,
    updateCheckState: UpdateCheckState,
    downloads: List<DownloadTask>,
    onBack: () -> Unit,
    onCheckUpdates: () -> Unit,
    onUpdateAll: () -> Unit,
    onUpdateOne: (UpdateEntry) -> Unit,
    onIgnore: (String, String) -> Unit,
    onOpenApp: (StoreApp) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onInstallDownload: (DownloadTask) -> Unit,
    initialSection: Int = 0,
    storeUpdateStatus: StoreUpdateCheckStatus = StoreUpdateCheckStatus.Idle,
    storeDownloadState: StoreDownloadState = StoreDownloadState.Idle,
    storeLastCheckedAt: Long = 0L,
    installedStoreVersionName: String = BrandConfig.VERSION_NAME,
    installedStoreVersionCode: Long = BrandConfig.VERSION_CODE.toLong(),
    onCheckStoreUpdate: () -> Unit = {},
    onDownloadStoreUpdate: (StoreReleaseInfo) -> Unit = {},
    onInstallStoreUpdate: (String) -> Unit = {},
    onCancelStoreUpdate: () -> Unit = {},
    onOpenUnknownAppsSettings: () -> Unit = {},
    marketplaceUpdateState: com.example.data.updates.MarketplaceUpdateState = com.example.data.updates.MarketplaceUpdateState(),
    onRefreshMarketplaceLinks: () -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
) {
    BackHandler { onBack() }
    var selectedSection by remember(initialSection) { mutableIntStateOf(initialSection.coerceIn(0, 2)) }
    val hasStoreUpdate = storeUpdateStatus is StoreUpdateCheckStatus.UpdateAvailable

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("updates_screen"),
    ) {
        SubScreenTopBar(
            title = "Update Center",
            subtitle = when (selectedSection) {
                0 -> when {
                    updateCheckState.isChecking -> "Checking Community Hub releases…"
                    updates.isEmpty() -> "Community Hub apps up to date"
                    else -> "${updates.size} app update${if (updates.size == 1) "" else "s"} ready"
                }
                1 -> "Manual official-site links & web handoffs"
                else -> when (storeUpdateStatus) {
                    is StoreUpdateCheckStatus.Checking -> "Checking ZENQ STORE releases…"
                    is StoreUpdateCheckStatus.UpdateAvailable -> "v${storeUpdateStatus.release.displayVersion} available"
                    is StoreUpdateCheckStatus.UpToDate -> "You are using the latest version"
                    is StoreUpdateCheckStatus.Error ->
                        if (storeUpdateStatus.isRateLimited) "Rate limited • retry after cooldown"
                        else "Could not check store releases"
                    is StoreUpdateCheckStatus.Idle -> "ZENQ STORE v$installedStoreVersionName"
                }
            },
            onBack = onBack,
        )

        PrimaryTabRow(
            selectedTabIndex = selectedSection,
            modifier = Modifier.testTag("update_center_tabs"),
        ) {
            Tab(
                selected = selectedSection == 0,
                onClick = { selectedSection = 0 },
                modifier = Modifier.testTag("tab_app_updates"),
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("Community", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (updates.isNotEmpty()) {
                            Badge { Text("${updates.size}") }
                        }
                    }
                },
            )
            Tab(
                selected = selectedSection == 1,
                onClick = { selectedSection = 1 },
                modifier = Modifier.testTag("tab_marketplace_updates"),
                text = {
                    Text("Marketplace", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
            )
            Tab(
                selected = selectedSection == 2,
                onClick = { selectedSection = 2 },
                modifier = Modifier.testTag("tab_store_updates"),
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("ZENQ", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (hasStoreUpdate) {
                            Badge { Text("1") }
                        }
                    }
                },
            )
        }

        when (selectedSection) {
            0 -> UpdatesListContent(
                updates = updates,
                updateCheckState = updateCheckState,
                downloads = downloads,
                onCheckUpdates = onCheckUpdates,
                onUpdateAll = onUpdateAll,
                onUpdateOne = onUpdateOne,
                onIgnore = onIgnore,
                onOpenApp = onOpenApp,
                onPauseDownload = onPauseDownload,
                onResumeDownload = onResumeDownload,
                onCancelDownload = onCancelDownload,
                onInstallDownload = onInstallDownload,
                listTestTag = "updates_screen_list",
            )
            1 -> MarketplaceUpdatesSectionContent(
                state = marketplaceUpdateState,
                onRefresh = onRefreshMarketplaceLinks,
                onOpenExternalUrl = onOpenExternalUrl,
            )
            else -> StoreUpdateSectionContent(
                status = storeUpdateStatus,
                downloadState = storeDownloadState,
                lastCheckedAt = storeLastCheckedAt,
                installedVersionName = installedStoreVersionName,
                installedVersionCode = installedStoreVersionCode,
                onCheckNow = onCheckStoreUpdate,
                onDownloadAndInstall = onDownloadStoreUpdate,
                onInstallReady = onInstallStoreUpdate,
                onCancelDownload = onCancelStoreUpdate,
                onOpenUnknownAppsSettings = onOpenUnknownAppsSettings,
            )
        }
    }
}

@Composable
private fun MarketplaceUpdatesSectionContent(
    state: com.example.data.updates.MarketplaceUpdateState,
    onRefresh: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("marketplace_updates_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Marketplace Update Manager",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = state.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !state.isRefreshing,
                        modifier = Modifier.testTag("marketplace_refresh_links_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isRefreshing) "Scanning…" else "Refresh Official Site Links")
                    }
                }
            }
        }

        item {
            Text(
                text = "External Marketplaces (Handoff Only)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(
            state.connectors.filter { it.defaultStatus == com.example.core.store.SourceStatus.WEB_HANDOFF },
            key = { it.id },
        ) { connector ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(connector.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Web Handoff Only • No public update API",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarn,
                        )
                    }
                    OutlinedButton(onClick = { if (connector.baseUrl.isNotBlank()) onOpenExternalUrl(connector.baseUrl) }) {
                        Text("Open")
                    }
                }
            }
        }

        if (state.manualCheckLinks.isNotEmpty()) {
            item {
                Text(
                    text = "Installed Apps with Official Sites (${state.manualCheckLinks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.manualCheckLinks, key = { "${it.sourceId}_${it.packageName}" }) { link ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(link.appName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "Installed: ${link.installedVersion} • ${link.sourceName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = { onOpenExternalUrl(link.externalUrl) }) {
                            Text("Check")
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(48.dp)) }
    }
}

@Composable
fun UpdatesListContent(
    updates: List<UpdateEntry>,
    updateCheckState: UpdateCheckState,
    downloads: List<DownloadTask>,
    onCheckUpdates: () -> Unit,
    onUpdateAll: () -> Unit,
    onUpdateOne: (UpdateEntry) -> Unit,
    onIgnore: (String, String) -> Unit,
    onOpenApp: (StoreApp) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onInstallDownload: (DownloadTask) -> Unit,
    listTestTag: String = "updates_tab_list",
) {
    val isChecking = updateCheckState.isChecking
    val lastCheckedLabel = remember(updateCheckState.lastCheckedAt) {
        formatLastChecked(updateCheckState.lastCheckedAt)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag(listTestTag),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isChecking -> "Checking upstream releases…"
                                updates.isEmpty() -> "Update Centre"
                                else -> "${updates.size} update${if (updates.size == 1) "" else "s"} ready"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Last checked: $lastCheckedLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Checks ZENQ-installed & matching catalogue apps against live releases.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onCheckUpdates,
                        enabled = !isChecking,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("check_updates_button"),
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Check updates",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isChecking) "Checking" else "Check")
                    }
                }
            }
        }

        val errMsg = updateCheckState.errorMessage
        if (!errMsg.isNullOrBlank()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("updates_error_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = StatusDanger.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = StatusDanger,
                        )
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = onCheckUpdates,
                            enabled = !isChecking,
                            modifier = Modifier.testTag("retry_updates_button"),
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }
        }

        if (updates.isNotEmpty()) {
            item {
                Button(
                    onClick = onUpdateAll,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("update_all_button"),
                ) {
                    Icon(
                        Icons.Rounded.Update,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Update All (${updates.size})")
                }
            }
        }

        if (updates.isEmpty() && !isChecking) {
            item {
                EmptyOrErrorState(
                    icon = Icons.Rounded.CheckCircle,
                    title = "All tracked apps are up to date",
                    message = "Install an app through ZENQ STORE or tap Check to inspect upstream releases.",
                    actionLabel = "Check for Updates",
                    onAction = onCheckUpdates,
                )
            }
        } else {
            items(updates, key = { it.app.id }) { entry ->
                val matchingTask = downloads
                    .filter {
                        it.status != DownloadStatus.CANCELLED &&
                            (it.appId == entry.app.id ||
                                (entry.app.packageName.isNotBlank() && it.packageName == entry.app.packageName))
                    }
                    .let { list ->
                        list.firstOrNull { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
                            ?: list.firstOrNull { it.status == DownloadStatus.PAUSED }
                            ?: list.firstOrNull()
                    }
                UpdateEntryItemCard(
                    entry = entry,
                    matchingTask = matchingTask,
                    onUpdate = { onUpdateOne(entry) },
                    onIgnore = {
                        val pkg = entry.app.packageName.ifBlank { entry.installed.packageName }
                        onIgnore(pkg, entry.release.version)
                    },
                    onOpen = { onOpenApp(entry.app) },
                    onPause = { matchingTask?.let { onPauseDownload(it.id) } },
                    onResume = { matchingTask?.let { onResumeDownload(it.id) } },
                    onCancel = { matchingTask?.let { onCancelDownload(it.id) } },
                    onInstall = { matchingTask?.let(onInstallDownload) },
                )
            }
        }

        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun UpdateEntryItemCard(
    entry: UpdateEntry,
    matchingTask: DownloadTask?,
    onUpdate: () -> Unit,
    onIgnore: () -> Unit,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
) {
    val sizeText = entry.recommendedAsset?.sizeBytes
        ?.takeIf { it > 0L }
        ?.let { " • ${VersionUtils.formatBytes(it)}" }
        .orEmpty()
    val publishedPart = entry.release.publishedAt
        .takeIf { it.isNotBlank() }
        ?.let { " • $it" }
        .orEmpty()

    val isDownloading = matchingTask?.status == DownloadStatus.DOWNLOADING ||
        matchingTask?.status == DownloadStatus.QUEUED
    val isReadyToInstall = matchingTask != null &&
        matchingTask.status == DownloadStatus.COMPLETED &&
        VersionUtils.compareVersions(matchingTask.version, entry.release.version) >= 0 &&
        File(matchingTask.filePath).exists()

    Card(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("update_card_${entry.app.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZenqAppIcon(
                    iconUrl = entry.app.iconUrl,
                    appName = entry.app.name,
                    category = entry.app.category,
                    repoUrl = entry.app.repoUrl,
                    githubRepo = entry.app.githubRepo,
                    gitlabRepo = entry.app.gitlabRepo,
                    codebergRepo = entry.app.codebergRepo,
                    size = 48.dp,
                    cornerRadius = 13.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.app.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (entry.isTrackedByZenq) {
                            Surface(
                                color = StatusInfo.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = "ZENQ",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusInfo,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = "Installed: v${entry.installed.versionName.ifBlank { "?" }} → Latest: v${entry.release.version}$sizeText",
                        style = MaterialTheme.typography.labelMedium,
                        color = StatusSafe,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = (entry.recommendedAsset?.name ?: "Tap to choose APK variant") + publishedPart,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = entry.release.forge.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            if (entry.release.changelog.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = entry.release.changelog.trim().lines().take(2).joinToString(" "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (matchingTask != null && (matchingTask.status == DownloadStatus.DOWNLOADING || matchingTask.status == DownloadStatus.QUEUED)) {
                Spacer(Modifier.height(10.dp))
                if (matchingTask.totalBytes > 0L) {
                    ZenqAnimatedProgressBar(progress = matchingTask.progress)
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val progressLabel = when {
                        matchingTask.status == DownloadStatus.QUEUED -> "Queued…"
                        matchingTask.totalBytes > 0L -> buildString {
                            append("${(matchingTask.progress * 100).toInt()}% • ${VersionUtils.formatBytes(matchingTask.downloadedBytes)} / ${VersionUtils.formatBytes(matchingTask.totalBytes)}")
                            if (matchingTask.speedBytesPerSec > 0L) append(" • ${VersionUtils.formatSpeed(matchingTask.speedBytesPerSec)}")
                        }
                        else -> buildString {
                            append("Downloading… ${VersionUtils.formatBytes(matchingTask.downloadedBytes)}")
                            if (matchingTask.speedBytesPerSec > 0L) append(" • ${VersionUtils.formatSpeed(matchingTask.speedBytesPerSec)}")
                        }
                    }
                    Text(
                        text = progressLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onPause,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pause_update_${entry.app.id}"),
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pause")
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("cancel_update_${entry.app.id}"),
                        ) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusDanger)
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel", color = StatusDanger)
                        }
                    }
                }
            } else if (isReadyToInstall) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusSafe),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("install_update_${entry.app.id}"),
                    ) {
                        Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Install v${entry.release.version}")
                    }
                    OutlinedButton(onClick = onIgnore, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Rounded.NotificationsOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ignore")
                    }
                }
            } else if (matchingTask?.status == DownloadStatus.PAUSED) {
                Spacer(Modifier.height(10.dp))
                if (matchingTask.totalBytes > 0L) {
                    ZenqAnimatedProgressBar(progress = matchingTask.progress)
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text = if (matchingTask.totalBytes > 0L) {
                        "Paused • ${(matchingTask.progress * 100).toInt()}% (${VersionUtils.formatBytes(matchingTask.downloadedBytes)})"
                    } else {
                        "Paused • ${VersionUtils.formatBytes(matchingTask.downloadedBytes)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarn,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onResume,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("resume_update_${entry.app.id}"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Resume")
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("cancel_paused_update_${entry.app.id}"),
                    ) {
                        Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusDanger)
                        Spacer(Modifier.width(4.dp))
                        Text("Cancel", color = StatusDanger)
                    }
                }
            } else {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onUpdate,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("update_app_button_${entry.app.id}"),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Update")
                    }
                    OutlinedButton(
                        onClick = onIgnore,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Rounded.NotificationsOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ignore")
                    }
                }
            }
        }
    }
}

internal fun formatLastChecked(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Never"
    val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    return when {
        diffMs < 60_000L -> "Just now"
        diffMs < 3_600_000L -> "${diffMs / 60_000L}m ago"
        diffMs < 86_400_000L -> "${diffMs / 3_600_000L}h ago"
        else -> SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestampMs))
    }
}
