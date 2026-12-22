package com.github.tvbox.osc.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * 主题背景：浅/深两套乳白液态渐变底，光斑颜色跟随品牌色变化。
 */
@Composable
fun ThemeBackdrop(modifier: Modifier = Modifier) {
    val theme = LocalBlinkTheme.current
    val pack = theme.pack
    val gradient = theme.accentGradient
    val accentA = gradient.getOrElse(0) { theme.accent }
    val accentB = gradient.getOrElse(1) { theme.accent }
    val accentC = gradient.getOrElse(2) { BlinkColors.BrandSecondary }
    val glowAlpha = if (pack.dark) 0.36f else 0.46f
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val base = Brush.linearGradient(
                    colors = pack.colors,
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
                val glowA = Brush.radialGradient(
                    colors = listOf(accentA.copy(alpha = glowAlpha), Color.Transparent),
                    center = Offset(w * 0.16f, h * 0.12f),
                    radius = w * 0.95f
                )
                val glowB = Brush.radialGradient(
                    colors = listOf(accentB.copy(alpha = glowAlpha), Color.Transparent),
                    center = Offset(w * 0.90f, h * 0.22f),
                    radius = w * 0.85f
                )
                val glowC = Brush.radialGradient(
                    colors = listOf(accentC.copy(alpha = glowAlpha), Color.Transparent),
                    center = Offset(w * 0.86f, h * 0.68f),
                    radius = w * 0.88f
                )
                val glowD = Brush.radialGradient(
                    colors = listOf(accentA.copy(alpha = glowAlpha * 0.85f), Color.Transparent),
                    center = Offset(w * 0.12f, h * 0.88f),
                    radius = w * 0.85f
                )
                onDrawBehind {
                    drawRect(base)
                    drawRect(glowA)
                    drawRect(glowB)
                    drawRect(glowC)
                    drawRect(glowD)
                }
            }
    )
}
