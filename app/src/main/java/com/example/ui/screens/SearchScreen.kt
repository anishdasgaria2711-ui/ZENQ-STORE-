package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.ForgeType
import com.example.domain.InstalledAppInfo
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.ui.components.AppListCard
import com.example.ui.components.EmptyOrErrorState

@Composable
fun SearchScreen(
    query: String,
    categories: List<String>,
    selectedCategory: String,
    selectedForge: ForgeType?,
    sortOption: SortOption,
    results: List<StoreApp>,
    showSourceBadges: Boolean,
    installedByPackage: Map<String, InstalledAppInfo>,
    onQueryChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectForge: (ForgeType?) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onOpenAi: () -> Unit,
    onOpenApp: (StoreApp) -> Unit,
) {
    val forges = listOf<ForgeType?>(null, ForgeType.GITHUB, ForgeType.GITLAB, ForgeType.CODEBERG)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search_screen"),
    ) {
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
                placeholder = { Text("Apps, developers, packages, or categories…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${results.size} results",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = onOpenAi,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("search_ai_button"),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ask AI", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Source Forge Filter Row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(forges) { forge ->
                FilterChip(
                    selected = selectedForge == forge,
                    onClick = { onSelectForge(forge) },
                    label = { Text(forge?.label ?: "All Forges") },
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        // Category Row
        if (categories.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(cat) },
                    )
                }
            }
        }

        // Sort Row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(SortOption.entries) { opt ->
                FilterChip(
                    selected = sortOption == opt,
                    onClick = { onSelectSort(opt) },
                    label = { Text(opt.label) },
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (results.isEmpty()) {
                item {
                    EmptyOrErrorState(
                        icon = Icons.Rounded.Search,
                        title = "No matching apps",
                        message = "Try broadening your query or ask the AI assistant to discover alternatives.",
                        actionLabel = "Clear Filters",
                        onAction = {
                            onQueryChange("")
                            onSelectCategory("All")
                            onSelectForge(null)
                        },
                    )
                }
            } else {
                items(results, key = { it.id }) { app ->
                    AppListCard(
                        app = app,
                        isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                        showSourceBadge = showSourceBadges,
                        onClick = { onOpenApp(app) },
                    )
                }
            }
            item { Spacer(Modifier.height(84.dp)) }
        }
    }
}
