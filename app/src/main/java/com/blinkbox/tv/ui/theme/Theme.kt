package com.blinkbox.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AccentPalette = listOf(
    Color(0xFF7FB2FF),
    Color(0xFFB79CFF),
    Color(0xFF5FE0CE),
    Color(0xFFFFA87A),
    Color(0xFFFF7AA8),
)

fun accentColor(index: Int): Color =
    AccentPalette[((index % AccentPalette.size) + AccentPalette.size) % AccentPalette.size]

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF9CC7FF),
    onPrimary = Color(0xFF061A2E),
    primaryContainer = Color(0xFF1A3557),
    onPrimaryContainer = Color(0xFFD8E7FF),
    secondary = Color(0xFFC3B0FF),
    onSecondary = Color(0xFF1C1230),
    background = Color(0xFF05060A),
    onBackground = Color(0xFFEAF0FF),
    surface = Color(0xFF0D1220),
    onSurface = Color(0xFFEAF0FF),
    surfaceVariant = Color(0xFF161D31),
    onSurfaceVariant = Color(0xFFAEB9D2),
    outline = Color(0xFF303A56),
)

@Composable
fun BlinkBoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content,
    )
}
