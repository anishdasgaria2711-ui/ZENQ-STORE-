package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.AnimationMode
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.InstalledAppInfo
import com.example.domain.StoreApp
import com.example.domain.UpdateEntry
import com.example.domain.VersionUtils
import com.example.ui.components.ZenqAppIcon
import com.example.ui.components.AppListCard
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.motion.ZenqAnimatedProgressBar
import com.example.ui.motion.ZenqLottieOrFallback
import com.example.ui.theme.LocalAnimationMode
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

@Composable
fun MyAppsScreen(
    allStoreApps: List<StoreApp>,
    installedApps: List<InstalledAppInfo>,
    downloads: List<DownloadTask>,
    availableUpdates: List<UpdateEntry>,
    isCheckingUpdates: Boolean,
    favoriteIds: Set<String>,
    ignoredUpdates: Map<String, String>,
    showSourceBadges: Boolean,
    initialTab: Int = 0,
    onRefreshInstalled: () -> Unit,
    onCheckUpdates: () -> Unit,
    onUpdateAll: () -> Unit,
    onDownloadUpdate: (UpdateEntry) -> Unit,
    onIgnoreUpdate: (String, String) -> Unit,
    onOpenApp: (StoreApp) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onClearDownloadHistory: () -> Unit,
    onInstallDownload: (DownloadTask) -> Unit,
    onLaunchInstalled: (String) -> Unit,
    onExtractApk: (InstalledAppInfo) -> Unit,
    onUninstallApp: (String) -> Unit,
    onScanInstalled: (InstalledAppInfo) -> Unit,
    onUnignoreUpdate: (String) -> Unit,
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var showSystemApps by remember { mutableStateOf(false) }

    val tabs = listOf("Downloads", "Updates", "Installed", "Favorites", "Ignored")
    val installedByPkg = remember(installedApps) { installedApps.associateBy { it.packageName } }
    val storeByPkg = remember(allStoreApps) {
        allStoreApps.filter { it.packageName.isNotBlank() }.associateBy { it.packageName }
    }
    val favoriteApps = remember(allStoreApps, favoriteIds) {
        allStoreApps.filter { it.id in favoriteIds }
    }
    val visibleInstalled = remember(installedApps, showSystemApps) {
        if (showSystemApps) installedApps else installedApps.filter { !it.isSystemApp }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("my_apps_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("My Apps", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "${installedApps.count { !it.isSystemApp }} user apps • ${downloads.count { it.status == DownloadStatus.DOWNLOADING }} active",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRefreshInstalled) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh installed apps")
            }
        }

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 16.dp,
            divider = {},
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        val count = when (idx) {
                            0 -> downloads.size
                            1 -> availableUpdates.size
                            2 -> visibleInstalled.size
                            3 -> favoriteApps.size
                            else -> ignoredUpdates.size
                        }
                        Text("$label ($count)")
                    },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        val animMode = LocalAnimationMode.current
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                if (animMode == AnimationMode.OFF) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                else fadeIn(tween(180)) togetherWith fadeOut(tween(120))
            },
            label = "my_apps_tab",
        ) { tab ->
            when (tab) {
                0 -> DownloadsTab(
                downloads = downloads,
                onPause = onPauseDownload,
                onResume = onResumeDownload,
                onCancel = onCancelDownload,
                onRemove = onRemoveDownload,
                onClearHistory = onClearDownloadHistory,
                onInstall = onInstallDownload,
            )
            1 -> UpdatesTab(
                updates = availableUpdates,
                isChecking = isCheckingUpdates,
                onCheckUpdates = onCheckUpdates,
                onUpdateAll = onUpdateAll,
                onUpdateOne = onDownloadUpdate,
                onIgnore = onIgnoreUpdate,
                onOpenApp = onOpenApp,
            )
            2 -> Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !showSystemApps,
                        onClick = { showSystemApps = false },
                        label = { Text("User Apps") },
                    )
                    FilterChip(
                        selected = showSystemApps,
                        onClick = { showSystemApps = true },
                        label = { Text("Include System") },
                    )
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (visibleInstalled.isEmpty()) {
                        item {
                            EmptyOrErrorState(
                                icon = Icons.Rounded.SystemUpdate,
                                title = "No installed apps detected",
                                message = "Tap refresh to inspect packages visible to ZENQ STORE.",
                                actionLabel = "Refresh",
                                onAction = onRefreshInstalled,
                            )
                        }
                    } else {
                        items(visibleInstalled, key = { it.packageName }) { app ->
                            val matchedStore = storeByPkg[app.packageName]
                            InstalledAppCard(
                                app = app,
                                storeMatch = matchedStore,
                                onOpenStore = { matchedStore?.let(onOpenApp) },
                                onLaunch = { onLaunchInstalled(app.packageName) },
                                onExtract = { onExtractApk(app) },
                                onScan = { onScanInstalled(app) },
                                onUninstall = { onUninstallApp(app.packageName) },
                            )
                        }
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
            }
            3 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (favoriteApps.isEmpty()) {
                    item {
                        EmptyOrErrorState(
                            icon = Icons.Rounded.Favorite,
                            title = "No favorites saved",
                            message = "Open any app listing and tap the heart icon to save it here.",
                        )
                    }
                } else {
                    items(favoriteApps, key = { it.id }) { app ->
                        val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPkg[it] }
                        AppListCard(
                            app = app,
                            isInstalled = inst != null,
                            installedVersion = inst?.versionName,
                            showSourceBadge = showSourceBadges,
                            onClick = { onOpenApp(app) },
                        )
                    }
                }
                item { Spacer(Modifier.height(84.dp)) }
            }
            4 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (ignoredUpdates.isEmpty()) {
                    item {
                        EmptyOrErrorState(
                            icon = Icons.Rounded.NotificationsOff,
                            title = "No ignored updates",
                            message = "Versions you mute from app details will appear here so you can restore them anytime.",
                        )
                    }
                } else {
                    items(ignoredUpdates.entries.toList(), key = { it.key }) { (pkg, ver) ->
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pkg, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Ignored version: $ver", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = { onUnignoreUpdate(pkg) }) {
                                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Restore")
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(84.dp)) }
            }
            }
        }
    }
}

