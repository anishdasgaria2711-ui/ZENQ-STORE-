package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceStatus
import com.example.core.store.StoreSourceIds
import com.example.data.marketplace.MarketplaceDescriptors
import com.example.data.updates.MarketplaceUpdateManager
import com.example.domain.StoreApp
import com.example.ui.components.SubScreenTopBar
import com.example.ui.components.ZenqAppIcon
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

/**
 * Store B: APP MARKETPLACE browser.
 *
 * Strictly separated from Store A (Community Hub).
 * Honestly advertises connector capabilities:
 * - APKMirror, APKPure, Uptodown: Web Handoff Only (no authorised public direct API).
 * - Official Developer Sites: real developer homepages extracted from upstream metadata.
 */
@Composable
fun MarketplaceScreen(
    allApps: List<StoreApp>,
    onBack: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onOpenCommunityHub: () -> Unit,
) {
    BackHandler { onBack() }
    val focusManager = LocalFocusManager.current
    var searchQuery by remember { mutableStateOf("") }

    val officialSiteApps = remember(allApps, searchQuery) {
        val clean = searchQuery.trim().lowercase()
        allApps.asSequence()
            .filter { SafeUrlValidator.sanitizeExternalUrl(it.officialSite) != null }
            .filter { app ->
                clean.isEmpty() ||
                    app.name.lowercase().contains(clean) ||
                    app.packageName.lowercase().contains(clean) ||
                    app.developer.lowercase().contains(clean)
            }
            .sortedBy { it.name.lowercase() }
            .take(40)
            .toList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("marketplace_screen"),
    ) {
        SubScreenTopBar(
            title = "App Marketplace",
            subtitle = "Official web handoffs & developer sites",
            onBack = onBack,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = StatusInfo.copy(alpha = 0.16f),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Storefront,
                                        contentDescription = null,
                                        tint = StatusInfo,
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Store B • Independent Marketplace",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Separate from Community Hub sources & updates",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = "APKMirror, APKPure, and Uptodown do not provide public direct-download APIs. ZENQ STORE never scrapes or fabricates results — tapping a marketplace opens its official search page in your browser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onOpenCommunityHub,
                            modifier = Modifier.testTag("marketplace_switch_community"),
                        ) {
                            Text("Browse Community Hub (Direct APKs)")
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("marketplace_search_input"),
                    label = { Text("App name or package ID") },
                    placeholder = { Text("e.g. Signal or org.thoughtcrime.securesms") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                )
            }

            item {
                Text(
                    text = "Marketplace Connectors",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            items(MarketplaceDescriptors.ALL, key = { it.id }) { descriptor ->
                MarketplaceConnectorCard(
                    descriptor = descriptor,
                    query = searchQuery,
                    onOpenUrl = onOpenExternalUrl,
                )
            }

            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Verified Official Developer Sites",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${officialSiteApps.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (officialSiteApps.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Text(
                            text = if (searchQuery.isBlank()) {
                                "Load the Community Hub catalogue first to surface verified official developer sites reported in upstream metadata."
                            } else {
                                "No cached apps with an official website matched \"$searchQuery\"."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(officialSiteApps, key = { "official_${it.id}" }) { app ->
                    val safeSite = SafeUrlValidator.sanitizeExternalUrl(app.officialSite).orEmpty()
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ZenqAppIcon(
                                iconUrl = app.iconUrl,
                                appName = app.name,
                                size = 44.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = app.developer.ifBlank { app.author }.ifBlank { app.packageName },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = safeSite,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = { if (safeSite.isNotBlank()) onOpenExternalUrl(safeSite) },
                                modifier = Modifier.testTag("marketplace_official_open_${app.id}"),
                            ) {
                                Text("Site")
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

@Composable
private fun MarketplaceConnectorCard(
    descriptor: SourceDescriptor,
    query: String,
    onOpenUrl: (String) -> Unit,
) {
    val isWebHandoff = descriptor.defaultStatus == SourceStatus.WEB_HANDOFF
    val badgeColor = if (isWebHandoff) StatusWarn else StatusSafe
    val cleanQuery = query.trim()
    val targetUrl = remember(descriptor.id, cleanQuery) {
        if (cleanQuery.length >= 2) {
            MarketplaceUpdateManager.buildExternalSearchUrl(descriptor.id, cleanQuery)
                ?: descriptor.baseUrl
        } else {
            descriptor.baseUrl
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("marketplace_connector_${descriptor.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = badgeColor.copy(alpha = 0.14f),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (descriptor.id == StoreSourceIds.OFFICIAL_DEVELOPER) {
                                Icons.Rounded.Verified
                            } else {
                                Icons.Rounded.Public
                            },
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = descriptor.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeColor.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = descriptor.defaultStatus.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = descriptor.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (targetUrl.isNotBlank()) {
                Button(
                    onClick = { onOpenUrl(targetUrl) },
                    modifier = Modifier.testTag("marketplace_open_${descriptor.id}"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (cleanQuery.length >= 2) "Search \"$cleanQuery\" on ${descriptor.name}"
                        else "Open ${descriptor.name}"
                    )
                }
            }
        }
    }
}
