package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FilterListOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.AppClassificationPolicy
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.CatalogueNormalizer
import com.example.data.catalogue.CatalogueSortMode
import com.example.data.catalogue.MarketplaceCatalogueState
import com.example.data.catalogue.ModCollectionFilter
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.VersionUtils
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.SubScreenTopBar
import com.example.ui.components.ZenqAppIcon
import com.example.ui.components.ZenqGlassFilterPill
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSafe

@Composable
fun GenuineAppsScreen(
    state: MarketplaceCatalogueState,
    downloads: List<DownloadTask>,
    resolvingIds: Set<String>,
    downloadErrors: Map<String, String>,
    onRefresh: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectSource: (String?) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectSort: (CatalogueSortMode) -> Unit = {},
    onToggleDirectOnly: () -> Unit = {},
    onToggleVerifiedOnly: () -> Unit = {},
    onResetFilters: () -> Unit = {},
    onOpenSourcesTransparency: () -> Unit = {},
    onLoadMore: () -> Unit,
    onOpenDetail: (CatalogueApp) -> Unit,
    onDownload: (CatalogueApp) -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    CatalogueMarketplaceScreen(
        title = "Genuine Apps",
        subtitle = "Official open-source & developer applications",
        accentIcon = Icons.Rounded.VerifiedUser,
        accentColor = StatusSafe,
        screenTag = "genuine_apps_screen",
        searchPlaceholder = "Search genuine apps by name or package…",
        state = state,
        downloads = downloads,
        resolvingIds = resolvingIds,
        downloadErrors = downloadErrors,
        sourceOptions = emptyList(),
        modCollections = emptyList(),
        onRefresh = onRefresh,
        onSearch = onSearch,
        onSelectSource = onSelectSource,
        onSelectCategory = onSelectCategory,
        onSelectModCollection = {},
        onSelectSort = onSelectSort,
        onToggleDirectOnly = onToggleDirectOnly,
        onResetFilters = onResetFilters,
        onLoadMore = onLoadMore,
        onOpenDetail = onOpenDetail,
        onDownload = onDownload,
        onInstallTask = onInstallTask,
        onOpenExternalUrl = onOpenExternalUrl,
    )
}

@Composable
fun ModdedAppsScreen(
    state: MarketplaceCatalogueState,
    downloads: List<DownloadTask>,
    resolvingIds: Set<String>,
    downloadErrors: Map<String, String>,
    onRefresh: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectModCollection: (ModCollectionFilter) -> Unit = {},
    onSelectSort: (CatalogueSortMode) -> Unit = {},
    onToggleDirectOnly: () -> Unit = {},
    onResetFilters: () -> Unit = {},
    onOpenSourcesTransparency: () -> Unit = {},
    onOpenDetail: (CatalogueApp) -> Unit,
    onDownload: (CatalogueApp) -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    CatalogueMarketplaceScreen(
        title = "Modded Apps",
        subtitle = "Explicitly patched ReVanced, Morphe & community builds",
        accentIcon = Icons.Rounded.Extension,
        accentColor = MaterialTheme.colorScheme.tertiary,
        screenTag = "modded_apps_screen",
        searchPlaceholder = "Search patched apps or patch names…",
        state = state,
        downloads = downloads,
        resolvingIds = resolvingIds,
        downloadErrors = downloadErrors,
        sourceOptions = emptyList(),
        modCollections = ModCollectionFilter.entries.filter { it != ModCollectionFilter.ALL },
        onRefresh = onRefresh,
        onSearch = onSearch,
        onSelectSource = {},
        onSelectCategory = onSelectCategory,
        onSelectModCollection = onSelectModCollection,
        onSelectSort = onSelectSort,
        onToggleDirectOnly = onToggleDirectOnly,
        onResetFilters = onResetFilters,
        onLoadMore = {},
        onOpenDetail = onOpenDetail,
        onDownload = onDownload,
        onInstallTask = onInstallTask,
        onOpenExternalUrl = onOpenExternalUrl,
    )
}

