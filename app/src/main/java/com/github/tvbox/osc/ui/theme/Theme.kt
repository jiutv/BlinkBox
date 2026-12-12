package com.github.tvbox.osc.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TvBoxColorScheme = darkColorScheme(
    primary = Color(0xFF0CADE2),
    onPrimary = Color.Black,
    secondary = Color(0xFFCBF46A),
    onSecondary = Color.Black,
    background = Color.Transparent,
    onBackground = Color.White,
    surface = Color(0xCC353744),
    onSurface = Color.White,
    surfaceVariant = Color(0x6632364E),
    onSurfaceVariant = Color(0xBBFFFFFF),
    outline = Color(0x33FFFFFF),
    error = Color(0xFFFF0057),
)

@Composable
fun TvBoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TvBoxColorScheme,
        content = content
    )
}
