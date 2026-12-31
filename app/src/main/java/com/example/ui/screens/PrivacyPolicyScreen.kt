package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.branding.BrandConfig
import com.example.domain.AnimationMode
import com.example.ui.theme.LocalAnimationMode
import com.example.ui.components.SubScreenTopBar

@Composable
fun PrivacyPolicyScreen(
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("privacy_policy_screen"),
    ) {
        SubScreenTopBar(
            title = "Privacy Policy & Data",
            subtitle = "Transparency, permissions & practices",
            onBack = onBack,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Privacy at ZENQ STORE
            item {
                ZenqFrostedCard(
                    tag = "privacy_card_1",
                    title = "Privacy at ZENQ STORE",
                    icon = Icons.Rounded.Shield,
                    iconTint = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = "ZENQ STORE is built with uncompromising commitment to user privacy and open-source transparency. We believe your device, your personal data, and your app discovery history belong exclusively to you. ZENQ STORE operates without ad trackers, telemetry probes, or behavioral profiling.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 2. How ZENQ STORE Works
            item {
                ZenqFrostedCard(
                    tag = "privacy_card_2",
                    title = "How ZENQ STORE Works",
                    icon = Icons.Rounded.Verified,
                    iconTint = MaterialTheme.colorScheme.secondary,
                ) {
                    PolicyBullet("Catalogue Sync", "Synchronises open-source app listings directly from curated Orion-Data and upstream code repositories (GitHub, GitLab, Codeberg) over secure HTTPS.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Direct Releases", "Fetches APK downloads straight from upstream release tags with exact architecture (ABI) matching and SHA-256 cryptographic verification.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Android Native Installer", "Uses official Android PackageInstaller APIs with Sentinel local APK inspection before presenting secure installation prompts.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Self-Updates", "ZENQ STORE updates itself securely by downloading verified release APKs signed with our permanent production release key.")
                }
            }

            // 3. Information and Permissions
            item {
                ZenqFrostedCard(
                    tag = "privacy_card_3",
                    title = "Information & Permissions",
                    icon = Icons.Rounded.Lock,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                ) {
                    PolicyBullet("Internet Access (android.permission.INTERNET)", "Required solely to fetch catalogue metadata, check updates, and download APK files from upstream repositories.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Install Packages (android.permission.REQUEST_INSTALL_PACKAGES)", "Enables seamless in-app app installations and updates without requiring manual file manager navigation.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Notifications (android.permission.POST_NOTIFICATIONS)", "Optional permission on Android 13+ to notify you of background update checks and download progress.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Local Storage Only", "All favourites, download history, search history, and settings are stored locally on your device via Room Database and DataStore.")
                }
            }

            // 4. Data Collection and Tracking
            item {
                ZenqFrostedCard(
                    tag = "privacy_card_4",
                    title = "Data Collection & Tracking",
                    icon = Icons.Rounded.Visibility,
                    iconTint = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = "We have inspected the complete codebase, Manifest declarations, network clients, and dependencies:\n\n• Zero Analytics / Crash Reporting: No third-party SDKs (such as Firebase Analytics, Crashlytics, or Meta/Google advertising SDKs) are bundled or initialized.\n• GitHub / Git Forges: Network requests are directed strictly to public API endpoints (api.github.com, gitlab.com, codeberg.org) to retrieve release assets.\n• VirusTotal Integration: Optional VirusTotal v3 lookups are performed only if you explicitly provide your own API key in Settings, transmitting exclusively cryptographic file hashes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 5. User Privacy & Control
            item {
                ZenqFrostedCard(
                    tag = "privacy_card_5",
                    title = "User Privacy & Control",
                    icon = Icons.Rounded.Security,
                    iconTint = MaterialTheme.colorScheme.secondary,
                ) {
                    Text(
                        text = "You retain absolute control over your data. You can clear download history, purge HTTP caches, remove search history, or uninstall the app at any time through Android system settings. No account creation or login is required to use ZENQ STORE.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 6. FINAL CREATOR BRANDING CARD AT THE VERY BOTTOM (With Heartbeat Animation)
            item {
                AnimatedCreatorBrandingCard()
            }

            item {
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}

@Composable
private fun ZenqFrostedCard(
    tag: String,
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(38.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = iconTint.copy(alpha = 0.16f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            content()
        }
    }
}

@Composable
private fun PolicyBullet(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "• $title",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AnimatedCreatorBrandingCard() {
    val animMode = LocalAnimationMode.current
    val infiniteTransition = rememberInfiniteTransition(label = "creator_heart")
    val heartScale by if (animMode == AnimationMode.OFF) {
        remember { mutableStateOf(1f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(
                animation = tween(850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "heart_scale_anim",
        )
    }

    val previewLogo = if (LocalInspectionMode.current) {
        painterResource(BrandConfig.LogoDrawableRes)
    } else null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("creator_branding_card"),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        border = BorderStroke(
            width = 1.5.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Indian Tricolour Accent Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0xFFFF9933)))
                Box(modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0xFFFFFFFF)))
                Box(modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0xFF138808)))
            }

            Spacer(Modifier.height(4.dp))

            AsyncImage(
                model = BrandConfig.LogoDrawableRes,
                contentDescription = "${BrandConfig.APP_NAME} Logo",
                placeholder = previewLogo,
                error = previewLogo,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp)),
                contentScale = ContentScale.Crop,
            )

            Text(
                text = BrandConfig.APP_NAME,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Made with",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = "Love",
                    tint = Color(0xFFEF4444),
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer(
                            scaleX = heartScale,
                            scaleY = heartScale,
                        ),
                )
                Text(
                    text = "in India",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = "by Anish Das",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )

            Text(
                text = "${BrandConfig.APP_NAME} v${BrandConfig.VERSION_NAME} • Open Source",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            )
        }
    }
}
