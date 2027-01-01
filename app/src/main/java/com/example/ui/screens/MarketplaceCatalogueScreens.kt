package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.store.SourceStatus
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.AppClassificationPolicy
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.MarketplaceCatalogueState
import com.example.data.catalogue.SourceCatalogueStatus
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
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
    onLoadMore: () -> Unit,
    onOpenDetail: (CatalogueApp) -> Unit,
    onDownload: (CatalogueApp) -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    CatalogueMarketplaceScreen(
        title = "Genuine Apps",
        subtitle = "Official developer-signed repositories & releases",
        accentIcon = Icons.Rounded.VerifiedUser,
        accentColor = StatusSafe,
        screenTag = "genuine_apps_screen",
        searchPlaceholder = "Search F-Droid & IzzyOnDroid…",
        state = state,
        downloads = downloads,
        resolvingIds = resolvingIds,
        downloadErrors = downloadErrors,
        sourceChips = listOf(
            null to "All Sources",
            AppClassificationPolicy.SOURCE_FDROID to "F-Droid",
            AppClassificationPolicy.SOURCE_IZZYONDROID to "IzzyOnDroid",
            AppClassificationPolicy.SOURCE_APKMIRROR_RSS to "APKMirror RSS",
        ),
        onRefresh = onRefresh,
        onSearch = onSearch,
        onSelectSource = onSelectSource,
        onSelectCategory = onSelectCategory,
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
        onRefresh = onRefresh,
        onSearch = onSearch,
        onSelectSource = {},
        onSelectCategory = onSelectCategory,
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
    accentIcon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: androidx.compose.ui.graphics.Color,
    screenTag: String,
    searchPlaceholder: String,
    state: MarketplaceCatalogueState,
    downloads: List<DownloadTask>,
    resolvingIds: Set<String>,
    downloadErrors: Map<String, String>,
    sourceChips: List<Pair<String?, String>>,
    onRefresh: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectSource: (String?) -> Unit,
    onSelectCategory: (String) -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (CatalogueApp) -> Unit,
    onDownload: (CatalogueApp) -> Unit,
    onInstallTask: (DownloadTask) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    var localQuery by remember(state.query) { mutableStateOf(state.query) }
    var showSourcesDialog by remember { mutableStateOf(false) }

    val filtered = remember(state.apps, state.selectedSourceId, state.selectedCategory) {
        state.filteredApps.distinctBy { it.stableId }
    }
    val featured = remember(filtered, state.query) {
        if (state.query.isNotBlank()) emptyList()
        else filtered.filter { it.iconUrl.isNotBlank() && it.canDownloadDirectly }.take(8)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag(screenTag),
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
                    onClick = { showSourcesDialog = true },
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

        if (featured.size >= 3) {
            item(key = "featured_header") {
                Text(
                    text = "Featured Direct Downloads",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            item(key = "featured_strip") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(featured, key = { "feat_${it.stableId}" }) { app ->
                        Card(
                            modifier = Modifier
                                .width(156.dp)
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
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = app.sourceName,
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
                    state.query.isNotBlank() -> "No matches found"
                    else -> "No apps loaded yet"
                }
                EmptyOrErrorState(
                    icon = icon,
                    title = emptyTitle,
                    message = state.errorMessage ?: "Tap Refresh to fetch real app listings from supported sources.",
                    actionLabel = "Retry",
                    onAction = onRefresh,
                )
            }
        } else if (filtered.isNotEmpty()) {
            item(key = "count_header") {
                Text(
                    text = "${filtered.size} real listing${if (filtered.size == 1) "" else "s"}" +
                        if (state.query.isNotBlank()) " for \"${state.query}\"" else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            items(filtered, key = { it.stableId }) { app ->
                val task = downloads.firstOrNull {
                    it.appId == app.stableId ||
                        (app.packageName.isNotBlank() && it.packageName == app.packageName) ||
                        (app.backingStoreApp != null && it.appId == app.backingStoreApp.id)
                }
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

    if (showSourcesDialog) {
        SourceTransparencyDialog(
            title = "$title Sources",
            sources = state.sources,
            onOpenExternalUrl = onOpenExternalUrl,
            onDismiss = { showSourcesDialog = false },
        )
    }
}

@Composable
private fun CatalogueAppRowCard(
    app: CatalogueApp,
    accentColor: androidx.compose.ui.graphics.Color,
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
            .padding(horizontal = 16.dp)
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
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                    Text(
                        text = buildString {
                            append(app.sourceName)
                            if (app.versionName.isNotBlank()) append(" • v${app.versionName}")
                        },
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when {
                isResolving -> {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
                downloadTask?.status == DownloadStatus.DOWNLOADING || downloadTask?.status == DownloadStatus.QUEUED -> {
                    val pct = if (downloadTask.totalBytes > 0L) {
                        ((downloadTask.downloadedBytes * 100L) / downloadTask.totalBytes).toInt().coerceIn(0, 100)
                    } else 0
                    Text(
                        text = if (pct > 0) "$pct%" else "Queued",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                    )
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

@Composable
private fun SourceTransparencyDialog(
    title: String,
    sources: List<SourceCatalogueStatus>,
    onOpenExternalUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Only verified, live-accessible sources are used. Unavailable third-party portals are explicitly disclosed below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                sources.forEach { src ->
                    val statusColor = when (src.status) {
                        SourceStatus.AVAILABLE -> StatusSafe
                        SourceStatus.WEB_HANDOFF -> StatusInfo
                        SourceStatus.RATE_LIMITED -> StatusWarn
                        SourceStatus.UNSUPPORTED, SourceStatus.OFFLINE, SourceStatus.DEGRADED -> StatusDanger
                        SourceStatus.REQUIRES_CONFIG -> StatusWarn
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(src.sourceName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                Text(src.status.label, style = MaterialTheme.typography.labelSmall, color = statusColor)
                            }
                            if (src.capabilitySummary.isNotBlank()) {
                                Text(src.capabilitySummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!src.errorMessage.isNullOrBlank()) {
                                Text(src.errorMessage, style = MaterialTheme.typography.labelSmall, color = statusColor)
                            }
                            if (src.externalFallbackUrl.isNotBlank()) {
                                TextButton(
                                    onClick = { onOpenExternalUrl(src.externalFallbackUrl) },
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text("Open Website")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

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
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ZenqAppIcon(appName = app.name, iconUrl = app.iconUrl, size = 72.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${app.classification.badgeLabel} • ${app.sourceName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                        )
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
            item {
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
                                Text("Download via ZENQ")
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
                    if (app.webUrl.isNotBlank() && app.canDownloadDirectly) {
                        OutlinedButton(onClick = { onOpenExternalUrl(app.webUrl) }) {
                            Text("Source Page")
                        }
                    }
                }
            }
            if (!errorText.isNullOrBlank()) {
                item {
                    Text(errorText, color = StatusDanger, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (app.description.isNotBlank() || app.summary.isNotBlank()) {
                item {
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
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Release & Provenance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (app.developer.isNotBlank()) DetailRow("Developer", app.developer)
                        if (app.versionName.isNotBlank()) DetailRow("Version", app.versionName)
                        if (app.category.isNotBlank()) DetailRow("Category", app.category)
                        if (app.license.isNotBlank()) DetailRow("License", app.license)
                        if (app.lastUpdatedLabel.isNotBlank()) DetailRow("Updated", app.lastUpdatedLabel)
                        if (app.compatibilityNote.isNotBlank()) DetailRow("Compatibility", app.compatibilityNote)
                        DetailRow("Download Mode", app.capabilityNote.ifBlank { if (app.canDownloadDirectly) "Direct APK" else "External page only" })
                    }
                }
            }
            if (app.patches.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Included Patches (${app.patches.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            app.patches.take(25).forEach { patch ->
                                Text("• $patch", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
