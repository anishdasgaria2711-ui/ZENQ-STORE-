package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.branding.BrandConfig
import com.example.domain.AnimationMode
import com.example.domain.OrbitSource
import com.example.domain.VersionUtils
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.ForgeBadge
import com.example.ui.motion.ZenqFloatingOrbs
import com.example.ui.theme.LocalAnimationMode
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSafe

@Composable
fun OrbitScreen(
    sources: List<OrbitSource>,
    isCheckingAll: Boolean,
    onAddSource: (url: String, name: String) -> Unit,
    onCheckSource: (OrbitSource) -> Unit,
    onCheckAll: () -> Unit,
    onDownloadAsset: (OrbitSource) -> Unit,
    onRemoveSource: (String) -> Unit,
    onImportObtainiumJson: (String) -> Unit,
    onBuildExportJson: () -> String,
    onShowMessage: (String) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("orbit_screen"),
        contentPadding = PaddingValues(bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Orbit", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Follow apps directly from any Git forge or APK URL",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val animMode = LocalAnimationMode.current
                val spinAngle = if (isCheckingAll && animMode != AnimationMode.OFF) {
                    val inf = rememberInfiniteTransition(label = "orbit_spin")
                    val angle by inf.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing)),
                        label = "orbit_angle",
                    )
                    angle
                } else 0f
                IconButton(
                    onClick = onCheckAll,
                    enabled = !isCheckingAll && sources.isNotEmpty(),
                    modifier = Modifier.testTag("orbit_check_all"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = if (isCheckingAll) "Checking updates" else "Check all updates",
                        tint = if (isCheckingAll) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.graphicsLayer { rotationZ = spinAngle },
                    )
                }
            }
        }

        // Orbit Artwork Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .aspectRatio(16f / 6.8f)
                    .clip(RoundedCornerShape(24.dp)),
            ) {
                val preview = if (LocalInspectionMode.current) painterResource(BrandConfig.OrbitBannerDrawableRes) else null
                AsyncImage(
                    model = BrandConfig.OrbitBannerDrawableRes,
                    contentDescription = "Orbit source tracker banner",
                    placeholder = preview,
                    error = preview,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0x440D0E14), Color(0xCC0D0E14))))
                )
                ZenqFloatingOrbs(
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.fillMaxSize(),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                ) {
                    Text("${sources.size} Tracked Sources", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(
                        "GitHub • GitLab • Codeberg • Direct APK • Obtainium JSON",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD0D5EE),
                    )
                }
            }
        }

        // Action Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("orbit_add_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Source")
                }
                OutlinedButton(
                    onClick = { showImportDialog = true },
                    modifier = Modifier.testTag("orbit_import_button"),
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Import")
                }
                OutlinedButton(
                    onClick = {
                        val json = onBuildExportJson()
                        clipboard.setText(AnnotatedString(json))
                        onShowMessage("Copied Obtainium-compatible JSON (${sources.size} apps)")
                    },
                    enabled = sources.isNotEmpty(),
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (sources.isEmpty()) {
            item {
                EmptyOrErrorState(
                    icon = Icons.Rounded.Hub,
                    title = "No Orbit sources yet",
                    message = "Add any GitHub, GitLab, or Codeberg repo URL — or import an Obtainium JSON list — to track releases locally.",
                    actionLabel = "Add First Source",
                    onAction = { showAddDialog = true },
                )
            }
        } else {
            items(sources, key = { it.id }) { src ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .animateContentSize(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    ),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(src.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    src.repoSlug.ifBlank { src.url },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            ForgeBadge(src.forgeType)
                        }
                        Spacer(Modifier.height(8.dp))
                        if (src.latestVersion.isNotBlank()) {
                            Text(
                                text = "Latest release: v${src.latestVersion}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusSafe,
                            )
                        }
                        if (!src.checkError.isNullOrBlank()) {
                            Text(
                                text = src.checkError,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusDanger,
                            )
                        }
                        if (src.releaseNotes.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = src.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (src.latestAssetUrl.isNotBlank()) {
                                Button(onClick = { onDownloadAsset(src) }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download")
                                }
                            } else {
                                OutlinedButton(onClick = { onCheckSource(src) }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Check Release")
                                }
                            }
                            IconButton(onClick = { onCheckSource(src) }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh source")
                            }
                            IconButton(onClick = { onRemoveSource(src.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove source", tint = StatusDanger)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var urlInput by remember { mutableStateOf("") }
        var nameInput by remember { mutableStateOf("") }
        val detected = remember(urlInput) {
            if (urlInput.isNotBlank()) VersionUtils.detectSourceFromUrl(urlInput) else null
        }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Orbit Source") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Repository or Direct APK URL") },
                        placeholder = { Text("https://github.com/owner/repo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (detected != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Detected:", style = MaterialTheme.typography.bodySmall)
                            ForgeBadge(detected.forgeType)
                        }
                    }
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Display Name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddSource(urlInput, nameInput)
                        showAddDialog = false
                    },
                    enabled = urlInput.isNotBlank(),
                ) { Text("Follow") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showImportDialog) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Obtainium JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste an Obtainium JSON export to add tracked repositories into Orbit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it },
                        placeholder = { Text("""{"apps":[{"url":"https://github.com/..."}]}""") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportObtainiumJson(jsonInput)
                        showImportDialog = false
                    },
                    enabled = jsonInput.isNotBlank(),
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            },
        )
    }
}
