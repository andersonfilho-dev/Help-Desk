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

private val DarkColorScheme = darkColorScheme(
    primary = TechnicalCyan,
    onPrimary = NavyDeep,
    primaryContainer = NavyElevated,
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = BrassGold,
    onSecondary = NavyDeep,
    secondaryContainer = Color(0xFF2E2712),
    onSecondaryContainer = Color(0xFFFEF08A),
    tertiary = InstitutionalBlue,
    onTertiary = Color.White,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceMuted,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceVariant,
    surfaceContainerHighest = DarkSurfaceHigh,
    outline = NavyBorder,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val LightColorScheme = lightColorScheme(
    primary = NavyDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = NavyDeep,
    secondary = TechnicalCyanDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = BrassGold,
    onTertiary = NavyDeep,
    background = SlateLightBackground,
    onBackground = InkDark,
    surface = SlateLightSurface,
    onSurface = InkDark,
    surfaceVariant = SlateLightVariant,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = SlateLightSurfaceLow,
    surfaceContainer = SlateLightSurface,
    surfaceContainerHigh = SlateLightVariant,
    surfaceContainerHighest = SlateLightSurfaceHigh,
    outline = SlateLightOutline,
    outlineVariant = SlateLightOutlineVariant,
    error = StatusCritical,
    onError = Color.White
)

val HelpDeskShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HelpDeskTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = HelpDeskShapes,
        content = content
    )
}
