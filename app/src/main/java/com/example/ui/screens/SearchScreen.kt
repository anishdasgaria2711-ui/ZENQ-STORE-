package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.store.SourceStatus
import com.example.core.store.UnifiedListing
import com.example.core.store.UnifiedSearchScope
import com.example.core.store.UnifiedSearchSnapshot
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.ForgeType
import com.example.domain.InstalledAppInfo
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import com.example.ui.components.AppListCard
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.ZenqGlassCircleButton
import com.example.ui.components.ZenqGlassFilterPill
import com.example.ui.components.zenqLiquidGlass
import com.example.ui.motion.ZenqFloatingOrbs

@Composable
fun SearchScreen(
    query: String,
    categories: List<String>,
    selectedCategory: String,
    selectedCollection: StoreCollectionFilter,
    selectedForge: ForgeType?,
    sortOption: SortOption,
    searchResults: OrionCatalogProcessor.SearchResults,
    recentSearches: List<String>,
    showSourceBadges: Boolean,
    installedByPackage: Map<String, InstalledAppInfo>,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectCollection: (StoreCollectionFilter) -> Unit,
    onSelectForge: (ForgeType?) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onOpenAi: () -> Unit,
    onOpenApp: (StoreApp) -> Unit,
    showBackButton: Boolean = false,
    onBack: () -> Unit = {},
    unifiedSearchScope: UnifiedSearchScope = UnifiedSearchScope.ALL,
    unifiedSearchSnapshot: UnifiedSearchSnapshot? = null,
    onSelectSearchScope: (UnifiedSearchScope) -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    onDownloadUnifiedListing: (UnifiedListing) -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    val forges = listOf<ForgeType?>(null, ForgeType.GITHUB, ForgeType.GITLAB, ForgeType.CODEBERG)
    var expandDescMatches by remember(query) { mutableStateOf(false) }
    var showSortFilterDialog by remember { mutableStateOf(false) }

    var showSortMenu by remember { mutableStateOf(false) }
    var showCollectionMenu by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showForgeMenu by remember { mutableStateOf(false) }

    val hasActiveFilters = selectedCategory != "All" || selectedForge != null ||
        selectedCollection != StoreCollectionFilter.ALL || sortOption != SortOption.RELEVANCE

    Box(modifier = Modifier.fillMaxSize()) {
        ZenqFloatingOrbs(
            primaryColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
            secondaryColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f),
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .align(Alignment.TopCenter),
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .testTag("search_screen"),
            contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Compact Liquid Glass Search Capsule (replaces bulky Search title + oversized box)
            item(key = "search_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showBackButton) {
                        ZenqGlassCircleButton(
                            onClick = onBack,
                            contentDescription = "Back to Store",
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            visualSize = 44.dp,
                            modifier = Modifier.testTag("search_back_button"),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .zenqLiquidGlass(shape = CircleShape),
                    ) {
                        TextField(
                            value = query,
                            onValueChange = onQueryChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_input"),
                            placeholder = {
                                Text(
                                    text = "Search apps, package ID, dev…",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            trailingIcon = {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = query.isNotEmpty(),
                                    enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.7f),
                                    exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.7f),
                                ) {
                                    IconButton(
                                        onClick = { onQueryChange("") },
                                        modifier = Modifier.testTag("search_clear_button"),
                                    ) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    onSubmitQuery(query)
                                    focusManager.clearFocus()
                                }
                            ),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }

            // 1b. Unified Search storefront scope pills (All / Community Hub / App Marketplace)
            item(key = "unified_search_scope_bar") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("search_scope_row"),
                ) {
                    items(UnifiedSearchScope.entries, key = { it.name }) { scope ->
                        ZenqGlassFilterPill(
                            label = scope.label,
                            selected = unifiedSearchScope == scope,
                            onClick = { onSelectSearchScope(scope) },
                            modifier = Modifier.testTag("search_scope_${scope.name.lowercase()}"),
                        )
                    }
                }
            }

            // 2. Single Compact Horizontal Sliding Filter Bar (replaces 4 tall stacked FilterChip rows)
            item(key = "filter_single_compact_bar") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("search_collections_row"),
                ) {
                    if (hasActiveFilters) {
                        item(key = "search_reset_filters") {
                            ZenqGlassFilterPill(
                                label = "Reset",
                                selected = true,
                                onClick = {
                                    onSelectCategory("All")
                                    onSelectCollection(StoreCollectionFilter.ALL)
                                    onSelectForge(null)
                                    onSelectSort(SortOption.RELEVANCE)
                                },
                                leadingIcon = Icons.Rounded.Close,
                                modifier = Modifier.testTag("search_reset_filters_chip"),
                            )
                        }
                    }

                    // Sort Dropdown Pill
                    item(key = "pill_sort") {
                        Box {
                            ZenqGlassFilterPill(
                                label = "Sort: ${sortOption.label}",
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

                    // Collection Dropdown Pill
                    item(key = "pill_collection") {
                        Box {
                            ZenqGlassFilterPill(
                                label = if (selectedCollection == StoreCollectionFilter.ALL) {
                                    "Collection: All"
                                } else {
                                    selectedCollection.label
                                },
                                selected = selectedCollection != StoreCollectionFilter.ALL,
                                onClick = { showCollectionMenu = true },
                                trailingIcon = Icons.Rounded.ArrowDropDown,
                                modifier = Modifier.testTag("collection_chip_${selectedCollection.name.lowercase()}"),
                            )
                            DropdownMenu(
                                expanded = showCollectionMenu,
                                onDismissRequest = { showCollectionMenu = false },
                            ) {
                                StoreCollectionFilter.entries.forEach { col ->
                                    DropdownMenuItem(
                                        text = { Text(col.label) },
                                        leadingIcon = {
                                            if (selectedCollection == col) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                        },
                                        onClick = {
                                            onSelectCollection(col)
                                            showCollectionMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Category Dropdown Pill
                    if (categories.size > 1) {
                        item(key = "pill_category") {
                            Box {
                                ZenqGlassFilterPill(
                                    label = if (selectedCategory == "All") "Category: All" else selectedCategory,
                                    selected = selectedCategory != "All",
                                    onClick = { showCategoryMenu = true },
                                    trailingIcon = Icons.Rounded.ArrowDropDown,
                                )
                                DropdownMenu(
                                    expanded = showCategoryMenu,
                                    onDismissRequest = { showCategoryMenu = false },
                                ) {
                                    categories.forEach { cat ->
                                        DropdownMenuItem(
                                            text = { Text(cat) },
                                            leadingIcon = {
                                                if (selectedCategory == cat) {
                                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                                }
                                            },
                                            onClick = {
                                                onSelectCategory(cat)
                                                showCategoryMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Forge Dropdown Pill
                    item(key = "pill_forge") {
                        Box {
                            ZenqGlassFilterPill(
                                label = selectedForge?.label ?: "Forge: All",
                                selected = selectedForge != null,
                                onClick = { showForgeMenu = true },
                                trailingIcon = Icons.Rounded.ArrowDropDown,
                            )
                            DropdownMenu(
                                expanded = showForgeMenu,
                                onDismissRequest = { showForgeMenu = false },
                            ) {
                                forges.forEach { forge ->
                                    DropdownMenuItem(
                                        text = { Text(forge?.label ?: "All Forges") },
                                        leadingIcon = {
                                            if (selectedForge == forge) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                        },
                                        onClick = {
                                            onSelectForge(forge)
                                            showForgeMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Ask AI Glass Pill
                    item(key = "pill_ai") {
                        ZenqGlassFilterPill(
                            label = "Ask AI",
                            selected = false,
                            onClick = onOpenAi,
                            leadingIcon = Icons.Rounded.AutoAwesome,
                            modifier = Modifier.testTag("search_ai_button"),
                        )
                    }
                }
            }

            // 3. Compact 1-line Result Summary & Quick Dialog Trigger
            item(key = "search_summary_strip") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val summary = if (query.isBlank()) {
                        "${searchResults.primary.size} apps"
                    } else {
                        val descCount = searchResults.mentionedInDescription.size
                        if (descCount > 0) "${searchResults.primary.size} direct • $descCount in descriptions"
                        else "${searchResults.primary.size} matching apps"
                    }
                    AnimatedContent(
                        targetState = summary,
                        transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(90)) },
                        label = "search_summary",
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("search_result_summary"),
                        )
                    }
                    Text(
                        text = "All Filters",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { showSortFilterDialog = true }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                            .testTag("search_filter_dialog_button"),
                    )
                }
            }

            // 4. Persisted Recent Searches (shown when search field is empty)
            if (query.isBlank() && recentSearches.isNotEmpty()) {
                item(key = "recent_searches_card") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .zenqLiquidGlass(shape = RoundedCornerShape(22.dp))
                                .testTag("recent_searches_card"),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "Recent Searches",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    TextButton(
                                        onClick = onClearRecentSearches,
                                        modifier = Modifier.testTag("clear_recent_searches_button"),
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteSweep,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Clear All")
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                recentSearches.forEach { term ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onQueryChange(term)
                                                onSubmitQuery(term)
                                                focusManager.clearFocus()
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = term,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { onRemoveRecentSearch(term) },
                                            modifier = Modifier.testTag("remove_recent_$term"),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Remove $term",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Search Results (grouped by storefront while preserving original source identity)
            val showCommunitySection = unifiedSearchScope == UnifiedSearchScope.ALL ||
                unifiedSearchScope == UnifiedSearchScope.COMMUNITY_HUB ||
                unifiedSearchScope == UnifiedSearchScope.MODDED
            val showMarketplaceSection = unifiedSearchScope == UnifiedSearchScope.ALL ||
                unifiedSearchScope == UnifiedSearchScope.GENUINE ||
                unifiedSearchScope == UnifiedSearchScope.APP_MARKETPLACE
            val marketplaceItems = if (showMarketplaceSection) {
                unifiedSearchSnapshot?.marketplaceResults.orEmpty()
            } else emptyList()
            val remoteCommunityItems = if (showCommunitySection) {
                unifiedSearchSnapshot?.communityResults
                    ?.filter { it.communityApp == null }.orEmpty()
            } else emptyList()
            val degradedStatuses = unifiedSearchSnapshot?.sourceStatuses
                ?.filter {
                    it.status == SourceStatus.RATE_LIMITED ||
                        it.status == SourceStatus.OFFLINE ||
                        it.status == SourceStatus.DEGRADED
                }.orEmpty()

            if (degradedStatuses.isNotEmpty() && query.trim().length >= 2) {
                item(key = "source_status_warnings") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(degradedStatuses, key = { "status_${it.source.id}" }) { status ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                            ) {
                                Text(
                                    text = "${status.source.name}: ${status.status.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (showCommunitySection) {
                if (unifiedSearchScope == UnifiedSearchScope.ALL && query.isNotBlank() &&
                    (searchResults.primary.isNotEmpty() || remoteCommunityItems.isNotEmpty())
                ) {
                    item(key = "community_group_header") {
                        Text(
                            text = "Community Hub",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                    }
                }
                if (searchResults.isEmpty && remoteCommunityItems.isEmpty() && marketplaceItems.isEmpty()) {
                    item(key = "empty_search_state") {
                        EmptyOrErrorState(
                            icon = Icons.Rounded.Search,
                            title = "No matching apps",
                            message = "Try broadening your query or switching the collection filter.",
                            actionLabel = "Clear Filters",
                            onAction = {
                                onQueryChange("")
                                onSelectCategory("All")
                                onSelectCollection(StoreCollectionFilter.ALL)
                                onSelectForge(null)
                                onSelectSearchScope(UnifiedSearchScope.ALL)
                            },
                        )
                    }
                } else {
                    if (searchResults.primary.isNotEmpty()) {
                        itemsIndexed(searchResults.primary, key = { _, it -> "pri_${it.id}" }) { idx, app ->
                            val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                AppListCard(
                                    app = app,
                                    isInstalled = inst != null,
                                    installedVersion = inst?.versionName,
                                    showSourceBadge = showSourceBadges,
                                    entranceIndex = idx,
                                    onClick = {
                                        if (query.isNotBlank()) onSubmitQuery(query)
                                        onOpenApp(app)
                                    },
                                )
                            }
                        }
                    } else if (query.isNotBlank() && searchResults.mentionedInDescription.isNotEmpty()) {
                        item(key = "desc_mention_notice") {
                            Text(
                                text = "No direct title/package matches for \"$query\". Showing description mentions below:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (remoteCommunityItems.isNotEmpty()) {
                        item(key = "remote_community_header") {
                            Text(
                                text = "More from GitHub, Codeberg & Orbit (${remoteCommunityItems.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        items(remoteCommunityItems, key = { "rem_${it.stableId}" }) { listing ->
                            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                UnifiedExternalListingCard(
                                    listing = listing,
                                    onOpenExternalUrl = onOpenExternalUrl,
                                    onDownloadListing = onDownloadUnifiedListing,
                                )
                            }
                        }
                    }

                    if (searchResults.mentionedInDescription.isNotEmpty()) {
                        val forceOpen = searchResults.primary.isEmpty() || expandDescMatches
                        item(key = "desc_mentions_header") {
                            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                Surface(
                                    onClick = { expandDescMatches = !expandDescMatches },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp)
                                        .testTag("desc_mentions_toggle"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "Mentioned in description (${searchResults.mentionedInDescription.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Icon(
                                            imageVector = if (forceOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = if (forceOpen) "Collapse" else "Expand",
                                        )
                                    }
                                }
                            }
                        }
                        if (forceOpen) {
                            items(searchResults.mentionedInDescription, key = { "desc_${it.id}" }) { app ->
                                val inst = app.packageName.takeIf { it.isNotBlank() }?.let { installedByPackage[it] }
                                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                    AppListCard(
                                        app = app,
                                        isInstalled = inst != null,
                                        installedVersion = inst?.versionName,
                                        showSourceBadge = showSourceBadges,
                                        onClick = {
                                            if (query.isNotBlank()) onSubmitQuery(query)
                                            onOpenApp(app)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showMarketplaceSection && marketplaceItems.isNotEmpty() &&
                (query.trim().length >= 2 || unifiedSearchScope == UnifiedSearchScope.GENUINE || unifiedSearchScope == UnifiedSearchScope.APP_MARKETPLACE)
            ) {
                item(key = "marketplace_group_header") {
                    Text(
                        text = if (unifiedSearchScope == UnifiedSearchScope.GENUINE) {
                            "Genuine Apps (F-Droid, IzzyOnDroid)"
                        } else {
                            "Genuine Apps & Official Sites"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                items(marketplaceItems, key = { "mkt_${it.stableId}" }) { listing ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        UnifiedExternalListingCard(
                            listing = listing,
                            onOpenExternalUrl = onOpenExternalUrl,
                            onDownloadListing = onDownloadUnifiedListing,
                        )
                    }
                }
            } else if ((unifiedSearchScope == UnifiedSearchScope.GENUINE || unifiedSearchScope == UnifiedSearchScope.APP_MARKETPLACE) &&
                marketplaceItems.isEmpty()
            ) {
                item(key = "empty_marketplace_search") {
                    EmptyOrErrorState(
                        icon = Icons.Rounded.Search,
                        title = "Search Genuine Apps",
                        message = "Type at least 2 characters to search F-Droid, IzzyOnDroid, and official developer sites.",
                        actionLabel = "Show All Stores",
                        onAction = { onSelectSearchScope(UnifiedSearchScope.ALL) },
                    )
                }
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
                onSelectSort(SortOption.RELEVANCE)
                onSelectCategory("All")
                onSelectForge(null)
                onSelectCollection(StoreCollectionFilter.ALL)
            },
            onDismiss = { showSortFilterDialog = false },
        )
    }
}

@Composable
private fun UnifiedExternalListingCard(
    listing: UnifiedListing,
    onOpenExternalUrl: (String) -> Unit,
    onDownloadListing: (UnifiedListing) -> Unit = {},
) {
    val canDirectDownload = listing.supportsDirectDownload && !listing.externalHandoffOnly
    Surface(
        onClick = {
            if (canDirectDownload) onDownloadListing(listing)
            else if (listing.webUrl.isNotBlank()) onOpenExternalUrl(listing.webUrl)
        },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("unified_listing_${listing.sourceId}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (listing.iconUrl.isNotBlank()) {
                com.example.ui.components.ZenqAppIcon(
                    appName = listing.name,
                    iconUrl = listing.iconUrl,
                    size = 44.dp,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = listing.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${listing.displayOrigin} • ${listing.capabilityNote.ifBlank { if (canDirectDownload) "Direct APK" else "Web Handoff Only" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (listing.description.isNotBlank()) {
                    Text(
                        text = listing.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(
                onClick = {
                    if (canDirectDownload) onDownloadListing(listing)
                    else if (listing.webUrl.isNotBlank()) onOpenExternalUrl(listing.webUrl)
                },
            ) {
                Text(if (canDirectDownload) "Download" else "Open")
            }
        }
    }
}
