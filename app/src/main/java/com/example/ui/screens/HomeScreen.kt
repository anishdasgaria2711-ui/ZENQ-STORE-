package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FilterListOff
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.branding.BrandConfig
import com.example.data.catalogue.TrendingDiscoveryEngine
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.AnimationMode
import com.example.domain.CardActionStatus
import com.example.domain.CatalogueRefreshOutcome
import com.example.domain.CatalogueRefreshStatus
import com.example.domain.CuratedBundle
import com.example.domain.DownloadTask
import com.example.domain.ForgeType
import com.example.domain.HomeDiscoverySections
import com.example.domain.InstalledAppInfo
import com.example.domain.LoadState
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import com.example.domain.StoreConfigData
import com.example.domain.StoreFilterMode
import com.example.domain.StorePlatform
import com.example.domain.UpdateEntry
import com.example.ui.ZenqViewModel
import com.example.ui.components.AppGridCard
import com.example.ui.components.AppListCard
import com.example.ui.components.CardActionButton
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.ForgeBadge
import com.example.ui.components.MorpheEssentialsBundleCard
import com.example.ui.components.MorpheEssentialsDefaults
import com.example.ui.components.SkeletonAppCard
import com.example.ui.components.ZenqAppIcon
import com.example.ui.components.ZenqAppSquareTile
import com.example.ui.components.ZenqGlassCircleButton
import com.example.ui.components.ZenqGlassFilterPill
import com.example.ui.components.ZenqGlassSectionHeader
import com.example.ui.components.zenqLiquidGlass
import com.example.ui.icons.ZenqIconEngine
import com.example.ui.motion.ZenqFloatingOrbs
import com.example.ui.motion.ZenqMotionTokens
import com.example.ui.motion.zenqPressScale
import com.example.ui.motion.zenqStaggerEntrance
import com.example.ui.theme.LocalAnimationMode
import com.example.ui.theme.StatusSafe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class HomeDrillSection(val title: String) {
    RECOMMENDED("Recommended For You"),
    NEW_AND_UPDATED("New & Updated"),
    MOST_POPULAR("Most Popular"),
    HIDDEN_GEMS("Hidden Gems"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    storeState: LoadState<List<StoreApp>>,
    storeConfig: StoreConfigData,
    homeSections: HomeDiscoverySections,
    filteredApps: List<StoreApp>,
    categories: List<String>,
    selectedPlatform: StorePlatform,
    selectedCategory: String,
    sortOption: SortOption,
    selectedForge: ForgeType? = null,
    isGridView: Boolean,
    showSourceBadges: Boolean,
    installedByPackage: Map<String, InstalledAppInfo>,
    availableUpdates: List<UpdateEntry> = emptyList(),
    downloads: List<DownloadTask> = emptyList(),
    resolvingAppIds: Set<String> = emptySet(),
    quickDownloadErrors: Map<String, String> = emptyMap(),
    onSelectPlatform: (StorePlatform) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onSelectForge: (ForgeType?) -> Unit = {},
    onToggleGridView: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCollection: (StoreCollectionFilter) -> Unit,
    onOpenAi: () -> Unit = {},
    onOpenUpdates: () -> Unit = {},
    storeUpdateStatus: com.example.data.selfupdate.StoreUpdateCheckStatus = com.example.data.selfupdate.StoreUpdateCheckStatus.Idle,
    onOpenStoreUpdates: () -> Unit = {},
    onDismissStoreUpdate: (com.example.data.selfupdate.StoreReleaseInfo) -> Unit = {},
    onOpenApp: (StoreApp) -> Unit,
    onAppAction: (StoreApp) -> Unit = {},
    storeFilterMode: StoreFilterMode = StoreFilterMode.ALL,
    onSelectStoreFilterMode: (StoreFilterMode) -> Unit = {},
    totalStoreCount: Int = 0,
    isGenuineSyncing: Boolean = false,
    canLoadMoreGenuine: Boolean = false,
    onLoadMoreGenuine: () -> Unit = {},
    isRefreshingCatalogue: Boolean = false,
    lastCatalogueRefreshAt: Long = 0L,
    catalogueRefreshStatus: CatalogueRefreshStatus = CatalogueRefreshStatus(),
    allAppsForBundle: List<StoreApp> = emptyList(),
    morpheBundleAddedIds: List<String> = emptyList(),
    onAddAppToMorpheBundle: (String) -> Unit = {},
    onRemoveAppFromMorpheBundle: (String) -> Unit = {},
    onResetMorpheBundle: () -> Unit = {},
    onDownloadMorpheBundle: (List<StoreApp>) -> Unit = {},
) {
    var showSortFilterDialog by remember { mutableStateOf(false) }
    var showPlatformMenu by remember { mutableStateOf(false) }
    var showStoreFilterMenu by remember { mutableStateOf(false) }
    var showCollectionsMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedBundleForSheet by remember { mutableStateOf<Pair<CuratedBundle, List<StoreApp>>?>(null) }
    var showMorpheBundleSheet by remember { mutableStateOf(false) }
    var activeDrillSection by remember { mutableStateOf<HomeDrillSection?>(null) }
    val bundleCatalogPool = remember(allAppsForBundle, storeState) {
        if (allAppsForBundle.isNotEmpty()) allAppsForBundle
        else (storeState as? LoadState.Success)?.data.orEmpty()
    }
    val morpheEntries = remember(bundleCatalogPool, installedByPackage, morpheBundleAddedIds) {
        if (bundleCatalogPool.isEmpty()) emptyList()
        else MorpheEssentialsDefaults.resolveEntries(
            allApps = bundleCatalogPool,
            installedByPackage = installedByPackage,
            customAddedIds = morpheBundleAddedIds,
        )
    }
    val morpheCollageBundle = remember(morpheEntries) {
        CuratedBundle(
            id = "morphe_essentials",
            title = "Morphe Essentials",
            description = "Essential media and social apps, morphed for power.",
            badge = "Hot",
            appIds = morpheEntries.mapNotNull { it.app?.id },
        )
    }
    val morpheCollagePreviewApps = remember(morpheEntries) {
        morpheEntries.take(4).map { entry ->
            entry.app ?: StoreApp(
                id = entry.id,
                name = entry.displayTitle,
                description = "",
                iconUrl = "",
                repoUrl = "",
                githubRepo = "",
                gitlabRepo = "",
                gitlabDomain = "",
                codebergRepo = "",
                releaseKeyword = "",
                packageName = "",
                category = entry.category,
                author = "",
                downloadUrl = "",
                screenshots = emptyList(),
                platform = "Android",
            )
        }
    }

    val collectionChips = remember {
        StoreCollectionFilter.entries.filter { it != StoreCollectionFilter.ALL }
    }
    val displayedApps = remember(activeDrillSection, homeSections.hiddenGems, filteredApps, selectedForge) {
        if (activeDrillSection == HomeDrillSection.HIDDEN_GEMS) {
            homeSections.hiddenGems.filter { app ->
                selectedForge == null || app.primaryForge == selectedForge
            }
        } else {
            filteredApps
        }
    }
    val gridRows = remember(displayedApps, isGridView) {
        if (isGridView) displayedApps.chunked(2) else emptyList()
    }
    val recommendedApps = remember(homeSections) {
        (homeSections.mostStarred.take(4) + homeSections.spotlight.drop(1).take(4) + homeSections.mostDownloaded.take(4))
            .distinctBy { it.id }
            .take(10)
    }
    val effectiveRecommended = remember(homeSections.recommendedApps, recommendedApps) {
        homeSections.recommendedApps.ifEmpty { recommendedApps }
    }
    val catShelves = remember(homeSections) {
        listOf(
            "Productivity" to homeSections.productivity,
            "Entertainment" to homeSections.entertainment,
            "Communication" to homeSections.communication,
            "Photography" to homeSections.photography,
            "Tools & Utilities" to homeSections.toolsAndUtilities,
            "Security & Privacy" to homeSections.securityAndPrivacy,
            "Customization" to homeSections.customization,
        )
    }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 2 }
    }
    val isDrillDown = selectedCategory != "All" ||
        activeDrillSection != null ||
        storeFilterMode != StoreFilterMode.ALL

    val exitDrillDown: () -> Unit = {
        activeDrillSection = null
        if (storeFilterMode != StoreFilterMode.ALL) onSelectStoreFilterMode(StoreFilterMode.ALL)
        if (selectedCategory != "All") onSelectCategory("All")
        if (sortOption != SortOption.RELEVANCE) onSelectSort(SortOption.RELEVANCE)
        coroutineScope.launch { listState.scrollToItem(0) }
    }

    val openDrillSection: (HomeDrillSection, SortOption) -> Unit = { section, targetSort ->
        if (selectedCategory != "All") onSelectCategory("All")
        onSelectSort(targetSort)
        activeDrillSection = section
        coroutineScope.launch { listState.scrollToItem(0) }
    }

    BackHandler(enabled = isDrillDown && selectedBundleForSheet == null && !showMorpheBundleSheet && !showSortFilterDialog) {
        exitDrillDown()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Soft ambient Liquid Glass light glow behind cards (FULL animation mode only)
        ZenqFloatingOrbs(
            primaryColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
            secondaryColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f),
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .align(Alignment.TopCenter),
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("home_screen"),
            contentPadding = PaddingValues(top = 6.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Compact Liquid Glass Header Row (Search Pill + Updates + Refresh)
            item(key = "home_glass_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val searchPillInteraction = remember { MutableInteractionSource() }
                        val previewLogo = if (LocalInspectionMode.current) {
                            painterResource(BrandConfig.LogoDrawableRes)
                        } else null

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .zenqPressScale(searchPillInteraction, pressedScale = 0.985f)
                                .zenqLiquidGlass(shape = CircleShape)
                                .clickable(
                                    interactionSource = searchPillInteraction,
                                    indication = androidx.compose.material3.ripple(),
                                    onClick = onOpenSearch,
                                )
                                .testTag("home_search_pill"),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AsyncImage(
                                    model = BrandConfig.LogoDrawableRes,
                                    contentDescription = "${BrandConfig.APP_NAME} logo",
                                    placeholder = previewLogo,
                                    error = previewLogo,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Text(
                                    text = "Search open-source apps…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        // Compact Updates Liquid Glass button with counter dot
                        Box(contentAlignment = Alignment.TopEnd) {
                            ZenqGlassCircleButton(
                                onClick = onOpenUpdates,
                                contentDescription = if (availableUpdates.isNotEmpty()) {
                                    "${availableUpdates.size} updates available"
                                } else {
                                    "Updates"
                                },
                                icon = Icons.Rounded.SystemUpdate,
                                visualSize = 44.dp,
                                tint = if (availableUpdates.isNotEmpty()) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.testTag("home_updates_button"),
                            )
                            if (availableUpdates.isNotEmpty()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(top = 2.dp, end = 2.dp),
                                ) {
                                    Text(
                                        text = availableUpdates.size.coerceAtMost(99).toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onError,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }

                        ZenqGlassCircleButton(
                            onClick = onRefresh,
                            contentDescription = "Refresh catalogue",
                            icon = Icons.Rounded.Refresh,
                            visualSize = 44.dp,
                            modifier = Modifier.testTag("home_refresh_button"),
                        )
                    }

                    // Crisp 1-line brand + creator credit + live count strip (never wraps!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = BrandConfig.APP_NAME,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                            Text(
                                text = "• MADE WITH ❤️ BY ANISH",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (isRefreshingCatalogue || isGenuineSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 1.6.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = when (storeState) {
                                    is LoadState.Success -> {
                                        val displayCount = if (totalStoreCount > 0) totalStoreCount else storeState.data.size
                                        val suffix = when {
                                            isRefreshingCatalogue || isGenuineSyncing -> "syncing…"
                                            storeState.isFromCache -> "cached"
                                            else -> "live"
                                        }
                                        "$displayCount apps • $suffix"
                                    }
                                    is LoadState.Loading -> "Syncing…"
                                    is LoadState.Error -> "Offline"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    val effectiveRefreshTs = maxOf(lastCatalogueRefreshAt, catalogueRefreshStatus.lastSuccessfulRefreshAtMs)
                    var tickerNowMs by remember { mutableStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(effectiveRefreshTs, isRefreshingCatalogue) {
                        while (true) {
                            tickerNowMs = System.currentTimeMillis()
                            delay(30_000L)
                        }
                    }
                    val statusLineText = when {
                        isRefreshingCatalogue || catalogueRefreshStatus.isRefreshing -> {
                            val lastPart = if (effectiveRefreshTs > 0L) {
                                " • Last synced ${formatRelativeRefresh(effectiveRefreshTs, tickerNowMs)}"
                            } else ""
                            "Refreshing catalogue…$lastPart"
                        }
                        catalogueRefreshStatus.outcome == CatalogueRefreshOutcome.PARTIAL -> {
                            val rel = if (effectiveRefreshTs > 0L) " (${formatRelativeRefresh(effectiveRefreshTs, tickerNowMs)})" else ""
                            "Partially updated$rel — cached kept"
                        }
                        catalogueRefreshStatus.outcome == CatalogueRefreshOutcome.FAILED -> {
                            val rel = if (effectiveRefreshTs > 0L) " (saved ${formatRelativeRefresh(effectiveRefreshTs, tickerNowMs)})" else ""
                            "Refresh failed — showing saved catalogue$rel"
                        }
                        effectiveRefreshTs > 0L && storeState is LoadState.Success -> {
                            "Updated ${formatRelativeRefresh(effectiveRefreshTs, tickerNowMs)}"
                        }
                        else -> ""
                    }
                    if (statusLineText.isNotEmpty()) {
                        Text(
                            text = statusLineText,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (catalogueRefreshStatus.outcome) {
                                CatalogueRefreshOutcome.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                                CatalogueRefreshOutcome.PARTIAL -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.90f)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                            },
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .align(Alignment.End)
                                .testTag("home_refresh_status_text"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Separate ZENQ STORE self-update banner (never combined with App Updates)
            if (storeUpdateStatus is com.example.data.selfupdate.StoreUpdateCheckStatus.UpdateAvailable &&
                !storeUpdateStatus.isDismissed
            ) {
                item(key = "home_store_update_banner_item") {
                    com.example.ui.components.HomeStoreUpdateBanner(
                        release = storeUpdateStatus.release,
                        installedVersionName = storeUpdateStatus.installedVersionName,
                        onOpenStoreUpdate = onOpenStoreUpdates,
                        onDismiss = { onDismissStoreUpdate(storeUpdateStatus.release) },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            // 2. Single Compact Sliding Liquid Glass Filter Strip
            item(key = "home_compact_filter_strip") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("platform_tabs"),
                ) {
                    // 1. Primary Filter / Sources Dropdown Pill (always immediately visible)
                    item(key = "home_pill_store_filter") {
                        Box {
                            ZenqGlassFilterPill(
                                label = when (storeFilterMode) {
                                    StoreFilterMode.ALL -> "Sources"
                                    else -> storeFilterMode.label
                                },
                                selected = storeFilterMode != StoreFilterMode.ALL,
                                onClick = { showStoreFilterMenu = true },
                                leadingIcon = Icons.Rounded.FilterList,
                                trailingIcon = Icons.Rounded.ArrowDropDown,
                                modifier = Modifier.testTag("store_filter_mode_dropdown"),
                            )
                            DropdownMenu(
                                expanded = showStoreFilterMenu,
                                onDismissRequest = { showStoreFilterMenu = false },
                            ) {
                                StoreFilterMode.entries.forEach { modeOption ->
                                    DropdownMenuItem(
                                        text = { Text(modeOption.label) },
                                        leadingIcon = {
                                            if (storeFilterMode == modeOption) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                        },
                                        onClick = {
                                            activeDrillSection = null
                                            onSelectStoreFilterMode(modeOption)
                                            showStoreFilterMenu = false
                                            coroutineScope.launch { listState.scrollToItem(0) }
                                        },
                                        modifier = Modifier.testTag("store_filter_option_${modeOption.name.lowercase()}"),
                                    )
                                }
                            }
                        }
                    }

                    // 2. All chip
                    item(key = "home_chip_all") {
                        val isAllSelected = storeFilterMode == StoreFilterMode.ALL &&
                            selectedCategory == "All" &&
                            activeDrillSection == null
                        ZenqGlassFilterPill(
                            label = "All",
                            selected = isAllSelected,
                            onClick = {
                                activeDrillSection = null
                                onSelectStoreFilterMode(StoreFilterMode.ALL)
                                onSelectCategory("All")
                                coroutineScope.launch { listState.scrollToItem(0) }
                            },
                            leadingIcon = Icons.Rounded.Home,
                            modifier = Modifier.testTag("store_filter_chip_all"),
                        )
                    }

                    // 2. Trending chip
                    item(key = "home_chip_trending") {
                        val isTrending = storeFilterMode == StoreFilterMode.TRENDING
                        ZenqGlassFilterPill(
                            label = "Trending",
                            selected = isTrending,
                            onClick = {
                                activeDrillSection = null
                                onSelectStoreFilterMode(if (isTrending) StoreFilterMode.ALL else StoreFilterMode.TRENDING)
                                coroutineScope.launch { listState.scrollToItem(0) }
                            },
                            leadingIcon = Icons.AutoMirrored.Rounded.TrendingUp,
                            modifier = Modifier.testTag("store_filter_chip_trending"),
                        )
                    }

                    // 3. Popular chip
                    item(key = "home_chip_popular") {
                        val isPopular = storeFilterMode == StoreFilterMode.POPULAR
                        ZenqGlassFilterPill(
                            label = "Popular",
                            selected = isPopular,
                            onClick = {
                                activeDrillSection = null
                                onSelectStoreFilterMode(if (isPopular) StoreFilterMode.ALL else StoreFilterMode.POPULAR)
                                coroutineScope.launch { listState.scrollToItem(0) }
                            },
                            leadingIcon = Icons.Rounded.Star,
                            modifier = Modifier.testTag("store_filter_chip_popular"),
                        )
                    }

                    // 4. New chip
                    item(key = "home_chip_new") {
                        val isNew = storeFilterMode == StoreFilterMode.NEW
                        ZenqGlassFilterPill(
                            label = "New",
                            selected = isNew,
                            onClick = {
                                activeDrillSection = null
                                onSelectStoreFilterMode(if (isNew) StoreFilterMode.ALL else StoreFilterMode.NEW)
                                coroutineScope.launch { listState.scrollToItem(0) }
                            },
                            leadingIcon = Icons.Rounded.NewReleases,
                            modifier = Modifier.testTag("store_filter_chip_new"),
                        )
                    }

                    // 5. Recently Updated chip
                    item(key = "home_chip_recent") {
                        val isRecent = storeFilterMode == StoreFilterMode.RECENTLY_UPDATED
                        ZenqGlassFilterPill(
                            label = "Recently Updated",
                            selected = isRecent,
                            onClick = {
                                activeDrillSection = null
                                onSelectStoreFilterMode(if (isRecent) StoreFilterMode.ALL else StoreFilterMode.RECENTLY_UPDATED)
                                coroutineScope.launch { listState.scrollToItem(0) }
                            },
                            leadingIcon = Icons.Rounded.Update,
                            modifier = Modifier.testTag("store_filter_chip_recent"),
                        )
                    }

                    // 6. Categories Dropdown chip
                    item(key = "home_pill_categories") {
                        val isCategoryActive = selectedCategory != "All"
                        var showCategoriesMenu by remember { mutableStateOf(false) }
                        Box {
                            ZenqGlassFilterPill(
                                label = if (isCategoryActive) selectedCategory else "Categories",
                                selected = isCategoryActive,
                                onClick = { showCategoriesMenu = true },
                                trailingIcon = Icons.Rounded.ArrowDropDown,
                                modifier = Modifier.testTag("store_filter_chip_categories"),
                            )
                            DropdownMenu(
                                expanded = showCategoriesMenu,
                                onDismissRequest = { showCategoriesMenu = false },
                            ) {
                                categories.forEach { cat ->
                                    val isSelected = selectedCategory == cat
                                    DropdownMenuItem(
                                        text = { Text(cat) },
                                        leadingIcon = if (isSelected) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                        } else null,
                                        onClick = {
                                            activeDrillSection = null
                                            onSelectCategory(cat)
                                            showCategoriesMenu = false
                                            coroutineScope.launch { listState.scrollToItem(0) }
                                        },
                                        modifier = Modifier.testTag("category_chip_$cat"),
                                    )
                                }
                            }
                        }
                    }

                    // 7. Open Source chip
                    item(key = "home_chip_open_source") {
                        val isOss = storeFilterMode == StoreFilterMode.OPEN_SOURCE
                        ZenqGlassFilterPill(
                            label = "Open Source",
                            selected = isOss,
                            onClick = {
                                activeDrillSection = null
                                onSelectStoreFilterMode(if (isOss) StoreFilterMode.ALL else StoreFilterMode.OPEN_SOURCE)
                                coroutineScope.launch { listState.scrollToItem(0) }
                            },
                            leadingIcon = Icons.Rounded.Code,
                            modifier = Modifier.testTag("store_filter_chip_open_source"),
                        )
                    }

                    // 8. Collections Dropdown Pill
                    item(key = "home_pill_collections") {
                        Box(modifier = Modifier.testTag("home_collections_row")) {
                            ZenqGlassFilterPill(
                                label = "Collections",
                                selected = false,
                                onClick = { showCollectionsMenu = true },
                                leadingIcon = Icons.Rounded.Apps,
                                trailingIcon = Icons.Rounded.ArrowDropDown,
                            )
                            DropdownMenu(
                                expanded = showCollectionsMenu,
                                onDismissRequest = { showCollectionsMenu = false },
                            ) {
                                collectionChips.forEach { col ->
                                    DropdownMenuItem(
                                        text = { Text(col.label) },
                                        onClick = {
                                            showCollectionsMenu = false
                                            onOpenCollection(col)
                                        },
                                        modifier = Modifier.testTag("home_collection_${col.name.lowercase()}"),
                                    )
                                }
                            }
                        }
                    }

                    // 10. Sort Dropdown Pill
                    item(key = "home_pill_sort") {
                        Box {
                            ZenqGlassFilterPill(
                                label = sortOption.label,
                                selected = sortOption != SortOption.RELEVANCE,
                                onClick = { showSortMenu = true },
                                leadingIcon = Icons.Rounded.SwapVert,
                                trailingIcon = Icons.Rounded.ArrowDropDown,
                            )
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                SortOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = { Text(opt.label) },
                                        leadingIcon = {
                                            if (sortOption == opt) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                        },
                                        onClick = {
                                            onSelectSort(opt)
                                            showSortMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 11. Reset Filter Pill
                    if (isDrillDown || sortOption != SortOption.RELEVANCE) {
                        item(key = "home_pill_reset") {
                            ZenqGlassFilterPill(
                                label = "Reset",
                                selected = false,
                                onClick = exitDrillDown,
                                leadingIcon = Icons.Rounded.FilterListOff,
                                modifier = Modifier.testTag("store_filter_chip_reset"),
                            )
                        }
                    }
                }
            }

            // 3. Discovery Mode Sections (when catalogue loaded & no category/section drill-down active)
            if (storeState is LoadState.Success && !isDrillDown) {
                // 3a. Trending Now / Hero Spotlight (1)
                val heroApps = homeSections.trendingNow.ifEmpty { homeSections.spotlight }.ifEmpty { homeSections.mostStarred.take(5) }
                if (heroApps.isNotEmpty()) {
                    item(key = "sec_hero_pager") {
                        HeroSpotlightPager(
                            apps = heroApps,
                            installedByPackage = installedByPackage,
                            onOpenApp = onOpenApp,
                            modifier = Modifier.testTag("home_hero_pager"),
                        )
                    }
                }

                // 3b. Most Downloaded (2) — ONLY displayed when verified download statistics exist!
                if (homeSections.mostDownloaded.isNotEmpty()) {
                    item(key = "sec_most_downloaded_hdr") {
                        ZenqGlassSectionHeader(
                            title = "Most Downloaded",
                            subtitle = "Top open-source applications with verified download statistics",
                            actionIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                            onActionClick = {
                                openDrillSection(HomeDrillSection.MOST_POPULAR, SortOption.MOST_DOWNLOADED)
                            },
                        )
                    }
                    item(key = "sec_most_downloaded_pager") {
                        RankedAppColumnsPager(
                            apps = homeSections.mostDownloaded.take(12),
                            installedByPackage = installedByPackage,
                            availableUpdates = availableUpdates,
                            downloads = downloads,
                            resolvingAppIds = resolvingAppIds,
                            quickDownloadErrors = quickDownloadErrors,
                            onOpenApp = onOpenApp,
                            onAppAction = onAppAction,
                            modifier = Modifier.testTag("home_most_downloaded_row"),
                        )
                    }
                }

                // 3c. Popular Apps (3) — strictly verified download counts / GitHub stars
                if (homeSections.popularApps.isNotEmpty()) {
                    item(key = "sec_popular_hdr") {
                        ZenqGlassSectionHeader(
                            title = "Popular Apps",
                            subtitle = "Ranked by verified downloads and GitHub stars",
                            actionIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                            onActionClick = {
                                openDrillSection(HomeDrillSection.MOST_POPULAR, SortOption.MOST_STARRED)
                            },
                        )
                    }
                    item(key = "sec_popular_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("home_popular_apps_row"),
                        ) {
                            items(homeSections.popularApps, key = { "pop_${it.id}" }) { app ->
                                val popLabel = remember(app.id, app.downloadCount, app.stars) {
                                    TrendingDiscoveryEngine.getPopularityLabel(app)
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    ZenqAppSquareTile(
                                        app = app,
                                        isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                        onClick = { onOpenApp(app) },
                                    )
                                    if (!popLabel.isNullOrBlank()) {
                                        Text(
                                            text = popLabel,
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
                }

                // 3d. New & Rising (4)
                if (homeSections.newAndRising.isNotEmpty()) {
                    item(key = "sec_rising_hdr") {
                        ZenqGlassSectionHeader(
                            title = "New & Rising",
                            subtitle = "Fast-growing open-source applications gaining momentum",
                        )
                    }
                    item(key = "sec_rising_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(homeSections.newAndRising, key = { "rise_${it.id}" }) { app ->
                                ZenqAppSquareTile(
                                    app = app,
                                    isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                    onClick = { onOpenApp(app) },
                                )
                            }
                        }
                    }
                }

                // 3e. Recently Updated (5)
                if (homeSections.recentlyUpdated.isNotEmpty()) {
                    item(key = "sec_recent_hdr") {
                        ZenqGlassSectionHeader(
                            title = "Recently Updated",
                            subtitle = "Newest releases and software improvements",
                        )
                    }
                    item(key = "sec_recent_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(homeSections.recentlyUpdated, key = { "recup_${it.id}" }) { app ->
                                ZenqAppSquareTile(
                                    app = app,
                                    isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                    onClick = { onOpenApp(app) },
                                )
                            }
                        }
                    }
                }

                // 3f. Newly Added Apps (6)
                if (homeSections.newlyAdded.isNotEmpty()) {
                    item(key = "sec_new_hdr") {
                        ZenqGlassSectionHeader(
                            title = "Newly Added Apps",
                            subtitle = "Recently indexed into the ZENQ STORE catalogue",
                            actionIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                            onActionClick = {
                                openDrillSection(HomeDrillSection.NEW_AND_UPDATED, SortOption.NEWEST)
                            },
                        )
                    }
                    item(key = "sec_new_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(homeSections.newlyAdded, key = { "newtile_${it.id}" }) { app ->
                                ZenqAppSquareTile(
                                    app = app,
                                    isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                    onClick = { onOpenApp(app) },
                                )
                            }
                        }
                    }
                }

                // 3g. Recommended For You (7)
                if (effectiveRecommended.isNotEmpty()) {
                    item(key = "sec_recommended_hdr") {
                        ZenqGlassSectionHeader(
                            title = "Recommended For You",
                            subtitle = "Well-maintained essentials with verified direct downloads",
                            actionIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                            onActionClick = {
                                openDrillSection(HomeDrillSection.RECOMMENDED, SortOption.MOST_STARRED)
                            },
                        )
                    }
                    item(key = "sec_recommended_row") {
                        val recState = rememberLazyListState()
                        LazyRow(
                            state = recState,
                            flingBehavior = rememberSnapFlingBehavior(recState),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("home_recommended_row"),
                        ) {
                            itemsIndexed(effectiveRecommended, key = { _, it -> "rec_${it.id}" }) { idx, app ->
                                RecommendedPastelCard(
                                    app = app,
                                    isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                    entranceIndex = idx,
                                    onClick = { onOpenApp(app) },
                                )
                            }
                        }
                    }
                }

                // 3h. Category Shelves (8-14)
                catShelves.forEach { (title, list) ->
                    if (list.isNotEmpty()) {
                        item(key = "sec_shelf_${title}") {
                            ZenqGlassSectionHeader(
                                title = title,
                                actionIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                                onActionClick = {
                                    activeDrillSection = null
                                    onSelectCategory(title)
                                    coroutineScope.launch { listState.scrollToItem(0) }
                                },
                            )
                        }
                        item(key = "sec_shelf_row_${title}") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(list, key = { "shelf_${title}_${it.id}" }) { app ->
                                    ZenqAppSquareTile(
                                        app = app,
                                        isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                        onClick = { onOpenApp(app) },
                                    )
                                }
                            }
                        }
                    }
                }

                // 3i. Open Source Discoveries (15)
                if (homeSections.openSourceDiscoveries.isNotEmpty()) {
                    item(key = "sec_oss_hdr") {
                        ZenqGlassSectionHeader(
                            title = "Open Source Discoveries",
                            subtitle = "Independent F-Droid, Codeberg & GitLab developer releases",
                        )
                    }
                    item(key = "sec_oss_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(homeSections.openSourceDiscoveries, key = { "oss_${it.id}" }) { app ->
                                ZenqAppSquareTile(
                                    app = app,
                                    isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                    onClick = { onOpenApp(app) },
                                )
                            }
                        }
                    }
                }

                // 3j. Browse by Category Cards
                if (homeSections.categoryCounts.isNotEmpty()) {
                    item(key = "sec_bcat_hdr") {
                        ZenqGlassSectionHeader(
                            title = "Browse by Category",
                            subtitle = "Swipe the cards, then tap one to show only matching apps.",
                        )
                    }
                    item(key = "sec_bcat_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("home_browse_categories_row"),
                        ) {
                            items(homeSections.categoryCounts, key = { (cat, _) -> "bcat_$cat" }) { (cat, count) ->
                                BrowseCategoryCard(
                                    category = cat,
                                    count = count,
                                    onClick = {
                                        activeDrillSection = null
                                        onSelectCategory(cat)
                                        coroutineScope.launch { listState.scrollToItem(0) }
                                    },
                                )
                            }
                        }
                    }
                }

                // 3k. Curated Recommended App Bundles (including Morphe Essentials side-by-side)
                if (morpheEntries.isNotEmpty() || homeSections.resolvedBundles.isNotEmpty()) {
                    item(key = "sec_bundles_hdr") {
                        ZenqGlassSectionHeader(
                            title = "Recommended app bundles",
                            subtitle = "Collections of curated apps for your workflow",
                        )
                    }
                    item(key = "sec_bundles_row") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("home_bundles_row"),
                        ) {
                            if (morpheEntries.isNotEmpty()) {
                                item(key = "bun_morphe_essentials") {
                                    CuratedBundleCollageCard(
                                        bundle = morpheCollageBundle,
                                        apps = morpheCollagePreviewApps,
                                        countOverride = morpheEntries.size,
                                        modifier = Modifier.testTag("home_morphe_bundle_card"),
                                        onClick = { showMorpheBundleSheet = true },
                                    )
                                }
                            }
                            items(homeSections.resolvedBundles, key = { "bun_${it.first.id}" }) { pair ->
                                CuratedBundleCollageCard(
                                    bundle = pair.first,
                                    apps = pair.second,
                                    onClick = { selectedBundleForSheet = pair },
                                )
                            }
                        }
                    }
                }
            }

            // 4. All Apps / Filtered Catalogue / Section Drill-Down Header
            item(key = "sec_catalogue_hdr") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isDrillDown) {
                        ZenqGlassCircleButton(
                            onClick = exitDrillDown,
                            contentDescription = "Back to Store",
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            visualSize = 40.dp,
                            modifier = Modifier.testTag("home_drill_back_button"),
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeDrillSection?.title ?: when {
                                selectedCategory != "All" -> selectedCategory
                                storeFilterMode != StoreFilterMode.ALL -> storeFilterMode.label
                                else -> "All Apps"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${displayedApps.size} listings • ${sortOption.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ZenqGlassFilterPill(
                        label = "Sort & Filter",
                        selected = selectedForge != null || sortOption != SortOption.RELEVANCE,
                        onClick = { showSortFilterDialog = true },
                        leadingIcon = Icons.AutoMirrored.Rounded.Sort,
                        modifier = Modifier.testTag("sort_filter_button"),
                    )
                    Spacer(Modifier.width(8.dp))
                    ZenqGlassCircleButton(
                        onClick = onToggleGridView,
                        contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                        icon = if (isGridView) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                        visualSize = 40.dp,
                        modifier = Modifier.testTag("layout_toggle_button"),
                    )
                }
            }

            // 5. Main Catalogue Body
            when (storeState) {
                is LoadState.Loading -> {
                    items(5) {
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            SkeletonAppCard()
                        }
                    }
                }
                is LoadState.Error -> {
                    item {
                        EmptyOrErrorState(
                            title = "Couldn't load catalogue",
                            message = storeState.message,
                            actionLabel = "Retry",
                            onAction = onRefresh,
                            isError = true,
                        )
                    }
                }
                is LoadState.Success -> {
                    if (displayedApps.isEmpty()) {
                        item {
                            EmptyOrErrorState(
                                title = "No matching apps",
                                message = "Try another category or clear your filters.",
                                actionLabel = "Show All",
                                onAction = exitDrillDown,
                            )
                        }
                    } else if (isGridView) {
                        items(gridRows, key = { row -> row.joinToString("_") { it.id } }) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { app ->
                                    val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                                    val status = ZenqViewModel.computeCardActionStatus(
                                        app, installedByPackage, availableUpdates, downloads, resolvingAppIds, quickDownloadErrors,
                                    )
                                    AppGridCard(
                                        app = app,
                                        isInstalled = inst != null,
                                        installedVersion = inst?.versionName,
                                        showSourceBadge = showSourceBadges,
                                        actionStatus = status,
                                        onActionClick = { onAppAction(app) },
                                        onClick = { onOpenApp(app) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        itemsIndexed(displayedApps, key = { _, it -> it.id }) { idx, app ->
                            val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                            val status = ZenqViewModel.computeCardActionStatus(
                                app, installedByPackage, availableUpdates, downloads, resolvingAppIds, quickDownloadErrors,
                            )
                            Box(Modifier.padding(horizontal = 16.dp)) {
                                AppListCard(
                                    app = app,
                                    isInstalled = inst != null,
                                    installedVersion = inst?.versionName,
                                    showSourceBadge = showSourceBadges,
                                    entranceIndex = idx,
                                    actionStatus = status,
                                    onActionClick = { onAppAction(app) },
                                    onClick = { onOpenApp(app) },
                                )
                            }
                        }
                    }
                    if ((canLoadMoreGenuine || isGenuineSyncing) &&
                        (storeFilterMode == StoreFilterMode.ALL || storeFilterMode == StoreFilterMode.GENUINE)
                    ) {
                        item(key = "home_load_more_genuine") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isGenuineSyncing) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Text(
                                            text = "Loading open-source catalogue…",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = onLoadMoreGenuine,
                                        modifier = Modifier.testTag("home_load_more_genuine_button"),
                                    ) {
                                        Text("Load More Apps")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Scroll-to-top Liquid Glass Action Orb (only visible when scrolled down)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 92.dp),
        ) {
            AnimatedVisibility(
                visible = showScrollToTop,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.75f),
                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.75f),
            ) {
                ZenqGlassCircleButton(
                    onClick = {
                        coroutineScope.launch { listState.animateScrollToItem(0) }
                    },
                    contentDescription = "Scroll to top",
                    icon = Icons.Rounded.KeyboardArrowUp,
                    visualSize = 44.dp,
                    modifier = Modifier.testTag("home_scroll_top_fab"),
                )
            }
        }
    }

    if (showSortFilterDialog) {
        com.example.ui.components.ZenqSortAndFilterDialog(
            currentSort = sortOption,
            currentCategory = selectedCategory,
            categories = categories,
            currentForge = selectedForge,
            onSelectSort = onSelectSort,
            onSelectCategory = onSelectCategory,
            onSelectForge = onSelectForge,
            onReset = {
                activeDrillSection = null
                onSelectStoreFilterMode(StoreFilterMode.ALL)
                onSelectSort(SortOption.RELEVANCE)
                onSelectCategory("All")
                onSelectForge(null)
            },
            onDismiss = { showSortFilterDialog = false },
        )
    }

    selectedBundleForSheet?.let { (bundle, bundleApps) ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedBundleForSheet = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ZenqGlassCircleButton(
                        onClick = { selectedBundleForSheet = null },
                        contentDescription = "Back",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        visualSize = 38.dp,
                        modifier = Modifier.testTag("bundle_sheet_back_button"),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bundle.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (bundle.description.isNotBlank()) {
                            Text(
                                text = bundle.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (bundle.badge.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = bundle.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    bundleApps.forEach { app ->
                        val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                        val status = ZenqViewModel.computeCardActionStatus(
                            app, installedByPackage, availableUpdates, downloads, resolvingAppIds, quickDownloadErrors,
                        )
                        AppListCard(
                            app = app,
                            isInstalled = inst != null,
                            installedVersion = inst?.versionName,
                            showSourceBadge = showSourceBadges,
                            actionStatus = status,
                            onActionClick = { onAppAction(app) },
                            onClick = {
                                selectedBundleForSheet = null
                                onOpenApp(app)
                            },
                        )
                    }
                }
            }
        }
    }

    if (showMorpheBundleSheet && morpheEntries.isNotEmpty()) {
        val morpheSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMorpheBundleSheet = false },
            sheetState = morpheSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ZenqGlassCircleButton(
                        onClick = { showMorpheBundleSheet = false },
                        contentDescription = "Back",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        visualSize = 38.dp,
                        modifier = Modifier.testTag("morphe_bundle_sheet_back_button"),
                    )
                    Text(
                        text = "Morphe Essentials",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    MorpheEssentialsBundleCard(
                        entries = morpheEntries,
                        allApps = bundleCatalogPool,
                        onDownloadBundle = onDownloadMorpheBundle,
                        onOpenApp = { app ->
                            showMorpheBundleSheet = false
                            onOpenApp(app)
                        },
                        onAddCustomApp = onAddAppToMorpheBundle,
                        onRemoveCustomApp = onRemoveAppFromMorpheBundle,
                        onResetBundle = onResetMorpheBundle,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroSpotlightPager(
    apps: List<StoreApp>,
    installedByPackage: Map<String, InstalledAppInfo>,
    onOpenApp: (StoreApp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(pageCount = { apps.size })
    val mode = LocalAnimationMode.current

    // Gentle auto-advance only in FULL animation mode while user isn't interacting
    LaunchedEffect(apps.size, mode, pagerState.isScrollInProgress) {
        if (mode == AnimationMode.FULL && apps.size > 1 && !pagerState.isScrollInProgress) {
            while (true) {
                delay(4800L)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % apps.size
                    pagerState.animateScrollToPage(
                        page = next,
                        animationSpec = ZenqMotionTokens.spatialSpring(),
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val app = apps.getOrNull(page) ?: return@HorizontalPager
            val palette = remember(app.category) { ZenqIconEngine.categoryPalette(app.category) }
            val isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName)
            val heroShot = remember(app.screenshots) {
                app.screenshots.firstOrNull()?.let { ZenqIconEngine.normalizeIconUrl(it) }?.takeIf { it.isNotBlank() }
            }
            val interactionSource = remember { MutableInteractionSource() }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(188.dp)
                    .zenqPressScale(interactionSource, pressedScale = 0.985f)
                    .zenqLiquidGlass(
                        shape = RoundedCornerShape(26.dp),
                        tint = palette.top.copy(alpha = 0.42f),
                        accentRim = palette.content,
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = androidx.compose.material3.ripple(),
                        onClick = { onOpenApp(app) },
                    ),
            ) {
                // Soft ambient gradient glow inside hero card
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    palette.top.copy(alpha = 0.22f),
                                    palette.bottom.copy(alpha = 0.34f),
                                )
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 18.dp, top = 16.dp, bottom = 16.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ZenqAppIcon(
                                iconUrl = app.iconUrl,
                                appName = app.name,
                                category = app.category,
                                repoUrl = app.repoUrl,
                                githubRepo = app.githubRepo,
                                gitlabRepo = app.gitlabRepo,
                                codebergRepo = app.codebergRepo,
                                size = 54.dp,
                                cornerRadius = 16.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = app.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isInstalled) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Installed",
                                            tint = StatusSafe,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "${app.author} • ${app.category}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Text(
                            text = app.description.ifBlank { "Curated open-source Android app" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ForgeBadge(app.primaryForge)
                            app.stars?.takeIf { it > 0 }?.let { stars ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.80f),
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = "★ ${OrionCatalogProcessor.formatCompactCount(stars.toLong())}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Tilted screenshot / visual mockup card on the right
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(150.dp)
                            .graphicsLayer {
                                rotationZ = 7f
                                translationY = 4f
                            }
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(16.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (heroShot != null) {
                            AsyncImage(
                                model = heroShot,
                                contentDescription = "${app.name} preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Brush.verticalGradient(listOf(palette.top, palette.bottom))),
                                contentAlignment = Alignment.Center,
                            ) {
                                ZenqAppIcon(
                                    iconUrl = app.iconUrl,
                                    appName = app.name,
                                    category = app.category,
                                    repoUrl = app.repoUrl,
                                    githubRepo = app.githubRepo,
                                    gitlabRepo = app.gitlabRepo,
                                    codebergRepo = app.codebergRepo,
                                    size = 56.dp,
                                    cornerRadius = 16.dp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Animated capsule dot indicators
        if (apps.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(apps.size) { index ->
                    val isSelected = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (isSelected) 20.dp else 7.dp,
                        animationSpec = ZenqMotionTokens.spatialSpring(),
                        label = "hero_dot_width",
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(7.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun RecommendedPastelCard(
    app: StoreApp,
    isInstalled: Boolean,
    entranceIndex: Int,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val palette = remember(app.category) { ZenqIconEngine.categoryPalette(app.category) }
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .width(148.dp)
            .height(172.dp)
            .zenqStaggerEntrance(entranceIndex)
            .zenqPressScale(interactionSource, pressedScale = 0.95f)
            .zenqLiquidGlass(
                shape = shape,
                tint = palette.top.copy(alpha = 0.55f),
                accentRim = palette.content,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                ZenqAppIcon(
                    iconUrl = app.iconUrl,
                    appName = app.name,
                    category = app.category,
                    repoUrl = app.repoUrl,
                    githubRepo = app.githubRepo,
                    gitlabRepo = app.gitlabRepo,
                    codebergRepo = app.codebergRepo,
                    size = 74.dp,
                    cornerRadius = 22.dp,
                )
                if (isInstalled) {
                    Surface(
                        shape = CircleShape,
                        color = StatusSafe,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(20.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Installed",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Column {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.category.ifBlank { app.author },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RankedAppColumnsPager(
    apps: List<StoreApp>,
    installedByPackage: Map<String, InstalledAppInfo>,
    availableUpdates: List<UpdateEntry>,
    downloads: List<DownloadTask>,
    resolvingAppIds: Set<String>,
    quickDownloadErrors: Map<String, String>,
    onOpenApp: (StoreApp) -> Unit,
    onAppAction: (StoreApp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val columns = remember(apps) { apps.chunked(3) }
    val pagerState = rememberPagerState(pageCount = { columns.size })

    HorizontalPager(
        state = pagerState,
        pageSize = PageSize.Fixed(316.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        pageSpacing = 12.dp,
        modifier = modifier.fillMaxWidth(),
    ) { pageIndex ->
        val columnApps = columns[pageIndex]
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zenqLiquidGlass(shape = RoundedCornerShape(22.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            columnApps.forEachIndexed { rowIdx, app ->
                val rank = pageIndex * 3 + rowIdx + 1
                val status = ZenqViewModel.computeCardActionStatus(
                    app, installedByPackage, availableUpdates, downloads, resolvingAppIds, quickDownloadErrors,
                )
                val rowInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = rowInteraction,
                            indication = androidx.compose.material3.ripple(),
                            onClick = { onOpenApp(app) },
                        )
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = rank.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(20.dp),
                    )
                    ZenqAppIcon(
                        iconUrl = app.iconUrl,
                        appName = app.name,
                        category = app.category,
                        repoUrl = app.repoUrl,
                        githubRepo = app.githubRepo,
                        gitlabRepo = app.gitlabRepo,
                        codebergRepo = app.codebergRepo,
                        size = 48.dp,
                        cornerRadius = 14.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val stars = app.stars?.takeIf { it > 0 }?.let {
                            " • ★ ${OrionCatalogProcessor.formatCompactCount(it.toLong())}"
                        } ?: ""
                        Text(
                            text = "${app.category}$stars",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CardActionButton(
                        appId = app.id,
                        status = status,
                        onClick = { onAppAction(app) },
                        compact = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowseCategoryCard(
    category: String,
    count: Int,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (accent, icon) = when (category) {
        "Media" -> Color(0xFFEF5350) to Icons.Rounded.Movie
        "Music" -> Color(0xFFAB47BC) to Icons.Rounded.MusicNote
        "Utility" -> Color(0xFF5C6BC0) to Icons.Rounded.Build
        "Productivity" -> Color(0xFF26A69A) to Icons.Rounded.Work
        "Privacy" -> Color(0xFF42A5F5) to Icons.Rounded.Lock
        "Customization" -> Color(0xFFEC407A) to Icons.Rounded.Palette
        "Browsers" -> Color(0xFF29B6F6) to Icons.Rounded.Language
        "Social" -> Color(0xFFFF7043) to Icons.Rounded.Forum
        "Reading" -> Color(0xFF8D6E63) to Icons.AutoMirrored.Rounded.MenuBook
        "Development" -> Color(0xFF78909C) to Icons.Rounded.Code
        "Games" -> Color(0xFF66BB6A) to Icons.Rounded.SportsEsports
        "Anime" -> Color(0xFFFFCA28) to Icons.Rounded.LiveTv
        "Education" -> Color(0xFF7E57C2) to Icons.Rounded.School
        "Health" -> Color(0xFFEF5350) to Icons.Rounded.Favorite
        else -> MaterialTheme.colorScheme.primary to Icons.Rounded.Build
    }
    Box(
        modifier = Modifier
            .width(114.dp)
            .zenqPressScale(interactionSource, pressedScale = 0.95f)
            .zenqLiquidGlass(
                shape = RoundedCornerShape(20.dp),
                tint = accent.copy(alpha = 0.16f),
                accentRim = accent,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            )
            .testTag("browse_cat_${category.lowercase()}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = category,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$count apps",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CuratedBundleCollageCard(
    bundle: CuratedBundle,
    apps: List<StoreApp>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    countOverride: Int? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(168.dp)
            .zenqPressScale(interactionSource, pressedScale = 0.96f)
            .zenqLiquidGlass(shape = RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f))
                    .padding(8.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        apps.take(2).forEach { app ->
                            ZenqAppIcon(
                                iconUrl = app.iconUrl,
                                appName = app.name,
                                category = app.category,
                                repoUrl = app.repoUrl,
                                githubRepo = app.githubRepo,
                                gitlabRepo = app.gitlabRepo,
                                codebergRepo = app.codebergRepo,
                                size = 48.dp,
                                cornerRadius = 12.dp,
                            )
                        }
                    }
                    if (apps.size > 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            apps.drop(2).take(2).forEach { app ->
                                ZenqAppIcon(
                                    iconUrl = app.iconUrl,
                                    appName = app.name,
                                    category = app.category,
                                    repoUrl = app.repoUrl,
                                    githubRepo = app.githubRepo,
                                    gitlabRepo = app.gitlabRepo,
                                    codebergRepo = app.codebergRepo,
                                    size = 48.dp,
                                    cornerRadius = 12.dp,
                                )
                            }
                        }
                    }
                }
                if (bundle.badge.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.align(Alignment.TopEnd),
                    ) {
                        Text(
                            text = bundle.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Column {
                Text(
                    text = bundle.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val displayCount = countOverride ?: apps.size
                Text(
                    text = "$displayCount app${if (displayCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatRelativeRefresh(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (timestampMs <= 0L) return ""
    val diffMs = (nowMs - timestampMs).coerceAtLeast(0L)
    val minutes = diffMs / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 1L -> "just now"
        minutes < 60L -> "${minutes}m ago"
        hours < 24L -> "${hours}h ago"
        else -> "${days}d ago"
    }
}
