package com.example.manhunt.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FieldColors = darkColorScheme(
    primary = Color(0xFFFF5C68),
    onPrimary = Color(0xFF21080C),
    primaryContainer = Color(0xFF542027),
    onPrimaryContainer = Color(0xFFFFDADD),
    secondary = Color(0xFFD8BEC1),
    onSecondary = Color(0xFF2D1E21),
    secondaryContainer = Color(0xFF35272B),
    onSecondaryContainer = Color(0xFFF1DDE0),
    tertiary = Color(0xFFE2C2C5),
    onTertiary = Color(0xFF382327),
    tertiaryContainer = Color(0xFF402C30),
    onTertiaryContainer = Color(0xFFFFDCE0),
    background = Color(0xFF101012),
    onBackground = Color(0xFFF7F1F2),
    surface = Color(0xFF181719),
    surfaceDim = Color(0xFF101012),
    surfaceBright = Color(0xFF383336),
    surfaceContainerLowest = Color(0xFF0C0C0D),
    surfaceContainerLow = Color(0xFF151416),
    surfaceContainer = Color(0xFF1D1B1E),
    surfaceContainerHigh = Color(0xFF242124),
    surfaceContainerHighest = Color(0xFF2D292C),
    onSurface = Color(0xFFF7F1F2),
    surfaceVariant = Color(0xFF362E31),
    onSurfaceVariant = Color(0xFFC9BDC0),
    outline = Color(0xFF948589),
    outlineVariant = Color(0xFF4A3F43),
    inverseSurface = Color(0xFFEDE2E4),
    inverseOnSurface = Color(0xFF322B2E),
    inversePrimary = Color(0xFF9A2734),
    error = Color(0xFFFF9DA4),
    onError = Color(0xFF420D16),
    errorContainer = Color(0xFF581823),
    onErrorContainer = Color(0xFFFFD9DD)
)

@Composable
fun ManhuntTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FieldColors, typography = Typography, content = content)
}
