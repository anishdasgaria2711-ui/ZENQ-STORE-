package com.example.ui.motion

import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.example.domain.AnimationMode
import com.example.ui.theme.LocalAnimationMode

/**
 * Centralized motion tokens for ZENQ STORE.
 * Uses GPU-friendly springs and short durations targeting smooth 60 FPS interaction
 * while honoring AnimationMode and Android system reduced-motion settings.
 */
object ZenqMotionTokens {
    const val FastMs = 160
    const val StandardMs = 240
    const val EmphasizedMs = 340

    fun <T> pressSpring() = spring<T>(
        dampingRatio = 0.68f,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> spatialSpring() = spring<T>(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> popSpring() = spring<T>(
        dampingRatio = 0.45f,
        stiffness = Spring.StiffnessMedium,
    )

    fun <T> smoothTween(durationMs: Int = StandardMs) = tween<T>(
        durationMillis = durationMs,
        easing = FastOutSlowInEasing,
    )
}

/**
 * Subtle tactile GPU scale feedback on press. Never alters layout measurements.
 */
fun Modifier.zenqPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.968f,
): Modifier = composed {
    val mode = LocalAnimationMode.current
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && mode != AnimationMode.OFF) pressedScale else 1f,
        animationSpec = if (mode == AnimationMode.FULL) ZenqMotionTokens.pressSpring() else ZenqMotionTokens.smoothTween(100),
        label = "zenq_press_scale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lightweight GPU-only staggered entrance animation for visible above-the-fold cards.
 * Caps stagger index so long scrolling lists never accumulate animation delay.
 */
fun Modifier.zenqStaggerEntrance(
    index: Int,
    enabled: Boolean = true,
): Modifier = composed {
    val mode = LocalAnimationMode.current
    if (!enabled || mode != AnimationMode.FULL || index > 8) return@composed this
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
    }
    val delay = (index.coerceIn(0, 6)) * 28
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 260, delayMillis = delay, easing = FastOutSlowInEasing),
        label = "zenq_entrance_alpha",
    )
    val offsetY by animateFloatAsState(
        targetValue = if (visible) 0f else 18f,
        animationSpec = tween(durationMillis = 300, delayMillis = delay, easing = FastOutSlowInEasing),
        label = "zenq_entrance_y",
    )
    this.graphicsLayer {
        this.alpha = alpha
        this.translationY = offsetY
    }
}

/**
 * Smooth GPU-interpolated real download progress indicator.
 * Driven strictly by real downloaded bytes (never simulated).
 */
@Composable
fun ZenqAnimatedProgressBar(
    progress: Float,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
) {
    val mode = LocalAnimationMode.current
    val clamped = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = if (mode == AnimationMode.OFF) tween(0) else tween(220, easing = FastOutSlowInEasing),
        label = "zenq_dl_progress",
    )
    LinearProgressIndicator(
        progress = { animated },
        color = color,
        trackColor = trackColor,
        strokeCap = StrokeCap.Round,
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp)),
    )
}

/**
 * Animated favorite button with expressive spring pop on state change.
 */
@Composable
fun ZenqAnimatedFavoriteButton(
    isFavorite: Boolean,
    activeIcon: ImageVector,
    inactiveIcon: ImageVector,
    activeTint: Color,
    inactiveTint: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mode = LocalAnimationMode.current
    val targetScale = if (isFavorite) 1.0f else 0.96f
    val popScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (mode == AnimationMode.FULL) ZenqMotionTokens.popSpring() else ZenqMotionTokens.smoothTween(120),
        label = "zenq_fav_scale",
    )
    IconButton(
        onClick = onClick,
        modifier = modifier.graphicsLayer {
            scaleX = popScale
            scaleY = popScale
        },
    ) {
        AnimatedContent(
            targetState = isFavorite,
            transitionSpec = {
                if (mode == AnimationMode.OFF) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.6f, animationSpec = ZenqMotionTokens.popSpring())) togetherWith
                        (fadeOut(tween(100)) + scaleOut(targetScale = 0.7f))
                }
            },
            label = "zenq_fav_icon",
        ) { fav ->
            Icon(
                imageVector = if (fav) activeIcon else inactiveIcon,
                contentDescription = contentDescription,
                tint = if (fav) activeTint else inactiveTint,
            )
        }
    }
}

/**
 * Subtle decorative floating orbs rendered purely on Canvas with GPU transforms.
 * Automatically disabled in REDUCED and OFF animation modes.
 */
@Composable
fun ZenqFloatingOrbs(
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    val mode = LocalAnimationMode.current
    if (mode != AnimationMode.FULL) return
    val transition = rememberInfiniteTransition(label = "zenq_orbs")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "zenq_orb_drift",
    )
    Canvas(modifier = modifier) {
        val x1 = size.width * (0.76f + 0.08f * drift)
        val y1 = size.height * (0.28f + 0.14f * (1f - drift))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryColor.copy(alpha = 0.30f), Color.Transparent),
                center = Offset(x1, y1),
                radius = size.height * 0.95f,
            ),
            radius = size.height * 0.95f,
            center = Offset(x1, y1),
        )
        val x2 = size.width * (0.90f - 0.10f * drift)
        val y2 = size.height * (0.78f - 0.12f * drift)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondaryColor.copy(alpha = 0.22f), Color.Transparent),
                center = Offset(x2, y2),
                radius = size.height * 0.72f,
            ),
            radius = size.height * 0.72f,
            center = Offset(x2, y2),
        )
    }
}

/**
 * Offline, bundled Lottie wrapper with automatic static fallback and AnimationMode awareness.
 * Zero runtime network dependency.
 */
@Composable
fun ZenqLottieOrFallback(
    @RawRes rawRes: Int,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    loop: Boolean = true,
    allowInReduced: Boolean = false,
    fallback: @Composable () -> Unit,
) {
    val mode = LocalAnimationMode.current
    val shouldRenderLottie = when (mode) {
        AnimationMode.FULL -> true
        AnimationMode.REDUCED -> allowInReduced && !loop
        AnimationMode.OFF -> false
    }
    if (!shouldRenderLottie) {
        Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
            fallback()
        }
        return
    }

    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(rawRes))
    val progress by animateLottieCompositionAsState(
        composition = composition,
        isPlaying = true,
        iterations = if (loop) LottieConstants.IterateForever else 1,
        speed = 1f,
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (composition != null) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                modifier = Modifier.size(size),
            )
        } else {
            fallback()
        }
    }
}

/**
 * Connected route transition respecting the active AnimationMode.
 * Uses subtle horizontal slide + fade + gentle scale for push/pop clarity.
 */
fun zenqRouteTransition(mode: AnimationMode, isNavigatingBack: Boolean = false) = when (mode) {
    AnimationMode.OFF -> fadeIn(tween(0)) togetherWith fadeOut(tween(0))
    AnimationMode.REDUCED -> fadeIn(tween(150)) togetherWith fadeOut(tween(110))
    AnimationMode.FULL -> {
        val dir = if (isNavigatingBack) -1 else 1
        (
            fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { dir * (it / 8) } +
                scaleIn(initialScale = 0.97f, animationSpec = tween(260, easing = FastOutSlowInEasing))
            ) togetherWith (
            fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -dir * (it / 12) } +
                scaleOut(targetScale = 0.985f, animationSpec = tween(200, easing = FastOutSlowInEasing))
            )
    }
}
