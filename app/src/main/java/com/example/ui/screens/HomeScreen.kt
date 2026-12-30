package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.example.domain.InstalledAppInfo
import com.example.domain.LoadState
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.ui.components.AppGridCard
import com.example.ui.components.AppIconImage
import com.example.ui.components.AppListCard
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.ForgeBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.SkeletonAppCard

@Composable
fun HomeScreen(
    storeState: LoadState<List<StoreApp>>,
    filteredApps: List<StoreApp>,
    categories: List<String>,
    selectedCategory: String,
    sortOption: SortOption,
    isGridView: Boolean,
    showSourceBadges: Boolean,
    installedByPackage: Map<String, InstalledAppInfo>,
    activeDownloadsCount: Int,
    onSelectCategory: (String) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onToggleGridView: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenSentinel: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenApp: (StoreApp) -> Unit,
) {
    var showSortMenu by remember { mutableStateOf(false) }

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

        // Expressive Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .aspectRatio(16f / 7.8f)
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(onClick = onOpenAi),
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
                                    Color(0x990D0E14),
                                    Color(0x220D0E14),
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = "MULTI-SOURCE • NO TRACKERS",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE0E7FF),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Column {
                        Text(
                            text = BrandConfig.TAGLINE,
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            maxLines = 2,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "GitHub • GitLab • Codeberg • Direct APK verification",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFC7CBE5),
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
                        label = if (activeDownloadsCount > 0) "Downloads ($activeDownloadsCount)" else "Downloads",
                        icon = Icons.Rounded.Refresh,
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

        // Featured Carousel (when loaded)
        if (storeState is LoadState.Success && selectedCategory == "All") {
            val featured = storeState.data.filter { it.featured }.ifEmpty { storeState.data.take(6) }
            if (featured.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Featured",
                        subtitle = "Handpicked community releases",
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(featured, key = { "feat_${it.id}" }) { app ->
                            FeaturedAppCard(
                                app = app,
                                showSourceBadge = showSourceBadges,
                                onClick = { onOpenApp(app) },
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
                    Icon(
                        imageVector = if (isGridView) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                        contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                    )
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
                    val rows = filteredApps.chunked(2)
                    items(rows, key = { row -> row.joinToString("_") { it.id } }) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { app ->
                                AppGridCard(
                                    app = app,
                                    isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                    showSourceBadge = showSourceBadges,
                                    onClick = { onOpenApp(app) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    items(filteredApps, key = { it.id }) { app ->
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            AppListCard(
                                app = app,
                                isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                                showSourceBadge = showSourceBadges,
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
    Surface(
        onClick = onClick,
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
private fun FeaturedAppCard(
    app: StoreApp,
    showSourceBadge: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .width(236.dp)
            .clickable(onClick = onClick),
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
                AppIconImage(iconUrl = app.iconUrl, appName = app.name, size = 48.dp, cornerRadius = 14.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = app.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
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
                Text(
                    text = app.category,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (showSourceBadge) ForgeBadge(app.primaryForge)
            }
        }
    }
}
