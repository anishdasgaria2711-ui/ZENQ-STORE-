package com.example.ui.theme

import android.app.Activity
import android.os.Build
import android.provider.Settings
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

    val colorScheme = remember(schemeKey, palettePreset, useDynamic) {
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

    val view = LocalView.current
    val isLight = colorScheme.approxIsLight()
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
