package com.github.tvbox.osc.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 内置主题包：只描述背景（渐变 + 光斑）与压暗程度，不改品牌色与排版。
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
        name = "深空",
        colors = listOf(Color(0xFF0A0C10), Color(0xFF0F1319)),
        glow = Color(0xFF1E3A5F),
        glowAlpha = 0.55f,
        accent = Color(0xFF22D3EE)
    )
    val Midnight = BlinkThemePack(
        id = 1,
        name = "午夜蓝",
        colors = listOf(Color(0xFF070B14), Color(0xFF0E1A2B), Color(0xFF101826)),
        glow = Color(0xFF1E4E8C),
        glowAlpha = 0.60f,
        accent = Color(0xFF5AA9FF)
    )
    val Graphite = BlinkThemePack(
        id = 2,
        name = "石墨",
        colors = listOf(Color(0xFF0B0D0F), Color(0xFF14171B)),
        glow = Color(0xFF2A2F36),
        glowAlpha = 0.50f,
        accent = Color(0xFFAEB6C2)
    )
    val Aurora = BlinkThemePack(
        id = 3,
        name = "极光暮",
        colors = listOf(Color(0xFF0A0C10), Color(0xFF141026), Color(0xFF0B1A24)),
        glow = Color(0xFF22D3EE),
        glowAlpha = 0.45f,
        secondGlow = Color(0xFFA78BFA),
        secondGlowAlpha = 0.40f,
        accent = Color(0xFF22D3EE)
    )
    val WarmFilm = BlinkThemePack(
        id = 4,
        name = "暖胶片",
        colors = listOf(Color(0xFF100D0A), Color(0xFF1A1410)),
        glow = Color(0xFFF5A524),
        glowAlpha = 0.45f,
        accent = Color(0xFFF5A524)
    )
    val PureBlack = BlinkThemePack(
        id = 5,
        name = "纯黑",
        colors = listOf(Color(0xFF000000), Color(0xFF050607)),
        glow = Color(0xFF000000),
        glowAlpha = 0f,
        accent = Color(0xFFE5E7EB)
    )

    val all = listOf(DeepSpace, Midnight, Graphite, Aurora, WarmFilm, PureBlack)

    fun of(id: Int): BlinkThemePack = all.getOrElse(id) { DeepSpace }
}