@Composable
private fun DownloadsTab(
    downloads: List<DownloadTask>,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearHistory: () -> Unit,
    onInstall: (DownloadTask) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (downloads.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onClearHistory) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear History")
                    }
                }
            }
        }
        if (downloads.isEmpty()) {
            item {
                EmptyOrErrorState(
                    icon = Icons.Rounded.Download,
                    title = "Download queue is empty",
                    message = "Download APKs directly from GitHub, GitLab, Codeberg, or Orbit to track progress and install here.",
                )
            }
        } else {
            items(downloads, key = { it.id }) { task ->
                DownloadTaskCard(
                    task = task,
                    onPause = { onPause(task.id) },
                    onResume = { onResume(task.id) },
                    onCancel = { onCancel(task.id) },
                    onRemove = { onRemove(task.id) },
                    onInstall = { onInstall(task) },
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onInstall: () -> Unit,
) {
    val statusColor = when (task.status) {
        DownloadStatus.COMPLETED -> StatusSafe
        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> StatusDanger
        DownloadStatus.PAUSED -> StatusWarn
        else -> MaterialTheme.colorScheme.primary
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZenqAppIcon(
                    iconUrl = task.iconUrl,
                    appName = task.appName,
                    size = 44.dp,
                    cornerRadius = 12.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(task.appName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${task.fileName} • ${task.version}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (task.status == DownloadStatus.COMPLETED) {
                    ZenqLottieOrFallback(
                        rawRes = R.raw.lottie_success_check,
                        size = 28.dp,
                        loop = false,
                        allowInReduced = true,
                        fallback = {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Completed", tint = StatusSafe, modifier = Modifier.size(20.dp))
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = task.status.name.lowercase().replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                )
            }

            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.PAUSED) {
                Spacer(Modifier.height(10.dp))
                if (task.totalBytes > 0L) {
                    ZenqAnimatedProgressBar(progress = task.progress)
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (task.totalBytes > 0L) {
                            "${VersionUtils.formatBytes(task.downloadedBytes)} / ${VersionUtils.formatBytes(task.totalBytes)}"
                        } else {
                            VersionUtils.formatBytes(task.downloadedBytes)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (task.speedBytesPerSec > 0L) {
                        Text(
                            text = VersionUtils.formatSpeed(task.speedBytesPerSec),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (!task.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = task.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusDanger,
                )
            }
            if (task.sha256.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "SHA-256: ${task.sha256.take(24)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (task.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pause")
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel download", tint = StatusDanger)
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (task.status == DownloadStatus.FAILED) "Retry" else "Resume")
                        }
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove download")
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Button(onClick = onInstall, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Install")
                        }
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete file")
                        }
                    }
                    DownloadStatus.CANCELLED -> {
                        OutlinedButton(onClick = onResume, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download Again")
                        }
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove entry")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledAppCard(
    app: InstalledAppInfo,
    storeMatch: StoreApp?,
    onOpenStore: () -> Unit,
    onLaunch: () -> Unit,
    onExtract: () -> Unit,
    onScan: () -> Unit,
    onUninstall: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZenqAppIcon(
                    iconUrl = storeMatch?.iconUrl.orEmpty(),
                    appName = app.appName,
                    category = storeMatch?.category.orEmpty(),
                    repoUrl = storeMatch?.repoUrl.orEmpty(),
                    githubRepo = storeMatch?.githubRepo.orEmpty(),
                    gitlabRepo = storeMatch?.gitlabRepo.orEmpty(),
                    codebergRepo = storeMatch?.codebergRepo.orEmpty(),
                    size = 44.dp,
                    cornerRadius = 12.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(app.appName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${app.packageName} • v${app.versionName.ifBlank { "?" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${VersionUtils.formatBytes(app.apkSizeBytes)} • ${if (app.isSystemApp) "System" else "User"} app",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (storeMatch != null) {
                    OutlinedButton(onClick = onOpenStore, modifier = Modifier.weight(1f)) {
                        Text("Store Page", maxLines = 1)
                    }
                } else {
                    OutlinedButton(onClick = onLaunch, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open")
                    }
                }
                IconButton(onClick = onScan) {
                    Icon(Icons.Rounded.Shield, contentDescription = "Scan with Sentinel")
                }
                IconButton(onClick = onExtract) {
                    Icon(Icons.Rounded.Archive, contentDescription = "Extract APK")
                }
                if (!app.isSystemApp) {
                    IconButton(onClick = onUninstall) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Uninstall", tint = StatusDanger)
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdatesTab(
    updates: List<UpdateEntry>,
    isChecking: Boolean,
    onCheckUpdates: () -> Unit,
    onUpdateAll: () -> Unit,
    onUpdateOne: (UpdateEntry) -> Unit,
    onIgnore: (String, String) -> Unit,
    onOpenApp: (StoreApp) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("updates_tab_list"),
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
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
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
                            text = if (isChecking) "Checking upstream releases…"
                            else if (updates.isEmpty()) "Update Centre"
                            else "${updates.size} update${if (updates.size == 1) "" else "s"} ready",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Compares installed versions against live GitHub, GitLab & Codeberg releases.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onCheckUpdates,
                        enabled = !isChecking,
                        modifier = Modifier.testTag("check_updates_button"),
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
                        Spacer(Modifier.width(6.dp))
                        Text(if (isChecking) "Checking" else "Check")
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
                    title = "No updates pending",
                    message = "Tap Check to query upstream release pages for your installed store apps.",
                    actionLabel = "Check for Updates",
                    onAction = onCheckUpdates,
                )
            }
        } else {
            items(updates, key = { it.app.id }) { entry ->
                UpdateEntryCard(
                    entry = entry,
                    onUpdate = { onUpdateOne(entry) },
                    onIgnore = { onIgnore(entry.app.packageName, entry.release.version) },
                    onOpen = { onOpenApp(entry.app) },
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun UpdateEntryCard(
    entry: UpdateEntry,
    onUpdate: () -> Unit,
    onIgnore: () -> Unit,
    onOpen: () -> Unit,
) {
    val sizeText = entry.recommendedAsset?.sizeBytes
        ?.takeIf { it > 0L }
        ?.let { " • ${VersionUtils.formatBytes(it)}" }
        .orEmpty()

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
                    size = 46.dp,
                    cornerRadius = 12.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.app.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "v${entry.installed.versionName.ifBlank { "?" }} → v${entry.release.version}$sizeText",
                        style = MaterialTheme.typography.labelMedium,
                        color = StatusSafe,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entry.recommendedAsset?.name ?: "Tap to choose APK variant",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onUpdate,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Update")
                }
                OutlinedButton(onClick = onIgnore) {
                    Icon(Icons.Rounded.NotificationsOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ignore")
                }
            }
        }
    }
}

