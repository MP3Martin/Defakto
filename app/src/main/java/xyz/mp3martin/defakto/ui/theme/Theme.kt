package xyz.mp3martin.defakto.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Semantic app colors beyond the Material scheme. Values are defined in Color.kt. */
data class AppColors(
    val success: Color,
    val warning: Color,
    val previewAccent: Color,
    val previewInk: Color,
    val previewMuted: Color,
    val previewBorder: Color,
    val secondaryButtonFill: Color,
    val secondaryButtonBorder: Color,
    val secondaryButtonRimTop: Color,
    val secondaryButtonRimBottom: Color,
    val disabledFillLight: Color,
    val disabledBorderLight: Color,
    val disabledTrack: Color,
    val glassSurface: Color,
    val selectedAccent: Color,
    val chipUnselectedFill: Color,
    val chipUnselectedBorder: Color,
)

private val DarkAppColors = AppColors(
    success = Emerald,
    warning = StatusWarning,
    previewAccent = PdfAccent,
    previewInk = PreviewInk,
    previewMuted = PreviewMuted,
    previewBorder = PreviewBorder,
    secondaryButtonFill = SecondaryFillDark,
    secondaryButtonBorder = SecondaryRimBottom,
    secondaryButtonRimTop = SecondaryRimTop,
    secondaryButtonRimBottom = SecondaryRimBottom,
    disabledFillLight = Color.Black.copy(alpha = 0.04f),
    disabledBorderLight = Color.Black.copy(alpha = 0.08f),
    disabledTrack = Color(0xFF787880).copy(alpha = 0.36f),
    glassSurface = Ink900.copy(alpha = 0.55f),
    selectedAccent = AccentLight.copy(alpha = 0.88f),
    chipUnselectedFill = ChipUnselectedFillDark,
    chipUnselectedBorder = Color.White.copy(alpha = 0.14f),
)

private val LightAppColors = AppColors(
    success = EmeraldDark,
    warning = StatusWarning,
    previewAccent = PdfAccent,
    previewInk = PreviewInk,
    previewMuted = PreviewMuted,
    previewBorder = PreviewBorder,
    secondaryButtonFill = SecondaryFillLight,
    secondaryButtonBorder = SecondaryBorderLightPrimary,
    secondaryButtonRimTop = SecondaryRimTop,
    secondaryButtonRimBottom = SecondaryRimBottom,
    disabledFillLight = Color.Black.copy(alpha = 0.04f),
    disabledBorderLight = Color.Black.copy(alpha = 0.08f),
    disabledTrack = Color(0xFF787878).copy(alpha = 0.20f),
    glassSurface = Color.White.copy(alpha = 0.55f),
    selectedAccent = Accent.copy(alpha = 0.88f),
    chipUnselectedFill = ChipUnselectedFillLight,
    chipUnselectedBorder = ChipUnselectedBorderLight,
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

private val DarkScheme = darkColorScheme(
    primary = AccentLight,
    onPrimary = Color.White,
    secondary = Emerald,
    onSecondary = Color.Black,
    background = BackgroundDark,
    onBackground = InkOnDark,
    surface = Ink900,
    onSurface = InkOnDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = MutedDark,
    outline = OutlineDark,
    error = ErrorDark,
)

private val LightScheme = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    secondary = EmeraldDark,
    background = BackgroundLight,
    onBackground = Ink900,
    surface = Color.White,
    onSurface = Ink900,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = MutedLight,
    outline = BorderLight,
    error = ErrorLight,
    // Neutral containers: without these, the M3 baseline (lavender-tinted)
    // surface-container defaults leak into cards and the navigation bar.
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = BackgroundLight,
    surfaceContainer = SurfaceVariantLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = BorderLight,
    surfaceDim = SurfaceDimLight,
    surfaceBright = Color.White,
    primaryContainer = SurfaceVariantLight,
    onPrimaryContainer = Ink900,
    secondaryContainer = SurfaceVariantLight,
    onSecondaryContainer = Ink900,
    tertiaryContainer = SurfaceVariantLight,
    onTertiaryContainer = Ink900,
)

/** Theme override stored in preferences: follow the system by default. */
enum class ThemeMode { SYSTEM, DARK, LIGHT }

@Composable
fun DefaktoTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppColors provides if (darkTheme) DarkAppColors else LightAppColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            content = content,
        )
    }
}
