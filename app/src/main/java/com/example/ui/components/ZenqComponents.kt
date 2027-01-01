package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import com.example.branding.BrandConfig
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.domain.SortOption
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.R
import com.example.domain.AnimationMode
import com.example.domain.CardActionStatus
import com.example.domain.DependencyRegistry
import com.example.domain.ForgeType
import com.example.domain.SecurityVerdict
import com.example.domain.StoreApp
import com.example.ui.icons.LocalNetworkRetryEpoch
import com.example.ui.icons.ZenqIconEngine
import com.example.ui.motion.ZenqLottieOrFallback
import com.example.ui.motion.zenqPressScale
import com.example.ui.motion.zenqStaggerEntrance
import com.example.ui.theme.LocalAnimationMode
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn

/**
 * Centralized, reusable application logo component used across every ZENQ STORE screen.
 *
 * Features:
 *  - Supports SVG, PNG, JPEG, WebP, GIF, and inline `data:image/...;base64,...` URIs
 *  - Uses ContentScale.Fit with adaptive padding so wide SVGs & transparent PNGs are never clipped
 *  - Ordered upstream fallback chain (normalized URL → raw URL → GitHub raw mirrors → APKMirror src → org avatar)
 *  - Category-styled monogram fallback if all upstream sources fail
 *  - Automatic retry when network connectivity returns (never caches failures as successes)
 *  - Remembered ImageRequest with explicit pixel size & shared cache key across screens
 */
@Composable
fun ZenqAppIcon(
    iconUrl: String,
    appName: String,
    modifier: Modifier = Modifier,
    category: String = "",
    repoUrl: String = "",
    githubRepo: String = "",
    gitlabRepo: String = "",
    codebergRepo: String = "",
    size: Dp = 52.dp,
    cornerRadius: Dp = 14.dp,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val mode = LocalAnimationMode.current
    val retryEpoch = LocalNetworkRetryEpoch.current

    val sizePx = remember(size, density) { with(density) { size.roundToPx().coerceAtLeast(32) } }
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val initials = remember(appName) { ZenqIconEngine.computeInitials(appName) }
    val palette = remember(category) { ZenqIconEngine.categoryPalette(category) }

    val candidates = remember(iconUrl, repoUrl, githubRepo, gitlabRepo, codebergRepo) {
        ZenqIconEngine.buildCandidateChain(
            primaryIconUrl = iconUrl,
            repoUrl = repoUrl,
            githubRepo = githubRepo,
            gitlabRepo = gitlabRepo,
            codebergRepo = codebergRepo,
        )
    }

    var attemptIndex by remember(candidates) { mutableIntStateOf(0) }
    var imageLoaded by remember(candidates) { mutableStateOf(false) }
    var allFailed by remember(candidates) { mutableStateOf(candidates.isEmpty()) }

    // Automatically retry icons in a failed state when internet connectivity is restored
    LaunchedEffect(retryEpoch) {
        if (retryEpoch > 0 && allFailed && candidates.isNotEmpty()) {
            attemptIndex = 0
            imageLoaded = false
            allFailed = false
        }
    }

    val currentUrl = candidates.getOrNull(attemptIndex)
    val isSvg = remember(currentUrl) { currentUrl != null && ZenqIconEngine.isSvgLike(currentUrl) }
    val innerPadding = remember(size, isSvg, imageLoaded) {
        if (isSvg) (size * 0.11f).coerceIn(3.dp, 8.dp) else (size * 0.04f).coerceIn(1.dp, 3.dp)
    }
    val dataBytes = remember(currentUrl) {
        if (currentUrl != null && ZenqIconEngine.isDataImageUri(currentUrl)) {
            ZenqIconEngine.decodeDataUri(currentUrl)
        } else null
    }

    val containerBrush = if (imageLoaded) {
        Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
            )
        )
    } else {
        Brush.linearGradient(listOf(palette.top, palette.bottom))
    }

    val fontSize = remember(size) {
        when {
            size >= 70.dp -> 24f
            size >= 50.dp -> 17f
            size >= 40.dp -> 14f
            else -> 12f
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerBrush)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(
                    alpha = if (imageLoaded) 0.32f else 0.45f
                ),
                shape = shape,
            )
            .semantics { contentDescription = "$appName icon" },
        contentAlignment = Alignment.Center,
    ) {
        // Always show crisp category-styled initials underneath until the real upstream logo finishes decoding
        if (!imageLoaded) {
            Text(
                text = initials,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = androidx.compose.ui.unit.TextUnit(fontSize, androidx.compose.ui.unit.TextUnitType.Sp),
                ),
                color = palette.content,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }

        if (currentUrl != null && !allFailed) {
            val modelData: Any? = if (ZenqIconEngine.isDataImageUri(currentUrl)) dataBytes else currentUrl
            if (modelData != null) {
                val cacheKey = remember(currentUrl) { currentUrl.take(240) }
                val request = remember(modelData, cacheKey, sizePx, mode, context) {
                    ImageRequest.Builder(context)
                        .data(modelData)
                        .size(sizePx, sizePx)
                        .memoryCacheKey("${cacheKey}_${sizePx}")
                        .diskCacheKey(cacheKey)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(
                            if (modelData is ByteArray) CachePolicy.DISABLED else CachePolicy.ENABLED
                        )
                        .crossfade(if (mode == AnimationMode.FULL) 160 else 0)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = contentScale,
                    onState = { state ->
                        when (state) {
                            is AsyncImagePainter.State.Success -> {
                                imageLoaded = true
                                ZenqIconEngine.recordSuccess(currentUrl)
                            }
                            is AsyncImagePainter.State.Error -> {
                                imageLoaded = false
                                ZenqIconEngine.recordFailure(currentUrl)
                                if (attemptIndex < candidates.lastIndex) {
                                    attemptIndex++
                                } else {
                                    allFailed = true
                                }
                            }
                            else -> Unit
                        }
                    },
                    modifier = Modifier
                        .size(size)
                        .padding(innerPadding)
                        .clip(RoundedCornerShape((cornerRadius - 2.dp).coerceAtLeast(4.dp))),
                )
            }
        }
    }
}

