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
 * 全局主题背景：与「我的」设置页一致的乳白液态晨光渐变 + 四个柔和光斑，静态绘制。
 */
@Composable
fun ThemeBackdrop(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val base = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFF6EC),
                        Color(0xFFFCE9DE),
                        Color(0xFFF2E7FF),
                        Color(0xFFE9F5FF),
                        Color(0xFFFFEEF4)
                    ),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
                val glowPeach = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFB27E).copy(alpha = 0.62f), Color.Transparent),
                    center = Offset(w * 0.16f, h * 0.12f),
                    radius = w * 0.95f
                )
                val glowLilac = Brush.radialGradient(
                    colors = listOf(Color(0xFFB79AFF).copy(alpha = 0.50f), Color.Transparent),
                    center = Offset(w * 0.92f, h * 0.22f),
                    radius = w * 0.85f
                )
                val glowSky = Brush.radialGradient(
                    colors = listOf(Color(0xFF88D4FF).copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(w * 0.86f, h * 0.68f),
                    radius = w * 0.88f
                )
                val glowRose = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFA2C6).copy(alpha = 0.50f), Color.Transparent),
                    center = Offset(w * 0.12f, h * 0.88f),
                    radius = w * 0.85f
                )
                onDrawBehind {
                    drawRect(base)
                    drawRect(glowPeach)
                    drawRect(glowLilac)
                    drawRect(glowSky)
                    drawRect(glowRose)
                }
            }
    )
}
