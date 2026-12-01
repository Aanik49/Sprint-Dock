package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val SprintDockDarkColorScheme = darkColorScheme(
    primary = CobaltLight,
    onPrimary = Color(0xFF061B3A),
    primaryContainer = Color(0xFF172D54),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = CyanGlow,
    onSecondary = Color(0xFF042630),
    secondaryContainer = Color(0xFF0E3A47),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = EmeraldSync,
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFD1FAE5),
    error = CoralUrgent,
    onError = Color.White,
    errorContainer = Color(0xFF4C0D1D),
    onErrorContainer = Color(0xFFFFE4E6),
    background = SlateBgDark,
    onBackground = TextPrimaryDark,
    surface = SlateSurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = SlateCardDark,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = SlateBgDark,
    surfaceContainerLow = SlateSurfaceDark,
    surfaceContainer = SlateCardDark,
    surfaceContainerHigh = SlateCardElevatedDark,
    outline = SlateOutlineDark,
    outlineVariant = Color(0xFF1F2D42)
)

private val SprintDockLightColorScheme = lightColorScheme(
    primary = ElectricCobalt,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = ElectricCyan,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF155E75),
    tertiary = EmeraldSync,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF065F46),
    error = CoralUrgent,
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF9F1239),
    background = SlateBgLight,
    onBackground = TextPrimaryLight,
    surface = SlateSurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = SlateCardLight,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = SlateCardLight,
    surfaceContainerHigh = Color(0xFFE2E8F0),
    outline = SlateOutlineLight,
    outlineVariant = Color(0xFFE2E8F0)
)

val SprintDockShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SprintDockTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) SprintDockDarkColorScheme else SprintDockLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SprintDockTypography,
        shapes = SprintDockShapes,
        content = content
    )
}