/** Backwards-compatible delegate forwarding all callers to the centralized [ZenqAppIcon]. */
@Composable
fun AppIconImage(
    iconUrl: String,
    appName: String,
    size: Dp = 52.dp,
    cornerRadius: Dp = 14.dp,
    category: String = "",
    repoUrl: String = "",
    githubRepo: String = "",
    gitlabRepo: String = "",
    codebergRepo: String = "",
) {
    ZenqAppIcon(
        iconUrl = iconUrl,
        appName = appName,
        category = category,
        repoUrl = repoUrl,
        githubRepo = githubRepo,
        gitlabRepo = gitlabRepo,
        codebergRepo = codebergRepo,
        size = size,
        cornerRadius = cornerRadius,
    )
}

@Composable
fun ForgeBadge(forge: ForgeType, modifier: Modifier = Modifier) {
    val (bg, fg) = when (forge) {
        ForgeType.GITHUB -> Color(0xFF23283B) to Color(0xFFC7D2FE)
        ForgeType.GITLAB -> Color(0xFF3A2018) to Color(0xFFFDBA74)
        ForgeType.CODEBERG -> Color(0xFF103142) to Color(0xFF67E8F9)
        ForgeType.DIRECT -> Color(0xFF163529) to Color(0xFF6EE7B7)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = forge.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            maxLines = 1,
        )
    }
}