@Composable
private fun CatalogueMarketplaceScreen(
    title: String,
    subtitle: String,
    accentIcon: ImageVector,
    accentColor: Color,
    screenTag: String,
    searchPlaceholder: String,
    state: MarketplaceCatalogueState,
    downloads: List<DownloadTask>,
    resolvingIds: Set<String>,
    downloadErrors: Map<String, String>,
    sourceOptions: List<Pair<String, String>>,
    modCollections: List<ModCollectionFilter>,
    onRefresh: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectSource: (String?) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectModCollection: (ModCollectionFilter) -> Unit,
    onSelectSort: (CatalogueSortMode) -> Unit,
    onToggleDirectOnly: () -> Unit,
    onResetFilters: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (CatalogueApp) -> Unit,
    onDownload: (CatalogueApp) -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    var localQuery by rememberSaveable(screenTag) { mutableStateOf(state.query) }
    var sourceMenuExpanded by remember { mutableStateOf(false) }
    var collectionMenuExpanded by remember { mutableStateOf(false) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var filterMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(state.query) {
        if (state.query.isEmpty() && localQuery.isNotEmpty() && !state.isSearching) {
            if (state.lastRefreshedMs > 0L && state.apps.isNotEmpty()) {
                // Keep user's typed text while typing
            }
        }
    }

    val categoryOptions = remember(state.availableCategories) {
        state.availableCategories.filterNot { it.equals("All", ignoreCase = true) }
    }

    val filtered = remember(
        state.apps,
        state.selectedSourceId,
        state.selectedCategory,
        state.sortMode,
        state.onlyDirectDownload,
        state.onlyVerifiedProvenance,
        state.selectedModCollection,
    ) {
        state.filteredApps.distinctBy { it.stableId }
    }

    val showDiscoveryShelves = state.query.isBlank() && !state.hasActiveFilters
    val sections = state.sections

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag(screenTag),
    ) {
        val columns = if (maxWidth >= 600.dp) 2 else 1
        val chunkedRows = remember(filtered, columns) {
            filtered.chunked(columns)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 10.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accentColor.copy(alpha = 0.16f),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(accentIcon, contentDescription = null, tint = accentColor)
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isLoading,
                        modifier = Modifier.testTag("${screenTag}_refresh_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh $title")
                    }
                }
            }

            item(key = "search_bar") {
                OutlinedTextField(
                    value = localQuery,
                    onValueChange = {
                        localQuery = it
                        onSearch(it)
                    },
                    placeholder = { Text(searchPlaceholder) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (localQuery.isNotEmpty()) {
                            TextButton(onClick = {
                                localQuery = ""
                                onSearch("")
                            }) {
                                Text("Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("${screenTag}_search_input"),
                )
            }

            item(key = "dropdown_filters_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("${screenTag}_filters_row"),
                ) {
                    // 1. All
                    item(key = "mod_chip_all") {
                        val isAllSelected = state.selectedModCollection == ModCollectionFilter.ALL &&
                            state.sortMode == CatalogueSortMode.DISCOVERY &&
                            state.selectedCategory == "All" &&
                            state.selectedSourceId == null &&
                            !state.onlyDirectDownload
                        ZenqGlassFilterPill(
                            label = "All",
                            selected = isAllSelected,
                            onClick = onResetFilters,
                            leadingIcon = Icons.Rounded.Apps,
                            modifier = Modifier.testTag("${screenTag}_chip_all"),
                        )
                    }

                    // 2. Latest (newest releases first)
                    item(key = "mod_chip_latest") {
                        val isLatest = state.sortMode == CatalogueSortMode.NEWEST
                        ZenqGlassFilterPill(
                            label = "Latest",
                            selected = isLatest,
                            onClick = {
                                onSelectSort(if (isLatest) CatalogueSortMode.DISCOVERY else CatalogueSortMode.NEWEST)
                            },
                            leadingIcon = Icons.Rounded.Schedule,
                            modifier = Modifier.testTag("${screenTag}_chip_latest"),
                        )
                    }

                    // 3. Trending
                    item(key = "mod_chip_trending") {
                        val isTrending = state.sortMode == CatalogueSortMode.POPULAR
                        ZenqGlassFilterPill(
                            label = "Trending",
                            selected = isTrending,
                            onClick = {
                                onSelectSort(if (isTrending) CatalogueSortMode.DISCOVERY else CatalogueSortMode.POPULAR)
                            },
                            leadingIcon = Icons.Rounded.TrendingUp,
                            modifier = Modifier.testTag("${screenTag}_chip_trending"),
                        )
                    }

                    // 4. ReVanced
                    if (modCollections.any { it == ModCollectionFilter.REVANCED }) {
                        item(key = "mod_chip_revanced") {
                            val isRevanced = state.selectedModCollection == ModCollectionFilter.REVANCED
                            ZenqGlassFilterPill(
                                label = "ReVanced",
                                selected = isRevanced,
                                onClick = {
                                    onSelectModCollection(if (isRevanced) ModCollectionFilter.ALL else ModCollectionFilter.REVANCED)
                                },
                                modifier = Modifier.testTag("${screenTag}_chip_revanced"),
                            )
                        }
                    }

                    // 5. Morphe
                    if (modCollections.any { it == ModCollectionFilter.MORPHE }) {
                        item(key = "mod_chip_morphe") {
                            val isMorphe = state.selectedModCollection == ModCollectionFilter.MORPHE
                            ZenqGlassFilterPill(
                                label = "Morphe",
                                selected = isMorphe,
                                onClick = {
                                    onSelectModCollection(if (isMorphe) ModCollectionFilter.ALL else ModCollectionFilter.MORPHE)
                                },
                                modifier = Modifier.testTag("${screenTag}_chip_morphe"),
                            )
                        }
                    }

                    // 6. Patched
                    if (modCollections.any { it == ModCollectionFilter.PATCHED }) {
                        item(key = "mod_chip_patched") {
                            val isPatched = state.selectedModCollection == ModCollectionFilter.PATCHED
                            ZenqGlassFilterPill(
                                label = "Patched",
                                selected = isPatched,
                                onClick = {
                                    onSelectModCollection(if (isPatched) ModCollectionFilter.ALL else ModCollectionFilter.PATCHED)
                                },
                                modifier = Modifier.testTag("${screenTag}_chip_patched"),
                            )
                        }
                    }

                    // 7. Recently Updated
                    item(key = "mod_chip_recent") {
                        val isRecent = state.sortMode == CatalogueSortMode.RECENTLY_UPDATED
                        ZenqGlassFilterPill(
                            label = "Recently Updated",
                            selected = isRecent,
                            onClick = {
                                onSelectSort(if (isRecent) CatalogueSortMode.DISCOVERY else CatalogueSortMode.RECENTLY_UPDATED)
                            },
                            leadingIcon = Icons.Rounded.Update,
                            modifier = Modifier.testTag("${screenTag}_chip_recent"),
                        )
                    }

                    // 8. Categories Dropdown
                    if (categoryOptions.isNotEmpty()) {
                        item(key = "category_dropdown") {
                            val isCategorySelected = state.selectedCategory != "All"
                            Box {
                                ZenqGlassFilterPill(
                                    label = if (isCategorySelected) state.selectedCategory else "Categories",
                                    selected = isCategorySelected,
                                    onClick = { categoryMenuExpanded = true },
                                    trailingIcon = Icons.Rounded.ArrowDropDown,
                                    modifier = Modifier.testTag("${screenTag}_category_dropdown"),
                                )
                                DropdownMenu(
                                    expanded = categoryMenuExpanded,
                                    onDismissRequest = { categoryMenuExpanded = false },
                                ) {
                                    categoryOptions.forEach { cat ->
                                        val isSelected = state.selectedCategory.equals(cat, ignoreCase = true)
                                        DropdownMenuItem(
                                            text = { Text(cat) },
                                            leadingIcon = if (isSelected) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                            } else null,
                                            onClick = {
                                                categoryMenuExpanded = false
                                                onSelectCategory(if (isSelected) "All" else cat)
                                            },
                                            modifier = Modifier.testTag("${screenTag}_category_${cat.lowercase().replace(" ", "_")}"),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 9. Sources Dropdown
                    if (sourceOptions.isNotEmpty()) {
                        item(key = "source_dropdown") {
                            val activeLabel = sourceOptions.firstOrNull { it.first == state.selectedSourceId }?.second
                            Box {
                                ZenqGlassFilterPill(
                                    label = activeLabel ?: "Sources",
                                    selected = state.selectedSourceId != null,
                                    onClick = { sourceMenuExpanded = true },
                                    trailingIcon = Icons.Rounded.ArrowDropDown,
                                    modifier = Modifier.testTag("${screenTag}_source_dropdown"),
                                )
                                DropdownMenu(
                                    expanded = sourceMenuExpanded,
                                    onDismissRequest = { sourceMenuExpanded = false },
                                ) {
                                    sourceOptions.forEach { (sourceId, label) ->
                                        val isSelected = state.selectedSourceId == sourceId
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            leadingIcon = if (isSelected) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                            } else null,
                                            onClick = {
                                                sourceMenuExpanded = false
                                                onSelectSource(if (isSelected) null else sourceId)
                                            },
                                            modifier = Modifier.testTag("${screenTag}_source_$sourceId"),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 10. Direct APK Only
                    item(key = "direct_apk_chip") {
                        ZenqGlassFilterPill(
                            label = "Direct APK Only",
                            selected = state.onlyDirectDownload,
                            onClick = onToggleDirectOnly,
                            leadingIcon = if (state.onlyDirectDownload) Icons.Rounded.Check else null,
                            modifier = Modifier.testTag("${screenTag}_direct_only"),
                        )
                    }

                    // 11. Reset
                    if (state.hasActiveFilters) {
                        item(key = "reset_filters_chip") {
                            ZenqGlassFilterPill(
                                label = "Reset",
                                selected = false,
                                onClick = {
                                    localQuery = ""
                                    onSearch("")
                                    onResetFilters()
                                },
                                leadingIcon = Icons.Rounded.FilterListOff,
                                modifier = Modifier.testTag("${screenTag}_reset_filters"),
                            )
                        }
                    }
                }
            }

            if (state.isLoading || state.isSearching) {
                item(key = "loading_indicator") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    )
                }
            }

            if (state.errorMessage != null && filtered.isNotEmpty()) {
                item(key = "inline_warning") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            if (showDiscoveryShelves) {
                // 1. Latest Mods (strictly sorted newest releases first)
                if (sections.latestMods.isNotEmpty()) {
                    item(key = "shelf_latest_mods") {
                        DiscoveryCarouselShelf(
                            title = "Latest Mods",
                            apps = sections.latestMods,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                // 2. Recently Released
                if (sections.recentlyReleased.isNotEmpty()) {
                    item(key = "shelf_recently_released") {
                        DiscoveryCarouselShelf(
                            title = "Recently Released",
                            apps = sections.recentlyReleased,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                // 3. Recently Updated
                if (sections.recentlyUpdated.isNotEmpty()) {
                    item(key = "shelf_recently_updated") {
                        DiscoveryCarouselShelf(
                            title = "Recently Updated",
                            apps = sections.recentlyUpdated,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                // 4. New Patch Releases
                if (sections.newPatchReleases.isNotEmpty()) {
                    item(key = "shelf_new_patches") {
                        DiscoveryCarouselShelf(
                            title = "New Patch Releases",
                            apps = sections.newPatchReleases,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                // 5. ReVanced Builds
                if (sections.revancedPicks.isNotEmpty()) {
                    item(key = "shelf_revanced") {
                        DiscoveryCarouselShelf(
                            title = "ReVanced Builds",
                            apps = sections.revancedPicks,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                // 6. Morphe Builds
                if (sections.morphePicks.isNotEmpty()) {
                    item(key = "shelf_morphe") {
                        DiscoveryCarouselShelf(
                            title = "Morphe Builds",
                            apps = sections.morphePicks,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                // 7. Patched Applications
                if (sections.patchedApps.isNotEmpty()) {
                    item(key = "shelf_patched_apps") {
                        DiscoveryCarouselShelf(
                            title = "Patched Applications",
                            apps = sections.patchedApps,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                // 8. Community Releases
                if (sections.communityReleases.isNotEmpty()) {
                    item(key = "shelf_community_releases") {
                        DiscoveryCarouselShelf(
                            title = "Community Releases",
                            apps = sections.communityReleases,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                // 9. Popular Mods (ONLY rendered when actual popularity evidence exists!)
                if (sections.popularMods.isNotEmpty()) {
                    item(key = "shelf_popular_mods") {
                        DiscoveryCarouselShelf(
                            title = "Popular Mods",
                            apps = sections.popularMods,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
            }

            if (filtered.isEmpty() && !state.isLoading && !state.isSearching) {
                item(key = "empty_state") {
                    val icon = when {
                        state.isOffline -> Icons.Rounded.CloudOff
                        state.isRateLimited -> Icons.Rounded.Warning
                        else -> Icons.Rounded.AutoAwesome
                    }
                    val emptyTitle = when {
                        state.isOffline -> "Connection unavailable"
                        state.isRateLimited -> "Source rate limited"
                        state.query.isNotBlank() || state.activeFilterCount > 0 -> "No matching apps"
                        else -> "No apps loaded yet"
                    }
                    val actionText = if (state.activeFilterCount > 0 && state.apps.isNotEmpty()) "Reset Filters" else "Retry"
                    val onEmptyAction = if (state.activeFilterCount > 0 && state.apps.isNotEmpty()) {
                        {
                            localQuery = ""
                            onSearch("")
                            onResetFilters()
                        }
                    } else onRefresh

                    EmptyOrErrorState(
                        icon = icon,
                        title = emptyTitle,
                        message = state.errorMessage ?: "Tap Retry to fetch app listings or clear active filters.",
                        actionLabel = actionText,
                        onAction = onEmptyAction,
                    )
                }
            } else if (filtered.isNotEmpty()) {
                item(key = "count_header") {
                    val summaryLabel = buildString {
                        append("${filtered.size} app${if (filtered.size == 1) "" else "s"}")
                        if (state.query.isNotBlank()) append(" for \"${state.query}\"")
                        if (state.lastRefreshedMs > 0L) append(" • Synced ${formatLastChecked(state.lastRefreshedMs)}")
                    }
                    Text(
                        text = summaryLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }

                items(
                    items = chunkedRows,
                    key = { row -> row.joinToString("|") { it.stableId } },
                ) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { app ->
                            val task = downloads.firstOrNull {
                                it.appId == app.stableId ||
                                    (app.packageName.isNotBlank() && it.packageName == app.packageName) ||
                                    (app.backingStoreApp != null && it.appId == app.backingStoreApp.id)
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                CatalogueAppRowCard(
                                    app = app,
                                    accentColor = accentColor,
                                    isResolving = app.stableId in resolvingIds,
                                    downloadTask = task,
                                    errorText = downloadErrors[app.stableId],
                                    onOpenDetail = { onOpenDetail(app) },
                                    onDownload = { onDownload(app) },
                                    onInstallTask = onInstallTask,
                                    onOpenExternalUrl = onOpenExternalUrl,
                                )
                            }
                        }
                        if (rowItems.size < columns) {
                            Spacer(modifier = Modifier.weight((columns - rowItems.size).toFloat()))
                        }
                    }
                }
            }

            if (state.canLoadMore && state.query.isBlank()) {
                item(key = "load_more") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        OutlinedButton(
                            onClick = onLoadMore,
                            modifier = Modifier.testTag("${screenTag}_load_more"),
                        ) {
                            Text("Load More Apps")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveryCarouselShelf(
    title: String,
    apps: List<CatalogueApp>,
    accentColor: Color,
    onOpenDetail: (CatalogueApp) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(apps, key = { "${title}_${it.stableId}" }) { app ->
                Card(
                    modifier = Modifier
                        .width(164.dp)
                        .clickable { onOpenDetail(app) },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ZenqAppIcon(appName = app.name, iconUrl = app.iconUrl, size = 44.dp)
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val shelfMeta = buildString {
                            if (app.versionName.isNotBlank()) append("v${app.versionName}")
                            if (app.category.isNotBlank()) {
                                if (isNotEmpty()) append(" • ")
                                append(app.category)
                            }
                        }
                        if (shelfMeta.isNotBlank()) {
                            Text(
                                text = shelfMeta,
                                style = MaterialTheme.typography.labelSmall,
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogueAppRowCard(
    app: CatalogueApp,
    accentColor: Color,
    isResolving: Boolean,
    downloadTask: DownloadTask?,
    errorText: String?,
    onOpenDetail: () -> Unit,
    onDownload: () -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail)
            .testTag("catalogue_app_${app.stableId}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ZenqAppIcon(appName = app.name, iconUrl = app.iconUrl, size = 48.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaLine = buildList {
                    if (app.versionName.isNotBlank()) add("v${app.versionName}")
                    if (app.sizeBytes > 0L) add(VersionUtils.formatBytes(app.sizeBytes))
                    val dateStr = app.lastUpdatedLabel.ifBlank { CatalogueNormalizer.formatDateLabel(app.lastUpdatedMs) }
                    if (dateStr.isNotBlank()) add(dateStr)
                    if (isEmpty() && app.category.isNotBlank()) add(app.category)
                }.joinToString(" • ")
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (app.summary.isNotBlank()) {
                    Text(
                        text = app.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusDanger,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when {
                isResolving -> {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                downloadTask?.status == DownloadStatus.DOWNLOADING || downloadTask?.status == DownloadStatus.QUEUED -> {
                    val pct = if (downloadTask.totalBytes > 0L) {
                        ((downloadTask.downloadedBytes * 100L) / downloadTask.totalBytes).toInt().coerceIn(0, 100)
                    } else 0
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (pct > 0) "$pct%" else "Queued",
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                        )
                        if (downloadTask.speedBytesPerSec > 0L) {
                            Text(
                                text = VersionUtils.formatSpeed(downloadTask.speedBytesPerSec),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                downloadTask?.status == DownloadStatus.COMPLETED -> {
                    Button(
                        onClick = { onInstallTask(downloadTask) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("Install")
                    }
                }
                app.canDownloadDirectly -> {
                    Button(
                        onClick = onDownload,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Get")
                    }
                }
                else -> {
                    OutlinedButton(
                        onClick = { if (app.webUrl.isNotBlank()) onOpenExternalUrl(app.webUrl) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatalogueAppDetailScreen(
    app: CatalogueApp?,
    downloadTask: DownloadTask?,
    isResolving: Boolean,
    errorText: String?,
    onBack: () -> Unit,
    onDownload: (CatalogueApp) -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onPauseDownload: (String) -> Unit = {},
    onResumeDownload: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
) {
    BackHandler { onBack() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("catalogue_app_detail_screen"),
    ) {
        SubScreenTopBar(
            title = app?.name ?: "App Details",
            subtitle = app?.developer?.ifBlank { app.category } ?: "",
            onBack = onBack,
        )
        if (app == null) {
            EmptyOrErrorState(
                icon = Icons.Rounded.Info,
                title = "Listing unavailable",
                message = "Return to the catalogue and refresh to reload this app.",
                actionLabel = "Go Back",
                onAction = onBack,
            )
            return@Column
        }
        val accent = if (app.classification == AppClassification.GENUINE) StatusSafe else MaterialTheme.colorScheme.tertiary
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("detail_lazy_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "detail_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ZenqAppIcon(appName = app.name, iconUrl = app.iconUrl, size = 72.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        val detailSubtitle = app.developer.ifBlank { app.category }
                        if (detailSubtitle.isNotBlank()) {
                            Text(
                                text = detailSubtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                            )
                        }
                        if (app.packageName.isNotBlank()) {
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (downloadTask != null &&
                (downloadTask.status == DownloadStatus.DOWNLOADING ||
                    downloadTask.status == DownloadStatus.QUEUED ||
                    downloadTask.status == DownloadStatus.PAUSED)
            ) {
                item(key = "live_download_progress") {
                    val progress = if (downloadTask.totalBytes > 0L) {
                        (downloadTask.downloadedBytes.toFloat() / downloadTask.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else -1f
                    val pct = if (progress >= 0f) (progress * 100f).toInt() else -1
                    val etaText = if (downloadTask.totalBytes > downloadTask.downloadedBytes && downloadTask.speedBytesPerSec > 0L) {
                        val secs = (downloadTask.totalBytes - downloadTask.downloadedBytes) / downloadTask.speedBytesPerSec
                        " • ETA ${formatEtaSeconds(secs)}"
                    } else ""
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_download_progress_card"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = when (downloadTask.status) {
                                        DownloadStatus.PAUSED -> "Paused"
                                        DownloadStatus.QUEUED -> "Queued…"
                                        else -> if (pct >= 0) "Downloading $pct%" else "Downloading…"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (downloadTask.speedBytesPerSec > 0L) {
                                    Text(
                                        text = VersionUtils.formatSpeed(downloadTask.speedBytesPerSec) + etaText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (progress >= 0f) {
                                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val bytesText = buildString {
                                    append(VersionUtils.formatBytes(downloadTask.downloadedBytes))
                                    if (downloadTask.totalBytes > 0L) {
                                        append(" / ${VersionUtils.formatBytes(downloadTask.totalBytes)}")
                                    }
                                }
                                Text(
                                    text = bytesText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (downloadTask.status == DownloadStatus.PAUSED) {
                                        IconButton(onClick = { onResumeDownload(downloadTask.id) }) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download")
                                        }
                                    } else {
                                        IconButton(onClick = { onPauseDownload(downloadTask.id) }) {
                                            Icon(Icons.Rounded.Pause, contentDescription = "Pause download")
                                        }
                                    }
                                    IconButton(onClick = { onCancelDownload(downloadTask.id) }) {
                                        Icon(Icons.Rounded.Cancel, contentDescription = "Cancel download")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "primary_actions") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    when {
                        downloadTask?.status == DownloadStatus.COMPLETED -> Button(
                            onClick = { onInstallTask(downloadTask) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Install APK") }
                        app.canDownloadDirectly -> Button(
                            onClick = { onDownload(app) },
                            enabled = !isResolving,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (isResolving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = ButtonDefaults.buttonColors().contentColor,
                                )
                            } else {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                val sizeSuffix = if (app.sizeBytes > 0L) " (${VersionUtils.formatBytes(app.sizeBytes)})" else ""
                                Text("Download APK$sizeSuffix")
                            }
                        }
                        else -> Button(
                            onClick = { if (app.webUrl.isNotBlank()) onOpenExternalUrl(app.webUrl) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Open Download Page")
                        }
                    }
                }
            }

            if (!errorText.isNullOrBlank()) {
                item(key = "error_banner") {
                    Text(errorText, color = StatusDanger, style = MaterialTheme.typography.bodySmall)
                }
            }

            if (app.screenshots.isNotEmpty()) {
                item(key = "screenshots_strip") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Screenshots", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(app.screenshots.take(8), key = { it }) { url ->
                                AsyncImage(
                                    model = url,
                                    contentDescription = "${app.name} screenshot",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 160.dp, height = 270.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                )
                            }
                        }
                    }
                }
            }

            if (app.description.isNotBlank() || app.summary.isNotBlank()) {
                item(key = "about_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("About", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(app.description.ifBlank { app.summary }, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            if (app.changelog.isNotBlank()) {
                item(key = "whats_new_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("What's New", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(app.changelog, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item(key = "provenance_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("App Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (app.developer.isNotBlank()) DetailRow("Developer", app.developer)
                        if (app.versionName.isNotBlank()) {
                            val verStr = if (app.versionCode > 0L) "${app.versionName} (${app.versionCode})" else app.versionName
                            DetailRow("Version", verStr)
                        }
                        if (app.sizeBytes > 0L) DetailRow("APK Size", VersionUtils.formatBytes(app.sizeBytes))
                        if (app.minSdkVersion > 0) DetailRow("Min Android", "API ${app.minSdkVersion}+")
                        if (app.supportedAbis.isNotEmpty()) DetailRow("ABIs", app.supportedAbis.joinToString(", "))
                        if (app.category.isNotBlank()) DetailRow("Category", app.category)
                        if (app.license.isNotBlank()) DetailRow("License", app.license)
                        val updatedText = app.lastUpdatedLabel.ifBlank { CatalogueNormalizer.formatDateLabel(app.lastUpdatedMs) }
                        if (updatedText.isNotBlank()) DetailRow("Updated", updatedText)
                        if (app.expectedSha256.isNotBlank()) DetailRow("SHA-256", "${app.expectedSha256.take(16)}…")
                        if (app.expectedSignerSha256.isNotBlank()) DetailRow("Signer Cert", "${app.expectedSignerSha256.take(16)}…")
                        if (app.compatibilityNote.isNotBlank()) DetailRow("Compatibility", app.compatibilityNote)
                        DetailRow("Download Mode", app.capabilityNote.ifBlank { if (app.canDownloadDirectly) "Direct APK" else "External page only" })
                    }
                }
            }

            if (app.patches.isNotEmpty()) {
                item(key = "patches_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Included Patches (${app.patches.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                app.patches.take(30).forEach { patch ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ) {
                                        Text(
                                            text = patch,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatEtaSeconds(seconds: Long): String = when {
    seconds < 60L -> "${seconds}s"
    seconds < 3600L -> "${seconds / 60L}m ${seconds % 60L}s"
    else -> "${seconds / 3600L}h ${(seconds % 3600L) / 60L}m"
}
