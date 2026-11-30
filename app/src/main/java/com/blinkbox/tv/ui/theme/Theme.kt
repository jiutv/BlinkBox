package com.blinkbox.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val BlinkInk = Color(0xFF05060A)
val BlinkDeep = Color(0xFF0B1020)
val BlinkSurface = Color(0xFF121A2E)
val BlinkCyan = Color(0xFF7FE7FF)
val BlinkAzure = Color(0xFF4C8DFF)
val BlinkViolet = Color(0xFF9A7BFF)
val BlinkPink = Color(0xFFFF7AC8)
val BlinkText = Color(0xFFF2F6FF)
val BlinkMuted = Color(0xFF93A0BC)

data class AccentPalette(
    val name: String,
    val primary: Color,
    val secondary: Color,
    val glow: Color,
) {
    fun gradient(): Brush = Brush.linearGradient(listOf(primary, secondary))
}

val AccentPalettes = listOf(
    AccentPalette("星海青", BlinkCyan, BlinkAzure, Color(0x557FE7FF)),
    AccentPalette("暮光紫", BlinkViolet, BlinkPink, Color(0x559A7BFF)),
    AccentPalette("熔岩橙", Color(0xFFFFB35C), Color(0xFFFF6B6B), Color(0x55FFB35C)),
    AccentPalette("极光绿", Color(0xFF74F7C4), Color(0xFF35C2A0), Color(0x5574F7C4)),
)

val LocalAccent = staticCompositionLocalOf { AccentPalettes.first() }

private val scheme = darkColorScheme(
    primary = BlinkCyan,
    onPrimary = BlinkInk,
    secondary = BlinkAzure,
    background = BlinkInk,
    onBackground = BlinkText,
    surface = BlinkSurface,
    onSurface = BlinkText,
    surfaceVariant = BlinkDeep,
    onSurfaceVariant = BlinkMuted,
)

@Composable
fun BlinkBoxTheme(accentIndex: Int = 0, content: @Composable () -> Unit) {
    val accent = AccentPalettes[accentIndex.coerceIn(0, AccentPalettes.lastIndex)]
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAccent provides accent) {
            content()
        }
    }
}
