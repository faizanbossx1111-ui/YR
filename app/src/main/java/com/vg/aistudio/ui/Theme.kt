package com.vg.aistudio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Obsidian = Color(0xFF0B0E14)
private val Panel = Color(0xFF131823)
private val PanelHigh = Color(0xFF1A2130)
private val NeonCyan = Color(0xFF00E5FF)
private val Crimson = Color(0xFFFF1744)
private val TextPrimary = Color(0xFFE8EDF5)
private val TextMuted = Color(0xFF9AA6B8)

private val VgDarkColors = darkColorScheme(
    primary = NeonCyan,
    onPrimary = Obsidian,
    primaryContainer = Color(0xFF07343C),
    onPrimaryContainer = Color(0xFFB5F7FF),
    secondary = Crimson,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF4A1020),
    onSecondaryContainer = Color(0xFFFFD9DF),
    tertiary = Color(0xFF9D8CFF),
    background = Obsidian,
    onBackground = TextPrimary,
    surface = Panel,
    onSurface = TextPrimary,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = TextMuted,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF370006),
    outline = Color(0xFF414B5C)
)

/** Material 3 theme for VG AI Studio's dark luxury horror-neon interface. */
@Composable
fun VGAIStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VgDarkColors,
        content = content
    )
}
