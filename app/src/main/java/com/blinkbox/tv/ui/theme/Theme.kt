package com.blinkbox.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val BlinkInk = Color(0xFF0B0806)
val BlinkDeep = Color(0xFF17110C)
val BlinkSurface = Color(0xFF1E1712)
val BlinkCyan = Color(0xFF7FE7FF)
val BlinkAzure = Color(0xFF4C8DFF)
val BlinkViolet = Color(0xFF9A7BFF)
val BlinkPink = Color(0xFFFF7AC8)
val BlinkOrange = Color(0xFFFF7B2E)
val BlinkText = Color(0xFFF7F1E8)
val BlinkMuted = Color(0xFFA3968A)

data class AccentPalette(
    val name: String,
    val primary: Color,
    val secondary: Color,
    val glow: Color,
) {
    fun gradient(): Brush = Brush.linearGradient(listOf(primary, secondary))
}

val AccentPalettes = listOf(
    // ── 原有 ──
    AccentPalette("暖橙", BlinkOrange, Color(0xFFFF3B30), Color(0x55FF7B2E)),
    AccentPalette("星海青", BlinkCyan, BlinkAzure, Color(0x557FE7FF)),
    AccentPalette("暮光紫", BlinkViolet, BlinkPink, Color(0x559A7BFF)),
    AccentPalette("熔岩橙", Color(0xFFFFB35C), Color(0xFFFF6B6B), Color(0x55FFB35C)),
    AccentPalette("极光绿", Color(0xFF74F7C4), Color(0xFF35C2A0), Color(0x5574F7C4)),

    // ── 新增 7 个潮流色板 ──
    // ① 霓虹粉 — YouTube Shorts / TikTok 风
    AccentPalette("霓虹粉", Color(0xFFFF4D8D), Color(0xFFFF8A3D), Color(0x55FF4D8D)),
    // ② 深海蓝 — Netflix 深蓝风
    AccentPalette("深海蓝", Color(0xFF4D8BFF), Color(0xFF7EC8FF), Color(0x554D8BFF)),
    // ③ 樱花粉 — 日系/纯爱风
    AccentPalette("樱花粉", Color(0xFFFFB3C6), Color(0xFFFF8FA3), Color(0x55FFB3C6)),
    // ④ 薄荷绿 — 清爽/夏日风
    AccentPalette("薄荷绿", Color(0xFF5EE6C4), Color(0xFFB8F5DC), Color(0x555EE6C4)),
    // ⑤ 赛博紫 — 科技/暗黑风
    AccentPalette("赛博紫", Color(0xFFB388FF), Color(0xFFFF6EC7), Color(0x55B388FF)),
    // ⑥ 日落金 — Apple TV 风
    AccentPalette("日落金", Color(0xFFFFB84D), Color(0xFFFF7B3D), Color(0x55FFB84D)),
    // ⑦ 冰川白 — 极简/高级感
    AccentPalette("冰川白", Color(0xFFE8EEF4), Color(0xFF8AAFC4), Color(0x55E8EEF4)),
)

val LocalAccent = staticCompositionLocalOf { AccentPalettes.first() }

private val scheme = darkColorScheme(
    primary = BlinkOrange,
    onPrimary = BlinkInk,
    secondary = Color(0xFFFF3B30),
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
