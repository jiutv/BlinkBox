package com.blinkbox.tv.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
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

/**
 * 全局色板：浅色 / 深色两套「云金」配色。
 * 组件统一通过 [BlinkTheme.colors] 读取，跟随全局主题设置即时切换。
 */
data class BlinkColors(
    /** 页面底色 */
    val ink: Color,
    /** 更深的底色 / 输入框底 */
    val deep: Color,
    /** 卡片 / 浮层表面 */
    val surface: Color,
    /** 主文字 */
    val text: Color,
    /** 次要文字 */
    val muted: Color,
    /** 叠在页面底色上的微高光 */
    val overlay: Color,
    /** 卡片 / 输入框底色 */
    val card: Color,
    /** 分隔线 / 卡片描边 */
    val line: Color,
    /** 开关选中色（AVBox 风格的暖棕 / 深色的暖橙） */
    val switchOn: Color,
    /** 开关关闭轨道色 */
    val switchOff: Color,
    val isDark: Boolean,
)

/** AVBox 风格暖棕浅色：比之前更深、更暖，文字对比度拉满。 */
val LightBlinkColors = BlinkColors(
    ink = Color(0xFFF2E4D4),
    deep = Color(0xFFE5D2BE),
    surface = Color(0xFFFFFBF3),
    text = Color(0xFF3D2A1F),
    muted = Color(0xFF8B7465),
    overlay = Color(0xFFFFFBF3),
    card = Color(0xFFFFFBF3),
    line = Color(0xFF3D2A1F),
    switchOn = Color(0xFF8B6339),
    switchOff = Color(0xFFE6D9CA),
    isDark = false,
)

val DarkBlinkColors = BlinkColors(
    ink = BlinkInk,
    deep = BlinkDeep,
    surface = BlinkSurface,
    text = BlinkText,
    muted = BlinkMuted,
    overlay = Color.White,
    card = Color(0x0DFFFFFF),
    line = Color.White,
    switchOn = BlinkOrange,
    switchOff = Color(0x22FFFFFF),
    isDark = true,
)

val LocalBlinkColors = staticCompositionLocalOf { DarkBlinkColors }

object BlinkTheme {
    val colors: BlinkColors
        @Composable
        @ReadOnlyComposable
        get() = LocalBlinkColors.current
}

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

// ── 自定义色卡滑杆用的色相工具 ──
fun Color.hueDegrees(): Float = toHsl().h

fun hueToColor(hue: Float, saturation: Float = 0.72f, lightness: Float = 0.62f): Color =
    hslToColor(hue, saturation, lightness)

fun Color.toHexString(): String = String.format(
    java.util.Locale.US,
    "#%02X%02X%02X",
    (red * 255f).toInt().coerceIn(0, 255),
    (green * 255f).toInt().coerceIn(0, 255),
    (blue * 255f).toInt().coerceIn(0, 255),
)

// Hex → Color（#RRGGBB 或 #AARRGGBB 或不带 #）
fun String.toColorSafe(): Color? {
    val hex = trimStart('#')
    val fullHex = when (hex.length) {
        6 -> "FF$hex"
        8 -> hex
        else -> return null
    }
    // 8 位 ARGB 转 Int 会越界（如 FFFF6B6B），必须按 Long 解析后截断
    return runCatching { Color(fullHex.toLong(16).toInt()) }.getOrNull()
}

val LocalAccent = staticCompositionLocalOf { AccentPalettes.first() }

private val darkScheme = darkColorScheme(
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

private val lightScheme = lightColorScheme(
    primary = Color(0xFF8B6339),
    onPrimary = Color(0xFFFFFBF3),
    secondary = Color(0xFFB87E4A),
    background = LightBlinkColors.ink,
    onBackground = LightBlinkColors.text,
    surface = LightBlinkColors.surface,
    onSurface = LightBlinkColors.text,
    surfaceVariant = LightBlinkColors.deep,
    onSurfaceVariant = LightBlinkColors.muted,
)

@Composable
fun BlinkBoxTheme(settings: AppSettings, content: @Composable () -> Unit) {
    // 全局主题：AUTO 跟随系统，LIGHT / DARK 强制
    val dark = when (settings.playerTheme.uppercase()) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = if (dark) DarkBlinkColors else LightBlinkColors
    // ── 动态 accent palette：预设 or 自定义 Harmony ──
    val accent = when {
        settings.useCustomAccent && settings.customPrimaryHex != null -> {
            val base = settings.customPrimaryHex.toColorSafe() ?: AccentPalettes.first().primary
            val harmony = try { Harmony.valueOf(settings.customHarmony) } catch (_: Exception) { Harmony.MONO }
            base.buildPalette(harmony)
        }
        else -> AccentPalettes[settings.accentIndex.coerceIn(0, AccentPalettes.lastIndex)]
    }
    MaterialTheme(
        colorScheme = if (dark) darkScheme else lightScheme,
        typography = MaterialTheme.typography,
    ) {
        CompositionLocalProvider(
            LocalAccent provides accent,
            LocalBlinkColors provides colors,
        ) {
            content()
        }
    }
}
