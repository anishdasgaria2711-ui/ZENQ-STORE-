package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.branding.BrandConfig
import com.example.data.selfupdate.StoreDownloadState
import com.example.data.selfupdate.StoreReleaseInfo
import com.example.data.selfupdate.StoreUpdateCheckStatus
import com.example.domain.AnimationMode
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.SourceCheckPhase
import com.example.domain.StoreApp
import com.example.domain.UpdateCheckPhase
import com.example.domain.UpdateCheckState
import com.example.domain.UpdateEntry
import com.example.domain.UpdateSourceStatus
import com.example.domain.VersionUtils
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.StoreUpdateSectionContent
import com.example.ui.components.SubScreenTopBar
import com.example.ui.components.ZenqAppIcon
import com.example.ui.motion.ZenqAnimatedProgressBar
import com.example.ui.theme.LocalAnimationMode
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
    var selectedSection by remember(initialSection) { mutableIntStateOf(initialSection.coerceIn(0, 1)) }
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
                    updateCheckState.isChecking && updateCheckState.phase == UpdateCheckPhase.PROCESSING ->
                        "Comparing installed versions…"
                    updateCheckState.isChecking -> "Checking app releases across sources…"
                    updates.isEmpty() -> "You're up to date"
                    else -> "${updates.size} app update${if (updates.size == 1) "" else "s"} ready"
                }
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
                        Text("App Updates", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (updates.isNotEmpty()) {
                            Badge { Text("${updates.size}") }
                        }
                    }
                },
            )
            Tab(
                selected = selectedSection == 1,
                onClick = { selectedSection = 1 },
                modifier = Modifier.testTag("tab_store_updates"),
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("ZENQ STORE", maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@OptIn(ExperimentalLayoutApi::class)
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
    val animMode = LocalAnimationMode.current
    val rotationAngle by if (isChecking && animMode == AnimationMode.FULL) {
        val infiniteTransition = rememberInfiniteTransition(label = "update_check_spin")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "update_spin_angle",
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    }

    val buttonContainerColor by animateColorAsState(
        targetValue = when {
            isChecking -> MaterialTheme.colorScheme.secondaryContainer
            updateCheckState.phase == UpdateCheckPhase.FAILED && updates.isEmpty() ->
                StatusDanger.copy(alpha = 0.16f)
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(220),
        label = "check_btn_container",
    )
    val buttonContentColor by animateColorAsState(
        targetValue = when {
            isChecking -> MaterialTheme.colorScheme.onSecondaryContainer
            updateCheckState.phase == UpdateCheckPhase.FAILED && updates.isEmpty() -> StatusDanger
            else -> MaterialTheme.colorScheme.onPrimary
        },
        animationSpec = tween(220),
        label = "check_btn_content",
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag(listTestTag),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .testTag("update_check_status_card"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(
                    1.dp,
                    if (isChecking) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    },
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = when {
                                    isChecking && updateCheckState.phase == UpdateCheckPhase.PROCESSING ->
                                        "Comparing installed versions…"
                                    isChecking -> "Checking for updates…"
                                    updateCheckState.phase == UpdateCheckPhase.FAILED && updates.isEmpty() ->
                                        "Update check failed"
                                    updates.isNotEmpty() ->
                                        "${updates.size} update${if (updates.size == 1) "" else "s"} available"
                                    updateCheckState.phase == UpdateCheckPhase.COMPLETED ->
                                        "You're up to date"
                                    else -> "App Updates"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = buildString {
                                        append("Last checked: $lastCheckedLabel")
                                        if (updateCheckState.checkedCount > 0 && !isChecking) {
                                            append(" • ${updateCheckState.checkedCount} inspected")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = onCheckUpdates,
                            enabled = !isChecking,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = buttonContainerColor,
                                contentColor = buttonContentColor,
                                disabledContainerColor = buttonContainerColor,
                                disabledContentColor = buttonContentColor,
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("check_updates_button"),
                        ) {
                            if (isChecking && animMode != AnimationMode.FULL) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = buttonContentColor,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Check for updates",
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { rotationZ = rotationAngle },
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    isChecking && updateCheckState.phase == UpdateCheckPhase.PROCESSING -> "Comparing…"
                                    isChecking -> "Checking…"
                                    updateCheckState.phase == UpdateCheckPhase.FAILED && updates.isEmpty() -> "Retry"
                                    else -> "Check for Updates"
                                },
                                maxLines = 1,
                            )
                        }
                    }

                    AnimatedVisibility(visible = isChecking) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_check_progress_bar"),
                            )
                            Text(
                                text = if (updateCheckState.phase == UpdateCheckPhase.PROCESSING) {
                                    "Matching upstream releases against installed versions and device ABI…"
                                } else {
                                    "Querying Community Hub, Orbit, and Genuine repositories independently…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (!isChecking) {
                        Text(
                            text = "Checks Community Hub, Orbit, and Genuine releases automatically — independent of downloads or installs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AnimatedVisibility(visible = updateCheckState.sourceStatuses.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_source_statuses_row"),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            updateCheckState.sourceStatuses.forEach { src ->
                                SourceStatusBadge(status = src)
                            }
                        }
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
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("retry_updates_button"),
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
                    title = "You're up to date",
                    message = "All tracked Community, Orbit, and Genuine apps match the latest checked releases.",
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
private fun SourceStatusBadge(status: UpdateSourceStatus) {
    val bgColor = when (status.phase) {
        SourceCheckPhase.CHECKING -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        SourceCheckPhase.DONE -> StatusSafe.copy(alpha = 0.14f)
        SourceCheckPhase.FAILED -> StatusDanger.copy(alpha = 0.14f)
        SourceCheckPhase.PENDING -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fgColor = when (status.phase) {
        SourceCheckPhase.CHECKING -> MaterialTheme.colorScheme.onPrimaryContainer
        SourceCheckPhase.DONE -> StatusSafe
        SourceCheckPhase.FAILED -> StatusDanger
        SourceCheckPhase.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when (status.phase) {
                SourceCheckPhase.CHECKING -> CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.6.dp,
                    color = fgColor,
                )
                SourceCheckPhase.DONE -> Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(13.dp),
                )
                SourceCheckPhase.FAILED -> Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(13.dp),
                )
                SourceCheckPhase.PENDING -> Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(fgColor, RoundedCornerShape(50)),
                )
            }
            val label = when {
                status.phase == SourceCheckPhase.DONE && status.updatesFound > 0 ->
                    "${status.sourceName}: ${status.updatesFound}"
                status.phase == SourceCheckPhase.DONE && status.checkedCount > 0 ->
                    "${status.sourceName}: ${status.checkedCount}"
                else -> status.sourceName
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fgColor,
                maxLines = 1,
            )
        }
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
