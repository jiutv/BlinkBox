package com.blinkbox.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.blinkbox.tv.model.AppSettings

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
    // ── 12 个预设 ──
    AccentPalette("暖橙", BlinkOrange, Color(0xFFFF3B30), Color(0x55FF7B2E)),
    AccentPalette("星海青", BlinkCyan, BlinkAzure, Color(0x557FE7FF)),
    AccentPalette("暮光紫", BlinkViolet, BlinkPink, Color(0x559A7BFF)),
    AccentPalette("熔岩橙", Color(0xFFFFB35C), Color(0xFFFF6B6B), Color(0x55FFB35C)),
    AccentPalette("极光绿", Color(0xFF74F7C4), Color(0xFF35C2A0), Color(0x5574F7C4)),
    AccentPalette("霓虹粉", Color(0xFFFF4D8D), Color(0xFFFF8A3D), Color(0x55FF4D8D)),
    AccentPalette("深海蓝", Color(0xFF4D8BFF), Color(0xFF7EC8FF), Color(0x554D8BFF)),
    AccentPalette("樱花粉", Color(0xFFFFB3C6), Color(0xFFFF8FA3), Color(0x55FFB3C6)),
    AccentPalette("薄荷绿", Color(0xFF5EE6C4), Color(0xFFB8F5DC), Color(0x555EE6C4)),
    AccentPalette("赛博紫", Color(0xFFB388FF), Color(0xFFFF6EC7), Color(0x55B388FF)),
    AccentPalette("日落金", Color(0xFFFFB84D), Color(0xFFFF7B3D), Color(0x55FFB84D)),
    AccentPalette("冰川白", Color(0xFFE8EEF4), Color(0xFF8AAFC4), Color(0x55E8EEF4)),
)

// ── Harmony 模式 ──────────────────────────────────────
enum class Harmony(val label: String, val hueOffset: Float) {
    MONO("同色调", 0f),        // AVBox 风格
    ANALOGOUS("类似色", 30f),  // 相邻色相
    COMPLEMENT("互补色", 180f),// 对面
    TRIADIC("三角色", 120f),   // 三角
}

// ── 手动 HSL ↔ RGB（避开 Compose API 依赖） ──
private data class ColorHsl(val h: Float, val s: Float, val l: Float)

private fun Color.toHsl(): ColorHsl {
    val r = red
    val g = green
    val b = blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    if (max == min) return ColorHsl(0f, 0f, l)
    val d = max - min
    val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
    val h = when (max) {
        r -> (g - b) / d + if (g < b) 6f else 0f
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    }
    return ColorHsl(h * 60f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hh = ((h % 360f) + 360f) % 360f / 60f
    val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
    val x = c * (1f - kotlin.math.abs(hh % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when (hh.toInt()) {
        0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
    }
    return Color((r1 + m).coerceIn(0f, 1f), (g1 + m).coerceIn(0f, 1f), (b1 + m).coerceIn(0f, 1f))
}

// ── Harmony 算法：从一个 base color 衍生完整色板 ──
fun Color.buildPalette(harmony: Harmony = Harmony.MONO): AccentPalette {
    val baseHsl = toHsl()
    val secondaryHue = (baseHsl.h + harmony.hueOffset).let {
        if (it > 360f) it - 360f else if (it < 0f) it + 360f else it
    }
    val secondary = hslToColor(
        h = secondaryHue,
        s = (baseHsl.s * 0.85f).coerceIn(0f, 1f),
        l = (baseHsl.l + 0.08f).coerceIn(0.15f, 0.72f),
    )
    return AccentPalette(
        name = "自定义(${harmony.label})",
        primary = this,
        secondary = secondary,
        glow = copy(alpha = 0.32f),
    )
}

// Hex → Color（#RRGGBB 或 #AARRGGBB 或不带 #）
fun String.toColorSafe(): Color? {
    val hex = trimStart('#')
    val fullHex = when (hex.length) {
        6 -> "FF$hex"
        8 -> hex
        else -> return null
    }
    return runCatching { Color(Integer.parseInt(fullHex, 16).toInt()) }.getOrNull()
}

// ── 预置的自定义色卡池（36 种常见 base hue） ──
val CustomColorSwatches = listOf(
    "#FF6B6B", "#FF4D8D", "#FF8FA3", "#FFB3C6", "#FF8A3D", "#FFB84D",
    "#FFD166", "#F4D35E", "#C3F94C", "#74F7C4", "#5EE6C4", "#35C2A0",
    "#2DD4BF", "#38BDF8", "#4D8BFF", "#7EC8FF", "#9AB8FF", "#B388FF",
    "#9A7BFF", "#C4B5FD", "#FF6EC7", "#A29BFE", "#8338EC", "#FF9F43",
    "#FF7B2E", "#FB923C", "#F97316", "#EA580C", "#DC2626", "#EF4444",
    "#E8EEF4", "#8AAFC4", "#64748B", "#334155", "#1E293B", "#0F172A",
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
fun BlinkBoxTheme(settings: AppSettings, content: @Composable () -> Unit) {
    // ── 动态 accent palette：预设 or 自定义 Harmony ──
    val accent = when {
        settings.useCustomAccent && settings.customPrimaryHex != null -> {
            val base = settings.customPrimaryHex.toColorSafe() ?: AccentPalettes.first().primary
            val harmony = try { Harmony.valueOf(settings.customHarmony) } catch (_: Exception) { Harmony.MONO }
            base.buildPalette(harmony)
        }
        else -> AccentPalettes[settings.accentIndex.coerceIn(0, AccentPalettes.lastIndex)]
    }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAccent provides accent) {
            content()
        }
    }
}
