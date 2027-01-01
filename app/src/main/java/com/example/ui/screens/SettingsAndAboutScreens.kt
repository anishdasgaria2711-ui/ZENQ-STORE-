package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import coil.compose.AsyncImage
import com.example.ui.theme.LocalAnimationMode
import com.example.ui.theme.orionPaletteFor
import com.example.branding.BrandConfig
import com.example.domain.AnimationMode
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
    onAnimationMode: (AnimationMode) -> Unit = {},
    onReducedMotion: (Boolean) -> Unit,
    onShowSourceBadges: (Boolean) -> Unit,
    onInstallerMethod: (InstallerMethod) -> Unit,
    onConcurrentDownloads: (Int) -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onAutoCheckUpdates: (Boolean) -> Unit,
    onUpdateCheckIntervalHours: (Int) -> Unit = {},
    onAutoInstallUpdates: (Boolean) -> Unit = {},
    onPreferredAbi: (String) -> Unit,
    onVirusTotalKey: (String) -> Unit,
    onDeveloperMode: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onClearDownloads: () -> Unit,
    storeUpdateStatus: com.example.data.selfupdate.StoreUpdateCheckStatus = com.example.data.selfupdate.StoreUpdateCheckStatus.Idle,
    onCheckStoreUpdate: () -> Unit = {},
    onOpenStoreUpdates: () -> Unit = {},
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
                    Text("Color Palette (${PalettePreset.entries.size} Orion themes)", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PalettePreset.entries) { preset ->
                            val swatch = remember(preset) { orionPaletteFor(preset).dark.primary }
                            FilterChip(
                                selected = settings.palettePreset == preset,
                                onClick = { onPalette(preset) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                    )
                                },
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
                    val effectiveMode = LocalAnimationMode.current
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Animations & Motion", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AnimationMode.entries, key = { "amode_${it.name}" }) { mode ->
                                FilterChip(
                                    selected = settings.animationMode == mode,
                                    onClick = {
                                        onAnimationMode(mode)
                                        onReducedMotion(mode != AnimationMode.FULL)
                                    },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("animation_mode_${mode.name.lowercase()}"),
                                )
                            }
                        }
                        Text(
                            text = if (effectiveMode != settings.animationMode) {
                                "${settings.animationMode.subtitle} • System accessibility reduced motion active (${effectiveMode.label})."
                            } else {
                                settings.animationMode.subtitle
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                    if (settings.autoCheckUpdates) {
                        Text(
                            "Background Check Interval: Every ${settings.updateCheckIntervalHours}h",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(1, 3, 6, 12, 24)) { hrs ->
                                FilterChip(
                                    selected = settings.updateCheckIntervalHours == hrs,
                                    onClick = { onUpdateCheckIntervalHours(hrs) },
                                    label = { Text("${hrs}h") },
                                    modifier = Modifier.testTag("update_interval_${hrs}h"),
                                )
                            }
                        }
                    }
                    SettingsSwitchRow(
                        title = "Auto-Fetch & Install Updates",
                        subtitle = "Automatically download and prompt install for new GitHub releases",
                        checked = settings.autoInstallUpdates,
                        onCheckedChange = onAutoInstallUpdates,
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ZENQ STORE Updates", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = when (storeUpdateStatus) {
                                    is com.example.data.selfupdate.StoreUpdateCheckStatus.Checking -> "Checking for updates…"
                                    is com.example.data.selfupdate.StoreUpdateCheckStatus.UpToDate -> "You are using the latest version."
                                    is com.example.data.selfupdate.StoreUpdateCheckStatus.UpdateAvailable -> "A new update is available (v${storeUpdateStatus.release.displayVersion})."
                                    is com.example.data.selfupdate.StoreUpdateCheckStatus.Error -> storeUpdateStatus.message
                                    is com.example.data.selfupdate.StoreUpdateCheckStatus.Idle -> "Installed: v${BrandConfig.VERSION_NAME} (${BrandConfig.VERSION_CODE})"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        val isRateLimitedNow = storeUpdateStatus is com.example.data.selfupdate.StoreUpdateCheckStatus.Error &&
                            storeUpdateStatus.isRateLimited &&
                            storeUpdateStatus.retryAtMs > System.currentTimeMillis()
                        OutlinedButton(
                            onClick = {
                                if (storeUpdateStatus is com.example.data.selfupdate.StoreUpdateCheckStatus.UpdateAvailable) {
                                    onOpenStoreUpdates()
                                } else {
                                    onCheckStoreUpdate()
                                }
                            },
                            enabled = storeUpdateStatus !is com.example.data.selfupdate.StoreUpdateCheckStatus.Checking && !isRateLimitedNow,
                            modifier = Modifier.testTag("settings_check_store_update"),
                        ) {
                            Text(
                                when {
                                    storeUpdateStatus is com.example.data.selfupdate.StoreUpdateCheckStatus.UpdateAvailable -> "View"
                                    isRateLimitedNow -> "Cooldown"
                                    else -> "Check"
                                }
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

            // About ZENQ STORE & Creator Branding at the very bottom of Settings
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize()
                        .testTag("about_zenq_store_card"),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Subtle India tricolour accent bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth(0.4f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Box(modifier = Modifier.weight(1f).background(Color(0xFFFF9933)))
                            Box(modifier = Modifier.weight(1f).background(Color(0xFFFFFFFF)))
                            Box(modifier = Modifier.weight(1f).background(Color(0xFF138808)))
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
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
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = BrandConfig.APP_NAME,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "v${BrandConfig.VERSION_NAME} (${BrandConfig.VERSION_CODE}) • ${BrandConfig.APPLICATION_ID}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        )

                        // Creator Branding
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "Made with",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium,
                                )
                                val effectiveAnimMode = LocalAnimationMode.current
                                if (effectiveAnimMode == AnimationMode.FULL) {
                                    val infiniteTransition = rememberInfiniteTransition(label = "heart_pulse")
                                    val scale by infiniteTransition.animateFloat(
                                        initialValue = 1f,
                                        targetValue = 1.28f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(700, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                                        ),
                                        label = "heart_scale",
                                    )
                                    Text(
                                        text = "❤️",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.graphicsLayer(scaleX = scale, scaleY = scale),
                                    )
                                } else {
                                    Text(text = "❤️", style = MaterialTheme.typography.bodyMedium)
                                }
                                Text(
                                    text = "in India",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Text(
                                text = "by Anish Das",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        var expanded by remember { mutableStateOf(false) }
                        OutlinedButton(
                            onClick = { expanded = !expanded },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(if (expanded) "Hide Privacy & Architecture Details" else "View Privacy & Architecture Details")
                        }

                        if (expanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainer,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Privacy & Data Transparency",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "ZENQ STORE keeps favourites, Orbit repos, download history, and preferences locally in Room and DataStore with no ad or analytics trackers. Firebase App Check runs on launch to protect the optional AI Discovery Assistant, which sends prompts and loaded catalogue metadata to Firebase AI only when you use it. Marketplace links open official external websites in your browser.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Open Source & Distribution",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Distributed exclusively through GitHub Releases under GPL-3.0. Built with Kotlin and Jetpack Compose.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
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
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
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
    storeUpdateStatus: com.example.data.selfupdate.StoreUpdateCheckStatus = com.example.data.selfupdate.StoreUpdateCheckStatus.Idle,
    onCheckStoreUpdate: () -> Unit = {},
    onOpenStoreUpdates: () -> Unit = {},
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
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = when (storeUpdateStatus) {
                                is com.example.data.selfupdate.StoreUpdateCheckStatus.Checking -> "Checking GitHub Releases for updates…"
                                is com.example.data.selfupdate.StoreUpdateCheckStatus.UpToDate -> "You are using the latest version."
                                is com.example.data.selfupdate.StoreUpdateCheckStatus.UpdateAvailable -> "A new update is available: v${storeUpdateStatus.release.displayVersion}."
                                is com.example.data.selfupdate.StoreUpdateCheckStatus.Error -> storeUpdateStatus.message
                                is com.example.data.selfupdate.StoreUpdateCheckStatus.Idle -> "Check release metadata for the latest ZENQ STORE APK."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        val isAboutRateLimited = storeUpdateStatus is com.example.data.selfupdate.StoreUpdateCheckStatus.Error &&
                            storeUpdateStatus.isRateLimited &&
                            storeUpdateStatus.retryAtMs > System.currentTimeMillis()
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onCheckStoreUpdate,
                                enabled = storeUpdateStatus !is com.example.data.selfupdate.StoreUpdateCheckStatus.Checking && !isAboutRateLimited,
                                modifier = Modifier.testTag("about_check_store_update"),
                            ) {
                                Text(
                                    when {
                                        storeUpdateStatus is com.example.data.selfupdate.StoreUpdateCheckStatus.Checking -> "Checking…"
                                        isAboutRateLimited -> "Retry Later"
                                        else -> "Check for Updates"
                                    }
                                )
                            }
                            if (storeUpdateStatus is com.example.data.selfupdate.StoreUpdateCheckStatus.UpdateAvailable) {
                                OutlinedButton(onClick = onOpenStoreUpdates) {
                                    Text("Download v${storeUpdateStatus.release.displayVersion}")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Your Privacy Matters", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "ZENQ STORE bundles no advertising or behavioral analytics SDKs. Favourites, search history, and settings stay local. Firebase App Check initializes at launch to protect the optional AI Discovery Assistant (which contacts Firebase AI only when you send a prompt). Catalogue sync, updates, and APK downloads use public forge endpoints; external marketplaces open directly in your browser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        Text("License & Upstream Attribution", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "${BrandConfig.APP_NAME} is derived from ${BrandConfig.UPSTREAM_PROJECT_NAME} and is distributed under the ${BrandConfig.LICENSE_NAME}. Original copyright notices, GPL-3.0 obligations, and third-party trademarks remain with their respective authors.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AttributionLink("ZENQ STORE on GitHub", BrandConfig.ZENQ_REPO_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.ZENQ_REPO_URL))) }
                        }
                        AttributionLink("Download Latest ZENQ APK", BrandConfig.ZENQ_LATEST_APK_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.ZENQ_LATEST_APK_URL))) }
                        }
                        AttributionLink("GNU GPL-3.0 License", BrandConfig.UPSTREAM_LICENSE_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.UPSTREAM_LICENSE_URL))) }
                        }
                        AttributionLink("Orion Store Project (Upstream)", BrandConfig.UPSTREAM_REPO_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.UPSTREAM_REPO_URL))) }
                        }
                        AttributionLink("Orion-Data Public Catalogue", BrandConfig.UPSTREAM_DATA_REPO_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.UPSTREAM_DATA_REPO_URL))) }
                        }
                        AttributionLink("microG / GmsCore Documentation", BrandConfig.MICROG_INFO_URL) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BrandConfig.MICROG_INFO_URL))) }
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
            item {
                com.example.ui.components.CreatorBrandingCard(
                    prefixText = "Made with love",
                    suffixText = "",
                )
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
