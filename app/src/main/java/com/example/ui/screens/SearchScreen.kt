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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.ForgeType
import com.example.domain.InstalledAppInfo
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import com.example.ui.components.AppListCard
import com.example.ui.components.EmptyOrErrorState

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
) {
    val focusManager = LocalFocusManager.current
    val forges = listOf<ForgeType?>(null, ForgeType.GITHUB, ForgeType.GITLAB, ForgeType.CODEBERG)
    var expandDescMatches by remember(query) { mutableStateOf(false) }
    var showSortFilterDialog by remember { mutableStateOf(false) }
    val hasActiveFilters = selectedCategory != "All" || selectedForge != null ||
        selectedCollection != StoreCollectionFilter.ALL || sortOption != SortOption.RELEVANCE

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("search_screen"),
        contentPadding = PaddingValues(bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "search_header") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input"),
                    placeholder = { Text("YouTube, Morphe, package ID, dev…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        AnimatedVisibility(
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
                    shape = RoundedCornerShape(18.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("search_result_summary"),
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { showSortFilterDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("search_filter_dialog_button"),
                        ) {
                            Icon(Icons.Rounded.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sort & Filter", style = MaterialTheme.typography.labelMedium)
                        }
                        FilledTonalButton(
                            onClick = onOpenAi,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("search_ai_button"),
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ask AI", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Smart Collections Row
        item(key = "filter_collections") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("search_collections_row"),
            ) {
                if (hasActiveFilters) {
                    item(key = "search_reset_filters") {
                        FilterChip(
                            selected = true,
                            onClick = {
                                onSelectCategory("All")
                                onSelectCollection(StoreCollectionFilter.ALL)
                                onSelectForge(null)
                                onSelectSort(SortOption.RELEVANCE)
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                            },
                            label = { Text("Reset Filters") },
                            modifier = Modifier.testTag("search_reset_filters_chip"),
                        )
                    }
                }
                items(StoreCollectionFilter.entries, key = { "col_${it.name}" }) { col ->
                    FilterChip(
                        selected = selectedCollection == col,
                        onClick = { onSelectCollection(col) },
                        label = { Text(col.label) },
                        modifier = Modifier.testTag("collection_chip_${col.name.lowercase()}"),
                    )
                }
            }
        }

        // Source Forge Filter Row
        item(key = "filter_forges") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(forges, key = { "frg_${it?.name ?: "ALL"}" }) { forge ->
                    FilterChip(
                        selected = selectedForge == forge,
                        onClick = { onSelectForge(forge) },
                        label = { Text(forge?.label ?: "All Forges") },
                    )
                }
            }
        }

        // Canonical Category Row
        if (categories.size > 1) {
            item(key = "filter_categories") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(categories, key = { "scat_$it" }) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat) },
                        )
                    }
                }
            }
        }

        // Sort Option Row
        item(key = "filter_sort") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(SortOption.entries, key = { "sort_${it.name}" }) { opt ->
                    FilterChip(
                        selected = sortOption == opt,
                        onClick = { onSelectSort(opt) },
                        label = { Text(opt.label) },
                    )
                }
            }
        }

        // Persisted Recent Searches (shown when search field is empty)
        if (query.isBlank() && recentSearches.isNotEmpty()) {
            item(key = "recent_searches_card") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                            .testTag("recent_searches_card"),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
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

        // Search Results
        if (searchResults.isEmpty) {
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
            } else if (query.isNotBlank()) {
                item(key = "desc_mention_notice") {
                    Text(
                        text = "No direct title/package matches for \"$query\". Showing description mentions below:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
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
