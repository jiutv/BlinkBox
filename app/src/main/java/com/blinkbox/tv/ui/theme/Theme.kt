package com.blinkbox.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF05060A)
val InkSoft = Color(0xFF0C0F18)
val GlassWhite = Color(0xFFFFFFFF)

data class AccentPalette(
    val title: String,
    val primary: Color,
    val secondary: Color,
    val glow: Color,
)

val AccentPalettes = listOf(
    AccentPalette("星环紫", Color(0xFF9D8CFF), Color(0xFF5BD7FF), Color(0xFF6C5CE7)),
    AccentPalette("极光青", Color(0xFF39E6D0), Color(0xFF6CB8FF), Color(0xFF17C3B2)),
    AccentPalette("落日橙", Color(0xFFFFA36B), Color(0xFFFF6B8B), Color(0xFFFF7A45)),
    AccentPalette("薄荷绿", Color(0xFF7CF7B0), Color(0xFF4FD1C5), Color(0xFF38D39F)),
)

val LocalAccent = staticCompositionLocalOf { AccentPalettes[0] }
val LocalGlassStrength = staticCompositionLocalOf { 0.65f }

private val BlinkTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun BlinkBoxTheme(
    accentIndex: Int,
    glassStrength: Float = 0.65f,
    content: @Composable () -> Unit,
) {
    val accent = AccentPalettes[accentIndex.coerceIn(0, AccentPalettes.lastIndex)]
    CompositionLocalProvider(
        LocalAccent provides accent,
        LocalGlassStrength provides glassStrength.coerceIn(0f, 1f),
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = accent.primary,
                onPrimary = Ink,
                secondary = accent.secondary,
                onSecondary = Ink,
                background = Ink,
                onBackground = Color(0xFFF4F5F9),
                surface = InkSoft,
                onSurface = Color(0xFFF4F5F9),
                surfaceVariant = Color(0xFF161A26),
                onSurfaceVariant = Color(0xFFB8BDCC),
                outline = Color(0xFF2A2F3D),
            ),
            typography = BlinkTypography,
            content = content,
        )
    }
}
