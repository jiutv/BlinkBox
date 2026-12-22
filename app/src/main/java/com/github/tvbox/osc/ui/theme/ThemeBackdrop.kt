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
 * 主题背景：乳白液态渐变底 + 多个柔和光斑，静态绘制，不参与动画。
 */
@Composable
fun ThemeBackdrop(modifier: Modifier = Modifier) {
    val pack = LocalBlinkTheme.current.pack
    val accent = LocalBlinkTheme.current.accent
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val span = maxOf(w, h)
                val base = Brush.linearGradient(
                    colors = pack.colors,
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
                val glow = Brush.radialGradient(
                    colors = listOf(pack.glow.copy(alpha = pack.glowAlpha), Color.Transparent),
                    center = Offset(w * 0.16f, h * 0.12f),
                    radius = span * 0.62f
                )
                val second = pack.secondGlow
                    ?.takeIf { pack.secondGlowAlpha > 0f }
                    ?.let {
                        Brush.radialGradient(
                            colors = listOf(it.copy(alpha = pack.secondGlowAlpha), Color.Transparent),
                            center = Offset(w * 0.86f, h * 0.68f),
                            radius = span * 0.58f
                        )
                    }
                val accentGlow = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(w * 0.92f, h * 0.16f),
                    radius = span * 0.50f
                )
                val roseGlow = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFA2C6).copy(alpha = 0.38f), Color.Transparent),
                    center = Offset(w * 0.10f, h * 0.88f),
                    radius = span * 0.55f
                )
                onDrawBehind {
                    drawRect(base)
                    if (pack.glowAlpha > 0f) drawRect(glow)
                    second?.let { drawRect(it) }
                    drawRect(accentGlow)
                    drawRect(roseGlow)
                }
            }
    )
}
