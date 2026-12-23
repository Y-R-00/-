package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class AccentPreset(val darkPrimary: Color, val lightPrimary: Color, val labelEn: String, val labelAr: String) {
    CYAN(CyanPrimary, LightCyanPrimary, "Cyber Cyan", "سماوي رقمي"),
    INDIGO(Color(0xFF818CF8), Color(0xFF4F46E5), "Neural Indigo", "نيلي عصبي"),
    EMERALD(Color(0xFF34D399), Color(0xFF059669), "Matrix Emerald", "زمردي تقني"),
    AMBER(Color(0xFFFBBF24), Color(0xFFD97706), "Solar Gold", "ذهبي مشرق")
}

private fun buildDarkColorScheme(accent: AccentPreset) = darkColorScheme(
    primary = accent.darkPrimary,
    onPrimary = OnCyanPrimary,
    primaryContainer = ObsidianCardElevated,
    onPrimaryContainer = accent.darkPrimary,
    secondary = IndigoSecondary,
    onSecondary = OnIndigoSecondary,
    secondaryContainer = IndigoSecondaryContainer,
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = EmeraldTertiary,
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldTertiary,
    background = ObsidianBg,
    onBackground = DarkOnSurface,
    surface = ObsidianSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1D2940),
    error = CoralError,
    onError = Color(0xFF3F0414),
    errorContainer = CoralErrorContainer,
    onErrorContainer = CoralError
)

private fun buildLightColorScheme(accent: AccentPreset) = lightColorScheme(
    primary = accent.lightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightCyanPrimaryContainer,
    onPrimaryContainer = Color(0xFF083344),
    secondary = LightIndigoSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightIndigoSecondaryContainer,
    onSecondaryContainer = Color(0xFF1E1B4B),
    tertiary = LightEmeraldTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    background = LightBg,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = LightCoralError,
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun GlockYousivarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isArabic: Boolean = false,
    accentPreset: AccentPreset = AccentPreset.CYAN,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) buildDarkColorScheme(accentPreset) else buildLightColorScheme(accentPreset)
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    val typography = buildAppTypography(isArabic)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = AppShapes,
            content = content
        )
    }
}
