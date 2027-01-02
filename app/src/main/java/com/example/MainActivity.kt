package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Extension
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import coil.Coil
import coil.compose.AsyncImage
import com.example.branding.BrandConfig
import com.example.data.selfupdate.StoreDownloadState
import com.example.data.selfupdate.StoreUpdateCheckStatus
import com.example.data.selfupdate.StoreUpdateNotifier
import com.example.data.updates.UpdateNotifier
import com.example.domain.AnimationMode
import com.example.domain.AppTab
import com.example.domain.DownloadStatus
import com.example.domain.InstallState
import com.example.domain.ZenqRoute
import com.example.platform.InstallStatusBus
import com.example.platform.configureAppCheck
import com.example.ui.ZenqViewModel
import com.example.ui.components.StoreUpdateDialog
import com.example.ui.components.ZenqAppIcon
import com.example.ui.icons.LocalNetworkRetryEpoch
import com.example.ui.icons.ZenqImageLoaderFactory
import com.example.ui.icons.rememberNetworkRetryEpoch
import com.example.ui.motion.ZenqAnimatedProgressBar
import com.example.ui.motion.ZenqLottieOrFallback
import com.example.ui.motion.ZenqMotionTokens
import com.example.ui.motion.zenqPressScale
import com.example.ui.motion.zenqRouteTransition
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AdvancedToolsScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AppDetailScreen
import com.example.ui.screens.BundlesScreen
import com.example.ui.screens.DinoRunScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MagiskModulesScreen
import com.example.ui.screens.MarketplaceScreen
import com.example.ui.screens.MyAppsScreen
import com.example.ui.screens.OrbitScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.PrivacyPolicyScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SentinelScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShizukuCatalogScreen
import com.example.ui.screens.UpdatesScreen
import com.example.ui.screens.XtraScreen
import com.example.ui.theme.LocalAnimationMode
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.ZenqStoreTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val pendingNavTarget = mutableStateOf<Triple<String?, String?, Long>?>(null)
    private val pendingOpenStoreUpdates = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Centralized, retry-hardened Coil ImageLoader (descriptive User-Agent for Wikimedia SVGs,
        // SvgDecoder, redirect following, no-store on errors/HTML, 96 MB disk cache + 20% heap RAM cache)
        Coil.setImageLoader(ZenqImageLoaderFactory.build(applicationContext))

        // STEP 1: Initialize Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)
        captureNotificationExtras(intent)

        enableEdgeToEdge()
        setContent {
            ZenqStoreApp(
                pendingNavTarget = pendingNavTarget.value,
                onConsumedNavTarget = { pendingNavTarget.value = null },
                pendingOpenStoreUpdates = pendingOpenStoreUpdates.value,
                onConsumedStoreUpdates = { pendingOpenStoreUpdates.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNotificationExtras(intent)
    }

    private fun captureNotificationExtras(intent: Intent?) {
        if (intent?.getBooleanExtra(StoreUpdateNotifier.EXTRA_OPEN_STORE_UPDATES, false) == true) {
            pendingOpenStoreUpdates.value = System.nanoTime()
            return
        }
        val openRoute = intent?.getStringExtra(UpdateNotifier.EXTRA_OPEN_ROUTE)
        val openAppId = intent?.getStringExtra(UpdateNotifier.EXTRA_OPEN_APP_ID)
        if (!openRoute.isNullOrBlank() || !openAppId.isNullOrBlank()) {
            pendingNavTarget.value = Triple(openRoute, openAppId, System.nanoTime())
        }
    }
}

/**
 * Sleek centered Liquid Glass floating pill navigation dock with a spring-animated sliding capsule,
 * translucent frosted fill, specular rim highlight, and system navigation bar insets.
 */
@Composable
private fun ZenqFloatingNavDock(
    currentTab: AppTab,
    activeDownloadCount: Int,
    onSelectTab: (AppTab) -> Unit,
) {
    val mode = LocalAnimationMode.current
    val tabs = listOf(AppTab.STORE, AppTab.MODDED, AppTab.MY_APPS, AppTab.XTRA)
    val selectedIdx = tabs.indexOf(currentTab).let { if (it >= 0) it else 0 }
    val isLight = (0.299f * MaterialTheme.colorScheme.background.red +
        0.587f * MaterialTheme.colorScheme.background.green +
        0.114f * MaterialTheme.colorScheme.background.blue) > 0.5f

    val glassBrush = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isLight) 0.90f else 0.80f),
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (isLight) 0.82f else 0.72f),
        )
    )
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isLight) 0.85f else 0.28f),
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
            MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
        )
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .testTag("bottom_nav_bar"),
            shape = CircleShape,
            color = Color.Transparent,
            shadowElevation = 14.dp,
            border = BorderStroke(width = 1.dp, brush = rimBrush),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(glassBrush, CircleShape)
                    .padding(5.dp),
            ) {
                val tabWidth = maxWidth / tabs.size
                val pillOffset by animateDpAsState(
                    targetValue = tabWidth * selectedIdx,
                    animationSpec = if (mode == AnimationMode.OFF) tween(0) else ZenqMotionTokens.spatialSpring(),
                    label = "dock_sliding_pill",
                )

                // Sliding Liquid Glass active capsule
                Box(
                    modifier = Modifier
                        .offset(x = pillOffset)
                        .width(tabWidth)
                        .height(50.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                )
                            )
                        )
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEach { tab ->
                        val selected = currentTab == tab
                        val interaction = remember { MutableInteractionSource() }
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = if (mode == AnimationMode.OFF) tween(0) else ZenqMotionTokens.smoothTween(160),
                            label = "dock_content_${tab.name}",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .zenqPressScale(interaction, pressedScale = 0.92f)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = { onSelectTab(tab) },
                                )
                                .testTag("nav_tab_${tab.name.lowercase()}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                CompositionLocalProvider(
                                    androidx.compose.material3.LocalContentColor provides contentColor,
                                ) {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        activeDownloads = if (tab == AppTab.MY_APPS) activeDownloadCount else 0,
                                    )
                                }
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = contentColor,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZenqStoreApp(
    pendingNavTarget: Triple<String?, String?, Long>? = null,
    onConsumedNavTarget: () -> Unit = {},
    pendingOpenStoreUpdates: Long? = null,
    onConsumedStoreUpdates: () -> Unit = {},
    vm: ZenqViewModel = viewModel(),
) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currentTab by vm.currentTab.collectAsStateWithLifecycle()
    val openedSearchFromHome by vm.openedSearchFromHome.collectAsStateWithLifecycle()
    val currentRoute by vm.currentRoute.collectAsStateWithLifecycle()
    val storeState by vm.storeState.collectAsStateWithLifecycle()
    val storeConfig by vm.storeConfig.collectAsStateWithLifecycle()
    val shizukuState by vm.shizukuState.collectAsStateWithLifecycle()
    val magiskState by vm.magiskState.collectAsStateWithLifecycle()
    val releaseNotes by vm.releaseNotes.collectAsStateWithLifecycle()
    val allApps by vm.allApps.collectAsStateWithLifecycle()
    val homeSections by vm.homeSections.collectAsStateWithLifecycle()
    val storageStats by vm.storageStats.collectAsStateWithLifecycle()
    val mergedStoreApps by vm.mergedStoreApps.collectAsStateWithLifecycle()
    val storeFilterMode by vm.storeFilterMode.collectAsStateWithLifecycle()
    val filteredApps by vm.filteredStoreApps.collectAsStateWithLifecycle()
    val searchResults by vm.searchResults.collectAsStateWithLifecycle()
    val unifiedSearchScope by vm.unifiedSearchScope.collectAsStateWithLifecycle()
    val unifiedSearchSnapshot by vm.unifiedSearchSnapshot.collectAsStateWithLifecycle()
    val genuineCatalogueState by vm.genuineCatalogueState.collectAsStateWithLifecycle()
    val moddedCatalogueState by vm.moddedCatalogueState.collectAsStateWithLifecycle()
    val registeredSources by vm.registeredSources.collectAsStateWithLifecycle()
    val refreshingSourceIds by vm.refreshingSourceIds.collectAsStateWithLifecycle()
    val isRefreshingCatalogue by vm.isRefreshingCatalogue.collectAsStateWithLifecycle()
    val lastCatalogueRefreshAt by vm.lastCatalogueRefreshAt.collectAsStateWithLifecycle()
    val resolvingCatalogueIds by vm.resolvingCatalogueAppIds.collectAsStateWithLifecycle()
    val catalogueDownloadErrors by vm.catalogueDownloadErrors.collectAsStateWithLifecycle()
    val marketplaceUpdateState by vm.marketplaceUpdateState.collectAsStateWithLifecycle()
    val recentSearches by vm.recentSearches.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selectedPlatform by vm.selectedPlatform.collectAsStateWithLifecycle()
    val selectedCategory by vm.selectedCategory.collectAsStateWithLifecycle()
    val selectedCollection by vm.selectedCollection.collectAsStateWithLifecycle()
    val selectedForge by vm.selectedForgeFilter.collectAsStateWithLifecycle()
    val sortOption by vm.sortOption.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val ignoredUpdates by vm.ignoredUpdates.collectAsStateWithLifecycle()
    val installedApps by vm.installedApps.collectAsStateWithLifecycle()
    val installedByPkg by vm.installedByPackage.collectAsStateWithLifecycle()
    val availableUpdates by vm.availableUpdates.collectAsStateWithLifecycle()
    val updateCheckState by vm.updateCheckState.collectAsStateWithLifecycle()
    val isCheckingUpdates by vm.isCheckingUpdates.collectAsStateWithLifecycle()
    val storeUpdateStatus by vm.storeUpdateStatus.collectAsStateWithLifecycle()
    val storeDownloadState by vm.storeDownloadState.collectAsStateWithLifecycle()
    val storeLastCheckAt by vm.storeLastCheckAt.collectAsStateWithLifecycle()
    val resolvingCompanionId by vm.resolvingCompanionId.collectAsStateWithLifecycle()
    val resolvingAppIds by vm.resolvingAppIds.collectAsStateWithLifecycle()
    val quickDownloadErrors by vm.quickDownloadErrors.collectAsStateWithLifecycle()
    val pendingQuickDepWarning by vm.pendingQuickDepWarning.collectAsStateWithLifecycle()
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
    val catalogueRefreshStatus by vm.catalogueRefreshStatus.collectAsStateWithLifecycle()
    val morpheBundleAddedIds by vm.morpheBundleAddedIds.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var myAppsInitialTab by remember { mutableIntStateOf(0) }
    var showSplash by remember { mutableStateOf(settings.animationMode != AnimationMode.OFF) }

    LaunchedEffect(pendingNavTarget) {
        pendingNavTarget?.let { (openRoute, openAppId, _) ->
            vm.handleNotificationIntent(openRoute, openAppId)
            onConsumedNavTarget()
        }
    }

    LaunchedEffect(pendingOpenStoreUpdates) {
        pendingOpenStoreUpdates?.let {
            vm.handleStoreUpdateNotification()
            onConsumedStoreUpdates()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshInstalledApps(force = false)
                vm.refreshEnvironmentStatus()
                vm.reconcileStoreUpdateOnResume()
                vm.checkForUpdatesIfDue(force = false, notifyUser = true)
                vm.checkStoreUpdate(force = false, notifyUser = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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

    val networkRetryEpoch = rememberNetworkRetryEpoch()

    BackHandler(enabled = currentRoute == ZenqRoute.Main && currentTab != AppTab.STORE) {
        if (currentTab == AppTab.SEARCH && openedSearchFromHome) {
            vm.backFromSearchToStore()
        } else {
            vm.switchTab(AppTab.STORE)
        }
    }

    ZenqStoreTheme(
        themeMode = settings.themeMode,
        palettePreset = settings.palettePreset,
        dynamicColor = settings.dynamicColor,
        reducedMotion = settings.reducedMotion,
        animationMode = settings.animationMode,
    ) {
        CompositionLocalProvider(LocalNetworkRetryEpoch provides networkRetryEpoch) {
        val activeAnimMode = LocalAnimationMode.current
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
                                storeConfig = storeConfig,
                                homeSections = homeSections,
                                filteredApps = filteredApps,
                                categories = categories,
                                selectedPlatform = selectedPlatform,
                                selectedCategory = selectedCategory,
                                sortOption = sortOption,
                                selectedForge = selectedForge,
                                isGridView = settings.isGridView,
                                showSourceBadges = false,
                                installedByPackage = installedByPkg,
                                availableUpdates = availableUpdates,
                                downloads = downloads,
                                resolvingAppIds = resolvingAppIds + resolvingCatalogueIds,
                                quickDownloadErrors = quickDownloadErrors + catalogueDownloadErrors,
                                onSelectPlatform = vm::setSelectedPlatform,
                                onSelectCategory = vm::setSelectedCategory,
                                onSelectSort = vm::setSortOption,
                                onSelectForge = vm::setSelectedForgeFilter,
                                onToggleGridView = { vm.setGridView(!settings.isGridView) },
                                onRefresh = vm::refreshStoreCatalogue,
                                onOpenSearch = { vm.switchTab(AppTab.SEARCH) },
                                onOpenCollection = vm::openCollectionFromHome,
                                onOpenAi = { vm.navigateTo(ZenqRoute.AiAssistant) },
                                onOpenUpdates = { vm.navigateTo(ZenqRoute.Updates) },
                                storeUpdateStatus = storeUpdateStatus,
                                onOpenStoreUpdates = { vm.navigateTo(ZenqRoute.StoreUpdates) },
                                onDismissStoreUpdate = vm::dismissStoreUpdate,
                                onOpenApp = vm::openStoreListing,
                                onAppAction = { app ->
                                    requestNotifPermissionIfNeeded()
                                    vm.onHomeCardPrimaryAction(app)
                                },
                                storeFilterMode = storeFilterMode,
                                onSelectStoreFilterMode = vm::setStoreFilterMode,
                                totalStoreCount = mergedStoreApps.size,
                                isGenuineSyncing = genuineCatalogueState.isLoading,
                                canLoadMoreGenuine = genuineCatalogueState.canLoadMore,
                                onLoadMoreGenuine = vm::loadMoreGenuineApps,
                                isRefreshingCatalogue = isRefreshingCatalogue,
                                lastCatalogueRefreshAt = lastCatalogueRefreshAt,
                                catalogueRefreshStatus = catalogueRefreshStatus,
                                allAppsForBundle = allApps,
                                morpheBundleAddedIds = morpheBundleAddedIds,
                                onAddAppToMorpheBundle = vm::addAppToMorpheBundle,
                                onRemoveAppFromMorpheBundle = vm::removeAppFromMorpheBundle,
                                onResetMorpheBundle = vm::resetMorpheBundle,
                                onDownloadMorpheBundle = { apps ->
                                    requestNotifPermissionIfNeeded()
                                    vm.downloadBundleApps(apps)
                                },
                            )
                            AppTab.MODDED -> com.example.ui.screens.ModdedAppsScreen(
                                state = moddedCatalogueState,
                                downloads = downloads,
                                resolvingIds = resolvingCatalogueIds,
                                downloadErrors = catalogueDownloadErrors,
                                onRefresh = vm::refreshStoreCatalogue,
                                onSearch = vm::searchModdedApps,
                                onSelectCategory = vm::selectModdedCategory,
                                onSelectModCollection = vm::selectModdedCollection,
                                onSelectSort = vm::selectModdedSort,
                                onToggleDirectOnly = vm::toggleModdedDirectOnly,
                                onResetFilters = vm::resetModdedFilters,
                                onOpenSourcesTransparency = { vm.navigateTo(ZenqRoute.SourceTransparency) },
                                onOpenDetail = { app -> vm.navigateTo(ZenqRoute.CatalogueAppDetail(app.stableId)) },
                                onDownload = { app ->
                                    requestNotifPermissionIfNeeded()
                                    vm.downloadCatalogueApp(app)
                                },
                                onInstallTask = vm::installDownloadedTask,
                                onOpenExternalUrl = vm::openExternalUrl,
                                installedByPackage = installedByPkg,
                                onLaunchInstalled = vm::launchInstalledApp,
                            )
                            AppTab.SEARCH -> SearchScreen(
                                query = searchQuery,
                                categories = categories,
                                selectedCategory = selectedCategory,
                                selectedCollection = selectedCollection,
                                selectedForge = selectedForge,
                                sortOption = sortOption,
                                searchResults = searchResults,
                                recentSearches = recentSearches,
                                showSourceBadges = false,
                                installedByPackage = installedByPkg,
                                onQueryChange = vm::setSearchQuery,
                                onSubmitQuery = vm::submitSearch,
                                onRemoveRecentSearch = vm::removeRecentSearch,
                                onClearRecentSearches = vm::clearRecentSearches,
                                onSelectCategory = vm::setSelectedCategory,
                                onSelectCollection = vm::setSelectedCollection,
                                onSelectForge = vm::setSelectedForgeFilter,
                                onSelectSort = vm::setSortOption,
                                onOpenAi = { vm.navigateTo(ZenqRoute.AiAssistant) },
                                onOpenApp = vm::openStoreListing,
                                showBackButton = openedSearchFromHome,
                                onBack = vm::backFromSearchToStore,
                                unifiedSearchScope = unifiedSearchScope,
                                unifiedSearchSnapshot = unifiedSearchSnapshot,
                                onSelectSearchScope = vm::setUnifiedSearchScope,
                                onOpenExternalUrl = vm::openExternalUrl,
                                onDownloadUnifiedListing = { listing ->
                                    requestNotifPermissionIfNeeded()
                                    val existing = vm.findCatalogueApp(listing.stableId)
                                    if (existing != null) {
                                        vm.downloadCatalogueApp(existing)
                                    } else {
                                        vm.downloadCatalogueApp(
                                            com.example.data.catalogue.CatalogueApp(
                                                stableId = listing.stableId,
                                                packageName = listing.packageName,
                                                name = listing.name,
                                                summary = listing.description,
                                                versionName = listing.version,
                                                iconUrl = listing.iconUrl,
                                                developer = listing.developer,
                                                category = listing.category,
                                                sourceId = listing.sourceId,
                                                sourceName = listing.sourceName,
                                                classification = com.example.data.catalogue.AppClassification.GENUINE,
                                                webUrl = listing.webUrl,
                                                directDownloadUrl = listing.directDownloadUrl,
                                                supportsDirectDownload = listing.supportsDirectDownload,
                                                externalHandoffOnly = listing.externalHandoffOnly,
                                                backingStoreApp = listing.communityApp,
                                            )
                                        )
                                    }
                                },
                            )
                            AppTab.MY_APPS -> MyAppsScreen(
                                allStoreApps = allApps,
                                installedApps = installedApps,
                                downloads = downloads,
                                availableUpdates = availableUpdates,
                                updateCheckState = updateCheckState,
                                isCheckingUpdates = isCheckingUpdates,
                                favoriteIds = favoriteIds,
                                ignoredUpdates = ignoredUpdates,
                                showSourceBadges = false,
                                initialTab = myAppsInitialTab,
                                onRefreshInstalled = vm::refreshInstalledApps,
                                onCheckUpdates = vm::checkAllUpdates,
                                onUpdateAll = {
                                    requestNotifPermissionIfNeeded()
                                    vm.updateAllAvailable()
                                    myAppsInitialTab = 0
                                },
                                onDownloadUpdate = { entry ->
                                    val asset = entry.recommendedAsset
                                    if (asset != null) {
                                        requestNotifPermissionIfNeeded()
                                        vm.downloadAsset(entry.app, asset, entry.release.version, autoInstall = true)
                                        myAppsInitialTab = 0
                                    } else {
                                        vm.openStoreListing(entry.app)
                                    }
                                },
                                onIgnoreUpdate = vm::ignoreUpdate,
                                onOpenApp = vm::openStoreListing,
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
                                updatesCount = availableUpdates.size,
                                onNavigate = vm::navigateTo,
                                onSelectTab = vm::switchTab,
                            )
                        }

                        ZenqRoute.Updates,
                        ZenqRoute.StoreUpdates -> UpdatesScreen(
                            updates = availableUpdates,
                            updateCheckState = updateCheckState,
                            downloads = downloads,
                            onBack = { vm.popBack() },
                            onCheckUpdates = vm::checkAllUpdates,
                            onUpdateAll = {
                                requestNotifPermissionIfNeeded()
                                vm.updateAllAvailable()
                            },
                            onUpdateOne = { entry ->
                                val asset = entry.recommendedAsset
                                if (asset != null) {
                                    requestNotifPermissionIfNeeded()
                                    vm.downloadAsset(entry.app, asset, entry.release.version, autoInstall = true)
                                } else {
                                    vm.openStoreListing(entry.app)
                                }
                            },
                            onIgnore = vm::ignoreUpdate,
                            onOpenApp = vm::openStoreListing,
                            onPauseDownload = vm::pauseDownload,
                            onResumeDownload = {
                                requestNotifPermissionIfNeeded()
                                vm.resumeDownload(it)
                            },
                            onCancelDownload = vm::cancelDownload,
                            onInstallDownload = vm::installDownloadedTask,
                            initialSection = if (route == ZenqRoute.StoreUpdates) 1 else 0,
                            storeUpdateStatus = storeUpdateStatus,
                            storeDownloadState = storeDownloadState,
                            storeLastCheckedAt = storeLastCheckAt,
                            installedStoreVersionName = vm.installedStoreVersionName,
                            installedStoreVersionCode = vm.installedStoreVersionCode,
                            onCheckStoreUpdate = { vm.checkStoreUpdate(force = true) },
                            onDownloadStoreUpdate = { release ->
                                requestNotifPermissionIfNeeded()
                                vm.downloadAndInstallStoreUpdate(release)
                            },
                            onInstallStoreUpdate = vm::installReadyStoreUpdate,
                            onCancelStoreUpdate = vm::cancelStoreUpdateDownload,
                            onOpenUnknownAppsSettings = vm::openUnknownAppsSettings,
                            marketplaceUpdateState = marketplaceUpdateState,
                            onRefreshMarketplaceLinks = vm::refreshMarketplaceUpdateLinks,
                            onOpenExternalUrl = vm::openExternalUrl,
                        )

                        is ZenqRoute.AppDetail -> {
                            val app = allApps.firstOrNull { it.id == route.appId }
                            if (app != null) {
                                val dependencies = remember(app, installedByPkg) {
                                    vm.evaluateDependencies(app)
                                }
                                AppDetailScreen(
                                    app = app,
                                    installedInfo = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPkg[it] },
                                    isFavorite = app.id in favoriteIds,
                                    activeRelease = activeRelease,
                                    lockedVariant = lockedVariant,
                                    downloads = downloads,
                                    dependencies = dependencies,
                                    resolvingCompanionId = resolvingCompanionId,
                                    onBack = { vm.popBack() },
                                    onLoadRelease = { forge -> vm.loadReleaseForApp(app, forge) },
                                    onToggleFavorite = { vm.toggleFavorite(app.id) },
                                    onAddToOrbit = { vm.addStoreAppToOrbit(app) },
                                    onDownloadAsset = { asset, ver ->
                                        requestNotifPermissionIfNeeded()
                                        vm.downloadAsset(app, asset, ver)
                                    },
                                    onPauseDownload = vm::pauseDownload,
                                    onResumeDownload = { id ->
                                        requestNotifPermissionIfNeeded()
                                        vm.resumeDownload(id)
                                    },
                                    onCancelDownload = vm::cancelDownload,
                                    onInstallDownload = vm::installDownloadedTask,
                                    onInstallCompanion = { rule ->
                                        requestNotifPermissionIfNeeded()
                                        vm.downloadAndPrepareCompanion(rule)
                                    },
                                    onRecheckDependencies = vm::refreshInstalledApps,
                                    onLockVariant = { kw -> vm.setLockedVariant(app.id, kw) },
                                    onIgnoreUpdate = vm::ignoreUpdate,
                                    onLaunchInstalled = vm::launchInstalledApp,
                                    onScanInstalled = { info ->
                                        vm.scanInstalledApp(info)
                                        vm.navigateTo(ZenqRoute.Sentinel)
                                    },
                                    onOpenCompanionByPackage = { pkg ->
                                        allApps.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }?.let { companion ->
                                            vm.navigateTo(ZenqRoute.AppDetail(companion.id))
                                        }
                                    },
                                    onUninstallInstalled = vm::uninstallApp,
                                    installState = installState,
                                )
                            } else {
                                LaunchedEffect(route.appId) { vm.popBack() }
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
                            httpCacheBytes = storageStats.first,
                            downloadsBytes = storageStats.second,
                            onBack = { vm.popBack() },
                            onThemeMode = vm::setThemeMode,
                            onPalette = vm::setPalettePreset,
                            onDynamicColor = vm::setDynamicColor,
                            onAnimationMode = vm::setAnimationMode,
                            onReducedMotion = vm::setReducedMotion,
                            onShowSourceBadges = vm::setShowSourceBadges,
                            onInstallerMethod = vm::setInstallerMethod,
                            onConcurrentDownloads = vm::setConcurrentDownloads,
                            onWifiOnly = vm::setWifiOnly,
                            onAutoCheckUpdates = vm::setAutoCheckUpdates,
                            onUpdateCheckIntervalHours = vm::setUpdateCheckIntervalHours,
                            onAutoInstallUpdates = vm::setAutoInstallUpdates,
                            onPreferredAbi = vm::setPreferredAbi,
                            onVirusTotalKey = vm::setVirusTotalApiKey,
                            onDeveloperMode = vm::setDeveloperMode,
                            onClearCache = vm::clearHttpCache,
                            onClearDownloads = vm::clearAllDownloads,
                            storeUpdateStatus = storeUpdateStatus,
                            onCheckStoreUpdate = { vm.checkStoreUpdate(force = true) },
                            onOpenStoreUpdates = { vm.navigateTo(ZenqRoute.StoreUpdates) },
                        )

                        ZenqRoute.Privacy -> PrivacyPolicyScreen(
                            onBack = { vm.popBack() },
                        )

                        ZenqRoute.About -> AboutScreen(
                            releaseNotes = releaseNotes,
                            onBack = { vm.popBack() },
                            storeUpdateStatus = storeUpdateStatus,
                            onCheckStoreUpdate = { vm.checkStoreUpdate(force = true) },
                            onOpenStoreUpdates = { vm.navigateTo(ZenqRoute.StoreUpdates) },
                        )

                        is ZenqRoute.CatalogueAppDetail -> {
                            val catApp = vm.findCatalogueApp(route.stableId)
                            val catTask = catApp?.let { app ->
                                downloads.firstOrNull {
                                    it.appId == app.stableId ||
                                        (app.packageName.isNotBlank() && it.packageName == app.packageName) ||
                                        (app.backingStoreApp != null && it.appId == app.backingStoreApp.id)
                                }
                            }
                            com.example.ui.screens.CatalogueAppDetailScreen(
                                app = catApp,
                                downloadTask = catTask,
                                isResolving = catApp?.stableId in resolvingCatalogueIds,
                                errorText = catApp?.let { catalogueDownloadErrors[it.stableId] },
                                onBack = { vm.popBack() },
                                onDownload = { app ->
                                    requestNotifPermissionIfNeeded()
                                    vm.downloadCatalogueApp(app)
                                },
                                onInstallTask = vm::installDownloadedTask,
                                onOpenExternalUrl = vm::openExternalUrl,
                                onPauseDownload = vm::pauseDownload,
                                onResumeDownload = { id ->
                                    requestNotifPermissionIfNeeded()
                                    vm.resumeDownload(id)
                                },
                                onCancelDownload = vm::cancelDownload,
                                installedInfo = catApp?.packageName?.takeIf { it.isNotBlank() }?.let { installedByPkg[it] },
                                onLaunchInstalled = vm::launchInstalledApp,
                                onUninstallInstalled = vm::uninstallApp,
                                installState = installState,
                            )
                        }

                        ZenqRoute.Marketplace -> MarketplaceScreen(
                            allApps = allApps,
                            onBack = { vm.popBack() },
                            onOpenExternalUrl = vm::openExternalUrl,
                            onOpenCommunityHub = {
                                vm.popBack()
                                vm.switchTab(AppTab.STORE)
                            },
                        )

                        ZenqRoute.SourceTransparency -> com.example.ui.screens.SourceTransparencyScreen(
                            sources = registeredSources,
                            refreshingSourceIds = refreshingSourceIds,
                            onBack = { vm.popBack() },
                            onToggleEnabled = vm::toggleSourceEnabled,
                            onRefreshSource = vm::refreshSingleSource,
                            onRefreshAll = {
                                vm.refreshStoreCatalogue()
                            },
                            onOpenExternalUrl = vm::openExternalUrl,
                        )
                    }
                }

                val myAppsBadgeCount = activeDownloadCount + availableUpdates.size
                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail && currentRoute == ZenqRoute.Main) {
                            ZenqFloatingNavDock(
                                currentTab = currentTab,
                                activeDownloadCount = myAppsBadgeCount,
                                onSelectTab = vm::switchTab,
                            )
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
                                                activeDownloads = if (tab == AppTab.MY_APPS) myAppsBadgeCount else 0,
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
                                transitionSpec = {
                                    zenqRouteTransition(
                                        mode = activeAnimMode,
                                        isNavigatingBack = targetState == ZenqRoute.Main && initialState != ZenqRoute.Main,
                                    )
                                },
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            ZenqLottieOrFallback(
                                rawRes = R.raw.lottie_splash_pulse,
                                size = 168.dp,
                                loop = true,
                                allowInReduced = false,
                                fallback = {},
                            )
                            AsyncImage(
                                model = BrandConfig.LogoDrawableRes,
                                contentDescription = BrandConfig.APP_NAME,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(RoundedCornerShape(24.dp)),
                            )
                        }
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

            // Launch Android's PackageInstaller confirmation intent at most once and hand off cleanly
            LaunchedEffect(installState) {
                val pendingState = installState as? InstallState.PendingUserAction ?: return@LaunchedEffect
                if (pendingState.handedOffToSystem) return@LaunchedEffect
                val pendingIntent = InstallStatusBus.consumeConfirmIntentOnce(pendingState.confirmationId)
                    ?: return@LaunchedEffect
                // Dismiss ZENQ's processing UI BEFORE Android's native installer appears (no overlapping dialogs).
                InstallStatusBus.markConfirmationHandedOff(pendingState.confirmationId)
                runCatching { context.startActivity(pendingIntent) }.onFailure { err ->
                    InstallStatusBus.clearActiveSession(
                        InstallState.Failed(
                            packageName = pendingState.packageName,
                            reason = err.localizedMessage ?: "Unable to open Android installation prompt.",
                            appName = pendingState.appName,
                            iconUrl = pendingState.iconUrl,
                            canRetry = false,
                        )
                    )
                }
            }

            // Single-authority native PackageInstaller processing & result feedback dialog
            when (val state = installState) {
                is InstallState.Installing -> {
                    val pct = if (state.progress in 0f..1f) (state.progress * 100f).toInt() else -1
                    AlertDialog(
                        onDismissRequest = { /* Keep visible while processing/staging */ },
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (state.iconUrl.isNotBlank() || state.appName.isNotBlank()) {
                                    ZenqAppIcon(
                                        iconUrl = state.iconUrl,
                                        appName = state.appName.ifBlank { state.packageName },
                                        size = 38.dp,
                                        cornerRadius = 10.dp,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.stageLabel.ifBlank { "Processing installation" },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (state.appName.isNotBlank()) {
                                        Text(
                                            text = state.appName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        },
                        text = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (pct in 0..100) {
                                    ZenqAnimatedProgressBar(
                                        progress = state.progress,
                                        height = 8.dp,
                                    )
                                } else {
                                    androidx.compose.material3.LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = state.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (pct in 0..100) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "$pct%",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = vm::cancelActiveInstall,
                                modifier = Modifier.testTag("install_cancel_button"),
                            ) {
                                Text("Cancel")
                            }
                        },
                    )
                }
                is InstallState.PendingUserAction -> {
                    // Only display a brief transitional state BEFORE Android's native installer is launched.
                    // Once handed off, render no ZENQ dialog so two dialogs never overlap.
                    if (!state.handedOffToSystem) {
                        val label = state.appName.ifBlank { state.packageName.ifBlank { "this app" } }
                        AlertDialog(
                            onDismissRequest = { /* Transitioning cleanly to Android installer */ },
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (state.iconUrl.isNotBlank() || label.isNotBlank()) {
                                        ZenqAppIcon(
                                            iconUrl = state.iconUrl,
                                            appName = label,
                                            size = 38.dp,
                                            cornerRadius = 10.dp,
                                        )
                                    }
                                    Text(
                                        text = "Processed",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            },
                            text = {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    androidx.compose.material3.LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Text(
                                        text = "Opening Android installer for $label…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            confirmButton = {},
                        )
                    }
                }
                is InstallState.Success -> {
                    AlertDialog(
                        onDismissRequest = vm::dismissInstallState,
                        icon = {
                            ZenqLottieOrFallback(
                                rawRes = R.raw.lottie_success_check,
                                size = 56.dp,
                                loop = false,
                                allowInReduced = true,
                                fallback = {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = StatusSafe,
                                        modifier = Modifier.size(40.dp),
                                    )
                                },
                            )
                        },
                        title = { Text("Installed Successfully") },
                        text = { Text("${state.appName} has been installed via Android PackageInstaller.") },
                        confirmButton = {
                            Button(
                                onClick = vm::dismissInstallState,
                                modifier = Modifier.testTag("install_done_button"),
                            ) { Text("Done") }
                        },
                        dismissButton = if (state.packageName.isNotBlank()) {
                            {
                                TextButton(onClick = {
                                    vm.dismissInstallState()
                                    vm.launchInstalledApp(state.packageName)
                                }) {
                                    Text("Open App")
                                }
                            }
                        } else null,
                    )
                }
                is InstallState.Failed -> {
                    val needsPermission = state.reason.contains("unknown apps", ignoreCase = true)
                    val canRetryNative = state.canRetry && state.filePath.isNotBlank() && !needsPermission
                    AlertDialog(
                        onDismissRequest = vm::dismissInstallState,
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (state.iconUrl.isNotBlank() || state.appName.isNotBlank()) {
                                    ZenqAppIcon(
                                        iconUrl = state.iconUrl,
                                        appName = state.appName.ifBlank { state.packageName },
                                        size = 34.dp,
                                        cornerRadius = 10.dp,
                                    )
                                }
                                Text("Installation Status")
                            }
                        },
                        text = { Text(state.reason) },
                        confirmButton = {
                            when {
                                needsPermission -> {
                                    Button(
                                        onClick = {
                                            vm.dismissInstallState()
                                            vm.openInstallUnknownAppsSettings()
                                        },
                                        modifier = Modifier.testTag("install_open_settings_button"),
                                    ) { Text("Open Settings") }
                                }
                                canRetryNative -> {
                                    Button(
                                        onClick = {
                                            val fp = state.filePath
                                            val name = state.appName
                                            val pkg = state.packageName
                                            val icon = state.iconUrl
                                            vm.dismissInstallState()
                                            vm.retryInstall(fp, name, pkg, icon)
                                        },
                                        modifier = Modifier.testTag("install_retry_button"),
                                    ) { Text("Retry") }
                                }
                                else -> {
                                    Button(
                                        onClick = vm::dismissInstallState,
                                        modifier = Modifier.testTag("install_ok_button"),
                                    ) { Text("OK") }
                                }
                            }
                        },
                        dismissButton = if (needsPermission || canRetryNative) {
                            { TextButton(onClick = vm::dismissInstallState) { Text("Dismiss") } }
                        } else null,
                    )
                }
                is InstallState.Cancelled -> {
                    val canRetryNative = state.canRetry && state.filePath.isNotBlank()
                    AlertDialog(
                        onDismissRequest = vm::dismissInstallState,
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (state.iconUrl.isNotBlank() || state.appName.isNotBlank()) {
                                    ZenqAppIcon(
                                        iconUrl = state.iconUrl,
                                        appName = state.appName.ifBlank { state.packageName },
                                        size = 34.dp,
                                        cornerRadius = 10.dp,
                                    )
                                }
                                Text("Installation Cancelled")
                            }
                        },
                        text = { Text(state.reason.ifBlank { "Installation was cancelled. The downloaded APK is still available if you want to retry." }) },
                        confirmButton = {
                            if (canRetryNative) {
                                Button(
                                    onClick = {
                                        val fp = state.filePath
                                        val name = state.appName
                                        val pkg = state.packageName
                                        val icon = state.iconUrl
                                        vm.dismissInstallState()
                                        vm.retryInstall(fp, name, pkg, icon)
                                    },
                                    modifier = Modifier.testTag("install_retry_button"),
                                ) { Text("Retry Install") }
                            } else {
                                Button(
                                    onClick = vm::dismissInstallState,
                                    modifier = Modifier.testTag("install_ok_button"),
                                ) { Text("OK") }
                            }
                        },
                        dismissButton = if (canRetryNative) {
                            { TextButton(onClick = vm::dismissInstallState) { Text("Dismiss") } }
                        } else null,
                    )
                }
                InstallState.Idle -> {}
            }

            // Missing dependency confirmation for Home card quick downloads
            pendingQuickDepWarning?.let { depApp ->
                val missingDeps = remember(depApp, installedByPkg) {
                    vm.evaluateDependencies(depApp).filter {
                        it.status == com.example.domain.DependencyStatusKind.MISSING ||
                            it.status == com.example.domain.DependencyStatusKind.INSTALLED_LEGACY ||
                            it.status == com.example.domain.DependencyStatusKind.OUTDATED
                    }
                }
                val depNames = missingDeps.joinToString(", ") { it.rule.displayName }
                AlertDialog(
                    onDismissRequest = vm::dismissQuickDepWarning,
                    title = { Text("Companion Required") },
                    text = {
                        Text(
                            "${depApp.name} requires $depNames. You can install the companion first from App Details or continue downloading anyway."
                        )
                    },
                    confirmButton = {
                        Button(onClick = vm::confirmQuickDownloadIgnoringDeps) {
                            Text("Download Anyway")
                        }
                    },
                    dismissButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = {
                                    vm.dismissQuickDepWarning()
                                    vm.loadLockedVariant(depApp.id)
                                    vm.navigateTo(ZenqRoute.AppDetail(depApp.id))
                                }
                            ) {
                                Text("View Details")
                            }
                            TextButton(onClick = vm::dismissQuickDepWarning) {
                                Text("Cancel")
                            }
                        }
                    },
                )
            }
            // Independent ZENQ STORE self-update dialog (shown only when a newer non-dismissed release is found
            // and the user isn't already viewing the dedicated ZENQ STORE tab inside Update Center).
            val pendingStoreUpdate = storeUpdateStatus as? StoreUpdateCheckStatus.UpdateAvailable
            val suppressDialogForState = storeDownloadState is StoreDownloadState.InstallerOpened ||
                storeDownloadState is StoreDownloadState.InstallationPending ||
                storeDownloadState is StoreDownloadState.Installed
            if (pendingStoreUpdate != null &&
                !pendingStoreUpdate.isDismissed &&
                !suppressDialogForState &&
                currentRoute != ZenqRoute.StoreUpdates &&
                currentRoute != ZenqRoute.Updates &&
                installState is InstallState.Idle &&
                !showSplash
            ) {
                StoreUpdateDialog(
                    update = pendingStoreUpdate,
                    downloadState = storeDownloadState,
                    onDownloadAndInstall = {
                        requestNotifPermissionIfNeeded()
                        vm.downloadAndInstallStoreUpdate(pendingStoreUpdate.release)
                    },
                    onInstallReady = vm::installReadyStoreUpdate,
                    onCancelDownload = vm::cancelStoreUpdateDownload,
                    onOpenUnknownAppsSettings = vm::openUnknownAppsSettings,
                    onLater = { vm.dismissStoreUpdate(pendingStoreUpdate.release) },
                )
            }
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
    val mode = LocalAnimationMode.current
    val iconScale by animateFloatAsState(
        targetValue = if (selected && mode == AnimationMode.FULL) 1.12f else 1f,
        animationSpec = if (mode == AnimationMode.FULL) ZenqMotionTokens.popSpring() else ZenqMotionTokens.smoothTween(100),
        label = "nav_icon_scale",
    )
    val icon = when (tab) {
        AppTab.STORE -> if (selected) Icons.Rounded.Explore else Icons.Outlined.Explore
        AppTab.MODDED -> if (selected) Icons.Rounded.Extension else Icons.Outlined.Extension
        AppTab.SEARCH -> if (selected) Icons.Rounded.Search else Icons.Outlined.Search
        AppTab.MY_APPS -> if (selected) Icons.Rounded.Apps else Icons.Outlined.Apps
        AppTab.ORBIT -> if (selected) Icons.Rounded.Hub else Icons.Outlined.Hub
        AppTab.XTRA -> if (selected) Icons.Rounded.Widgets else Icons.Outlined.Widgets
    }
    val iconModifier = Modifier.graphicsLayer {
        scaleX = iconScale
        scaleY = iconScale
    }
    if (activeDownloads > 0) {
        BadgedBox(badge = { Badge { Text("$activeDownloads") } }) {
            Icon(icon, contentDescription = tab.label, modifier = iconModifier)
        }
    } else {
        Icon(icon, contentDescription = tab.label, modifier = iconModifier)
    }
}
