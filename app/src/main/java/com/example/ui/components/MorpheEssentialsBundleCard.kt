package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.InstalledAppInfo
import com.example.domain.StoreApp
import com.example.ui.theme.StatusSafe

/**
 * Default Morphe Essentials lineup matching the reference app recording.
 */
object MorpheEssentialsDefaults {
    data class Slot(
        val displayTitle: String,
        val fallbackCategory: String,
        val isAutoAddedCompanion: Boolean = false,
        val matchTerms: List<String>,
        val packageHints: List<String> = emptyList(),
    )

    val DEFAULT_SLOTS: List<Slot> = listOf(
        Slot(
            displayTitle = "YouTube Morphe",
            fallbackCategory = "Media",
            matchTerms = listOf("youtube morphe", "morphe youtube"),
            packageHints = listOf("app.morphe.android.youtube", "app.rvx.android.youtube"),
        ),
        Slot(
            displayTitle = "YT Music Morphe",
            fallbackCategory = "Music",
            matchTerms = listOf("yt music morphe", "youtube music morphe", "morphe music"),
            packageHints = listOf("app.morphe.android.apps.youtube.music"),
        ),
        Slot(
            displayTitle = "Photos Morphe",
            fallbackCategory = "Media",
            matchTerms = listOf("photos morphe", "google photos morphe"),
            packageHints = listOf("app.morphe.android.apps.photos"),
        ),
        Slot(
            displayTitle = "Reddit Morphe",
            fallbackCategory = "Social",
            matchTerms = listOf("reddit morphe", "morphe reddit"),
            packageHints = listOf("app.morphe.reddit", "com.reddit.frontpage"),
        ),
        Slot(
            displayTitle = "TikTok Morphe",
            fallbackCategory = "Social",
            matchTerms = listOf("tiktok morphe", "tik tok morphe"),
            packageHints = listOf("app.morphe.tiktok", "com.zhiliaoapp.musically"),
        ),
        Slot(
            displayTitle = "Instagram Morphe",
            fallbackCategory = "Social",
            matchTerms = listOf("instagram morphe", "insta morphe"),
            packageHints = listOf("app.morphe.instagram", "com.instagram.android"),
        ),
        Slot(
            displayTitle = "X Piko",
            fallbackCategory = "Social",
            matchTerms = listOf("x piko", "twitter piko", "piko"),
            packageHints = listOf("com.twitter.android"),
        ),
        Slot(
            displayTitle = "Morphe MicroG",
            fallbackCategory = "Utility",
            isAutoAddedCompanion = true,
            matchTerms = listOf("morphe microg", "microg-re", "microg re", "gmscore"),
            packageHints = listOf("app.morphe.android.gms", "app.revanced.android.gms"),
        ),
    )

    data class ResolvedEntry(
        val id: String,
        val displayTitle: String,
        val category: String,
        val app: StoreApp?,
        val isAutoAddedCompanion: Boolean = false,
        val isCustomAdded: Boolean = false,
        val isInstalled: Boolean = false,
    )

    fun resolveEntries(
        allApps: List<StoreApp>,
        installedByPackage: Map<String, InstalledAppInfo>,
        customAddedIds: List<String>,
        removedSlotTitles: Set<String> = emptySet(),
    ): List<ResolvedEntry> {
        val byId = allApps.associateBy { it.id }
        val usedIds = mutableSetOf<String>()

        val baseEntries = DEFAULT_SLOTS
            .filterNot { it.displayTitle in removedSlotTitles }
            .map { slot ->
                val matched = findBestMatch(slot, allApps, usedIds)
                if (matched != null) usedIds.add(matched.id)
                val installed = isAppOrHintInstalled(matched, slot.packageHints, installedByPackage)
                ResolvedEntry(
                    id = matched?.id ?: "slot_${slot.displayTitle.lowercase().replace(" ", "_")}",
                    displayTitle = matched?.name ?: slot.displayTitle,
                    category = matched?.category?.ifBlank { slot.fallbackCategory } ?: slot.fallbackCategory,
                    app = matched,
                    isAutoAddedCompanion = slot.isAutoAddedCompanion,
                    isCustomAdded = false,
                    isInstalled = installed,
                )
            }

        val extras = customAddedIds.mapNotNull { id ->
            val app = byId[id] ?: return@mapNotNull null
            if (id in usedIds) return@mapNotNull null
            usedIds.add(id)
            val installed = app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName)
            ResolvedEntry(
                id = app.id,
                displayTitle = app.name,
                category = app.category.ifBlank { "Utility" },
                app = app,
                isAutoAddedCompanion = false,
                isCustomAdded = true,
                isInstalled = installed,
            )
        }

        return baseEntries + extras
    }

    private fun findBestMatch(
        slot: Slot,
        allApps: List<StoreApp>,
        alreadyUsed: Set<String>,
    ): StoreApp? {
        val candidates = allApps.filter { it.id !in alreadyUsed }
        // 1. Exact package hint match (prefer Morphe / patched builds)
        for (pkg in slot.packageHints) {
            val exact = candidates.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
            if (exact != null) return exact
        }
        // 2. Exact lowercased title match
        for (term in slot.matchTerms) {
            val exact = candidates.firstOrNull { it.name.trim().equals(term, ignoreCase = true) }
            if (exact != null) return exact
        }
        // 3. Contains match preferring Morphe/Piko/MicroG tokens
        for (term in slot.matchTerms) {
            val partial = candidates.firstOrNull { app ->
                val haystack = "${app.name} ${app.id} ${app.author} ${app.tags.joinToString(" ")}".lowercase()
                term in haystack &&
                    (!slot.displayTitle.contains("morphe", true) || "morphe" in haystack || "microg" in haystack || "piko" in haystack)
            }
            if (partial != null) return partial
        }
        // 4. Broad fallback strictly for MicroG/Piko keywords
        return candidates.firstOrNull { app ->
            val lower = app.name.lowercase()
            slot.matchTerms.any { term -> lower.contains(term) }
        }
    }

    private fun isAppOrHintInstalled(
        app: StoreApp?,
        packageHints: List<String>,
        installedByPackage: Map<String, InstalledAppInfo>,
    ): Boolean {
        if (app != null && app.packageName.isNotBlank() && installedByPackage.containsKey(app.packageName)) {
            return true
        }
        return packageHints.any { installedByPackage.containsKey(it) }
    }
}

