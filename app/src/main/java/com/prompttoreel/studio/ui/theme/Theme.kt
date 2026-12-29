package com.prompttoreel.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val StudioDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF062033),
    secondary = Color(0xFFA78BFA),
    onSecondary = Color(0xFF1F1135),
    tertiary = Color(0xFF34D399),
    background = Color(0xFF090D16),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

@Composable
fun PromptToReelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioDarkColors,
        content = content
    )
}
