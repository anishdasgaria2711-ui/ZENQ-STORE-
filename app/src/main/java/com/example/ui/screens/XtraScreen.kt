package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.branding.BrandConfig
import com.example.domain.UserProgress
import com.example.domain.ZenqRoute
import com.example.ui.components.CreatorBrandingCard
import com.example.ui.motion.zenqPressScale
import com.example.ui.motion.zenqStaggerEntrance
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

@Composable
fun XtraScreen(
    progress: UserProgress,
    scanCount: Int,
    bundleCount: Int,
    updatesCount: Int = 0,
    onNavigate: (ZenqRoute) -> Unit,
    onSelectTab: (com.example.domain.AppTab) -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("xtra_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Text("Xtra", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Security, ecosystems, AI discovery & ${BrandConfig.SHORT_NAME} tools",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
        }

        // Compact Pilot Profile Banner
        item {
            val profileInteraction = remember { MutableInteractionSource() }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .zenqStaggerEntrance(0)
                    .zenqPressScale(profileInteraction)
                    .clickable(
                        interactionSource = profileInteraction,
                        indication = androidx.compose.material3.ripple(),
                    ) { onNavigate(ZenqRoute.Profile) }
                    .testTag("xtra_profile_card"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.size(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(progress.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Level ${progress.level} • ${progress.tier} Tier • ${progress.xp} XP (local)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                }
            }
        }

        item { SectionLabel("Security & Intelligence") }
        item {
            XtraTile(
                icon = Icons.Rounded.SystemUpdate,
                title = "Updates Centre",
                subtitle = if (updatesCount > 0) {
                    "$updatesCount update${if (updatesCount == 1) "" else "s"} ready for installed apps"
                } else {
                    "Check installed apps against live GitHub, GitLab & Codeberg releases"
                },
                accent = if (updatesCount > 0) StatusWarn else StatusInfo,
                tag = "xtra_updates",
                onClick = { onNavigate(ZenqRoute.Updates) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Shield,
                title = "Sentinel Security",
                subtitle = "APK hashing, signatures, permissions & VT lookup ($scanCount scans)",
                accent = StatusSafe,
                tag = "xtra_sentinel",
                onClick = { onNavigate(ZenqRoute.Sentinel) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.AutoAwesome,
                title = "AI Discovery Assistant",
                subtitle = "Streaming Gemini chat grounded in the live store catalogue",
                accent = MaterialTheme.colorScheme.primary,
                tag = "xtra_ai",
                onClick = { onNavigate(ZenqRoute.AiAssistant) },
            )
        }

        item { SectionLabel("Ecosystems & Power Tools") }
        item {
            XtraTile(
                icon = Icons.Rounded.VerifiedUser,
                title = "Source Transparency & Repositories",
                subtitle = "Live source status, capabilities, toggles & per-source sync",
                accent = StatusSafe,
                tag = "xtra_source_transparency",
                onClick = { onNavigate(ZenqRoute.SourceTransparency) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Storefront,
                title = "Genuine Apps",
                subtitle = "Official F-Droid, IzzyOnDroid, Guardian Project & Developer APKs",
                accent = StatusSafe,
                tag = "xtra_genuine",
                onClick = { onSelectTab(com.example.domain.AppTab.GENUINE) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Extension,
                title = "Modded Apps",
                subtitle = "Verified ReVanced, Morphe & explicitly patched builds",
                accent = MaterialTheme.colorScheme.tertiary,
                tag = "xtra_modded",
                onClick = { onSelectTab(com.example.domain.AppTab.MODDED) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Storefront,
                title = "Orbit Repositories",
                subtitle = "Add & track custom GitHub, GitLab & Codeberg sources",
                accent = StatusInfo,
                tag = "xtra_orbit",
                onClick = { onSelectTab(com.example.domain.AppTab.ORBIT) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Terminal,
                title = "Shizuku Apps",
                subtitle = "Live community awesome-shizuku repository catalogue",
                accent = StatusInfo,
                tag = "xtra_shizuku",
                onClick = { onNavigate(ZenqRoute.ShizukuCatalog) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Extension,
                title = "Magisk Modules",
                subtitle = "Browse Magisk Alt Repo (root info only, never auto-flashes)",
                accent = StatusWarn,
                tag = "xtra_magisk",
                onClick = { onNavigate(ZenqRoute.MagiskModules) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Build,
                title = "Advanced Android Tools",
                subtitle = "Shizuku, Dhizuku, Wireless ADB & Guardian inspector",
                accent = MaterialTheme.colorScheme.secondary,
                tag = "xtra_tools",
                onClick = { onNavigate(ZenqRoute.AdvancedTools) },
            )
        }

        item { SectionLabel("Community & Fun") }
        item {
            XtraTile(
                icon = Icons.Rounded.Inventory2,
                title = "Custom App Bundles",
                subtitle = "Group apps into local collections ($bundleCount bundles)",
                accent = MaterialTheme.colorScheme.tertiary,
                tag = "xtra_bundles",
                onClick = { onNavigate(ZenqRoute.Bundles) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.SportsEsports,
                title = "Dino Run",
                subtitle = "Endless runner mini-game • Best score: ${progress.dinoHighScore}",
                accent = StatusSafe,
                tag = "xtra_dino",
                onClick = { onNavigate(ZenqRoute.DinoRun) },
            )
        }

        item { SectionLabel("App") }
        item {
            XtraTile(
                icon = Icons.Rounded.Settings,
                title = "Settings",
                subtitle = "Themes, palettes, downloads, installer, VirusTotal & cache",
                accent = MaterialTheme.colorScheme.onSurfaceVariant,
                tag = "xtra_settings",
                onClick = { onNavigate(ZenqRoute.Settings) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Shield,
                title = "Privacy Policy & Data",
                subtitle = "Transparency, permissions, data practices & creator branding",
                accent = MaterialTheme.colorScheme.primary,
                tag = "xtra_privacy",
                onClick = { onNavigate(ZenqRoute.Privacy) },
            )
        }
        item {
            XtraTile(
                icon = Icons.Rounded.Info,
                title = "About & Attribution",
                subtitle = "${BrandConfig.APP_NAME} v${BrandConfig.VERSION_NAME} • Upstream licenses & sources",
                accent = MaterialTheme.colorScheme.onSurfaceVariant,
                tag = "xtra_about",
                onClick = { onNavigate(ZenqRoute.About) },
            )
        }
        item {
            Spacer(Modifier.height(4.dp))
        }
        item {
            CreatorBrandingCard()
        }
        item { Spacer(Modifier.height(116.dp)) }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
    )
}

@Composable
private fun XtraTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .zenqPressScale(interactionSource)
            .testTag(tag)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(13.dp),
                color = accent.copy(alpha = 0.16f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
