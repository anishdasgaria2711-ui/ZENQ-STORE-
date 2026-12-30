package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.domain.PalettePreset
import com.example.domain.ThemeMode

val ZenqShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

val LocalReducedMotion = staticCompositionLocalOf { false }

private data class AccentSet(
    val primaryDark: Color,
    val primaryLight: Color,
    val containerDark: Color,
    val containerLight: Color,
    val secondary: Color,
    val tertiary: Color,
)

private fun accentFor(preset: PalettePreset): AccentSet = when (preset) {
    PalettePreset.INDIGO -> AccentSet(
        primaryDark = IndigoPrimary,
        primaryLight = IndigoPrimaryDark,
        containerDark = IndigoContainer,
        containerLight = Color(0xFFE0E7FF),
        secondary = VioletSecondary,
        tertiary = CyanTertiary,
    )
    PalettePreset.NEBULA -> AccentSet(
        primaryDark = NebulaPrimary,
        primaryLight = NebulaPrimaryDark,
        containerDark = NebulaContainer,
        containerLight = Color(0xFFF3E8FF),
        secondary = NebulaSecondary,
        tertiary = IndigoPrimary,
    )
    PalettePreset.CYAN -> AccentSet(
        primaryDark = CyanPrimary,
        primaryLight = CyanPrimaryDark,
        containerDark = CyanContainer,
        containerLight = Color(0xFFCFFAFE),
        secondary = CyanSecondary,
        tertiary = EmeraldPrimary,
    )
    PalettePreset.EMERALD -> AccentSet(
        primaryDark = EmeraldPrimary,
        primaryLight = EmeraldPrimaryDark,
        containerDark = EmeraldContainer,
        containerLight = Color(0xFFD1FAE5),
        secondary = EmeraldSecondary,
        tertiary = CyanTertiary,
    )
}

private fun buildColorScheme(
    isDark: Boolean,
    bg: Color,
    surface: Color,
    surfaceVar: Color,
    surfaceHigh: Color,
    outline: Color,
    preset: PalettePreset,
): ColorScheme {
    val accent = accentFor(preset)
    return if (isDark) {
        darkColorScheme(
            primary = accent.primaryDark,
            onPrimary = Color(0xFF0A0B14),
            primaryContainer = accent.containerDark,
            onPrimaryContainer = Color(0xFFE8EAFF),
            secondary = accent.secondary,
            onSecondary = Color(0xFF100E1E),
            secondaryContainer = surfaceHigh,
            onSecondaryContainer = OnDarkText,
            tertiary = accent.tertiary,
            onTertiary = Color(0xFF061B22),
            background = bg,
            onBackground = OnDarkText,
            surface = surface,
            onSurface = OnDarkText,
            surfaceVariant = surfaceVar,
            onSurfaceVariant = OnDarkMuted,
            surfaceContainerLowest = bg,
            surfaceContainerLow = surface,
            surfaceContainer = surfaceVar,
            surfaceContainerHigh = surfaceHigh,
            surfaceContainerHighest = surfaceHigh,
            outline = outline,
            outlineVariant = outline.copy(alpha = 0.5f),
            error = StatusDanger,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = accent.primaryLight,
            onPrimary = Color.White,
            primaryContainer = accent.containerLight,
            onPrimaryContainer = OnLightText,
            secondary = accent.secondary,
            onSecondary = Color.White,
            secondaryContainer = surfaceVar,
            onSecondaryContainer = OnLightText,
            tertiary = CyanPrimaryDark,
            onTertiary = Color.White,
            background = bg,
            onBackground = OnLightText,
            surface = surface,
            onSurface = OnLightText,
            surfaceVariant = surfaceVar,
            onSurfaceVariant = OnLightMuted,
            surfaceContainerLowest = LightSurface,
            surfaceContainerLow = bg,
            surfaceContainer = surfaceVar,
            surfaceContainerHigh = Color(0xFFE2E5F1),
            surfaceContainerHighest = Color(0xFFD9DDEC),
            outline = outline,
            outlineVariant = outline.copy(alpha = 0.45f),
            error = StatusDanger,
            onError = Color.White,
        )
    }
}

@Composable
fun ZenqStoreTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    palettePreset: PalettePreset = PalettePreset.INDIGO,
    dynamicColor: Boolean = false,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.DUSK, ThemeMode.OLED -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (effectiveDark) {
                val base = dynamicDarkColorScheme(context)
                if (themeMode == ThemeMode.OLED) base.copy(background = OledBg, surface = OledSurface)
                else base
            } else {
                dynamicLightColorScheme(context)
            }
        }
        themeMode == ThemeMode.OLED -> buildColorScheme(
            true, OledBg, OledSurface, OledSurfaceVar, Color(0xFF1C1F2E), OledOutline, palettePreset
        )
        themeMode == ThemeMode.DUSK -> buildColorScheme(
            true, DuskBg, DuskSurface, DuskSurfaceVar, Color(0xFF2D325B), DuskOutline, palettePreset
        )
        themeMode == ThemeMode.LIGHT -> buildColorScheme(
            false, LightBg, LightSurface, LightSurfaceVar, Color(0xFFE0E3F0), LightOutline, palettePreset
        )
        themeMode == ThemeMode.SYSTEM && !systemDark -> buildColorScheme(
            false, LightBg, LightSurface, LightSurfaceVar, Color(0xFFE0E3F0), LightOutline, palettePreset
        )
        else -> buildColorScheme(
            true, CharcoalBg, CharcoalSurface, CharcoalSurfaceVar, CharcoalSurfaceHigh, CharcoalOutline, palettePreset
        )
    }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ZenqShapes,
            content = content,
        )
    }
}
