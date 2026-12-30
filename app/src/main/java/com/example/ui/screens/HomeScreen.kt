package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.branding.BrandConfig
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.CardActionStatus
import com.example.domain.CuratedBundle
import com.example.domain.DownloadTask
import com.example.domain.HomeDiscoverySections
import com.example.domain.InstalledAppInfo
import com.example.domain.LoadState
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import com.example.domain.StoreConfigData
import com.example.domain.StorePlatform
import com.example.domain.UpdateEntry
import com.example.ui.ZenqViewModel
import com.example.ui.components.AppGridCard
import com.example.ui.components.ZenqAppIcon
import com.example.ui.components.AppListCard
import com.example.ui.components.CardActionButton
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.ForgeBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.SkeletonAppCard
import com.example.ui.motion.ZenqFloatingOrbs
import com.example.ui.motion.zenqPressScale
import com.example.ui.motion.zenqStaggerEntrance
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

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
    isGridView: Boolean,
    showSourceBadges: Boolean,
    installedByPackage: Map<String, InstalledAppInfo>,
    availableUpdates: List<UpdateEntry> = emptyList(),
    downloads: List<DownloadTask> = emptyList(),
    resolvingAppIds: Set<String> = emptySet(),
    quickDownloadErrors: Map<String, String> = emptyMap(),
    activeDownloadsCount: Int,
    onSelectPlatform: (StorePlatform) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onToggleGridView: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCollection: (StoreCollectionFilter) -> Unit,
    onOpenAi: () -> Unit,
    onOpenSentinel: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenUpdates: () -> Unit = {},
    onOpenApp: (StoreApp) -> Unit,
    onAppAction: (StoreApp) -> Unit = {},
) {
    var showSortMenu by remember { mutableStateOf(false) }
    val collectionChips = remember {
        StoreCollectionFilter.entries.filter { it != StoreCollectionFilter.ALL }
    }
    val gridRows = remember(filteredApps, isGridView) {
        if (isGridView) filteredApps.chunked(2) else emptyList()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen"),
        contentPadding = PaddingValues(bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Branded Header Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val previewLogo = if (LocalInspectionMode.current) {
                    painterResource(BrandConfig.LogoDrawableRes)
                } else null
                AsyncImage(
                    model = BrandConfig.LogoDrawableRes,
                    contentDescription = "${BrandConfig.APP_NAME} logo",
                    placeholder = previewLogo,
                    error = previewLogo,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp)),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = BrandConfig.APP_NAME,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = when (storeState) {
                            is LoadState.Success -> {
                                val mode = if (storeState.isFromCache) "cached" else "live"
                                "${storeState.data.size} open-source apps • $mode"
                            }
                            is LoadState.Loading -> "Syncing public catalogue…"
                            is LoadState.Error -> "Offline"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onOpenUpdates,
                    modifier = Modifier.testTag("home_updates_button"),
                ) {
                    if (availableUpdates.isNotEmpty()) {
                        BadgedBox(badge = { Badge { Text("${availableUpdates.size}") } }) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = "Updates available")
                        }
                    } else {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = "Updates")
                    }
                }
                IconButton(
                    onClick = onOpenAi,
                    modifier = Modifier.testTag("home_ai_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Ask Gemini AI",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier.testTag("home_search_button"),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search apps")
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("home_refresh_button"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh catalogue")
                }
            }
        }

        // Orion 2.0 Streamlined Search Pill Bar
        item {
            val searchPillInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = onOpenSearch,
                interactionSource = searchPillInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .zenqPressScale(searchPillInteraction, pressedScale = 0.98f)
                    .testTag("home_search_pill"),
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Search open-source apps, Morphe, Shizuku…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Orion 2.0 Platform Dock Tabs (Android / Android TV / Windows / All)
        item {
            ScrollableTabRow(
                selectedTabIndex = StorePlatform.entries.indexOf(selectedPlatform),
                edgePadding = 16.dp,
                divider = {},
                modifier = Modifier.testTag("platform_tabs"),
            ) {
                StorePlatform.entries.forEach { platform ->
                    Tab(
                        selected = selectedPlatform == platform,
                        onClick = { onSelectPlatform(platform) },
                        text = { Text(platform.label, maxLines = 1) },
                        modifier = Modifier.testTag("platform_tab_${platform.name.lowercase()}"),
                    )
                }
            }
        }

        // Compact Branded Hero Banner with subtle GPU-drifting orbs
        item(key = "home_hero_banner") {
            val heroInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(108.dp)
                    .zenqStaggerEntrance(0)
                    .zenqPressScale(heroInteraction, pressedScale = 0.985f)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(
                        interactionSource = heroInteraction,
                        indication = androidx.compose.material3.ripple(),
                        onClick = onOpenAi,
                    ),
            ) {
                val previewHero = if (LocalInspectionMode.current) {
                    painterResource(BrandConfig.HeroBannerDrawableRes)
                } else null
                AsyncImage(
                    model = BrandConfig.HeroBannerDrawableRes,
                    contentDescription = "${BrandConfig.APP_NAME} hero banner",
                    placeholder = previewHero,
                    error = previewHero,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xE80D0E14),
                                    Color(0xA60D0E14),
                                    Color(0x330D0E14),
                                )
                            )
                        )
                )
                ZenqFloatingOrbs(
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.fillMaxSize(),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = "LIVE FORGE CATALOGUE • NO TRACKERS",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE2E0FF),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                    Column {
                        Text(
                            text = BrandConfig.TAGLINE,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "GitHub • GitLab • Codeberg • Direct APK verification",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFC7CBE5),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Quick Action Pills
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    QuickActionPill(
                        label = if (availableUpdates.isNotEmpty()) "Updates (${availableUpdates.size})" else "Updates",
                        icon = Icons.Rounded.SystemUpdate,
                        onClick = onOpenUpdates,
                    )
                }
                item {
                    QuickActionPill(
                        label = if (activeDownloadsCount > 0) "Downloads ($activeDownloadsCount)" else "Downloads",
                        icon = Icons.Rounded.Download,
                        onClick = onOpenDownloads,
                    )
                }
                item {
                    QuickActionPill(
                        label = "Sentinel Scan",
                        icon = Icons.Rounded.Shield,
                        onClick = onOpenSentinel,
                    )
                }
                item {
                    QuickActionPill(
                        label = "AI Discovery",
                        icon = Icons.Rounded.AutoAwesome,
                        onClick = onOpenAi,
                    )
                }
            }
        }

        // Smart Collections Discovery Row (Google Apps, YouTube, YouTube Music, Morphe, ReVanced, Companions)
        item {
            SectionHeader(
                title = "Collections",
                subtitle = "Verified upstream groupings from the live catalogue",
            )
        }
        item(key = "home_collections_chips") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("home_collections_row"),
            ) {
                items(collectionChips, key = { "hcol_${it.name}" }) { col ->
                    FilterChip(
                        selected = false,
                        onClick = { onOpenCollection(col) },
                        label = { Text(col.label) },
                        modifier = Modifier.testTag("home_collection_${col.name.lowercase()}"),
                    )
                }
            }
        }

        // Real Orion Discovery Sections (precomputed off main thread in ZenqViewModel.homeSections)
        if (storeState is LoadState.Success && selectedCategory == "All") {
            if (homeSections.spotlight.isNotEmpty()) {
                item(key = "sec_featured_hdr") {
                    SectionHeader(
                        title = "Featured Today",
                        subtitle = if (storeConfig.curatedSpotlightIds.isNotEmpty()) "Curated Spotlight from Orion-Data" else "Daily open-source picks",
                    )
                }
                item(key = "sec_featured_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(homeSections.spotlight, key = { _, it -> "feat_${it.id}" }) { idx, app ->
                            val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                            val status = ZenqViewModel.computeCardActionStatus(
                                app = app,
                                installedByPackage = installedByPackage,
                                availableUpdates = availableUpdates,
                                downloads = downloads,
                                resolvingIds = resolvingAppIds,
                                errors = quickDownloadErrors,
                            )
                            FeaturedAppCard(
                                app = app,
                                showSourceBadge = showSourceBadges,
                                installedVersion = inst?.versionName,
                                actionStatus = status,
                                entranceIndex = idx,
                                onClick = { onOpenApp(app) },
                                onActionClick = { onAppAction(app) },
                            )
                        }
                    }
                }
            }

            if (homeSections.categoryCounts.isNotEmpty()) {
                item(key = "sec_bcat_hdr") {
                    SectionHeader(
                        title = "Browse by Category",
                        subtitle = "Explore verified listings by purpose",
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
                                onClick = { onSelectCategory(cat) },
                            )
                        }
                    }
                }
            }

            if (homeSections.mostDownloaded.isNotEmpty()) {
                item(key = "sec_dl_hdr") {
                    SectionHeader(
                        title = "Most Downloaded",
                        subtitle = "Real release asset downloads from Orion-Data",
                        actionLabel = "See All",
                        onAction = { onSelectSort(SortOption.MOST_DOWNLOADED) },
                    )
                }
                item(key = "sec_dl_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.testTag("home_most_downloaded_row"),
                    ) {
                        items(homeSections.mostDownloaded, key = { "dl_${it.id}" }) { app ->
                            val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                            val status = ZenqViewModel.computeCardActionStatus(
                                app, installedByPackage, availableUpdates, downloads, resolvingAppIds, quickDownloadErrors,
                            )
                            FeaturedAppCard(
                                app = app,
                                showSourceBadge = showSourceBadges,
                                installedVersion = inst?.versionName,
                                actionStatus = status,
                                onClick = { onOpenApp(app) },
                                onActionClick = { onAppAction(app) },
                            )
                        }
                    }
                }
            }

            if (homeSections.mostStarred.isNotEmpty()) {
                item(key = "sec_star_hdr") {
                    SectionHeader(
                        title = "Most Starred",
                        subtitle = "Top GitHub stars from Orion-Data",
                        actionLabel = "See All",
                        onAction = { onSelectSort(SortOption.MOST_STARRED) },
                    )
                }
                item(key = "sec_star_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(homeSections.mostStarred, key = { "star_${it.id}" }) { app ->
                            val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                            val status = ZenqViewModel.computeCardActionStatus(
                                app, installedByPackage, availableUpdates, downloads, resolvingAppIds, quickDownloadErrors,
                            )
                            FeaturedAppCard(
                                app = app,
                                showSourceBadge = showSourceBadges,
                                installedVersion = inst?.versionName,
                                actionStatus = status,
                                onClick = { onOpenApp(app) },
                                onActionClick = { onAppAction(app) },
                            )
                        }
                    }
                }
            }

            if (homeSections.resolvedBundles.isNotEmpty()) {
                item(key = "sec_bundles_hdr") {
                    SectionHeader(
                        title = "Recommended Bundles",
                        subtitle = "Curated starter packs from Orion-Data",
                    )
                }
                item(key = "sec_bundles_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(homeSections.resolvedBundles, key = { "bun_${it.first.id}" }) { (bundle, apps) ->
                            CuratedBundleCard(
                                bundle = bundle,
                                apps = apps,
                                onOpenApp = onOpenApp,
                            )
                        }
                    }
                }
            }

            if (homeSections.newArrivals.isNotEmpty()) {
                item(key = "sec_new_hdr") {
                    SectionHeader(
                        title = "New Arrivals",
                        subtitle = "Recently added to the upstream catalogue",
                        actionLabel = "See All",
                        onAction = { onSelectSort(SortOption.NEWEST) },
                    )
                }
                item(key = "sec_new_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(homeSections.newArrivals, key = { "new_${it.id}" }) { app ->
                            val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                            val status = ZenqViewModel.computeCardActionStatus(
                                app, installedByPackage, availableUpdates, downloads, resolvingAppIds, quickDownloadErrors,
                            )
                            FeaturedAppCard(
                                app = app,
                                showSourceBadge = showSourceBadges,
                                installedVersion = inst?.versionName,
                                actionStatus = status,
                                onClick = { onOpenApp(app) },
                                onActionClick = { onAppAction(app) },
                            )
                        }
                    }
                }
            }

            if (homeSections.hiddenGems.isNotEmpty()) {
                item(key = "sec_gems_hdr") {
                    SectionHeader(
                        title = "Hidden Gems",
                        subtitle = "Smaller starred projects worth discovering",
                    )
                }
                item(key = "sec_gems_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(homeSections.hiddenGems, key = { "gem_${it.id}" }) { app ->
                            val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                            val status = ZenqViewModel.computeCardActionStatus(
                                app, installedByPackage, availableUpdates, downloads, resolvingAppIds, quickDownloadErrors,
                            )
                            FeaturedAppCard(
                                app = app,
                                showSourceBadge = showSourceBadges,
                                installedVersion = inst?.versionName,
                                actionStatus = status,
                                onClick = { onOpenApp(app) },
                                onActionClick = { onAppAction(app) },
                            )
                        }
                    }
                }
            }
        }

        // Category Filter Row
        if (categories.size > 1) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(categories, key = { "cat_$it" }) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat) },
                            modifier = Modifier.testTag("category_chip_$cat"),
                        )
                    }
                }
            }
        }

        // Catalogue Controls Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectedCategory == "All") "All Apps" else selectedCategory,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "${filteredApps.size} listings • ${sortOption.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("sort_button"),
                    ) {
                        Icon(Icons.Rounded.Sort, contentDescription = "Sort apps")
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                    ) {
                        SortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    onSelectSort(option)
                                    showSortMenu = false
                                },
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onToggleGridView,
                    modifier = Modifier.testTag("layout_toggle_button"),
                ) {
                    AnimatedContent(
                        targetState = isGridView,
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(initialScale = 0.8f)) togetherWith fadeOut(tween(100))
                        },
                        label = "layout_toggle_icon",
                    ) { grid ->
                        Icon(
                            imageVector = if (grid) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                            contentDescription = if (grid) "Switch to list view" else "Switch to grid view",
                        )
                    }
                }
            }
        }

        // Main Catalogue Body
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
                if (filteredApps.isEmpty()) {
                    item {
                        EmptyOrErrorState(
                            title = "No matching apps",
                            message = "Try another category or clear your filters.",
                            actionLabel = "Show All",
                            onAction = { onSelectCategory("All") },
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
                    itemsIndexed(filteredApps, key = { _, it -> it.id }) { idx, app ->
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
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier.zenqPressScale(interactionSource, pressedScale = 0.95f),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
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
        "Reading" -> Color(0xFF8D6E63) to Icons.Rounded.MenuBook
        "Development" -> Color(0xFF78909C) to Icons.Rounded.Code
        "Games" -> Color(0xFF66BB6A) to Icons.Rounded.SportsEsports
        "Anime" -> Color(0xFFFFCA28) to Icons.Rounded.LiveTv
        "Education" -> Color(0xFF7E57C2) to Icons.Rounded.School
        "Health" -> Color(0xFFEF5350) to Icons.Rounded.Favorite
        else -> MaterialTheme.colorScheme.primary to Icons.Rounded.Build
    }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .width(126.dp)
            .zenqPressScale(interactionSource, pressedScale = 0.95f)
            .testTag("browse_cat_${category.lowercase()}"),
        shape = RoundedCornerShape(18.dp),
        color = accent.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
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
private fun FeaturedAppCard(
    app: StoreApp,
    showSourceBadge: Boolean,
    installedVersion: String? = null,
    actionStatus: CardActionStatus = CardActionStatus.DownloadLatest,
    entranceIndex: Int = 99,
    onClick: () -> Unit,
    onActionClick: () -> Unit = {},
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = Modifier
            .width(254.dp)
            .zenqStaggerEntrance(entranceIndex)
            .zenqPressScale(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            ),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (installedVersion != null) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = "Installed",
                                tint = StatusSafe,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Text(
                        text = app.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = app.description.ifBlank { "Featured open-source listing" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val starText = OrionCatalogProcessor.formatCompactCount((app.stars ?: 0).toLong())
                    val dlText = OrionCatalogProcessor.formatCompactCount(app.downloadCount ?: 0L)
                    if (starText.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = StatusWarn,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = starText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (dlText.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = StatusInfo,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = dlText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (starText.isEmpty() && dlText.isEmpty()) {
                        Text(
                            text = app.category,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (showSourceBadge) ForgeBadge(app.primaryForge)
            }
            Spacer(Modifier.height(10.dp))
            CardActionButton(
                appId = app.id,
                status = actionStatus,
                onClick = onActionClick,
                compact = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CuratedBundleCard(
    bundle: CuratedBundle,
    apps: List<StoreApp>,
    onOpenApp: (StoreApp) -> Unit,
) {
    Card(
        modifier = Modifier.width(268.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bundle.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (bundle.badge.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = bundle.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            if (bundle.description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = bundle.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                apps.take(4).forEach { app ->
                    Box(modifier = Modifier.clickable { onOpenApp(app) }) {
                        ZenqAppIcon(
                            iconUrl = app.iconUrl,
                            appName = app.name,
                            category = app.category,
                            repoUrl = app.repoUrl,
                            githubRepo = app.githubRepo,
                            gitlabRepo = app.gitlabRepo,
                            codebergRepo = app.codebergRepo,
                            size = 44.dp,
                            cornerRadius = 12.dp,
                        )
                    }
                }
            }
        }
    }
}
