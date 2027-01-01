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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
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
import androidx.compose.material3.FilterChip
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
import com.example.data.download.VerificationTrustStatus
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.VersionUtils
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.SubScreenTopBar
import com.example.ui.components.ZenqAppIcon
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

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
        subtitle = "Official FOSS repositories, developer releases & verified APKs",
        accentIcon = Icons.Rounded.VerifiedUser,
        accentColor = StatusSafe,
        screenTag = "genuine_apps_screen",
        searchPlaceholder = "Search F-Droid, IzzyOnDroid, Guardian, GitHub…",
        state = state,
        downloads = downloads,
        resolvingIds = resolvingIds,
        downloadErrors = downloadErrors,
        sourceChips = listOf(
            null to "All Sources",
            AppClassificationPolicy.SOURCE_FDROID to "F-Droid",
            AppClassificationPolicy.SOURCE_IZZYONDROID to "IzzyOnDroid",
            AppClassificationPolicy.SOURCE_GUARDIAN_PROJECT to "Guardian Project",
            AppClassificationPolicy.SOURCE_MICROG to "microG",
            AppClassificationPolicy.SOURCE_DIVESTOS to "DivestOS",
            AppClassificationPolicy.SOURCE_OFFICIAL_DEV_RELEASES to "Official Dev",
            AppClassificationPolicy.SOURCE_APKMIRROR_RSS to "APKMirror RSS",
        ),
        modCollections = emptyList(),
        showVerifiedToggle = true,
        onRefresh = onRefresh,
        onSearch = onSearch,
        onSelectSource = onSelectSource,
        onSelectCategory = onSelectCategory,
        onSelectModCollection = {},
        onSelectSort = onSelectSort,
        onToggleDirectOnly = onToggleDirectOnly,
        onToggleVerifiedOnly = onToggleVerifiedOnly,
        onResetFilters = onResetFilters,
        onOpenSourcesTransparency = onOpenSourcesTransparency,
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
        sourceChips = emptyList(),
        modCollections = ModCollectionFilter.entries,
        showVerifiedToggle = false,
        onRefresh = onRefresh,
        onSearch = onSearch,
        onSelectSource = {},
        onSelectCategory = onSelectCategory,
        onSelectModCollection = onSelectModCollection,
        onSelectSort = onSelectSort,
        onToggleDirectOnly = onToggleDirectOnly,
        onToggleVerifiedOnly = {},
        onResetFilters = onResetFilters,
        onOpenSourcesTransparency = onOpenSourcesTransparency,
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
    sourceChips: List<Pair<String?, String>>,
    modCollections: List<ModCollectionFilter>,
    showVerifiedToggle: Boolean,
    onRefresh: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectSource: (String?) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectModCollection: (ModCollectionFilter) -> Unit,
    onSelectSort: (CatalogueSortMode) -> Unit,
    onToggleDirectOnly: () -> Unit,
    onToggleVerifiedOnly: () -> Unit,
    onResetFilters: () -> Unit,
    onOpenSourcesTransparency: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (CatalogueApp) -> Unit,
    onDownload: (CatalogueApp) -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    var localQuery by rememberSaveable(screenTag) { mutableStateOf(state.query) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(state.query) {
        if (state.query.isEmpty() && localQuery.isNotEmpty() && !state.isSearching) {
            // Only clear if an external full reset cleared query
            if (state.lastRefreshedMs > 0L && state.apps.isNotEmpty()) {
                // Keep user's typed text if < 2 chars while still typing
            }
        }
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
                        onClick = onOpenSourcesTransparency,
                        modifier = Modifier.testTag("${screenTag}_sources_button"),
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = "Source transparency")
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

            if (sourceChips.isNotEmpty()) {
                item(key = "source_filters") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(sourceChips, key = { it.first ?: "all" }) { (sourceId, label) ->
                            FilterChip(
                                selected = state.selectedSourceId == sourceId,
                                onClick = { onSelectSource(sourceId) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("${screenTag}_source_${sourceId ?: "all"}"),
                            )
                        }
                    }
                }
            }

            if (modCollections.isNotEmpty()) {
                item(key = "mod_collection_filters") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(modCollections, key = { it.name }) { col ->
                            FilterChip(
                                selected = state.selectedModCollection == col,
                                onClick = { onSelectModCollection(col) },
                                label = { Text(col.label) },
                                modifier = Modifier.testTag("${screenTag}_collection_${col.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

            if (state.availableCategories.size > 2) {
                item(key = "category_filters") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.availableCategories, key = { it }) { cat ->
                            FilterChip(
                                selected = state.selectedCategory == cat,
                                onClick = { onSelectCategory(cat) },
                                label = { Text(cat) },
                                modifier = Modifier.testTag("${screenTag}_category_${cat.lowercase().replace(" ", "_")}"),
                            )
                        }
                    }
                }
            }

            item(key = "capability_and_sort_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item(key = "sort_chip") {
                        Box {
                            FilterChip(
                                selected = state.sortMode != CatalogueSortMode.DISCOVERY,
                                onClick = { sortMenuExpanded = true },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Sort: ${state.sortMode.label}") },
                                modifier = Modifier.testTag("${screenTag}_sort_button"),
                            )
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                            ) {
                                CatalogueSortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        onClick = {
                                            sortMenuExpanded = false
                                            onSelectSort(mode)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    item(key = "direct_only_chip") {
                        FilterChip(
                            selected = state.onlyDirectDownload,
                            onClick = onToggleDirectOnly,
                            label = { Text("Direct APK Only") },
                            modifier = Modifier.testTag("${screenTag}_direct_only"),
                        )
                    }
                    if (showVerifiedToggle) {
                        item(key = "verified_only_chip") {
                            FilterChip(
                                selected = state.onlyVerifiedProvenance,
                                onClick = onToggleVerifiedOnly,
                                label = { Text("Verified Provenance") },
                                modifier = Modifier.testTag("${screenTag}_verified_only"),
                            )
                        }
                    }
                    if (state.hasActiveFilters) {
                        item(key = "reset_filters_chip") {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    localQuery = ""
                                    onSearch("")
                                    onResetFilters()
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.FilterListOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Reset Filters") },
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
                if (sections.featured.size >= 3) {
                    item(key = "shelf_featured") {
                        DiscoveryCarouselShelf(
                            title = "Featured Picks",
                            apps = sections.featured,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                if (sections.popularOrTrending.size >= 3) {
                    item(key = "shelf_popular") {
                        DiscoveryCarouselShelf(
                            title = "Popular & Active",
                            apps = sections.popularOrTrending,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                if (sections.recentlyUpdated.size >= 3) {
                    item(key = "shelf_recent") {
                        DiscoveryCarouselShelf(
                            title = "Recently Updated",
                            apps = sections.recentlyUpdated,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                if (sections.newlyAdded.size >= 3) {
                    item(key = "shelf_new") {
                        DiscoveryCarouselShelf(
                            title = "New Arrivals",
                            apps = sections.newlyAdded,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                if (sections.revancedPicks.size >= 2) {
                    item(key = "shelf_revanced") {
                        DiscoveryCarouselShelf(
                            title = "ReVanced Builds",
                            apps = sections.revancedPicks,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                if (sections.morphePicks.size >= 2) {
                    item(key = "shelf_morphe") {
                        DiscoveryCarouselShelf(
                            title = "Morphe Builds",
                            apps = sections.morphePicks,
                            accentColor = accentColor,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
                sections.categoryPicks.take(2).forEach { (catName, catApps) ->
                    if (catApps.size >= 3) {
                        item(key = "shelf_cat_$catName") {
                            DiscoveryCarouselShelf(
                                title = catName,
                                apps = catApps,
                                accentColor = accentColor,
                                onOpenDetail = onOpenDetail,
                            )
                        }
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
                        message = state.errorMessage ?: "Tap Retry to fetch verified app listings or clear active filters.",
                        actionLabel = actionText,
                        onAction = onEmptyAction,
                    )
                }
            } else if (filtered.isNotEmpty()) {
                item(key = "count_header") {
                    val summaryLabel = buildString {
                        append("${filtered.size} verified listing${if (filtered.size == 1) "" else "s"}")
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            ZenqAppIcon(appName = app.name, iconUrl = app.iconUrl, size = 44.dp)
                            TrustStatusPill(status = app.verificationStatus)
                        }
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                append(app.sourceName)
                                if (app.versionName.isNotBlank()) append(" • v${app.versionName}")
                            },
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

@Composable
private fun TrustStatusPill(status: VerificationTrustStatus) {
    val color = when (status) {
        VerificationTrustStatus.VERIFIED -> StatusSafe
        VerificationTrustStatus.SOURCE_AUTHENTICATED -> StatusInfo
        VerificationTrustStatus.CHECKSUM_UNAVAILABLE,
        VerificationTrustStatus.SIGNATURE_UNVERIFIED -> StatusWarn
        VerificationTrustStatus.VERIFICATION_FAILED -> StatusDanger
        VerificationTrustStatus.UNSUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f),
    ) {
        Text(
            text = status.shortLabel,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
        )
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accentColor.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = app.classification.badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    TrustStatusPill(status = app.verificationStatus)
                    if (app.patches.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = "${app.patches.size} patches",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                val metaLine = buildList {
                    add(app.sourceName)
                    if (app.versionName.isNotBlank()) add("v${app.versionName}")
                    if (app.sizeBytes > 0L) add(VersionUtils.formatBytes(app.sizeBytes))
                    val dateStr = app.lastUpdatedLabel.ifBlank { CatalogueNormalizer.formatDateLabel(app.lastUpdatedMs) }
                    if (dateStr.isNotBlank()) add(dateStr)
                }.joinToString(" • ")
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
            subtitle = app?.sourceName ?: "",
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "${app.classification.badgeLabel} • ${app.sourceName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                            )
                            TrustStatusPill(status = app.verificationStatus)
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
                            Text("Open on ${app.sourceName}")
                        }
                    }
                    val sourceLink = app.originalProjectUrl.ifBlank { app.webUrl }
                    if (sourceLink.isNotBlank() && app.canDownloadDirectly) {
                        OutlinedButton(onClick = { onOpenExternalUrl(sourceLink) }) {
                            Text("Source Page")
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
                        Text("Release & Provenance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        DetailRow("Verification", app.verificationStatus.label)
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