@Composable
fun VerdictChip(verdict: SecurityVerdict, modifier: Modifier = Modifier) {
    val color = when (verdict) {
        SecurityVerdict.CLEAN -> StatusSafe
        SecurityVerdict.INFO -> StatusInfo
        SecurityVerdict.WARNING -> StatusWarn
        SecurityVerdict.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(10.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = verdict.label,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun CardActionButton(
    appId: String,
    status: CardActionStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (label, icon, container, content) = when (status) {
        is CardActionStatus.DownloadLatest -> Quad(
            if (compact) "Download" else "Download Latest",
            Icons.Rounded.Download,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        is CardActionStatus.OpenApp -> Quad(
            "Open",
            Icons.AutoMirrored.Rounded.OpenInNew,
            StatusSafe.copy(alpha = 0.16f),
            StatusSafe,
        )
        is CardActionStatus.UpdateAvailable -> Quad(
            "Update",
            Icons.Rounded.SystemUpdate,
            StatusWarn.copy(alpha = 0.2f),
            StatusWarn,
        )
        is CardActionStatus.Resolving -> Quad(
            if (compact) "Wait…" else "Resolving…",
            null,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.primary,
        )
        is CardActionStatus.Downloading -> {
            val pct = when {
                status.task.status == com.example.domain.DownloadStatus.QUEUED -> "Wait"
                status.task.totalBytes > 0L -> "${(status.task.progress * 100).toInt()}%"
                status.task.downloadedBytes > 0L -> com.example.domain.VersionUtils.formatBytes(status.task.downloadedBytes)
                else -> "…"
            }
            Quad(
                pct,
                null,
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        is CardActionStatus.InstallReady -> Quad(
            "Install",
            Icons.Rounded.InstallMobile,
            StatusSafe.copy(alpha = 0.22f),
            StatusSafe,
        )
        is CardActionStatus.Failed -> Quad(
            "Retry",
            Icons.Rounded.Refresh,
            StatusDanger.copy(alpha = 0.16f),
            StatusDanger,
        )
    }

    Surface(
        onClick = onClick,
        enabled = status !is CardActionStatus.Resolving,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(12.dp),
        color = container,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .zenqPressScale(interactionSource, pressedScale = 0.94f)
            .testTag("card_action_$appId"),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 11.dp else 13.dp,
                vertical = 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when (status) {
                is CardActionStatus.Resolving -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = content,
                    )
                }
                is CardActionStatus.Downloading -> {
                    if (status.task.totalBytes > 0L) {
                        CircularProgressIndicator(
                            progress = { status.task.progress },
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = content,
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = content,
                        )
                    }
                }
                else -> if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = content,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = content,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun AppListCard(
    app: StoreApp,
    isInstalled: Boolean,
    showSourceBadge: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    installedVersion: String? = null,
    entranceIndex: Int = 99,
    actionStatus: CardActionStatus? = null,
    onActionClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .zenqStaggerEntrance(entranceIndex)
            .zenqPressScale(interactionSource)
            .testTag("app_card_${app.id}")
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ZenqAppIcon(
                iconUrl = app.iconUrl,
                appName = app.name,
                category = app.category,
                repoUrl = app.repoUrl,
                githubRepo = app.githubRepo,
                gitlabRepo = app.gitlabRepo,
                codebergRepo = app.codebergRepo,
                size = 54.dp,
                cornerRadius = 15.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    AnimatedContent(
                        targetState = isInstalled to installedVersion,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                        label = "installed_badge",
                    ) { (inst, ver) ->
                        if (inst) {
                            Surface(
                                color = StatusSafe.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Installed",
                                        tint = StatusSafe,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = if (!ver.isNullOrBlank()) "v$ver" else "Installed",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusSafe,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${app.author} • ${app.category}" +
                        if (app.packageName.isNotBlank()) " • ${app.packageName.substringAfterLast('.')}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = app.description.ifBlank { "Open-source Android application" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val gmsRule = remember(app.id, app.packageName, app.requiresMicroG) {
                    DependencyRegistry.findDependenciesFor(app).firstOrNull {
                        it.id == DependencyRegistry.MORPHE_MICROG_RULE.id ||
                            it.id == DependencyRegistry.REVANCED_GMSCORE_RULE.id
                    }
                }
                val starCount = app.stars?.takeIf { it > 0 }
                val dlCount = app.downloadCount?.takeIf { it > 0L }
                if (showSourceBadge || app.isShizuku || gmsRule != null || starCount != null || dlCount != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showSourceBadge) ForgeBadge(app.primaryForge)
                        if (starCount != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = StatusWarn,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = com.example.data.orion.OrionCatalogProcessor.formatCompactCount(starCount.toLong()),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        if (dlCount != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "${com.example.data.orion.OrionCatalogProcessor.formatCompactCount(dlCount)} dl",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                        if (app.isShizuku) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "Shizuku",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                        if (gmsRule != null) {
                            Surface(
                                color = StatusWarn.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = if (gmsRule.id == DependencyRegistry.MORPHE_MICROG_RULE.id) "MicroG-RE" else "GmsCore",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusWarn,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (actionStatus != null && onActionClick != null) {
                Spacer(Modifier.width(8.dp))
                CardActionButton(
                    appId = app.id,
                    status = actionStatus,
                    onClick = onActionClick,
                    compact = true,
                )
            }
        }
    }
}

@Composable
fun AppGridCard(
    app: StoreApp,
    isInstalled: Boolean,
    showSourceBadge: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    installedVersion: String? = null,
    entranceIndex: Int = 99,
    actionStatus: CardActionStatus? = null,
    onActionClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .zenqStaggerEntrance(entranceIndex)
            .zenqPressScale(interactionSource)
            .testTag("app_grid_card_${app.id}")
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                ZenqAppIcon(
                    iconUrl = app.iconUrl,
                    appName = app.name,
                    category = app.category,
                    repoUrl = app.repoUrl,
                    githubRepo = app.githubRepo,
                    gitlabRepo = app.gitlabRepo,
                    codebergRepo = app.codebergRepo,
                    size = 48.dp,
                    cornerRadius = 14.dp,
                )
                if (isInstalled) {
                    Surface(
                        color = StatusSafe.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = if (!installedVersion.isNullOrBlank()) "v$installedVersion" else "Installed",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusSafe,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = app.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${app.author} • ${app.category}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = app.description.ifBlank { "Open-source app" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (showSourceBadge || (app.stars ?: 0) > 0) {
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showSourceBadge) ForgeBadge(app.primaryForge)
                    app.stars?.takeIf { it > 0 }?.let { s ->
                        Text(
                            text = "★ ${com.example.data.orion.OrionCatalogProcessor.formatCompactCount(s.toLong())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (actionStatus != null && onActionClick != null) {
                Spacer(Modifier.height(10.dp))
                CardActionButton(
                    appId = app.id,
                    status = actionStatus,
                    onClick = onActionClick,
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun SubScreenTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("back_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

@Composable
fun SkeletonAppCard(modifier: Modifier = Modifier) {
    val mode = LocalAnimationMode.current
    val alpha = if (mode == AnimationMode.FULL) {
        val transition = rememberInfiniteTransition(label = "skeleton")
        val animated by transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.58f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
            label = "skeleton_alpha",
        )
        animated
    } else 0.35f
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha)
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(15.dp)).background(baseColor))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth(0.55f).height(16.dp).clip(RoundedCornerShape(6.dp)).background(baseColor))
                Box(Modifier.fillMaxWidth(0.35f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(baseColor))
                Box(Modifier.fillMaxWidth(0.92f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(baseColor))
            }
        }
    }
}

@Composable
fun EmptyOrErrorState(
    icon: ImageVector = Icons.Rounded.Apps,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    isError: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ZenqLottieOrFallback(
            rawRes = R.raw.lottie_empty_radar,
            size = 104.dp,
            loop = true,
            allowInReduced = false,
            fallback = {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            if (isError) StatusDanger.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Rounded.CloudOff else icon,
                        contentDescription = null,
                        tint = if (isError) StatusDanger else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp),
                    )
                }
            },
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onAction,
                modifier = Modifier.testTag("empty_state_action"),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            val actionInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = onAction,
                interactionSource = actionInteraction,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.zenqPressScale(actionInteraction, pressedScale = 0.94f),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
fun ZenqSortAndFilterDialog(
    currentSort: SortOption,
    currentCategory: String,
    categories: List<String>,
    currentForge: ForgeType?,
    onSelectSort: (SortOption) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectForge: (ForgeType?) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sort & Filter", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onReset) {
                    Text("Reset All")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Sort By", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SortOption.entries, key = { "dialog_sort_${it.name}" }) { opt ->
                        androidx.compose.material3.FilterChip(
                            selected = currentSort == opt,
                            onClick = { onSelectSort(opt) },
                            label = { Text(opt.label) },
                        )
                    }
                }

                Text("Category", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories, key = { "dialog_cat_$it" }) { cat ->
                        androidx.compose.material3.FilterChip(
                            selected = currentCategory == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat) },
                        )
                    }
                }

                Text("Source Forge", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                val forges = listOf<ForgeType?>(null, ForgeType.GITHUB, ForgeType.GITLAB, ForgeType.CODEBERG)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(forges, key = { "dialog_forge_${it?.name ?: "ALL"}" }) { forge ->
                        androidx.compose.material3.FilterChip(
                            selected = currentForge == forge,
                            onClick = { onSelectForge(forge) },
                            label = { Text(forge?.label ?: "All Forges") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Apply")
            }
        },
    )
}

/**
 * Premium creator branding and self-promotion card featuring
 * the Indian tricolour accent, pulsing animated heart (respecting reduced motion),
 * and subtle frosted-glass styling.
 */
@Composable
fun CreatorBrandingCard(
    modifier: Modifier = Modifier,
    prefixText: String = "Made with",
    suffixText: String = "in India",
) {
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
        modifier = modifier
            .fillMaxWidth()
            .testTag("creator_branding_card"),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        border = androidx.compose.foundation.BorderStroke(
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
                    text = prefixText,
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
                if (suffixText.isNotBlank()) {
                    Text(
                        text = suffixText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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

/**
 * Liquid Glass container modifier with frosted translucent vertical gradient fill
 * and specular top-to-bottom highlight rim that adapts seamlessly to Light, Dark, Dusk & OLED themes.
 */
@Composable
fun Modifier.zenqLiquidGlass(
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(22.dp),
    tint: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    accentRim: Color = MaterialTheme.colorScheme.primary,
    alphaTop: Float = 0.82f,
    alphaBottom: Float = 0.62f,
    borderWidth: Dp = 1.dp,
): Modifier {
    val isLight = (0.299f * MaterialTheme.colorScheme.background.red +
        0.587f * MaterialTheme.colorScheme.background.green +
        0.114f * MaterialTheme.colorScheme.background.blue) > 0.5f
    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            tint.copy(alpha = if (isLight) 0.90f else alphaTop),
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (isLight) 0.78f else alphaBottom),
        )
    )
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isLight) 0.72f else 0.22f),
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
            accentRim.copy(alpha = 0.22f),
        )
    )
    return this
        .clip(shape)
        .background(fillBrush, shape)
        .border(borderWidth, rimBrush, shape)
}

/**
 * Compact circular Liquid Glass icon button with guaranteed 48.dp touch target.
 */
@Composable
fun ZenqGlassCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    visualSize: Dp = 40.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    containerTint: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(visualSize)
            .zenqPressScale(interactionSource, pressedScale = 0.90f)
            .zenqLiquidGlass(shape = CircleShape, tint = containerTint)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(bounded = true),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}

/**
 * Compact section header with optional circular Liquid Glass arrow action button matching modern store feeds.
 */
@Composable
fun ZenqGlassSectionHeader(
    title: String,
    subtitle: String? = null,
    onActionClick: (() -> Unit)? = null,
    actionContentDescription: String = "See all $title",
    actionIcon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onActionClick != null && actionIcon != null) {
            ZenqGlassCircleButton(
                onClick = onActionClick,
                contentDescription = actionContentDescription,
                icon = actionIcon,
                visualSize = 36.dp,
            )
        }
    }
}

/**
 * Compact vertical app icon tile used inside horizontal "New & Updated" and "Top in <Category>" strips.
 */
@Composable
fun ZenqAppSquareTile(
    app: StoreApp,
    isInstalled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tileWidth: Dp = 84.dp,
    iconSize: Dp = 68.dp,
    showCategory: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .width(tileWidth)
            .clip(RoundedCornerShape(18.dp))
            .zenqPressScale(interactionSource, pressedScale = 0.94f)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            )
            .padding(2.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Box {
            ZenqAppIcon(
                iconUrl = app.iconUrl,
                appName = app.name,
                category = app.category,
                repoUrl = app.repoUrl,
                githubRepo = app.githubRepo,
                gitlabRepo = app.gitlabRepo,
                codebergRepo = app.codebergRepo,
                size = iconSize,
                cornerRadius = 18.dp,
            )
            if (isInstalled) {
                Surface(
                    shape = CircleShape,
                    color = StatusSafe,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(18.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Installed",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = app.name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showCategory) {
            Text(
                text = app.category.ifBlank { app.author },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Sleek compact Liquid Glass filter pill (48.dp touch-safe) for single-row filter toolbars.
 */
@Composable
fun ZenqGlassFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)
    val bgTint = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
    }
    val fg = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = shape,
        color = bgTint,
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .zenqPressScale(interactionSource, pressedScale = 0.95f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}


