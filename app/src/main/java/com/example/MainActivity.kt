package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.branding.BrandConfig
import com.example.domain.AppTab
import com.example.domain.DownloadStatus
import com.example.domain.InstallState
import com.example.domain.ZenqRoute
import com.example.platform.configureAppCheck
import com.example.ui.ZenqViewModel
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AdvancedToolsScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AppDetailScreen
import com.example.ui.screens.BundlesScreen
import com.example.ui.screens.DinoRunScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MagiskModulesScreen
import com.example.ui.screens.MyAppsScreen
import com.example.ui.screens.OrbitScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SentinelScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShizukuCatalogScreen
import com.example.ui.screens.XtraScreen
import com.example.ui.theme.ZenqStoreTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Initialize Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            ZenqStoreApp()
        }
    }
}

@Composable
private fun ZenqStoreApp(vm: ZenqViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currentTab by vm.currentTab.collectAsStateWithLifecycle()
    val currentRoute by vm.currentRoute.collectAsStateWithLifecycle()
    val storeState by vm.storeState.collectAsStateWithLifecycle()
    val shizukuState by vm.shizukuState.collectAsStateWithLifecycle()
    val magiskState by vm.magiskState.collectAsStateWithLifecycle()
    val releaseNotes by vm.releaseNotes.collectAsStateWithLifecycle()
    val allApps by vm.allApps.collectAsStateWithLifecycle()
    val filteredApps by vm.filteredStoreApps.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selectedCategory by vm.selectedCategory.collectAsStateWithLifecycle()
    val selectedForge by vm.selectedForgeFilter.collectAsStateWithLifecycle()
    val sortOption by vm.sortOption.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val ignoredUpdates by vm.ignoredUpdates.collectAsStateWithLifecycle()
    val installedApps by vm.installedApps.collectAsStateWithLifecycle()
    val installedByPkg by vm.installedByPackage.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val installState by vm.installState.collectAsStateWithLifecycle()
    val activeRelease by vm.activeRelease.collectAsStateWithLifecycle()
    val lockedVariant by vm.lockedVariant.collectAsStateWithLifecycle()
    val orbitSources by vm.orbitSources.collectAsStateWithLifecycle()
    val isCheckingOrbit by vm.isCheckingOrbit.collectAsStateWithLifecycle()
    val scanHistory by vm.scanHistory.collectAsStateWithLifecycle()
    val isScanning by vm.isScanning.collectAsStateWithLifecycle()
    val latestScan by vm.latestScanReport.collectAsStateWithLifecycle()
    val envStatus by vm.envStatus.collectAsStateWithLifecycle()
    val bundles by vm.bundles.collectAsStateWithLifecycle()
    val progress by vm.userProgress.collectAsStateWithLifecycle()
    val achievements by vm.achievements.collectAsStateWithLifecycle()
    val aiMessages by vm.aiMessages.collectAsStateWithLifecycle()
    val isAiBusy by vm.isAiBusy.collectAsStateWithLifecycle()
    val rateLimits by vm.rateLimits.collectAsStateWithLifecycle()
    val bannerMessage by vm.bannerMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var myAppsInitialTab by remember { mutableIntStateOf(0) }
    var showSplash by remember { mutableStateOf(!settings.reducedMotion) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Downloads continue safely even if notifications are denied */ }

    fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        if (showSplash) {
            delay(550L)
            showSplash = false
        }
    }

    LaunchedEffect(bannerMessage) {
        bannerMessage?.let {
            snackbarHostState.showSnackbar(it)
            vm.dismissBanner()
        }
    }

    val activeDownloadCount = downloads.count {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
    }

    ZenqStoreTheme(
        themeMode = settings.themeMode,
        palettePreset = settings.palettePreset,
        dynamicColor = settings.dynamicColor,
        reducedMotion = settings.reducedMotion,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                val mainScreenContent: @Composable (ZenqRoute) -> Unit = { route ->
                    when (route) {
                        ZenqRoute.Main -> when (currentTab) {
                            AppTab.STORE -> HomeScreen(
                                storeState = storeState,
                                filteredApps = filteredApps,
                                categories = categories,
                                selectedCategory = selectedCategory,
                                sortOption = sortOption,
                                isGridView = settings.isGridView,
                                showSourceBadges = settings.showSourceBadges,
                                installedByPackage = installedByPkg,
                                activeDownloadsCount = activeDownloadCount,
                                onSelectCategory = vm::setSelectedCategory,
                                onSelectSort = vm::setSortOption,
                                onToggleGridView = { vm.setGridView(!settings.isGridView) },
                                onRefresh = vm::refreshStoreCatalogue,
                                onOpenSearch = { vm.switchTab(AppTab.SEARCH) },
                                onOpenAi = { vm.navigateTo(ZenqRoute.AiAssistant) },
                                onOpenSentinel = { vm.navigateTo(ZenqRoute.Sentinel) },
                                onOpenDownloads = {
                                    myAppsInitialTab = 0
                                    vm.switchTab(AppTab.MY_APPS)
                                },
                                onOpenApp = { app ->
                                    vm.loadLockedVariant(app.id)
                                    vm.navigateTo(ZenqRoute.AppDetail(app.id))
                                },
                            )
                            AppTab.SEARCH -> SearchScreen(
                                query = searchQuery,
                                categories = categories,
                                selectedCategory = selectedCategory,
                                selectedForge = selectedForge,
                                sortOption = sortOption,
                                results = filteredApps,
                                showSourceBadges = settings.showSourceBadges,
                                installedByPackage = installedByPkg,
                                onQueryChange = vm::setSearchQuery,
                                onSelectCategory = vm::setSelectedCategory,
                                onSelectForge = vm::setSelectedForgeFilter,
                                onSelectSort = vm::setSortOption,
                                onOpenAi = { vm.navigateTo(ZenqRoute.AiAssistant) },
                                onOpenApp = { app ->
                                    vm.loadLockedVariant(app.id)
                                    vm.navigateTo(ZenqRoute.AppDetail(app.id))
                                },
                            )
                            AppTab.MY_APPS -> MyAppsScreen(
                                allStoreApps = allApps,
                                installedApps = installedApps,
                                downloads = downloads,
                                favoriteIds = favoriteIds,
                                ignoredUpdates = ignoredUpdates,
                                showSourceBadges = settings.showSourceBadges,
                                initialTab = myAppsInitialTab,
                                onRefreshInstalled = vm::refreshInstalledApps,
                                onOpenApp = { app ->
                                    vm.loadLockedVariant(app.id)
                                    vm.navigateTo(ZenqRoute.AppDetail(app.id))
                                },
                                onPauseDownload = vm::pauseDownload,
                                onResumeDownload = {
                                    requestNotifPermissionIfNeeded()
                                    vm.resumeDownload(it)
                                },
                                onCancelDownload = vm::cancelDownload,
                                onRemoveDownload = vm::removeDownload,
                                onClearDownloadHistory = vm::clearDownloadHistory,
                                onInstallDownload = vm::installDownloadedTask,
                                onLaunchInstalled = vm::launchInstalledApp,
                                onExtractApk = vm::extractApk,
                                onUninstallApp = vm::uninstallApp,
                                onScanInstalled = { app ->
                                    vm.scanInstalledApp(app)
                                    vm.navigateTo(ZenqRoute.Sentinel)
                                },
                                onUnignoreUpdate = vm::unignoreUpdate,
                            )
                            AppTab.ORBIT -> OrbitScreen(
                                sources = orbitSources,
                                isCheckingAll = isCheckingOrbit,
                                onAddSource = vm::addOrbitSource,
                                onCheckSource = vm::checkOrbitSource,
                                onCheckAll = vm::checkAllOrbitSources,
                                onDownloadAsset = { src ->
                                    requestNotifPermissionIfNeeded()
                                    vm.downloadDirectUrl(src.name, src.packageName, src.latestVersion, src.latestAssetUrl)
                                    myAppsInitialTab = 0
                                    vm.switchTab(AppTab.MY_APPS)
                                },
                                onRemoveSource = vm::removeOrbitSource,
                                onImportObtainiumJson = vm::importObtainiumJson,
                                onBuildExportJson = vm::buildObtainiumExportJson,
                                onShowMessage = vm::showBanner,
                            )
                            AppTab.XTRA -> XtraScreen(
                                progress = progress,
                                scanCount = scanHistory.size,
                                bundleCount = bundles.size,
                                onNavigate = vm::navigateTo,
                            )
                        }

                        is ZenqRoute.AppDetail -> {
                            val app = allApps.firstOrNull { it.id == route.appId }
                            if (app != null) {
                                AppDetailScreen(
                                    app = app,
                                    installedInfo = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPkg[it] },
                                    isFavorite = app.id in favoriteIds,
                                    activeRelease = activeRelease,
                                    lockedVariant = lockedVariant,
                                    onBack = { vm.popBack() },
                                    onLoadRelease = { forge -> vm.loadReleaseForApp(app, forge) },
                                    onToggleFavorite = { vm.toggleFavorite(app.id) },
                                    onAddToOrbit = { vm.addStoreAppToOrbit(app) },
                                    onDownloadAsset = { asset, ver ->
                                        requestNotifPermissionIfNeeded()
                                        vm.downloadAsset(app, asset, ver)
                                    },
                                    onLockVariant = { kw -> vm.setLockedVariant(app.id, kw) },
                                    onIgnoreUpdate = vm::ignoreUpdate,
                                    onLaunchInstalled = vm::launchInstalledApp,
                                    onScanInstalled = { info ->
                                        vm.scanInstalledApp(info)
                                        vm.navigateTo(ZenqRoute.Sentinel)
                                    },
                                )
                            } else {
                                vm.popBack()
                            }
                        }

                        ZenqRoute.Sentinel -> SentinelScreen(
                            installedApps = installedApps,
                            history = scanHistory,
                            latestReport = latestScan,
                            isScanning = isScanning,
                            virusTotalConfigured = settings.virusTotalApiKey.isNotBlank(),
                            onBack = { vm.popBack() },
                            onScanInstalled = vm::scanInstalledApp,
                            onScanPickedUri = vm::scanPickedApk,
                            onDeleteReport = vm::deleteScanReport,
                            onClearHistory = vm::clearScanHistory,
                            onOpenSettings = { vm.navigateTo(ZenqRoute.Settings) },
                        )

                        ZenqRoute.ShizukuCatalog -> ShizukuCatalogScreen(
                            state = shizukuState,
                            installedByPackage = installedByPkg,
                            onBack = { vm.popBack() },
                            onRefresh = vm::refreshShizukuCatalogue,
                            onOpenApp = { app ->
                                vm.loadLockedVariant(app.id)
                                vm.navigateTo(ZenqRoute.AppDetail(app.id))
                            },
                        )

                        ZenqRoute.MagiskModules -> MagiskModulesScreen(
                            state = magiskState,
                            rootDetected = envStatus.rootBinaryPresent,
                            onBack = { vm.popBack() },
                            onRefresh = vm::refreshMagiskModules,
                            onDownloadZip = { mod ->
                                requestNotifPermissionIfNeeded()
                                vm.downloadDirectUrl(mod.name, mod.id, mod.version, mod.zipUrl)
                            },
                            onAddToOrbit = { url, name -> vm.addOrbitSource(url, name) },
                        )

                        ZenqRoute.AdvancedTools -> AdvancedToolsScreen(
                            status = envStatus,
                            installedApps = installedApps,
                            onBack = { vm.popBack() },
                            onRefresh = vm::refreshEnvironmentStatus,
                            onOpenDeveloperSettings = vm::openDeveloperSettings,
                            onOpenInstallUnknownSettings = vm::openInstallUnknownAppsSettings,
                            onOpenExternal = vm::openExternalToolApp,
                            onOpenAppInfo = vm::openAppInfo,
                        )

                        ZenqRoute.AiAssistant -> AiAssistantScreen(
                            messages = aiMessages,
                            isBusy = isAiBusy,
                            catalogCount = allApps.count { it.sourceOrigin == "Orion-Data" },
                            onBack = { vm.popBack() },
                            onSend = vm::sendAiMessage,
                            onClear = vm::clearAiChat,
                        )

                        ZenqRoute.Profile -> ProfileScreen(
                            progress = progress,
                            achievements = achievements,
                            onBack = { vm.popBack() },
                            onRename = vm::updateDisplayName,
                        )

                        ZenqRoute.Bundles -> BundlesScreen(
                            bundles = bundles,
                            allApps = allApps,
                            onBack = { vm.popBack() },
                            onCreateBundle = vm::createBundle,
                            onDeleteBundle = vm::deleteBundle,
                            onOpenApp = { app ->
                                vm.loadLockedVariant(app.id)
                                vm.navigateTo(ZenqRoute.AppDetail(app.id))
                            },
                        )

                        ZenqRoute.DinoRun -> DinoRunScreen(
                            bestScore = progress.dinoHighScore,
                            onBack = { vm.popBack() },
                            onScoreRecorded = vm::recordDinoScore,
                        )

                        ZenqRoute.Settings -> SettingsScreen(
                            settings = settings,
                            envStatus = envStatus,
                            rateLimits = rateLimits,
                            httpCacheBytes = vm.httpCacheSizeBytes(),
                            downloadsBytes = vm.downloadsDiskSizeBytes(),
                            onBack = { vm.popBack() },
                            onThemeMode = vm::setThemeMode,
                            onPalette = vm::setPalettePreset,
                            onDynamicColor = vm::setDynamicColor,
                            onReducedMotion = vm::setReducedMotion,
                            onShowSourceBadges = vm::setShowSourceBadges,
                            onInstallerMethod = vm::setInstallerMethod,
                            onConcurrentDownloads = vm::setConcurrentDownloads,
                            onWifiOnly = vm::setWifiOnly,
                            onAutoCheckUpdates = vm::setAutoCheckUpdates,
                            onPreferredAbi = vm::setPreferredAbi,
                            onVirusTotalKey = vm::setVirusTotalApiKey,
                            onDeveloperMode = vm::setDeveloperMode,
                            onClearCache = vm::clearHttpCache,
                            onClearDownloads = vm::clearAllDownloads,
                        )

                        ZenqRoute.About -> AboutScreen(
                            releaseNotes = releaseNotes,
                            onBack = { vm.popBack() },
                        )
                    }
                }

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail && currentRoute == ZenqRoute.Main) {
                            NavigationBar(modifier = Modifier.testTag("bottom_nav_bar")) {
                                AppTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { vm.switchTab(tab) },
                                        icon = {
                                            TabIconWithBadge(
                                                tab = tab,
                                                selected = selected,
                                                activeDownloads = if (tab == AppTab.MY_APPS) activeDownloadCount else 0,
                                            )
                                        },
                                        label = { Text(tab.label, maxLines = 1) },
                                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        if (useRail && currentRoute == ZenqRoute.Main) {
                            NavigationRail(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .testTag("nav_rail"),
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { vm.switchTab(tab) },
                                        icon = {
                                            TabIconWithBadge(
                                                tab = tab,
                                                selected = selected,
                                                activeDownloads = if (tab == AppTab.MY_APPS) activeDownloadCount else 0,
                                            )
                                        },
                                        label = { Text(tab.label) },
                                    )
                                }
                            }
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            AnimatedContent(
                                targetState = currentRoute,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "zenq_route",
                            ) { route ->
                                mainScreenContent(route)
                            }
                        }
                    }
                }
            }

            // Branded splash reveal
            AnimatedVisibility(
                visible = showSplash,
                exit = fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BrandConfig.BrandCharcoal)
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        AsyncImage(
                            model = BrandConfig.LogoDrawableRes,
                            contentDescription = BrandConfig.APP_NAME,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(92.dp)
                                .clip(RoundedCornerShape(24.dp)),
                        )
                        Text(
                            text = BrandConfig.APP_NAME,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "v${BrandConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Native PackageInstaller result feedback dialog
            when (val state = installState) {
                is InstallState.Success -> {
                    AlertDialog(
                        onDismissRequest = vm::dismissInstallState,
                        title = { Text("Installed Successfully") },
                        text = { Text("${state.appName} has been installed via Android PackageInstaller.") },
                        confirmButton = {
                            Button(onClick = {
                                vm.refreshInstalledApps()
                                vm.dismissInstallState()
                            }) { Text("Done") }
                        },
                    )
                }
                is InstallState.Failed -> {
                    val needsPermission = state.reason.contains("unknown apps", ignoreCase = true)
                    AlertDialog(
                        onDismissRequest = vm::dismissInstallState,
                        title = { Text("Installation Status") },
                        text = { Text(state.reason) },
                        confirmButton = {
                            if (needsPermission) {
                                Button(onClick = {
                                    vm.dismissInstallState()
                                    vm.openInstallUnknownAppsSettings()
                                }) { Text("Open Settings") }
                            } else {
                                Button(onClick = vm::dismissInstallState) { Text("OK") }
                            }
                        },
                        dismissButton = if (needsPermission) {
                            { TextButton(onClick = vm::dismissInstallState) { Text("Cancel") } }
                        } else null,
                    )
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: AppTab,
    selected: Boolean,
    activeDownloads: Int,
) {
    val icon = when (tab) {
        AppTab.STORE -> if (selected) Icons.Rounded.Explore else Icons.Outlined.Explore
        AppTab.SEARCH -> if (selected) Icons.Rounded.Search else Icons.Outlined.Search
        AppTab.MY_APPS -> if (selected) Icons.Rounded.Apps else Icons.Outlined.Apps
        AppTab.ORBIT -> if (selected) Icons.Rounded.Hub else Icons.Outlined.Hub
        AppTab.XTRA -> if (selected) Icons.Rounded.Widgets else Icons.Outlined.Widgets
    }
    if (activeDownloads > 0) {
        BadgedBox(badge = { Badge { Text("$activeDownloads") } }) {
            Icon(icon, contentDescription = tab.label)
        }
    } else {
        Icon(icon, contentDescription = tab.label)
    }
}
