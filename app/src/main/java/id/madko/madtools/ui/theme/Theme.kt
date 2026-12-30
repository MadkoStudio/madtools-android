package id.madko.madtools.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import id.madko.madtools.model.AccentPalette
import id.madko.madtools.model.SurfaceTheme
import id.madko.madtools.model.ThemeMode

private data class SurfaceTokens(
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val outline: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

private val DefaultLightSurface = SurfaceTokens(
    background = LightBackground,
    surface = LightSurface,
    surfaceMuted = LightSurfaceMuted,
    outline = LightOutline,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary
)

private val DefaultDarkSurface = SurfaceTokens(
    background = DarkBackground,
    surface = DarkSurface,
    surfaceMuted = DarkSurfaceMuted,
    outline = DarkOutline,
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary
)

private val AmoledLightSurface = DefaultLightSurface.copy(
    background = Color(0xFFF2F3F5),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFE6E8EC),
    outline = Color(0xFFD8DCE3)
)

private val AmoledDarkSurface = DefaultDarkSurface.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF121214),
    surfaceMuted = Color(0xFF1C1C20),
    outline = Color(0xFF27272D)
)

private val NordicLightSurface = DefaultLightSurface.copy(
    background = Color(0xFFE4EBF1),
    surface = Color(0xFFF7FAFC),
    surfaceMuted = Color(0xFFDCE6EE),
    outline = Color(0xFFCAD6E2)
)

private val NordicDarkSurface = DefaultDarkSurface.copy(
    background = Color(0xFF111822),
    surface = Color(0xFF192330),
    surfaceMuted = Color(0xFF223042),
    outline = Color(0xFF2C3D52)
)

private val WarmLightSurface = DefaultLightSurface.copy(
    background = Color(0xFFE6DEC8),
    surface = Color(0xFFFAF6EE),
    surfaceMuted = Color(0xFFEDE6D6),
    outline = Color(0xFFDDD4C0)
)

private val WarmDarkSurface = DefaultDarkSurface.copy(
    background = Color(0xFF181411),
    surface = Color(0xFF231D18),
    surfaceMuted = Color(0xFF2E2620),
    outline = Color(0xFF3B3129)
)

private fun surfaceTokens(surfaceTheme: SurfaceTheme, isDark: Boolean): SurfaceTokens = when (surfaceTheme) {
    SurfaceTheme.DEFAULT -> if (isDark) DefaultDarkSurface else DefaultLightSurface
    SurfaceTheme.AMOLED -> if (isDark) AmoledDarkSurface else AmoledLightSurface
    SurfaceTheme.NORDIC -> if (isDark) NordicDarkSurface else NordicLightSurface
    SurfaceTheme.WARM -> if (isDark) WarmDarkSurface else WarmLightSurface
}

fun SurfaceTheme.previewColors(isDark: Boolean): Pair<Color, Color> {
    val tokens = surfaceTokens(this, isDark)
    return tokens.background to tokens.textPrimary
}