/**
 * Interactive "RECOMMENDED BUNDLE — Morphe Essentials" card modeled after the original app recording:
 * flame emblem, "RECOMMENDED BUNDLE" overline, title, count + "Hot" badge, description,
 * full-width Download pill button, "+ Add app" & "Reset" buttons, and app list with
 * Installed / Added badges and right chevron.
 */
@Composable
fun MorpheEssentialsBundleCard(
    entries: List<MorpheEssentialsDefaults.ResolvedEntry>,
    allApps: List<StoreApp>,
    onDownloadBundle: (List<StoreApp>) -> Unit,
    onOpenApp: (StoreApp) -> Unit,
    onAddCustomApp: (String) -> Unit,
    onRemoveCustomApp: (String) -> Unit,
    onResetBundle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val pendingDownloadApps = remember(entries) {
        entries.mapNotNull { entry -> entry.app?.takeIf { !entry.isInstalled } }
    }
    val allAvailableCount = entries.size
    val resolvedDownloadable = remember(entries) { entries.mapNotNull { it.app } }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("morphe_essentials_bundle_card"),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header row: Pastel emblem + overline + title + count/Hot
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = "Morphe Essentials",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "RECOMMENDED BUNDLE",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        text = "Morphe Essentials",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$allAvailableCount app${if (allAvailableCount == 1) "" else "s"} • Hot",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            // Subtitle description
            Text(
                text = "Essential media and social apps, morphed for power.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Primary full-width Download button
            Button(
                onClick = {
                    val targets = if (pendingDownloadApps.isNotEmpty()) pendingDownloadApps else resolvedDownloadable
                    onDownloadBundle(targets)
                },
                enabled = resolvedDownloadable.isNotEmpty(),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("morphe_bundle_download_button"),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        resolvedDownloadable.isEmpty() -> "Syncing Bundle…"
                        pendingDownloadApps.isEmpty() -> "All Installed"
                        else -> "Download (${pendingDownloadApps.size})"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // Secondary row: + Add app | Reset
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = { showAddDialog = true },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("morphe_bundle_add_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add app", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onResetBundle,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("morphe_bundle_reset_button"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset", maxLines = 1)
                }
            }

            // Bundle app rows container
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    entries.forEachIndexed { index, entry ->
                        MorpheBundleAppRow(
                            entry = entry,
                            onClick = { entry.app?.let(onOpenApp) },
                            onRemove = if (entry.isCustomAdded && entry.app != null) {
                                { onRemoveCustomApp(entry.app.id) }
                            } else null,
                        )
                        if (index < entries.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        val existingIds = remember(entries) { entries.mapNotNull { it.app?.id }.toSet() }
        AddAppToBundleDialog(
            availableApps = remember(allApps, existingIds) {
                allApps.filterNot { it.id in existingIds }
            },
            onDismiss = { showAddDialog = false },
            onSelect = { app ->
                onAddCustomApp(app.id)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun MorpheBundleAppRow(
    entry: MorpheEssentialsDefaults.ResolvedEntry,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val clickableEnabled = entry.app != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(enabled = clickableEnabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("morphe_bundle_row_${entry.displayTitle.lowercase().replace(" ", "_")}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ZenqAppIcon(
            iconUrl = entry.app?.iconUrl.orEmpty(),
            appName = entry.displayTitle,
            category = entry.category,
            repoUrl = entry.app?.repoUrl.orEmpty(),
            githubRepo = entry.app?.githubRepo.orEmpty(),
            gitlabRepo = entry.app?.gitlabRepo.orEmpty(),
            codebergRepo = entry.app?.codebergRepo.orEmpty(),
            size = 44.dp,
            cornerRadius = 12.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = entry.displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = entry.category,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                if (entry.isInstalled) {
                    Surface(
                        color = StatusSafe.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "Installed",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusSafe,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (entry.isAutoAddedCompanion || entry.isCustomAdded) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "Added",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove ${entry.displayTitle} from bundle",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = if (clickableEnabled) "Open ${entry.displayTitle}" else null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (clickableEnabled) 0.8f else 0.35f),
            )
        }
    }
}

@Composable
private fun AddAppToBundleDialog(
    availableApps: List<StoreApp>,
    onDismiss: () -> Unit,
    onSelect: (StoreApp) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(availableApps, query) {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) availableApps else availableApps.filter {
            it.name.lowercase().contains(q) ||
                it.packageName.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
        list.take(40)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add App to Morphe Essentials") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search apps…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bundle_add_search_input"),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(filtered, key = { it.id }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelect(app) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ZenqAppIcon(
                                iconUrl = app.iconUrl,
                                appName = app.name,
                                category = app.category,
                                repoUrl = app.repoUrl,
                                githubRepo = app.githubRepo,
                                gitlabRepo = app.gitlabRepo,
                                codebergRepo = app.codebergRepo,
                                size = 36.dp,
                                cornerRadius = 10.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = app.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.Rounded.Add, contentDescription = "Add", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                text = "No matching apps found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}
