package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.ForgeType
import com.example.domain.InstalledAppInfo
import com.example.domain.LoadState
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import com.example.domain.VersionUtils
import com.example.ui.components.AppIconImage
import com.example.ui.components.ForgeBadge
import com.example.ui.components.SubScreenTopBar
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

@Composable
fun AppDetailScreen(
    app: StoreApp,
    installedInfo: InstalledAppInfo?,
    isFavorite: Boolean,
    activeRelease: LoadState<ReleaseInfo>?,
    lockedVariant: String?,
    onBack: () -> Unit,
    onLoadRelease: (ForgeType?) -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToOrbit: () -> Unit,
    onDownloadAsset: (ReleaseAsset, String) -> Unit,
    onLockVariant: (String?) -> Unit,
    onIgnoreUpdate: (String, String) -> Unit,
    onLaunchInstalled: (String) -> Unit,
    onScanInstalled: (InstalledAppInfo) -> Unit,
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    var selectedForge by remember(app.id) { mutableStateOf(app.primaryForge) }
    var selectedAssetUrl by remember(app.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(app.id) {
        onLoadRelease(null)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("app_detail_screen"),
    ) {
        SubScreenTopBar(
            title = app.name,
            subtitle = app.author,
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("detail_favorite_button"),
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                        tint = if (isFavorite) StatusDanger else MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (app.repoUrl.isNotBlank()) {
                    IconButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.repoUrl))) }
                    }) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open repository")
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Hero Header Card
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(iconUrl = app.iconUrl, appName = app.name, size = 72.dp, cornerRadius = 20.dp)
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Text(app.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ForgeBadge(app.primaryForge)
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            app.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        )
                                    }
                                    if (app.isShizuku) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(
                                                "Shizuku",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (installedInfo != null) {
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                color = StatusSafe.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "Installed: v${installedInfo.versionName.ifBlank { "?" }}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StatusSafe,
                                    )
                                    Row {
                                        IconButton(onClick = { onScanInstalled(installedInfo) }) {
                                            Icon(Icons.Rounded.Shield, contentDescription = "Scan installed APK", tint = StatusSafe)
                                        }
                                        IconButton(onClick = { onLaunchInstalled(installedInfo.packageName) }) {
                                            Icon(Icons.Rounded.OpenInNew, contentDescription = "Launch app", tint = StatusSafe)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Source Switcher
            if (app.availableForges.size > 1) {
                item {
                    Column {
                        Text("Release Source", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            app.availableForges.forEach { forge ->
                                FilterChip(
                                    selected = selectedForge == forge,
                                    onClick = {
                                        selectedForge = forge
                                        onLoadRelease(forge)
                                    },
                                    label = { Text(forge.label) },
                                )
                            }
                        }
                    }
                }
            }

            // Live Release Resolution & Asset Picker
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Latest Release", style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { onLoadRelease(selectedForge) }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh release")
                            }
                        }

                        when (activeRelease) {
                            null, is LoadState.Loading -> {
                                Row(
                                    modifier = Modifier.padding(vertical = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    Text("Querying ${selectedForge.label} releases…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            is LoadState.Error -> {
                                Text(
                                    activeRelease.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StatusDanger,
                                )
                            }
                            is LoadState.Success -> {
                                val rel = activeRelease.data
                                val hasUpdate = installedInfo != null &&
                                    VersionUtils.isUpdateAvailable(installedInfo.versionName, rel.version)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "v${rel.version}",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (hasUpdate) {
                                        Surface(
                                            color = StatusWarn.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(
                                                "Update Available",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StatusWarn,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    if (rel.publishedAt.isNotBlank()) {
                                        Text(
                                            rel.publishedAt,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                if (rel.assets.isEmpty()) {
                                    Text(
                                        "No installable APK/XAPK/APKS assets attached to this release.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    val chosen = rel.assets.firstOrNull { it.downloadUrl == selectedAssetUrl }
                                        ?: rel.assets.firstOrNull { lockedVariant != null && it.name.contains(lockedVariant, true) }
                                        ?: rel.assets.first()

                                    Text(
                                        "Select Package Variant (device ABIs: ${VersionUtils.deviceAbis().joinToString(", ")})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    rel.assets.forEach { asset ->
                                        val isPicked = asset.downloadUrl == chosen.downloadUrl
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { selectedAssetUrl = asset.downloadUrl }
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            RadioButton(
                                                selected = isPicked,
                                                onClick = { selectedAssetUrl = asset.downloadUrl },
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    asset.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    "${asset.packageFormat} • ${asset.architecture} • ${VersionUtils.formatBytes(asset.sizeBytes)}" +
                                                        if (!asset.isCompatible) " • Different ABI" else "",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (asset.isCompatible) MaterialTheme.colorScheme.onSurfaceVariant else StatusWarn,
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    val key = asset.architecture.takeIf { it != "universal" } ?: asset.packageFormat
                                                    onLockVariant(if (lockedVariant == key) null else key)
                                                }
                                            ) {
                                                val isLocked = lockedVariant != null && asset.name.contains(lockedVariant, true)
                                                Icon(
                                                    imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                                    contentDescription = "Lock variant preference",
                                                    tint = if (isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = { onDownloadAsset(chosen, rel.version) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("detail_download_button"),
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            when {
                                                hasUpdate -> "Update to v${rel.version}"
                                                installedInfo != null -> "Download v${rel.version}"
                                                else -> "Download ${chosen.packageFormat}"
                                            }
                                        )
                                    }

                                    if (hasUpdate && app.packageName.isNotBlank()) {
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedButton(
                                            onClick = { onIgnoreUpdate(app.packageName, rel.version) },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(Icons.Rounded.NotificationsOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Ignore v${rel.version}")
                                        }
                                    }
                                }

                                if (rel.changelog.isNotBlank()) {
                                    Spacer(Modifier.height(14.dp))
                                    Text("Release Notes", style = MaterialTheme.typography.titleSmall)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = rel.changelog,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Secondary Actions Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onAddToOrbit,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Track in Orbit")
                    }
                    if (app.repoUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.repoUrl))) }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Source Repo")
                        }
                    }
                }
            }

            // Screenshots Carousel
            if (app.screenshots.isNotEmpty()) {
                item {
                    Column {
                        Text("Screenshots", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(app.screenshots) { shotUrl ->
                                AsyncImage(
                                    model = shotUrl,
                                    contentDescription = "${app.name} screenshot",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(220.dp)
                                        .height(380.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                )
                            }
                        }
                    }
                }
            }

            // Description & Metadata
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("About", style = MaterialTheme.typography.titleMedium)
                        Text(
                            app.description.ifBlank { "No description provided by upstream catalogue." },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(4.dp))
                        MetadataRow("Package", app.packageName.ifBlank { "Resolved on install" })
                        MetadataRow("Platform", app.platform)
                        MetadataRow("Catalogue", app.sourceOrigin)
                        if (app.releaseKeyword.isNotBlank()) MetadataRow("Asset Filter", app.releaseKeyword)
                    }
                }
            }

            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
