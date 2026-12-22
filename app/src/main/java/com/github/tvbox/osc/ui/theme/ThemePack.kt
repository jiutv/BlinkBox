package com.github.tvbox.osc.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 内置主题包：只描述乳白玻璃背景（渐变 + 光斑）与压暗程度，不改品牌色与排版。
 */
data class BlinkThemePack(
    val id: Int,
    val name: String,
    val colors: List<Color>,
    val glow: Color,
    val glowAlpha: Float,
    val secondGlow: Color? = null,
    val secondGlowAlpha: Float = 0f,
    val accent: Color,
    val dark: Boolean = false
)

object BlinkThemePacks {
    val DeepSpace = BlinkThemePack(
        id = 0,
        name = "晨光奶白",
        colors = listOf(
            Color(0xFFFFF6EC),
            Color(0xFFFCE9DE),
            Color(0xFFF2E7FF),
            Color(0xFFE9F5FF),
            Color(0xFFFFEEF4)
        ),
        glow = Color(0xFFFFB27E),
        glowAlpha = 0.62f,
        secondGlow = Color(0xFF88D4FF),
        secondGlowAlpha = 0.55f,
        accent = Color(0xFF9C7CFF)
    )
    val Midnight = BlinkThemePack(
        id = 1,
        name = "晴空蓝",
        colors = listOf(
            Color(0xFFF4FAFF),
            Color(0xFFE7F2FF),
            Color(0xFFEFE9FF),
            Color(0xFFF8F1FF)
        ),
        glow = Color(0xFF9CC8FF),
        glowAlpha = 0.58f,
        secondGlow = Color(0xFFC4B5FD),
        secondGlowAlpha = 0.45f,
        accent = Color(0xFF5B9DFF)
    )
    val Graphite = BlinkThemePack(
        id = 2,
        name = "深海夜色",
        colors = listOf(
            Color(0xFF0E1218),
            Color(0xFF151B26),
            Color(0xFF101720)
        ),
        glow = Color(0xFF3B6EA5),
        glowAlpha = 0.55f,
        secondGlow = Color(0xFF9C7CFF),
        secondGlowAlpha = 0.35f,
        accent = Color(0xFF8AB4FF),
        dark = true
    )
    val Aurora = BlinkThemePack(
        id = 3,
        name = "紫霞晨雾",
        colors = listOf(
            Color(0xFFF8F0FF),
            Color(0xFFFDE9F2),
            Color(0xFFEAF4FF),
            Color(0xFFFFF1F7)
        ),
        glow = Color(0xFFC4A5FF),
        glowAlpha = 0.60f,
        secondGlow = Color(0xFFFF9EC4),
        secondGlowAlpha = 0.50f,
        accent = Color(0xFF9C7CFF)
    )
    val WarmFilm = BlinkThemePack(
        id = 4,
        name = "暮紫夜空",
        colors = listOf(
            Color(0xFF120F1C),
            Color(0xFF1B1428),
            Color(0xFF101A26)
        ),
        glow = Color(0xFF8B5CF6),
        glowAlpha = 0.50f,
        secondGlow = Color(0xFFFF7EB6),
        secondGlowAlpha = 0.32f,
        accent = Color(0xFFB794FF),
        dark = true
    )
    val PureBlack = BlinkThemePack(
        id = 5,
        name = "玄夜纯黑",
        colors = listOf(
            Color(0xFF06070A),
            Color(0xFF0C0E13)
        ),
        glow = Color(0xFF2B3445),
        glowAlpha = 0.50f,
        secondGlow = Color(0xFF9C7CFF),
        secondGlowAlpha = 0.18f,
        accent = Color(0xFF9CA3AF),
        dark = true
    )

    val all = listOf(DeepSpace, Midnight, Graphite, Aurora, WarmFilm, PureBlack)

    fun of(id: Int): BlinkThemePack = all.getOrElse(id) { DeepSpace }
}
