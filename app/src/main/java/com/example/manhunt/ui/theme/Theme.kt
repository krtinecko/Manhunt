package com.example.manhunt.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FieldColors = darkColorScheme(
    primary = Color(0xFFF4C96B),
    onPrimary = Color(0xFF2C210B),
    primaryContainer = Color(0xFF453512),
    onPrimaryContainer = Color(0xFFFFDEA1),
    secondary = Color(0xFFACCDB3),
    onSecondary = Color(0xFF1E3528),
    background = Color(0xFF121915),
    onBackground = Color(0xFFF5F4EA),
    surface = Color(0xFF1A231D),
    surfaceContainerHigh = Color(0xFF243029),
    onSurface = Color(0xFFF5F4EA),
    onSurfaceVariant = Color(0xFFBAC6BA),
    outline = Color(0xFF839487),
    outlineVariant = Color(0xFF43564A),
    error = Color(0xFFFFB4A9)
)

@Composable
fun ManhuntTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FieldColors, typography = Typography, content = content)
}
