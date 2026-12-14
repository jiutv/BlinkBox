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
 * 主题背景：渐变底 + 径向光斑，静态绘制，不参与动画。
 */
@Composable
fun ThemeBackdrop(modifier: Modifier = Modifier) {
    val pack = LocalBlinkTheme.current.pack
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val span = size.maxDimension.coerceAtLeast(1f)
                val base = Brush.linearGradient(
                    colors = pack.colors,
                    start = Offset.Zero,
                    end = Offset(size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                )
                val glow = Brush.radialGradient(
                    colors = listOf(pack.glow.copy(alpha = pack.glowAlpha), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.12f),
                    radius = span * 0.55f
                )
                val second = pack.secondGlow
                    ?.takeIf { pack.secondGlowAlpha > 0f }
                    ?.let {
                        Brush.radialGradient(
                            colors = listOf(it.copy(alpha = pack.secondGlowAlpha), Color.Transparent),
                            center = Offset(size.width * 0.12f, size.height * 0.78f),
                            radius = span * 0.50f
                        )
                    }
                onDrawBehind {
                    drawRect(base)
                    if (pack.glowAlpha > 0f) drawRect(glow)
                    second?.let { drawRect(it) }
                }
            }
    )
}
