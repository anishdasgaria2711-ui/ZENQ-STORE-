package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.branding.BrandConfig
import com.example.domain.InstalledAppInfo
import com.example.domain.LoadState
import com.example.domain.MagiskModule
import com.example.domain.StoreApp
import com.example.platform.PrivilegedEnvironmentStatus
import com.example.ui.components.AppListCard
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.SkeletonAppCard
import com.example.ui.components.SubScreenTopBar
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

@Composable
fun ShizukuCatalogScreen(
    state: LoadState<List<StoreApp>>,
    installedByPackage: Map<String, InstalledAppInfo>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenApp: (StoreApp) -> Unit,
) {
    BackHandler { onBack() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SubScreenTopBar(
            title = "Shizuku Apps",
            subtitle = "Source: awesome-shizuku",
            onBack = onBack,
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Shizuku list")
                }
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (state) {
                is LoadState.Loading -> items(5) { SkeletonAppCard() }
                is LoadState.Error -> item {
                    EmptyOrErrorState(
                        title = "Couldn't load Shizuku catalogue",
                        message = state.message,
                        actionLabel = "Retry",
                        onAction = onRefresh,
                        isError = true,
                    )
                }
                is LoadState.Success -> {
                    items(state.data, key = { it.id }) { app ->
                        AppListCard(
                            app = app,
                            isInstalled = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName),
                            showSourceBadge = true,
                            onClick = { onOpenApp(app) },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

@Composable
fun MagiskModulesScreen(
    state: LoadState<List<MagiskModule>>,
    rootDetected: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onDownloadZip: (MagiskModule) -> Unit,
    onAddToOrbit: (String, String) -> Unit,
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SubScreenTopBar(
            title = "Magisk Modules",
            subtitle = "Magisk Modules Alt Repo",
            onBack = onBack,
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh modules")
                }
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Surface(
                    color = StatusWarn.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = StatusWarn)
                        Text(
                            text = if (rootDetected) {
                                "Root binary detected. ${BrandConfig.SHORT_NAME} never auto-flashes modules — review and flash manually inside Magisk/KernelSU."
                            } else {
                                "Root required. No su binary detected on this device; browsing & downloading ZIPs only."
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            when (state) {
                is LoadState.Loading -> items(5) { SkeletonAppCard() }
                is LoadState.Error -> item {
                    EmptyOrErrorState(
                        title = "Couldn't load Magisk Alt Repo",
                        message = state.message,
                        actionLabel = "Retry",
                        onAction = onRefresh,
                        isError = true,
                    )
                }
                is LoadState.Success -> {
                    items(state.data, key = { it.id }) { mod ->
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(mod.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "by ${mod.author} • ${mod.version} • ★ ${mod.stars}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(mod.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (mod.zipUrl.isNotBlank()) {
                                        Button(onClick = { onDownloadZip(mod) }, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Download ZIP")
                                        }
                                    }
                                    IconButton(onClick = { onAddToOrbit(mod.repoUrl, mod.name) }) {
                                        Icon(Icons.Rounded.Hub, contentDescription = "Track in Orbit")
                                    }
                                    IconButton(onClick = {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(mod.repoUrl))) }
                                    }) {
                                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open repo")
                                    }
                                }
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
fun AdvancedToolsScreen(
    status: PrivilegedEnvironmentStatus,
    installedApps: List<InstalledAppInfo>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
    onOpenInstallUnknownSettings: () -> Unit,
    onOpenExternal: (String, String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SubScreenTopBar(
            title = "Advanced Android Tools",
            subtitle = "Honest device capability checks & guides",
            onBack = onBack,
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Re-check status")
                }
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ToolStatusCard(
                    title = "Unknown Apps Install Permission",
                    ready = status.canInstallUnknownApps,
                    detail = if (status.canInstallUnknownApps) {
                        "Granted. Android PackageInstaller sessions can prompt for installs."
                    } else {
                        "Not granted yet. Enable to install downloaded APKs."
                    },
                    actionLabel = "Open Settings",
                    onAction = onOpenInstallUnknownSettings,
                )
            }
            item {
                ToolStatusCard(
                    title = "Shizuku",
                    ready = status.shizukuInstalled,
                    detail = if (status.shizukuInstalled) {
                        "Shizuku package detected. Start & authorize the service inside Shizuku."
                    } else {
                        "Not installed. Optional for guided privileged operations."
                    },
                    actionLabel = if (status.shizukuInstalled) "Open Shizuku" else "GitHub",
                    onAction = {
                        if (status.shizukuInstalled) onOpenExternal("moe.shizuku.privileged.api", "Shizuku")
                        else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.SHIZUKU_REPO_URL))) }
                    },
                )
            }
            item {
                ToolStatusCard(
                    title = "Dhizuku (Device Owner)",
                    ready = status.dhizukuInstalled,
                    detail = if (status.dhizukuInstalled) {
                        "Dhizuku package detected. Device-owner authorization is managed by Dhizuku."
                    } else {
                        "Not installed. Optional alternative for managed installs."
                    },
                    actionLabel = if (status.dhizukuInstalled) "Open Dhizuku" else "GitHub",
                    onAction = {
                        if (status.dhizukuInstalled) onOpenExternal("com.rosan.dhizuku", "Dhizuku")
                        else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.DHIZUKU_REPO_URL))) }
                    },
                )
            }
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Wireless ADB Pairing Guide", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "1. Enable Developer Options\n2. Turn on Wireless Debugging (Android 11+)\n3. Pair with a 6-digit code in Shizuku or desktop ADB\n4. Run: adb pair <ip>:<port>",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = onOpenDeveloperSettings) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Developer Options")
                        }
                    }
                }
            }
            item {
                ToolStatusCard(
                    title = "Root Environment",
                    ready = status.rootBinaryPresent,
                    detail = if (status.rootBinaryPresent) {
                        "su binary detected (Magisk: ${status.magiskInstalled}, KernelSU: ${status.kernelSuInstalled})."
                    } else {
                        "No root binary detected. Standard non-root Android APIs are active."
                    },
                    actionLabel = null,
                    onAction = {},
                )
            }
            item {
                Text("Guardian System Inspector (${installedApps.count { it.isSystemApp }} system packages)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Read-only safe inspection. ${BrandConfig.SHORT_NAME} never silently disables or removes system apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(installedApps.filter { it.isSystemApp }.take(12), key = { "sys_${it.packageName}" }) { app ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.appName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${app.packageName} • SDK ${app.targetSdk}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = { onOpenAppInfo(app.packageName) }) {
                            Text("Inspect")
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

@Composable
private fun ToolStatusCard(
    title: String,
    ready: Boolean,
    detail: String,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (ready) StatusSafe else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (actionLabel != null) {
                OutlinedButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}
