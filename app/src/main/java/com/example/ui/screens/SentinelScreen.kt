package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.InstalledAppInfo
import com.example.domain.SecurityVerdict
import com.example.domain.SentinelScanReport
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.SubScreenTopBar
import com.example.ui.components.VerdictChip
import com.example.ui.motion.ZenqLottieOrFallback
import com.example.ui.theme.StatusSafe

@Composable
fun SentinelScreen(
    installedApps: List<InstalledAppInfo>,
    history: List<SentinelScanReport>,
    latestReport: SentinelScanReport?,
    isScanning: Boolean,
    virusTotalConfigured: Boolean,
    onBack: () -> Unit,
    onScanInstalled: (InstalledAppInfo) -> Unit,
    onScanPickedUri: (Uri, String) -> Unit,
    onDeleteReport: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    BackHandler { onBack() }
    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "selected.apk"
            onScanPickedUri(uri, name)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("sentinel_screen"),
    ) {
        SubScreenTopBar(
            title = "Sentinel Security",
            subtitle = if (virusTotalConfigured) "Local + VirusTotal v3 ready" else "Local static APK inspection",
            onBack = onBack,
            actions = {
                if (history.isNotEmpty()) {
                    IconButton(onClick = onClearHistory) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear scan history")
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.animateContentSize(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (isScanning) {
                                ZenqLottieOrFallback(
                                    rawRes = R.raw.lottie_scan_shield,
                                    size = 48.dp,
                                    loop = true,
                                    allowInReduced = false,
                                    fallback = {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                    },
                                )
                            } else {
                                Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (isScanning) "Inspecting APK signatures & hashes…" else "Real APK & Signature Inspector",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    "Calculates SHA-256/SHA-1 hashes, parses X.509 certificates, and scores sensitive Android permissions. Never fabricates malware alerts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        AnimatedVisibility(visible = isScanning) {
                            Text(
                                "Reading local APK bytes and X.509 certificate chain…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    apkPicker.launch(
                                        arrayOf(
                                            "application/vnd.android.package-archive",
                                            "application/octet-stream",
                                            "application/zip",
                                        )
                                    )
                                },
                                enabled = !isScanning,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sentinel_pick_apk"),
                            ) {
                                if (isScanning) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Inspect APK")
                            }
                            if (!virusTotalConfigured) {
                                OutlinedButton(onClick = onOpenSettings) {
                                    Text("VT Key")
                                }
                            }
                        }
                    }
                }
            }

            if (latestReport != null) {
                item {
                    Text("Latest Inspection", style = MaterialTheme.typography.titleMedium)
                }
                item {
                    ScanReportCard(report = latestReport, onDelete = { onDeleteReport(latestReport.id) }, expanded = true)
                }
            }

            item {
                Text("Quick Scan Installed Apps", style = MaterialTheme.typography.titleMedium)
            }
            val userApps = installedApps.filter { !it.isSystemApp }.take(8)
            items(userApps, key = { "scan_${it.packageName}" }) { app ->
                Card(
                    shape = RoundedCornerShape(16.dp),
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
                            val detailSummary = if (app.requestedPermissions.isNotEmpty()) {
                                "${app.requestedPermissions.size} permissions • v${app.versionName.ifBlank { "?" }}"
                            } else {
                                "${com.example.domain.VersionUtils.formatBytes(app.apkSizeBytes)} • v${app.versionName.ifBlank { "?" }}"
                            }
                            Text(
                                detailSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { onScanInstalled(app) },
                            enabled = !isScanning,
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Scan")
                        }
                    }
                }
            }

            item {
                Text("Scan History (${history.size})", style = MaterialTheme.typography.titleMedium)
            }
            if (history.isEmpty()) {
                item {
                    EmptyOrErrorState(
                        icon = Icons.Rounded.Shield,
                        title = "No scans recorded yet",
                        message = "Inspect an APK file or scan an installed app above to log SHA-256 hashes and permission findings.",
                    )
                }
            } else {
                items(history, key = { it.id }) { rep ->
                    ScanReportCard(report = rep, onDelete = { onDeleteReport(rep.id) }, expanded = false)
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

@Composable
private fun ScanReportCard(
    report: SentinelScanReport,
    onDelete: () -> Unit,
    expanded: Boolean,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (expanded && report.verdict == SecurityVerdict.CLEAN) {
                    ZenqLottieOrFallback(
                        rawRes = R.raw.lottie_success_check,
                        size = 32.dp,
                        loop = false,
                        allowInReduced = true,
                        fallback = {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Clean", tint = StatusSafe, modifier = Modifier.size(20.dp))
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(report.targetName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${report.packageName} • Score ${report.riskScore}/100",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                VerdictChip(report.verdict)
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete report", modifier = Modifier.size(18.dp))
                }
            }
            if (report.sha256.isNotBlank()) {
                Text("SHA-256: ${report.sha256.take(32)}…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (expanded && report.certSubject.isNotBlank()) {
                Text("Signer: ${report.certSubject}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            report.virusTotalSummary?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            if (expanded && report.findings.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                report.findings.forEach { f ->
                    Text("• ${f.title}: ${f.detail}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
