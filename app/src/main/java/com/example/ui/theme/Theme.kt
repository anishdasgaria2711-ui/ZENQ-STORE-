package com.example.ui.theme

import android.app.Activity
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.domain.AnimationMode
import com.example.domain.PalettePreset
import com.example.domain.ThemeMode

val ZenqShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

val LocalAnimationMode = staticCompositionLocalOf { AnimationMode.FULL }
val LocalReducedMotion = staticCompositionLocalOf { false }

private fun readSystemAnimatorScale(context: android.content.Context): Float = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
}.getOrDefault(1f)

fun orionPaletteFor(preset: PalettePreset): OrionPalette =
    ORION_PALETTES.firstOrNull { it.id == preset.orionId } ?: ORION_PALETTES.first()

private fun ColorScheme.approxIsLight(): Boolean =
    (0.299f * background.red + 0.587f * background.green + 0.114f * background.blue) > 0.5f

private fun ColorScheme.toDusk(): ColorScheme {
    val bg = lerp(background, Color(0xFF1E1E2E), 0.72f)
    return copy(
        background = bg,
        surface = bg,
        surfaceDim = bg,
        surfaceContainerLowest = lerp(bg, Color.Black, 0.25f),
        surfaceContainerLow = lerp(bg, Color.White, 0.04f),
        surfaceContainer = lerp(bg, Color.White, 0.07f),
        surfaceContainerHigh = lerp(bg, Color.White, 0.10f),
        surfaceContainerHighest = lerp(bg, Color.White, 0.14f),
        surfaceVariant = lerp(bg, Color.White, 0.14f),
    )
}

@Composable
private fun animateZenqColorScheme(target: ColorScheme, mode: AnimationMode): ColorScheme {
    if (mode == AnimationMode.OFF) return target
    val spec = remember(mode) {
        tween<Color>(
            durationMillis = if (mode == AnimationMode.REDUCED) 120 else 260,
            easing = FastOutSlowInEasing,
        )
    }
    val primary by animateColorAsState(target.primary, spec, label = "t_primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "t_on_primary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "t_primary_c")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "t_on_primary_c")
    val secondary by animateColorAsState(target.secondary, spec, label = "t_secondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "t_secondary_c")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "t_on_secondary_c")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "t_tertiary")
    val background by animateColorAsState(target.background, spec, label = "t_bg")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "t_on_bg")
    val surface by animateColorAsState(target.surface, spec, label = "t_surface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "t_on_surface")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "t_on_surface_var")
    val surfaceLow by animateColorAsState(target.surfaceContainerLow, spec, label = "t_sc_low")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "t_sc")
    val surfaceHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "t_sc_high")
    val surfaceHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "t_sc_highest")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "t_outline_var")

    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceHigh,
        surfaceContainerHighest = surfaceHighest,
        outlineVariant = outlineVariant,
    )
}

@Composable
fun ZenqStoreTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    palettePreset: PalettePreset = PalettePreset.ORION,
    dynamicColor: Boolean = false,
    animationMode: AnimationMode = AnimationMode.FULL,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemScale = remember(context) { readSystemAnimatorScale(context) }
    val effectiveAnimationMode = when {
        systemScale <= 0f -> AnimationMode.OFF
        animationMode == AnimationMode.OFF -> AnimationMode.OFF
        animationMode == AnimationMode.REDUCED || reducedMotion -> AnimationMode.REDUCED
        systemScale < 0.75f -> AnimationMode.REDUCED
        else -> AnimationMode.FULL
    }
    val systemDark = isSystemInDarkTheme()
    val schemeKey = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) "dark" else "light"
        ThemeMode.LIGHT -> "light"
        ThemeMode.DARK -> "dark"
        ThemeMode.DUSK -> "dusk"
        ThemeMode.OLED -> "oled"
    }
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val targetScheme = remember(schemeKey, palettePreset, useDynamic) {
        if (useDynamic) {
            val base = if (schemeKey == "light") dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
            when (schemeKey) {
                "oled" -> base.copy(
                    background = Color.Black,
                    surface = Color.Black,
                    surfaceDim = Color.Black,
                    surfaceContainerLowest = Color.Black,
                    surfaceContainerLow = lerp(Color.Black, base.surfaceContainerLow, 0.5f),
                )
                "dusk" -> base.toDusk()
                else -> base
            }
        } else {
            orionPaletteFor(palettePreset).scheme(schemeKey)
        }
    }

    val colorScheme = animateZenqColorScheme(targetScheme, effectiveAnimationMode)

    val view = LocalView.current
    val isLight = targetScheme.approxIsLight()
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = isLight
                    isAppearanceLightNavigationBars = isLight
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalAnimationMode provides effectiveAnimationMode,
        LocalReducedMotion provides (effectiveAnimationMode != AnimationMode.FULL),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ZenqShapes,
            content = content,
        )
    }
}
