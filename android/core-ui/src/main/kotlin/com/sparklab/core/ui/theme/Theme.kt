package com.sparklab.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Brand tokens from the web's src/app/globals.css (:root). */
object SparkColors {
    val Background = Color(0xFFF8FAFC)
    val Foreground = Color(0xFF1E293B)
    val Primary = Color(0xFF15803D)
    val PrimaryHover = Color(0xFF166534)
    val Success = Color(0xFF15803D)
    val Warning = Color(0xFFCA8A04)
    val Error = Color(0xFFDC2626)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceTint = Color(0xFFF0FDF4) // PWA background_color

    /** High-contrast overrides from globals.css (.high-contrast). */
    val HcBackground = Color(0xFFFFFFFF)
    val HcForeground = Color(0xFF000000)
    val HcPrimary = Color(0xFF0000EE)
}

private val LightColors = lightColorScheme(
    primary = SparkColors.Primary,
    onPrimary = Color.White,
    primaryContainer = SparkColors.SurfaceTint,
    onPrimaryContainer = SparkColors.PrimaryHover,
    background = SparkColors.Background,
    onBackground = SparkColors.Foreground,
    surface = SparkColors.Surface,
    onSurface = SparkColors.Foreground,
    error = SparkColors.Error,
)

/**
 * "Stronger colors and borders": pure black on white, the web's high-contrast
 * blue as primary, no tinted containers, and near-black outlines.
 */
private val HighContrastColors = lightColorScheme(
    primary = SparkColors.HcPrimary,
    onPrimary = Color.White,
    primaryContainer = Color.White,
    onPrimaryContainer = SparkColors.HcForeground,
    secondaryContainer = Color.White,
    onSecondaryContainer = SparkColors.HcForeground,
    surfaceVariant = Color(0xFFF1F1F1),
    onSurfaceVariant = Color(0xFF1A1A1A),
    background = SparkColors.HcBackground,
    onBackground = SparkColors.HcForeground,
    surface = SparkColors.HcBackground,
    onSurface = SparkColors.HcForeground,
    outline = SparkColors.HcForeground,
    outlineVariant = Color(0xFF4A4A4A),
    error = SparkColors.Error,
)

private val SparkShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

/**
 * App theme. The web app has no dark mode yet, so neither does this.
 * [highContrast] mirrors the per-profile setting.
 */
@Composable
fun SparkLabTheme(highContrast: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (highContrast) HighContrastColors else LightColors,
        shapes = SparkShapes,
        content = content,
    )
}

/** Minimum touch targets from the web README: 48dp, 56dp for primary actions. */
object TouchTargets {
    val Min = 48.dp
    val Primary = 56.dp
}
