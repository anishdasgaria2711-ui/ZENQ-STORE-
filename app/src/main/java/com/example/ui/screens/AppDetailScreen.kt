package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.branding.BrandConfig
import com.example.data.catalogue.CatalogueNormalizer
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.DependencyRule
import com.example.domain.DependencyStatusKind
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.EvaluatedDependency
import com.example.domain.ForgeType
import com.example.domain.InstallState
import com.example.domain.InstalledAppInfo
import com.example.domain.LoadState
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import com.example.domain.VersionUtils
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import com.example.ui.theme.ZenqMonoSmallStyle
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import com.example.ui.components.ZenqAppIcon
import com.example.ui.components.ZenqGlassCircleButton
import com.example.ui.components.ForgeBadge
import com.example.ui.components.SubScreenTopBar
import com.example.ui.components.zenqLiquidGlass
import com.example.ui.icons.ZenqIconEngine
import com.example.ui.motion.ZenqAnimatedFavoriteButton
import com.example.ui.motion.ZenqAnimatedProgressBar
import com.example.ui.motion.ZenqFloatingOrbs
import com.example.ui.motion.ZenqLottieOrFallback
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    app: StoreApp,
    installedInfo: InstalledAppInfo?,
    isFavorite: Boolean,
    activeRelease: LoadState<ReleaseInfo>?,
    lockedVariant: String?,
    downloads: List<DownloadTask>,
    dependencies: List<EvaluatedDependency>,
    resolvingCompanionId: String?,
    onBack: () -> Unit,
    onLoadRelease: (ForgeType?) -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToOrbit: () -> Unit,
    onDownloadAsset: (ReleaseAsset, String) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onInstallDownload: (DownloadTask) -> Unit,
    onInstallCompanion: (DependencyRule) -> Unit,
    onRecheckDependencies: () -> Unit,
    onLockVariant: (String?) -> Unit,
    onIgnoreUpdate: (String, String) -> Unit,
    onLaunchInstalled: (String) -> Unit,
    onScanInstalled: (InstalledAppInfo) -> Unit,
    onOpenCompanionByPackage: ((String) -> Unit)? = null,
    onUninstallInstalled: ((String) -> Unit)? = null,
    installState: InstallState = InstallState.Idle,
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    var selectedForge by remember(app.id) { mutableStateOf(app.primaryForge) }
    var selectedVersion by remember(app.id) { mutableStateOf<String?>(null) }
    var selectedAssetUrl by remember(app.id) { mutableStateOf<String?>(null) }
    var pendingDownloadWarning by remember { mutableStateOf<Pair<ReleaseAsset, String>?>(null) }
    var previewScreenshotIndex by remember(app.id) { mutableStateOf<Int?>(null) }

    val activeTaskForApp = remember(downloads, app.id, app.packageName) {
        val matching = downloads.filter {
            it.status != DownloadStatus.CANCELLED &&
                (it.appId == app.id || (app.packageName.isNotBlank() && it.packageName == app.packageName))
        }
        matching.firstOrNull {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        } ?: matching.firstOrNull {
            it.status == DownloadStatus.PAUSED
        } ?: matching.firstOrNull()
    }

    val missingRequiredDeps = remember(dependencies) {
        dependencies.filter {
            it.status == DependencyStatusKind.MISSING ||
                it.status == DependencyStatusKind.INSTALLED_LEGACY ||
                it.status == DependencyStatusKind.OUTDATED
        }
    }
    val normalizedShots = remember(app.screenshots) {
        app.screenshots.map { ZenqIconEngine.normalizeIconUrl(it) }.filter { it.isNotBlank() }
    }

    LaunchedEffect(app.id) {
        onLoadRelease(null)
        onRecheckDependencies()
    }

    val resolvedLatest = (activeRelease as? LoadState.Success)?.data
    val stickyAllVersions = remember(resolvedLatest) {
        if (resolvedLatest != null) listOf(resolvedLatest) + resolvedLatest.alternateVersions else emptyList()
    }
    val stickyRel = stickyAllVersions.firstOrNull { it.version == selectedVersion } ?: resolvedLatest
    val stickyChosenAsset = remember(stickyRel, selectedAssetUrl, lockedVariant) {
        stickyRel?.assets?.let { assets ->
            assets.firstOrNull { it.downloadUrl == selectedAssetUrl }
                ?: assets.firstOrNull { lockedVariant != null && it.name.contains(lockedVariant, true) }
                ?: assets.firstOrNull()
        }
    }
    val stickyHasUpdate = installedInfo != null && stickyRel != null &&
        VersionUtils.isUpdateAvailable(
            installedVersion = installedInfo.versionName,
            latestVersion = stickyRel.version,
            installedVersionCode = installedInfo.versionCode.takeIf { it > 0L },
            latestVersionCode = null,
        )
    val completedTaskNeedsInstall = activeTaskForApp?.status == DownloadStatus.COMPLETED &&
        (installedInfo == null || VersionUtils.isUpdateAvailable(
            installedVersion = installedInfo.versionName,
            latestVersion = activeTaskForApp.version,
            installedVersionCode = installedInfo.versionCode.takeIf { it > 0L },
            latestVersionCode = activeTaskForApp.versionCode.takeIf { it > 0L },
        ))
    val isThisAppInstalling = when (installState) {
        is InstallState.Installing ->
            (app.packageName.isNotBlank() && installState.packageName == app.packageName) ||
                (activeTaskForApp != null && installState.filePath.isNotBlank() && installState.filePath == activeTaskForApp.filePath)
        else -> false
    }
    val isThisAppPendingConfirm = installState is InstallState.PendingUserAction &&
        app.packageName.isNotBlank() && installState.packageName == app.packageName

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("app_detail_screen"),
    ) {
        ZenqFloatingOrbs(
            primaryColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
            secondaryColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .align(Alignment.TopCenter),
        )

        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenTopBar(
                title = app.name,
                subtitle = "${app.author} • ${app.platform}",
                onBack = onBack,
                actions = {
                    ZenqAnimatedFavoriteButton(
                        isFavorite = isFavorite,
                        activeIcon = Icons.Rounded.Favorite,
                        inactiveIcon = Icons.Rounded.FavoriteBorder,
                        activeTint = StatusDanger,
                        contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("detail_favorite_button"),
                    )
                },
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 132.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. Liquid Glass Hero App Header Card + Responsive Metric Bar
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zenqLiquidGlass(shape = RoundedCornerShape(20.dp)),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ZenqAppIcon(
                                iconUrl = app.iconUrl,
                                appName = app.name,
                                category = app.category,
                                repoUrl = app.repoUrl,
                                githubRepo = app.githubRepo,
                                gitlabRepo = app.gitlabRepo,
                                codebergRepo = app.codebergRepo,
                                size = 76.dp,
                                cornerRadius = 22.dp,
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    app.author,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ForgeBadge(app.primaryForge)
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            app.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        )
                                    }
                                    if (app.isShizuku) {
                                        Surface(
                                            color = StatusInfo.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(
                                                "Shizuku",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StatusInfo,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                                val starText = OrionCatalogProcessor.formatCompactCount((app.stars ?: 0).toLong())
                                val dlText = OrionCatalogProcessor.formatCompactCount(app.downloadCount ?: 0L)
                                if (starText.isNotEmpty() || dlText.isNotEmpty() || app.license.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (starText.isNotEmpty()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Icon(Icons.Rounded.Star, contentDescription = null, tint = StatusWarn, modifier = Modifier.size(14.dp))
                                                Text(starText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        if (dlText.isNotEmpty()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Icon(Icons.Rounded.Download, contentDescription = null, tint = StatusInfo, modifier = Modifier.size(14.dp))
                                                Text("$dlText dl", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        if (app.license.isNotBlank()) {
                                            Text(
                                                text = app.license,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (installedInfo != null) {
                            Spacer(Modifier.height(14.dp))
                            Surface(
                                color = StatusSafe.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusSafe, modifier = Modifier.size(18.dp))
                                        Text(
                                            "Installed: v${installedInfo.versionName.ifBlank { "?" }}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = StatusSafe,
                                        )
                                    }
                                    Row {
                                        IconButton(onClick = { onScanInstalled(installedInfo) }) {
                                            Icon(Icons.Rounded.Shield, contentDescription = "Scan installed APK", tint = StatusSafe)
                                        }
                                        if (onUninstallInstalled != null) {
                                            IconButton(
                                                onClick = { onUninstallInstalled(installedInfo.packageName) },
                                                modifier = Modifier.testTag("detail_uninstall_button"),
                                            ) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Uninstall app", tint = StatusDanger)
                                            }
                                        }
                                        IconButton(onClick = { onLaunchInstalled(installedInfo.packageName) }) {
                                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open app", tint = StatusSafe)
                                        }
                                    }
                                }
                            }
                        }
                        // Responsive Metric Bar (4-col on wide screens, 2x2 on narrow phones / large font scale)
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))
                        Spacer(Modifier.height(12.dp))
                        val verValue = stickyRel?.version?.takeIf { it.isNotBlank() }?.let { "v$it" }
                            ?: installedInfo?.versionName?.takeIf { it.isNotBlank() }?.let { "v$it" }
                            ?: "—"
                        val sizeValue = stickyChosenAsset?.sizeBytes?.takeIf { it > 0L }?.let { VersionUtils.formatBytes(it) }
                            ?: app.sizeLabel.ifBlank { "Auto" }
                        val metric4Label = when {
                            (app.downloadCount ?: 0L) > 0L -> "Downloads"
                            (app.stars ?: 0) > 0 -> "GitHub Stars"
                            else -> "Source"
                        }
                        val metric4Value = when {
                            (app.downloadCount ?: 0L) > 0L -> OrionCatalogProcessor.formatCompactCount(app.downloadCount ?: 0L)
                            (app.stars ?: 0) > 0 -> OrionCatalogProcessor.formatCompactCount((app.stars ?: 0).toLong())
                            else -> app.primaryForge.label
                        }
                        val fontScale = LocalDensity.current.fontScale
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val useTwoByTwo = maxWidth < 360.dp || fontScale > 1.25f
                            if (useTwoByTwo) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        DetailMetricCell(label = "Version", value = verValue, modifier = Modifier.weight(1f))
                                        VerticalDivider(modifier = Modifier.height(28.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))
                                        DetailMetricCell(label = "Size", value = sizeValue, modifier = Modifier.weight(1f))
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.20f))
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        DetailMetricCell(label = "Platform", value = app.platform, modifier = Modifier.weight(1f))
                                        VerticalDivider(modifier = Modifier.height(28.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))
                                        DetailMetricCell(label = metric4Label, value = metric4Value, modifier = Modifier.weight(1f))
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    DetailMetricCell(label = "Version", value = verValue, modifier = Modifier.weight(1f))
                                    VerticalDivider(modifier = Modifier.height(28.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))
                                    DetailMetricCell(label = "Size", value = sizeValue, modifier = Modifier.weight(1f))
                                    VerticalDivider(modifier = Modifier.height(28.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))
                                    DetailMetricCell(label = "Platform", value = app.platform, modifier = Modifier.weight(1f))
                                    VerticalDivider(modifier = Modifier.height(28.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))
                                    DetailMetricCell(label = metric4Label, value = metric4Value, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // 2. MicroG / GmsCore / Shizuku Dependency Awareness Cards (shown ONLY when verified rule matches)
            if (dependencies.isNotEmpty()) {
                items(dependencies, key = { "dep_${it.rule.id}" }) { dep ->
                    val depTask = downloads.firstOrNull {
                        it.status != DownloadStatus.CANCELLED &&
                            (it.appId == "dep_${dep.rule.id}" || it.packageName == dep.rule.packageName)
                    }
                    DependencyWarningCard(
                        dep = dep,
                        depTask = depTask,
                        isResolving = resolvingCompanionId == dep.rule.id,
                        onInstallCompanion = { onInstallCompanion(dep.rule) },
                        onInstallTask = onInstallDownload,
                        onPauseTask = onPauseDownload,
                        onResumeTask = onResumeDownload,
                        onCancelTask = onCancelDownload,
                        onRecheck = onRecheckDependencies,
                        onOpenSource = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dep.rule.officialRepoUrl)))
                            }
                        },
                        onLearnMore = if (
                            dep.rule.id.contains("microg", ignoreCase = true) ||
                            dep.rule.displayName.contains("microg", ignoreCase = true)
                        ) {
                            {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.MICROG_INFO_URL)))
                                }
                            }
                        } else null,
                        onViewInStore = onOpenCompanionByPackage?.let { handler -> { handler(dep.rule.packageName) } },
                    )
                }
            }

            // 3. Source Forge Switcher
            if (app.availableForges.size > 1) {
                item {
                    Column {
                        Text(
                            "Release Source",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            app.availableForges.forEach { forge ->
                                FilterChip(
                                    selected = selectedForge == forge,
                                    onClick = {
                                        selectedForge = forge
                                        onLoadRelease(forge)
                                    },
                                    label = { Text(forge.label) },
                                )
                            }
                        }
                    }
                }
            }

            // 4. Release Resolution, Live Download Progress, Completed -> Install & Variant Selector
            item {
                Card(
                    modifier = Modifier.animateContentSize(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Latest Release & Variants", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { onLoadRelease(selectedForge) }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh release")
                            }
                        }

                        // Inline download progress/control panel (primary Install/Download button lives ONLY in sticky bottom bar)
                        if (activeTaskForApp != null && ! (activeTaskForApp.status == DownloadStatus.COMPLETED && !completedTaskNeedsInstall)) {
                            InlineDownloadStatusPanel(
                                task = activeTaskForApp,
                                showPrimaryInstallButton = false,
                                onPause = { onPauseDownload(activeTaskForApp.id) },
                                onResume = { onResumeDownload(activeTaskForApp.id) },
                                onCancel = { onCancelDownload(activeTaskForApp.id) },
                                onInstall = { onInstallDownload(activeTaskForApp) },
                            )
                            Spacer(Modifier.height(12.dp))
                        }

                        when (activeRelease) {
                            null, is LoadState.Loading -> {
                                Row(
                                    modifier = Modifier.padding(vertical = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    Text("Resolving latest ${selectedForge.label} release…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            is LoadState.Error -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        activeRelease.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StatusDanger,
                                    )
                                    OutlinedButton(onClick = { onLoadRelease(selectedForge) }) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Retry Release Lookup")
                                    }
                                }
                            }
                            is LoadState.Success -> {
                                val latestRel = activeRelease.data
                                val allVersions = remember(latestRel) { listOf(latestRel) + latestRel.alternateVersions }
                                val rel = allVersions.firstOrNull { it.version == selectedVersion } ?: latestRel
                                val isLatestSelected = rel.version == latestRel.version
                                val hasUpdate = installedInfo != null &&
                                    VersionUtils.isUpdateAvailable(installedInfo.versionName, rel.version)

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "v${rel.version}",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                    )
                                    if (isLatestSelected && allVersions.size > 1) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(
                                                "Latest",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                    if (hasUpdate) {
                                        Surface(
                                            color = StatusWarn.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(
                                                "Update Available",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StatusWarn,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    } else if (installedInfo != null) {
                                        Surface(
                                            color = StatusSafe.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(
                                                "Up to date",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StatusSafe,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    val readableDate = CatalogueNormalizer.formatReadableDate(rel.publishedAt)
                                    if (readableDate.isNotBlank()) {
                                        Text(
                                            text = readableDate,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }

                                // Real Multi-Version Picker (e.g., YouTube Morphe v21.35.448, v21.30.216, v21.23.492, v20.26.46)
                                if (allVersions.size > 1) {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        "Available Versions (${allVersions.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.testTag("detail_version_picker"),
                                    ) {
                                        items(allVersions, key = { "ver_${it.version}" }) { verRel ->
                                            val isPickedVer = verRel.version == rel.version
                                            FilterChip(
                                                selected = isPickedVer,
                                                onClick = {
                                                    selectedVersion = verRel.version
                                                    selectedAssetUrl = null
                                                },
                                                label = {
                                                    Text(
                                                        text = if (verRel.version == latestRel.version) "v${verRel.version} (Latest)" else "v${verRel.version}",
                                                        maxLines = 1,
                                                    )
                                                },
                                                modifier = Modifier.testTag("version_chip_${verRel.version}"),
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                if (rel.assets.isEmpty()) {
                                    Text(
                                        "No installable APK/XAPK/APKS assets attached to this release.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    val chosen = rel.assets.firstOrNull { it.downloadUrl == selectedAssetUrl }
                                        ?: rel.assets.firstOrNull { lockedVariant != null && it.name.contains(lockedVariant, true) }
                                        ?: rel.assets.first()

                                    Text(
                                        "APK Variants • Device ABI: ${VersionUtils.deviceAbis().firstOrNull() ?: "unknown"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    rel.assets.forEach { asset ->
                                        val isPicked = asset.downloadUrl == chosen.downloadUrl
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (isPicked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                                    else MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                                )
                                                .clickable { selectedAssetUrl = asset.downloadUrl }
                                                .padding(vertical = 4.dp, horizontal = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            RadioButton(
                                                selected = isPicked,
                                                onClick = { selectedAssetUrl = asset.downloadUrl },
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    asset.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    "${asset.packageFormat} • ${asset.architecture} • ${VersionUtils.formatBytes(asset.sizeBytes)}" +
                                                        if (!asset.isCompatible) " • Different ABI" else " • Compatible",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (asset.isCompatible) StatusSafe else StatusWarn,
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    val key = asset.architecture.takeIf { it != "universal" } ?: asset.packageFormat
                                                    onLockVariant(if (lockedVariant == key) null else key)
                                                }
                                            ) {
                                                val isLocked = lockedVariant != null && asset.name.contains(lockedVariant, true)
                                                Icon(
                                                    imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                                    contentDescription = "Lock variant preference",
                                                    tint = if (isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }

                                    // Primary Download/Install/Update button lives exclusively in the sticky bottom bar.
                                    if (hasUpdate && app.packageName.isNotBlank()) {
                                        Spacer(Modifier.height(10.dp))
                                        OutlinedButton(
                                            onClick = { onIgnoreUpdate(app.packageName, rel.version) },
                                            modifier = Modifier.fillMaxWidth().height(48.dp),
                                        ) {
                                            Icon(Icons.Rounded.NotificationsOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Ignore v${rel.version}")
                                        }
                                    }
                                }

                                if (rel.changelog.isNotBlank()) {
                                    var changelogExpanded by remember(app.id, rel.version) { mutableStateOf(false) }
                                    Spacer(Modifier.height(14.dp))
                                    Surface(
                                        onClick = { changelogExpanded = !changelogExpanded },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .animateContentSize()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "What's new in v${rel.version}",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Icon(
                                                    imageVector = if (changelogExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                    contentDescription = if (changelogExpanded) "Collapse changelog" else "Expand changelog",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = rel.changelog,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = if (changelogExpanded) Int.MAX_VALUE else 3,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Secondary Actions
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(onClick = onAddToOrbit, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Track in Orbit")
                    }
                    if (app.officialSite.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.officialSite))) }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Official Website")
                        }
                    }
                }
            }

            // 6. Screenshots Carousel (tappable full-screen gallery)
            if (normalizedShots.isNotEmpty()) {
                item {
                    Column {
                        Text("Screenshots (${normalizedShots.size})", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(normalizedShots.size, key = { idx -> "shot_${idx}_${normalizedShots[idx]}" }) { idx ->
                                val shotUrl = normalizedShots[idx]
                                AsyncImage(
                                    model = shotUrl,
                                    contentDescription = "${app.name} screenshot ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(220.dp)
                                        .height(380.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable { previewScreenshotIndex = idx }
                                        .testTag("detail_screenshot_$idx"),
                                )
                            }
                        }
                    }
                }
            }

            // 7. Description & Technical Metadata (expandable description with animateContentSize)
            item {
                var expandedDesc by remember(app.id) { mutableStateOf(false) }
                val descText = app.description.ifBlank { "No description provided by upstream catalogue." }
                val isLongDesc = descText.length > 160
                Card(
                    modifier = Modifier.animateContentSize(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("About & Metadata", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = descText,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (expandedDesc || !isLongDesc) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isLongDesc) {
                            TextButton(
                                onClick = { expandedDesc = !expandedDesc },
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.testTag("detail_expand_desc_button"),
                            ) {
                                Text(if (expandedDesc) "Show less" else "Read more")
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        MetadataRow("Package ID", app.packageName.ifBlank { "Resolved from APK" }, isMono = app.packageName.isNotBlank())
                        MetadataRow("Developer", app.developer.ifBlank { app.author })
                        MetadataRow("Category", app.category)
                        MetadataRow("Platform", app.platform)
                        if (activeRelease is LoadState.Success) {
                            MetadataRow("Latest Release", "v${activeRelease.data.version}")
                            val relDate = CatalogueNormalizer.formatReadableDate(activeRelease.data.publishedAt)
                            if (relDate.isNotBlank()) {
                                MetadataRow("Release Date", relDate)
                            }
                            activeRelease.data.assets.firstOrNull()?.let { asset ->
                                MetadataRow("Selected Architecture", asset.architecture)
                            }
                        }
                        if ((app.stars ?: 0) > 0) MetadataRow("GitHub Stars", OrionCatalogProcessor.formatCompactCount((app.stars ?: 0).toLong()))
                        if ((app.downloadCount ?: 0L) > 0L) MetadataRow("Asset Downloads", OrionCatalogProcessor.formatCompactCount(app.downloadCount ?: 0L))
                        if (app.license.isNotBlank()) MetadataRow("License", app.license)
                        if (app.sizeLabel.isNotBlank()) MetadataRow("Listed Size", app.sizeLabel)
                        if (app.releaseKeyword.isNotBlank()) MetadataRow("Asset Filter", app.releaseKeyword, isMono = true)
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

        // Sticky Floating Liquid Glass Bottom Action Dock
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .zenqLiquidGlass(shape = CircleShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ZenqGlassCircleButton(
                onClick = onAddToOrbit,
                contentDescription = "Track in Orbit",
                icon = Icons.Rounded.Hub,
                visualSize = 46.dp,
            )

            val isDownloadingSticky = activeTaskForApp?.status == DownloadStatus.DOWNLOADING ||
                activeTaskForApp?.status == DownloadStatus.QUEUED
            val isCompletedSticky = completedTaskNeedsInstall
            val primaryLabel = when {
                isThisAppPendingConfirm -> "Waiting for Android confirmation…"
                isThisAppInstalling -> "Preparing installation…"
                isCompletedSticky -> "Install App"
                isDownloadingSticky && activeTaskForApp != null -> {
                    val pct = if (activeTaskForApp.totalBytes > 0L) {
                        " ${(activeTaskForApp.progress * 100).toInt()}%"
                    } else "…"
                    "Downloading$pct"
                }
                stickyHasUpdate && stickyRel != null -> "Update to v${stickyRel.version}"
                installedInfo != null && !stickyHasUpdate -> "Open App"
                stickyRel != null && stickyChosenAsset != null -> {
                    val sz = if (stickyChosenAsset.sizeBytes > 0L) " • ${VersionUtils.formatBytes(stickyChosenAsset.sizeBytes)}" else ""
                    "Download v${stickyRel.version}$sz"
                }
                activeRelease is LoadState.Error -> "Retry Lookup"
                else -> "Resolving Release…"
            }
            val primaryBg = when {
                isCompletedSticky -> StatusSafe
                stickyHasUpdate -> StatusWarn
                else -> MaterialTheme.colorScheme.primary
            }
            val canTapSticky = when {
                isThisAppPendingConfirm || isThisAppInstalling -> false
                isCompletedSticky -> true
                isDownloadingSticky -> false
                stickyHasUpdate && stickyChosenAsset != null && stickyRel != null -> true
                installedInfo != null && !stickyHasUpdate -> true
                stickyRel != null && stickyChosenAsset != null -> true
                activeRelease is LoadState.Error -> true
                else -> false
            }

            Button(
                onClick = {
                    when {
                        isCompletedSticky && activeTaskForApp != null -> onInstallDownload(activeTaskForApp)
                        stickyHasUpdate && stickyChosenAsset != null && stickyRel != null -> {
                            if (missingRequiredDeps.isNotEmpty()) {
                                pendingDownloadWarning = stickyChosenAsset to stickyRel.version
                            } else {
                                onDownloadAsset(stickyChosenAsset, stickyRel.version)
                            }
                        }
                        installedInfo != null && !stickyHasUpdate -> onLaunchInstalled(installedInfo.packageName)
                        stickyChosenAsset != null && stickyRel != null -> {
                            if (missingRequiredDeps.isNotEmpty()) {
                                pendingDownloadWarning = stickyChosenAsset to stickyRel.version
                            } else {
                                onDownloadAsset(stickyChosenAsset, stickyRel.version)
                            }
                        }
                        activeRelease is LoadState.Error -> onLoadRelease(selectedForge)
                    }
                },
                enabled = canTapSticky,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = primaryBg),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("detail_sticky_action_button"),
            ) {
                when {
                    isDownloadingSticky || isThisAppInstalling || isThisAppPendingConfirm -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    isCompletedSticky -> Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                    installedInfo != null && !stickyHasUpdate -> Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    else -> Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = primaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    // Full-screen screenshot viewer dialog
    previewScreenshotIndex?.let { initialIdx ->
        if (normalizedShots.isNotEmpty()) {
            var currentIdx by remember(initialIdx) { mutableIntStateOf(initialIdx.coerceIn(0, normalizedShots.lastIndex)) }
            Dialog(
                onDismissRequest = { previewScreenshotIndex = null },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.94f))
                        .padding(16.dp),
                ) {
                    AnimatedContent(
                        targetState = currentIdx,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(initialScale = 0.96f)) togetherWith fadeOut(tween(120))
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "screenshot_preview",
                    ) { idx ->
                        AsyncImage(
                            model = normalizedShots[idx],
                            contentDescription = "${app.name} screenshot ${idx + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 56.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = "${currentIdx + 1} / ${normalizedShots.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        IconButton(onClick = { previewScreenshotIndex = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close preview", tint = Color.White)
                        }
                    }
                    if (normalizedShots.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            FilledTonalButton(
                                onClick = { currentIdx = (currentIdx - 1 + normalizedShots.size) % normalizedShots.size },
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Previous")
                            }
                            FilledTonalButton(
                                onClick = { currentIdx = (currentIdx + 1) % normalizedShots.size },
                            ) {
                                Text("Next")
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                            }
                        }
                    }
                }
            }
        }
    }

    // Dependency warning confirmation dialog when downloading without companion installed
    pendingDownloadWarning?.let { (asset, version) ->
        val leadDep = missingRequiredDeps.first()
        AlertDialog(
            onDismissRequest = { pendingDownloadWarning = null },
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = StatusWarn) },
            title = { Text("Additional component required") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${app.name} requires ${leadDep.rule.displayName} (${leadDep.rule.packageName}).",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(leadDep.rule.reason, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Status: ${leadDep.status.label} — ${leadDep.verificationNote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusWarn,
                    )
                    if (
                        leadDep.rule.id.contains("microg", ignoreCase = true) ||
                        leadDep.rule.displayName.contains("microg", ignoreCase = true)
                    ) {
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.MICROG_INFO_URL)))
                                }
                            },
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text("Learn about MicroG")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDownloadWarning = null
                        onInstallCompanion(leadDep.rule)
                    },
                    modifier = Modifier.testTag("dialog_install_companion"),
                ) {
                    Text("Install Companion")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            pendingDownloadWarning = null
                            onDownloadAsset(asset, version)
                        },
                        modifier = Modifier.testTag("dialog_continue_anyway"),
                    ) {
                        Text("Continue Anyway")
                    }
                    TextButton(onClick = { pendingDownloadWarning = null }) {
                        Text("Cancel")
                    }
                }
            },
        )
    }
}

@Composable
private fun DependencyWarningCard(
    dep: EvaluatedDependency,
    depTask: DownloadTask?,
    isResolving: Boolean,
    onInstallCompanion: () -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRecheck: () -> Unit,
    onOpenSource: () -> Unit,
    onLearnMore: (() -> Unit)? = null,
    onViewInStore: (() -> Unit)? = null,
) {
    val accent = when (dep.status) {
        DependencyStatusKind.INSTALLED -> StatusSafe
        DependencyStatusKind.OUTDATED, DependencyStatusKind.INSTALLED_LEGACY -> StatusWarn
        DependencyStatusKind.MISSING -> StatusDanger
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("dependency_card_${dep.rule.id}"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.11f)),
        border = androidx.compose.foundation.BorderStroke(1.2.dp, accent.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (dep.status == DependencyStatusKind.INSTALLED) Icons.Rounded.CheckCircle else Icons.Rounded.Extension,
                    contentDescription = null,
                    tint = accent,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (dep.status == DependencyStatusKind.INSTALLED) {
                            "Companion ready: ${dep.rule.displayName}"
                        } else {
                            "Additional component required"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${dep.rule.displayName} • ${dep.status.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                IconButton(onClick = onRecheck) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Recheck installed companion", tint = accent)
                }
            }

            Text(
                text = dep.rule.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            )
            Text(
                text = "Package: ${dep.rule.packageName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (dep.verificationNote.isNotBlank()) {
                Text(
                    text = dep.verificationNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                )
            }

            if (depTask != null && dep.status != DependencyStatusKind.INSTALLED) {
                InlineDownloadStatusPanel(
                    task = depTask,
                    onPause = { onPauseTask(depTask.id) },
                    onResume = { onResumeTask(depTask.id) },
                    onCancel = { onCancelTask(depTask.id) },
                    onInstall = { onInstallTask(depTask) },
                )
            } else if (dep.status != DependencyStatusKind.INSTALLED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onInstallCompanion,
                        enabled = !isResolving,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("install_companion_${dep.rule.id}"),
                    ) {
                        if (isResolving) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Install Companion")
                    }
                }
                if (onLearnMore != null || onViewInStore != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onLearnMore != null) {
                            TextButton(
                                onClick = onLearnMore,
                                modifier = Modifier.testTag("learn_about_microg_button"),
                            ) {
                                Text("Learn about MicroG")
                            }
                        }
                        if (onViewInStore != null) {
                            TextButton(onClick = onViewInStore) {
                                Text("View in Store")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineDownloadStatusPanel(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    showPrimaryInstallButton: Boolean = true,
) {
    val bg = when (task.status) {
        DownloadStatus.COMPLETED -> StatusSafe.copy(alpha = 0.14f)
        DownloadStatus.FAILED -> StatusDanger.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("inline_download_panel"),
        shape = RoundedCornerShape(16.dp),
        color = bg,
    ) {
        AnimatedContent(targetState = task.status, label = "dl_status") { status ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (status) {
                    DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (status == DownloadStatus.QUEUED) "Queued…" else "Downloading ${task.fileName}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (task.speedBytesPerSec > 0L) {
                                Text(
                                    VersionUtils.formatSpeed(task.speedBytesPerSec),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        if (task.totalBytes > 0L) {
                            ZenqAnimatedProgressBar(progress = task.progress)
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (task.totalBytes > 0L) {
                                    "${VersionUtils.formatBytes(task.downloadedBytes)} / ${VersionUtils.formatBytes(task.totalBytes)} (${(task.progress * 100).toInt()}%)"
                                } else VersionUtils.formatBytes(task.downloadedBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilledTonalButton(
                                    onClick = onPause,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("inline_pause_${task.appId}"),
                                ) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pause")
                                }
                                IconButton(
                                    onClick = onCancel,
                                    modifier = Modifier.testTag("inline_cancel_${task.appId}"),
                                ) {
                                    Icon(Icons.Rounded.Cancel, contentDescription = "Cancel", tint = StatusDanger)
                                }
                            }
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        Text(
                            text = if (status == DownloadStatus.FAILED) "Download failed: ${task.errorMessage ?: "Network error"}" else "Download paused",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (status == DownloadStatus.FAILED) StatusDanger else StatusWarn,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onResume,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("inline_resume_${task.appId}"),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (status == DownloadStatus.FAILED) "Retry" else "Resume")
                            }
                            OutlinedButton(
                                onClick = onCancel,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("inline_cancel_${task.appId}"),
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ZenqLottieOrFallback(
                                rawRes = R.raw.lottie_success_check,
                                size = 34.dp,
                                loop = false,
                                allowInReduced = true,
                                fallback = {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusSafe)
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Ready to install • ${task.fileName}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (task.sha256.isNotBlank()) {
                                    Text("SHA-256 verified: ${task.sha256.take(20)}…", style = ZenqMonoSmallStyle, color = StatusSafe)
                                }
                            }
                        }
                        if (showPrimaryInstallButton) {
                            Button(
                                onClick = onInstall,
                                colors = ButtonDefaults.buttonColors(containerColor = StatusSafe),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("inline_install_button"),
                            ) {
                                Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Install ${task.appName}")
                            }
                        }
                    }
                    DownloadStatus.CANCELLED -> {
                        Text("Download cancelled.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun MetadataRow(
    label: String,
    value: String,
    isMono: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = if (isMono) ZenqMonoSmallStyle else MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.58f),
        )
    }
}
