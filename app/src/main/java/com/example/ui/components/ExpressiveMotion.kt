package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.StatusSafe
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Wraps the App Details hero icon with:
 * - An expressive wavy circular progress ring while downloading.
 * - A small circular status badge overlapping the bottom-right when downloaded (ready to install) or installed.
 */
@Composable
fun ExpressiveAppIconHero(
    iconUrl: String,
    appName: String,
    category: String,
    repoUrl: String,
    githubRepo: String,
    gitlabRepo: String,
    codebergRepo: String,
    isDownloading: Boolean,
    downloadProgress: Float,
    isReadyToInstall: Boolean,
    isInstalled: Boolean,
    modifier: Modifier = Modifier,
    iconSize: Dp = 84.dp,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val surfaceBg = MaterialTheme.colorScheme.background
    val badgeBg = MaterialTheme.colorScheme.secondaryContainer
    val badgeContent = MaterialTheme.colorScheme.onSecondaryContainer

    val animatedProgress by animateFloatAsState(
        targetValue = downloadProgress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "expressive_ring_progress",
    )
    val infiniteTransition = rememberInfiniteTransition(label = "expressive_ring_wave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_phase",
    )

    val outerSize = if (isDownloading) iconSize + 18.dp else iconSize
    val renderedIconSize = if (isDownloading) iconSize - 10.dp else iconSize

    Box(
        modifier = modifier.size(outerSize),
        contentAlignment = Alignment.Center,
    ) {
        if (isDownloading) {
            Canvas(modifier = Modifier.size(outerSize)) {
                val strokePx = 3.5.dp.toPx()
                val baseRadius = (size.minDimension / 2f) - strokePx - 2.dp.toPx()
                val cx = size.width / 2f
                val cy = size.height / 2f
                val amplitude = 2.4.dp.toPx()
                val lobes = 12f
                val totalSweepDeg = if (animatedProgress > 0.01f) animatedProgress * 360f else 110f
                val startAngleDeg = if (animatedProgress > 0.01f) -90f else (wavePhase * 180f / PI.toFloat()) - 90f

                // Subtle wavy circular track behind active progress
                drawCircle(
                    color = trackColor.copy(alpha = 0.55f),
                    radius = baseRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = strokePx * 0.7f),
                )

                val path = Path()
                val steps = 96
                val sweepSteps = ((totalSweepDeg / 360f) * steps).toInt().coerceAtLeast(12)
                for (i in 0..sweepSteps) {
                    val t = i.toFloat() / steps.toFloat()
                    val angleRad = (startAngleDeg * PI / 180.0) + (t * 2.0 * PI)
                    val wave = sin((t * lobes * 2.0 * PI) - wavePhase).toFloat() * amplitude
                    val r = baseRadius + wave
                    val x = cx + cos(angleRad).toFloat() * r
                    val y = cy + sin(angleRad).toFloat() * r
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = activeColor,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        ZenqAppIcon(
            iconUrl = iconUrl,
            appName = appName,
            category = category,
            repoUrl = repoUrl,
            githubRepo = githubRepo,
            gitlabRepo = gitlabRepo,
            codebergRepo = codebergRepo,
            size = renderedIconSize,
            cornerRadius = if (isDownloading) 100.dp else 22.dp,
            modifier = if (isDownloading) Modifier.clip(CircleShape) else Modifier,
        )

        if (!isDownloading && (isReadyToInstall || isInstalled)) {
            val isCheck = isInstalled && !isReadyToInstall
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(surfaceBg)
                    .padding(2.5.dp)
                    .clip(CircleShape)
                    .background(if (isCheck) badgeBg else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isCheck) Icons.Rounded.Check else Icons.Rounded.InstallMobile,
                    contentDescription = if (isCheck) "Installed" else "Ready to install",
                    tint = if (isCheck) badgeContent else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * Material 3 Expressive wavy linear progress track used inside the downloading bottom pill.
 */
@Composable
fun ExpressiveWavyLinearProgress(
    progress: Float,
    indeterminate: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 200),
        label = "wavy_linear_progress",
    )
    val infiniteTransition = rememberInfiniteTransition(label = "wavy_linear_phase")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "linear_wave_phase",
    )

    Canvas(modifier = modifier.height(14.dp)) {
        val midY = size.height / 2f
        val strokePx = 3.2.dp.toPx()
        val amplitude = 3.2.dp.toPx()
        val wavelength = 24.dp.toPx()
        val activeEndX = if (indeterminate) {
            size.width * 0.45f
        } else {
            (size.width * animatedProgress).coerceIn(0f, size.width)
        }
        val activeStartX = if (indeterminate) {
            ((sin(phase) * 0.5f + 0.5f) * (size.width * 0.55f))
        } else 0f
        val effectiveEndX = if (indeterminate) (activeStartX + activeEndX).coerceAtMost(size.width) else activeEndX

        // Active wavy segment
        if (effectiveEndX > activeStartX + 2f) {
            val path = Path()
            val stepPx = 2f
            var x = activeStartX
            var first = true
            while (x <= effectiveEndX) {
                val angle = ((x / wavelength) * 2f * PI.toFloat()) - phase
                val y = midY + sin(angle) * amplitude
                if (first) {
                    path.moveTo(x, y)
                    first = false
                } else {
                    path.lineTo(x, y)
                }
                x += stepPx
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }

        // Remaining flat track
        val trackStart = (effectiveEndX + 8.dp.toPx()).coerceAtMost(size.width)
        if (trackStart < size.width - 6.dp.toPx()) {
            drawLine(
                color = trackColor,
                start = Offset(trackStart, midY),
                end = Offset(size.width - 4.dp.toPx(), midY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }

        // Subtle terminal dot
        drawCircle(
            color = color,
            radius = 2.dp.toPx(),
            center = Offset(size.width - 2.dp.toPx(), midY),
        )
    }
}

/**
 * Small rotating scalloped/cookie Material 3 Expressive badge indicator
 * shown in the disabled "Installing..." pill and floating status snackbar pills.
 */
@Composable
fun ExpressiveScallopBadge(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    containerColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
    contentColor: Color = MaterialTheme.colorScheme.surface,
    rotateContinuously: Boolean = false,
    showInfoIcon: Boolean = false,
) {
    val rotationDeg = if (rotateContinuously) {
        val transition = rememberInfiniteTransition(label = "scallop_spin")
        val deg by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "scallop_deg",
        )
        deg
    } else 0f

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val outerR = this.size.minDimension / 2f
            val innerR = outerR * 0.80f
            val lobes = 10
            val path = Path()
            val steps = 80
            for (i in 0..steps) {
                val t = i.toFloat() / steps.toFloat()
                val angle = (t * 2f * PI).toFloat()
                val r = innerR + (outerR - innerR) * (0.5f + 0.5f * cos(lobes * angle))
                val x = cx + cos(angle) * r
                val y = cy + sin(angle) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            rotate(degrees = rotationDeg, pivot = Offset(cx, cy)) {
                drawPath(path = path, color = containerColor)
            }
        }
        if (showInfoIcon) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}

/**
 * Floating expressive snackbar pill matching the recording's
 * "Installed. APK deleted" / "<App> uninstalled" bottom toast pills.
 */
@Composable
fun ExpressiveSnackbarPill(
    snackbarData: SnackbarData,
    modifier: Modifier = Modifier,
) {
    val msg = snackbarData.visuals.message
    val isPositive = msg.contains("Installed", ignoreCase = true) ||
        msg.contains("deleted", ignoreCase = true) ||
        msg.contains("Saved", ignoreCase = true)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("expressive_snackbar_pill"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveScallopBadge(
                size = 24.dp,
                containerColor = if (isPositive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                contentColor = if (isPositive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary,
                showInfoIcon = true,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = msg,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { snackbarData.dismiss() },
                modifier = Modifier.testTag("expressive_snackbar_dismiss"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss notification",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
