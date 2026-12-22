package com.github.tvbox.osc.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 内置主题包：只区分浅色 / 深色两套液态玻璃底，色相由品牌色（强调色）驱动。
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
    val Light = BlinkThemePack(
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

    val Dark = BlinkThemePack(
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

    val all = listOf(Light, Dark)

    /** 兼容旧版本主题 id：0/1/3 归为浅色，2/4/5 归为深色 */
    fun of(id: Int): BlinkThemePack = when (id) {
        2, 4, 5 -> Dark
        else -> Light
    }
}
