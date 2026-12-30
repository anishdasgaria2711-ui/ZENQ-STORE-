package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.branding.BrandConfig
import com.example.domain.ForgeType
import com.example.domain.InstallerMethod
import com.example.domain.PalettePreset
import com.example.domain.RateLimitInfo
import com.example.domain.ReleaseNoteEntry
import com.example.domain.ThemeMode
import com.example.domain.VersionUtils
import com.example.domain.ZenqSettings
import com.example.platform.PrivilegedEnvironmentStatus
import com.example.ui.components.SubScreenTopBar

@Composable
fun SettingsScreen(
    settings: ZenqSettings,
    envStatus: PrivilegedEnvironmentStatus,
    rateLimits: Map<ForgeType, RateLimitInfo>,
    httpCacheBytes: Long,
    downloadsBytes: Long,
    onBack: () -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onPalette: (PalettePreset) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onReducedMotion: (Boolean) -> Unit,
    onShowSourceBadges: (Boolean) -> Unit,
    onInstallerMethod: (InstallerMethod) -> Unit,
    onConcurrentDownloads: (Int) -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onAutoCheckUpdates: (Boolean) -> Unit,
    onPreferredAbi: (String) -> Unit,
    onVirusTotalKey: (String) -> Unit,
    onDeveloperMode: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onClearDownloads: () -> Unit,
) {
    BackHandler { onBack() }
    var showVtDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("settings_screen"),
    ) {
        SubScreenTopBar(title = "Settings", subtitle = "${BrandConfig.APP_NAME} preferences", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SettingsGroupCard("Appearance & Themes") {
                    Text("Theme Mode", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ThemeMode.entries) { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onThemeMode(mode) },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Color Palette", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PalettePreset.entries) { preset ->
                            FilterChip(
                                selected = settings.palettePreset == preset,
                                onClick = { onPalette(preset) },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsSwitchRow(
                            title = "Material You Dynamic Color",
                            subtitle = "Use wallpaper-derived accent colors",
                            checked = settings.dynamicColor,
                            onCheckedChange = onDynamicColor,
                        )
                    }
                    SettingsSwitchRow(
                        title = "Reduced Motion",
                        subtitle = "Minimize decorative UI transitions",
                        checked = settings.reducedMotion,
                        onCheckedChange = onReducedMotion,
                    )
                    SettingsSwitchRow(
                        title = "Show Source Badges",
                        subtitle = "Display GitHub / GitLab / Codeberg chips on cards",
                        checked = settings.showSourceBadges,
                        onCheckedChange = onShowSourceBadges,
                    )
                }
            }

            item {
                SettingsGroupCard("Downloads & Architecture") {
                    Text("Concurrent Downloads: ${settings.concurrentDownloads}", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = settings.concurrentDownloads.toFloat(),
                        onValueChange = { onConcurrentDownloads(it.toInt()) },
                        valueRange = 1f..4f,
                        steps = 2,
                    )
                    SettingsSwitchRow(
                        title = "Wi-Fi Only Downloads",
                        subtitle = "Pause queued APKs on metered mobile data",
                        checked = settings.wifiOnlyDownloads,
                        onCheckedChange = onWifiOnly,
                    )
                    SettingsSwitchRow(
                        title = "Auto-Check Updates",
                        subtitle = "Compare installed apps with latest releases",
                        checked = settings.autoCheckUpdates,
                        onCheckedChange = onAutoCheckUpdates,
                    )
                    Text("Preferred ABI Filter", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("auto", "arm64-v8a", "armeabi-v7a", "x86_64", "universal")) { abi ->
                            FilterChip(
                                selected = settings.preferredAbi == abi,
                                onClick = { onPreferredAbi(abi) },
                                label = { Text(abi) },
                            )
                        }
                    }
                }
            }

            item {
                SettingsGroupCard("Installation Backend") {
                    InstallerMethod.entries.forEach { method ->
                        val note = when (method) {
                            InstallerMethod.SHIZUKU -> if (envStatus.shizukuInstalled) "Shizuku installed" else "Shizuku not installed"
                            InstallerMethod.DHIZUKU -> if (envStatus.dhizukuInstalled) "Dhizuku installed" else "Dhizuku not installed"
                            else -> method.subtitle
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(method.label, style = MaterialTheme.typography.titleSmall)
                                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FilterChip(
                                selected = settings.installerMethod == method,
                                onClick = { onInstallerMethod(method) },
                                label = { Text(if (settings.installerMethod == method) "Active" else "Use") },
                            )
                        }
                    }
                }
            }

            item {
                SettingsGroupCard("Security (Sentinel)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("VirusTotal API Key (Optional)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (settings.virusTotalApiKey.isNotBlank()) "Configured locally on device (hidden)."
                                else "Not set. Sentinel runs local SHA-256 & permission checks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = { showVtDialog = true }) {
                            Text(if (settings.virusTotalApiKey.isNotBlank()) "Edit" else "Set")
                        }
                    }
                }
            }

            item {
                SettingsGroupCard("Storage & Cache") {
                    Text(
                        "HTTP Metadata & Image Cache: ${VersionUtils.formatBytes(httpCacheBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Downloaded APK Storage: ${VersionUtils.formatBytes(downloadsBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f)) {
                            Text("Clear Cache")
                        }
                        OutlinedButton(onClick = onClearDownloads, modifier = Modifier.weight(1f)) {
                            Text("Clear APKs")
                        }
                    }
                }
            }

            item {
                SettingsGroupCard("Developer & Rate Limits") {
                    SettingsSwitchRow(
                        title = "Developer Mode",
                        subtitle = "Show forge rate-limit telemetry & technical metadata",
                        checked = settings.developerMode,
                        onCheckedChange = onDeveloperMode,
                    )
                    if (rateLimits.isNotEmpty()) {
                        rateLimits.values.forEach { rl ->
                            Text(
                                "${rl.forge.label}: ${rl.remaining ?: "?"}/${rl.limit ?: "?"} requests remaining",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (settings.developerMode) {
                        Text(
                            "No forge rate-limit headers recorded yet. Open an app detail page to inspect.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(48.dp)) }
        }
    }

    if (showVtDialog) {
        var keyText by remember { mutableStateOf(settings.virusTotalApiKey) }
        AlertDialog(
            onDismissRequest = { showVtDialog = false },
            title = { Text("VirusTotal API Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Stored locally in app preferences on this device. Never hardcoded or sent anywhere except VirusTotal v3 API when you run a Sentinel scan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = keyText,
                        onValueChange = { keyText = it },
                        label = { Text("VT v3 API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = { onVirusTotalKey(keyText); showVtDialog = false }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (settings.virusTotalApiKey.isNotBlank()) {
                        TextButton(onClick = { onVirusTotalKey(""); showVtDialog = false }) { Text("Clear") }
                    }
                    TextButton(onClick = { showVtDialog = false }) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun AboutScreen(
    releaseNotes: List<ReleaseNoteEntry>,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SubScreenTopBar(title = "About & Attribution", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(BrandConfig.APP_NAME, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Version ${BrandConfig.VERSION_NAME} (${BrandConfig.VERSION_CODE}) • ${BrandConfig.APPLICATION_ID}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            BrandConfig.TAGLINE,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Upstream Attribution & Licenses", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "${BrandConfig.APP_NAME} is independently branded and powered by open public community catalogues. All third-party trademarks and projects remain the property of their respective authors:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AttributionLink("Orion Store Project", BrandConfig.UPSTREAM_REPO_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.UPSTREAM_REPO_URL))) }
                        }
                        AttributionLink("Orion-Data Public Catalogue", BrandConfig.UPSTREAM_DATA_REPO_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.UPSTREAM_DATA_REPO_URL))) }
                        }
                        AttributionLink("awesome-shizuku", BrandConfig.AWESOME_SHIZUKU_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.AWESOME_SHIZUKU_URL))) }
                        }
                        AttributionLink("Magisk Modules Alt Repo", BrandConfig.MAGISK_ALT_REPO_WEB_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.MAGISK_ALT_REPO_WEB_URL))) }
                        }
                    }
                }
            }

            if (releaseNotes.isNotEmpty()) {
                item {
                    Text("Upstream Data Release Notes", style = MaterialTheme.typography.titleMedium)
                }
                items(releaseNotes.take(5)) { entry ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${entry.title.ifBlank { entry.version }} ${entry.date}", style = MaterialTheme.typography.titleSmall)
                            Text(entry.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

@Composable
private fun AttributionLink(label: String, url: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onClick) { Text("Open") }
    }
}
