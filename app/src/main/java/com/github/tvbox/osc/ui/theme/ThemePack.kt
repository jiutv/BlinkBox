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
    val accent: Color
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
        name = "燕麦奶",
        colors = listOf(
            Color(0xFFFBF8F3),
            Color(0xFFF3EEE7),
            Color(0xFFF8F2EB)
        ),
        glow = Color(0xFFD8C7B8),
        glowAlpha = 0.55f,
        secondGlow = Color(0xFFFFD9B8),
        secondGlowAlpha = 0.40f,
        accent = Color(0xFFA8A29E)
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
        name = "暖桃胶片",
        colors = listOf(
            Color(0xFFFFF4E8),
            Color(0xFFFFE7D6),
            Color(0xFFFFEFE4),
            Color(0xFFFDEFE9)
        ),
        glow = Color(0xFFFFB27E),
        glowAlpha = 0.65f,
        secondGlow = Color(0xFFFFD1A6),
        secondGlowAlpha = 0.50f,
        accent = Color(0xFFF59E0B)
    )
    val PureBlack = BlinkThemePack(
        id = 5,
        name = "纯白柔光",
        colors = listOf(
            Color(0xFFFFFFFF),
            Color(0xFFFAF7F5),
            Color(0xFFF5F0EC)
        ),
        glow = Color(0xFFFFFFFF),
        glowAlpha = 0f,
        secondGlow = Color(0xFFFFE9DA),
        secondGlowAlpha = 0.35f,
        accent = Color(0xFF9CA3AF)
    )

    val all = listOf(DeepSpace, Midnight, Graphite, Aurora, WarmFilm, PureBlack)

    fun of(id: Int): BlinkThemePack = all.getOrElse(id) { DeepSpace }
}
