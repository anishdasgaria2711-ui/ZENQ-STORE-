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
import com.example.ui.components.CreatorBrandingCard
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
                    PolicyBullet("Community Hub Sync (Store A)", "Synchronises open-source app listings from Orion-Data and public code repositories (GitHub, GitLab, Codeberg, and custom Orbit repos) over HTTPS.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("App Marketplace Handoffs (Store B)", "APKMirror, APKPure, and Uptodown do not offer public direct-download APIs. Selecting them opens their official search page in your external browser — no scraping or fabricated results.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Atomic Downloads & Compatibility Checks", "Downloads stream to a staging .part file, verify archive integrity and SHA-256 checksums when provided, then check package ID, signing key, ABI, minSdk, and free storage before invoking Android's PackageInstaller.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Independent Self-Updates", "ZENQ STORE updates itself separately using release metadata and verified APKs signed with our production release key.")
                }
            }

            // 3. Information and Permissions
            item {
                ZenqFrostedCard(
                    tag = "privacy_card_3",
                    title = "Declared Android Permissions",
                    icon = Icons.Rounded.Lock,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                ) {
                    PolicyBullet("INTERNET & ACCESS_NETWORK_STATE", "Fetch catalogues, check updates, download APKs, detect Wi-Fi for Wi-Fi-only downloads, and run optional AI Discovery queries.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("REQUEST_INSTALL_PACKAGES", "Submit downloaded APKs and split bundles to Android's native PackageInstaller after your confirmation.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("UPDATE_PACKAGES_WITHOUT_USER_ACTION", "Allows Android 12+ to update packages already owned by ZENQ STORE when permitted by the OS.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("REQUEST_DELETE_PACKAGES", "Lets you launch the system uninstall dialog for apps directly from My Apps.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("QUERY_ALL_PACKAGES", "Reads installed apps, versions, and signing certificates locally on-device to detect updates, prevent signature conflicts, and inspect packages in Sentinel.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("POST_NOTIFICATIONS", "Optional Android 13+ permission for download progress and update-available alerts.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("FOREGROUND_SERVICE & FOREGROUND_SERVICE_DATA_SYNC", "Keeps active APK downloads reliable when you switch away from the app.")
                    Spacer(Modifier.height(8.dp))
                    PolicyBullet("Local Data Storage", "Favourites, Orbit repos, download provenance, scan history, search history, and preferences stay on your device in Room Database and DataStore.")
                }
            }

            // 4. Data Collection, SDKs & Network Endpoints
            item {
                ZenqFrostedCard(
                    tag = "privacy_card_4",
                    title = "SDKs, Network Endpoints & Data Practices",
                    icon = Icons.Rounded.Visibility,
                    iconTint = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = "Honest disclosure based on the project's actual Gradle dependencies and runtime code:\n\n" +
                            "• No Advertising or Behavioral Analytics: No ad networks, Firebase Analytics, Crashlytics, or tracking SDKs are bundled.\n" +
                            "• Firebase App Check: Initialized on app launch using Google reCAPTCHA attestation to protect the optional AI Discovery backend from abuse.\n" +
                            "• Optional AI Discovery Assistant (Firebase AI Logic / Gemini): Only used when you open the AI Assistant and send a prompt. Your message, conversation context, and a concise snapshot of loaded catalogue apps are sent to Google's Firebase AI / Gemini service to generate recommendations.\n" +
                            "• Public Forge & Catalogue Requests: HTTPS requests go to public endpoints such as api.github.com, raw.githubusercontent.com, gitlab.com, codeberg.org, and any custom Orbit URLs you add.\n" +
                            "• External Browser Handoffs: Opening APKMirror, APKPure, Uptodown, or developer websites leaves ZENQ STORE and is governed by those websites' privacy policies.\n" +
                            "• Optional VirusTotal Integration: Runs only when you supply your own VirusTotal v3 API key in Settings, transmitting file SHA-256 hashes only (never full APK uploads).",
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
                        text = "No account creation or login is required. You can clear HTTP caches, download files, download history, and recent searches from Settings, revoke permissions in Android Settings, or avoid using the optional AI Assistant entirely.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 6. FINAL CREATOR BRANDING CARD AT THE VERY BOTTOM (With Heartbeat Animation)
            item {
                CreatorBrandingCard()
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
