package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.store.ConnectorCapability
import com.example.core.store.RegisteredSourceEntry
import com.example.core.store.SourceStatus
import com.example.core.store.SourceTrustLevel
import com.example.ui.components.SubScreenTopBar
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

@Composable
fun SourceTransparencyScreen(
    sources: List<RegisteredSourceEntry>,
    refreshingSourceIds: Set<String>,
    onBack: () -> Unit,
    onToggleEnabled: (sourceId: String, enabled: Boolean) -> Unit,
    onRefreshSource: (sourceId: String) -> Unit,
    onRefreshAll: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    BackHandler { onBack() }

    val activeCount = sources.count {
        it.isEnabled && (it.availabilityStatus == SourceStatus.AVAILABLE || it.availabilityStatus == SourceStatus.WEB_HANDOFF)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("source_transparency_screen"),
    ) {
        SubScreenTopBar(
            title = "Source Transparency",
            subtitle = "$activeCount of ${sources.size} active • Official APIs & honest capabilities",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = onRefreshAll,
                    modifier = Modifier.testTag("sources_refresh_all_button"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh all sources")
                }
            },
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("sources_lazy_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "verification_policy_banner") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = StatusSafe,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Honest Source Policy & Integrity",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "ZENQ STORE verifies HTTPS origins, redirect hosts, SHA-256 checksums, package IDs, and repository signing certificates. Unsupported portals are never scraped or fabricated.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            items(sources, key = { it.sourceId }) { entry ->
                SourceEntryCard(
                    entry = entry,
                    isRefreshing = entry.sourceId in refreshingSourceIds,
                    onToggleEnabled = { enabled -> onToggleEnabled(entry.sourceId, enabled) },
                    onRefresh = { onRefreshSource(entry.sourceId) },
                    onOpenExternalUrl = onOpenExternalUrl,
                )
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceEntryCard(
    entry: RegisteredSourceEntry,
    isRefreshing: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val statusColor = when {
        !entry.isEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
        entry.availabilityStatus == SourceStatus.AVAILABLE -> StatusSafe
        entry.availabilityStatus == SourceStatus.WEB_HANDOFF -> StatusInfo
        entry.availabilityStatus == SourceStatus.RATE_LIMITED || entry.availabilityStatus == SourceStatus.REQUIRES_CONFIG -> StatusWarn
        else -> StatusDanger
    }

    val trustColor = when (entry.trustLevel) {
        SourceTrustLevel.HIGH_OFFICIAL -> StatusSafe
        SourceTrustLevel.MODERATE_COMMUNITY -> MaterialTheme.colorScheme.tertiary
        SourceTrustLevel.EXTERNAL_METADATA_ONLY -> StatusInfo
        SourceTrustLevel.UNSUPPORTED -> StatusDanger
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("source_card_${entry.sourceId}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = entry.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${entry.category.label} • ${entry.trustLevel.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = trustColor,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusColor.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = if (entry.isEnabled) entry.availabilityStatus.label else "Disabled",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (entry.canToggleEnabled) {
                    Switch(
                        checked = entry.isEnabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("source_toggle_${entry.sourceId}"),
                    )
                }
            }

            Text(
                text = entry.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (entry.capabilities.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    entry.capabilities.forEach { cap ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = capabilityLabel(cap),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            val metaLine = buildList {
                if (entry.itemCount > 0) add("${entry.itemCount} apps")
                if (entry.lastSuccessAtMs > 0L) add("Synced ${formatLastChecked(entry.lastSuccessAtMs)}")
                if (entry.isFromCache) add("Cached")
            }.joinToString(" • ")

            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (entry.limitations.isNotBlank()) {
                Text(
                    text = entry.limitations,
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarn,
                )
            }

            if (!entry.lastError.isNullOrBlank()) {
                Text(
                    text = entry.lastError,
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusDanger,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val canStandaloneRefresh = entry.availabilityStatus != SourceStatus.UNSUPPORTED &&
                    entry.isEnabled &&
                    ConnectorCapability.CATALOGUE_SYNC in entry.capabilities
                if (canStandaloneRefresh) {
                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing,
                        modifier = Modifier.testTag("source_refresh_${entry.sourceId}"),
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Syncing…")
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test / Refresh")
                        }
                    }
                }
                if (entry.baseUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onOpenExternalUrl(entry.baseUrl) },
                        modifier = Modifier.testTag("source_web_${entry.sourceId}"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Website")
                    }
                }
            }
        }
    }
}

private fun capabilityLabel(cap: ConnectorCapability): String = when (cap) {
    ConnectorCapability.CATALOGUE_SYNC -> "Catalogue Sync"
    ConnectorCapability.REMOTE_SEARCH -> "Remote Search"
    ConnectorCapability.RELEASE_METADATA -> "Release Metadata"
    ConnectorCapability.DIRECT_DOWNLOAD -> "Direct APK"
    ConnectorCapability.UPDATE_CHECK -> "Update Check"
    ConnectorCapability.EXTERNAL_PAGE_HANDOFF -> "Web Handoff"
    ConnectorCapability.CONFIGURABLE_REPO -> "Repo Index"
}