fun AccentPalette.swatchColor(isDark: Boolean): Color = when (this) {
    AccentPalette.BLUE -> if (isDark) DarkPrimary else LightPrimary
    AccentPalette.EMERALD -> if (isDark) Color(0xFF34D399) else Color(0xFF10B981)
    AccentPalette.CORAL -> if (isDark) Color(0xFFFB923C) else Color(0xFFF97316)
    AccentPalette.VIOLET -> if (isDark) Color(0xFFA78BFA) else Color(0xFF8B5CF6)
    AccentPalette.ROSE -> if (isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
    AccentPalette.MONO -> if (isDark) Color(0xFFF4F4F5) else Color(0xFF18181B)
}

private fun AccentPalette.onPrimaryColor(isDark: Boolean): Color = when (this) {
    AccentPalette.BLUE -> if (isDark) DarkOnPrimary else LightOnPrimary
    AccentPalette.MONO -> if (isDark) Color(0xFF111113) else Color(0xFFFFFFFF)
    else -> if (isDark) Color(0xFF0F172A) else Color(0xFFFFFFFF)
}

private fun AccentPalette.containerColor(isDark: Boolean): Color = when (this) {
    AccentPalette.BLUE -> if (isDark) DarkPrimaryContainer else LightPrimaryContainer
    AccentPalette.EMERALD -> if (isDark) Color(0xFF153229) else Color(0xFFE6FBF3)
    AccentPalette.CORAL -> if (isDark) Color(0xFF362216) else Color(0xFFFFF1E6)
    AccentPalette.VIOLET -> if (isDark) Color(0xFF2A213B) else Color(0xFFF3ECFF)
    AccentPalette.ROSE -> if (isDark) Color(0xFF3B1D26) else Color(0xFFFFE4E6)
    AccentPalette.MONO -> if (isDark) Color(0xFF27272A) else Color(0xFFE4E4E7)
}

private fun AccentPalette.onContainerColor(isDark: Boolean): Color = when (this) {
    AccentPalette.BLUE -> if (isDark) DarkOnPrimaryContainer else LightOnPrimaryContainer
    AccentPalette.EMERALD -> if (isDark) Color(0xFFA7F3D0) else Color(0xFF065F46)
    AccentPalette.CORAL -> if (isDark) Color(0xFFFED7AA) else Color(0xFF9A3412)
    AccentPalette.VIOLET -> if (isDark) Color(0xFFDDD6FE) else Color(0xFF5B21B6)
    AccentPalette.ROSE -> if (isDark) Color(0xFFFECDD3) else Color(0xFF9F1239)
    AccentPalette.MONO -> if (isDark) Color(0xFFF4F4F5) else Color(0xFF18181B)
}

private fun buildColorScheme(
    isDark: Boolean,
    surfaceTheme: SurfaceTheme,
    accentPalette: AccentPalette
) = if (isDark) {
    val s = surfaceTokens(surfaceTheme, true)
    val primary = accentPalette.swatchColor(true)
    val onPrimary = accentPalette.onPrimaryColor(true)
    val container = accentPalette.containerColor(true)
    val onContainer = accentPalette.onContainerColor(true)
    darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = container,
        onSecondaryContainer = onContainer,
        background = s.background,
        onBackground = s.textPrimary,
        surface = s.surface,
        onSurface = s.textPrimary,
        surfaceVariant = s.surfaceMuted,
        onSurfaceVariant = s.textSecondary,
        surfaceContainerLowest = s.surface,
        surfaceContainerLow = s.surface,
        surfaceContainer = s.surfaceMuted,
        surfaceContainerHigh = s.surfaceMuted,
        outline = s.outline,
        outlineVariant = s.outline,
        error = DarkError,
        errorContainer = DarkErrorContainer
    )
} else {
    val s = surfaceTokens(surfaceTheme, false)
    val primary = accentPalette.swatchColor(false)
    val onPrimary = accentPalette.onPrimaryColor(false)
    val container = accentPalette.containerColor(false)
    val onContainer = accentPalette.onContainerColor(false)
    lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = container,
        onSecondaryContainer = onContainer,
        background = s.background,
        onBackground = s.textPrimary,
        surface = s.surface,
        onSurface = s.textPrimary,
        surfaceVariant = s.surfaceMuted,
        onSurfaceVariant = s.textSecondary,
        surfaceContainerLowest = s.surface,
        surfaceContainerLow = s.surface,
        surfaceContainer = s.surfaceMuted,
        surfaceContainerHigh = s.surfaceMuted,
        outline = s.outline,
        outlineVariant = s.outline,
        error = LightError,
        errorContainer = LightErrorContainer
    )
}

@Composable
fun MadToolsTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    surfaceTheme: SurfaceTheme = SurfaceTheme.DEFAULT,
    accentPalette: AccentPalette = AccentPalette.BLUE,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = buildColorScheme(darkTheme, surfaceTheme, accentPalette),
        typography = MadToolsTypography,
        content = content
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
