package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.blinkbox.tv.ui.theme.BlinkTheme
import com.blinkbox.tv.ui.theme.LocalAccent
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** 毛玻璃面板：accent-tinted，跟随全局浅色 / 深色主题。 */
fun Modifier.glass(
    hazeState: HazeState,
    strength: Float = 0.65f,
    shape: Shape = RoundedCornerShape(24.dp),
    borderAlpha: Float = 0.14f,
    accent: Color = Color.Unspecified,
    dark: Boolean = true,
): Modifier {
    val panelColor = if (dark) Color(0xCC120D08) else Color(0xFAFFF9F3)
    val tintColor = if (dark) Color.White else Color(0xFF3B2C24)
    return this
        .clip(shape)
        .hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = panelColor,
                tints = buildList {
                    add(HazeTint(tintColor.copy(alpha = 0.03f + 0.07f * strength)))
                    if (accent != Color.Unspecified) {
                        add(HazeTint(accent.copy(alpha = 0.08f + 0.06f * strength)))
                    }
                },
                blurRadius = (16 + 22 * strength).dp,
                noiseFactor = 0.035f,
            ),
        )
        .border(1.dp, tintColor.copy(alpha = borderAlpha), shape)
}

/**
 * 页面背景：
 * - 浅色：纯净米色底，不画光斑，和播放页保持一致，文字对比度稳定；
 * - 深色：保留 accent 氛围光斑；
 * - 设置壁纸时统一压一层底色蒙层，保证文字可读。
 */
@Composable
fun AmbientBackground(
    wallpaper: String,
    motion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val accent = LocalAccent.current
    val colors = BlinkTheme.colors
    // ✅ accent 切换时 blob 颜色平滑过渡（280ms ease）
    val primary by animateColorAsState(
        targetValue = accent.primary,
        animationSpec = tween(280),
        label = "bg-primary",
    )
    val secondary by animateColorAsState(
        targetValue = accent.secondary,
        animationSpec = tween(280),
        label = "bg-secondary",
    )
    val transition = rememberInfiniteTransition(label = "ambient")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (motion) 1f else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "drift",
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.ink),
    ) {
        if (wallpaper.isNotBlank()) {
            AsyncImage(
                model = wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 浅色下不要光斑：大面积亮光会让背景过曝、文字发灰
        if (colors.isDark) {
            val screenWidth = LocalConfiguration.current.screenWidthDp.dp
            GlowBlob(
                color = primary,
                size = 720.dp,
                position = Offset(screenWidth.value * 0.65f + drift * 60f, 200f + drift * 40f),
            )
            GlowBlob(
                color = secondary,
                size = 540.dp,
                position = Offset(-120f - drift * 50f, 580f + drift * 70f),
            )
            GlowBlob(
                color = primary.copy(alpha = 0.7f),
                size = 640.dp,
                position = Offset(screenWidth.value * 0.35f, 900f - drift * 90f),
            )
        }

        // 壁纸可读性蒙层：浅色压米白，深色压暖黑
        if (wallpaper.isNotBlank()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            if (colors.isDark) {
                                listOf(
                                    colors.ink.copy(alpha = 0.55f),
                                    colors.ink.copy(alpha = 0.25f),
                                    colors.ink.copy(alpha = 0.60f),
                                )
                            } else {
                                listOf(
                                    colors.ink.copy(alpha = 0.82f),
                                    colors.ink.copy(alpha = 0.74f),
                                    colors.ink.copy(alpha = 0.86f),
                                )
                            },
                        ),
                    ),
            )
        }

        content()
    }
}

@Composable
private fun GlowBlob(color: Color, size: Dp, position: Offset) {
    Box(
        Modifier
            .offset(x = position.x.dp, y = position.y.dp)
            .size(size)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.38f),
                        color.copy(alpha = 0.14f),
                        color.copy(alpha = 0.04f),
                        Color.Transparent,
                    ),
                    center = Offset(size.value / 2f, size.value / 2f),
                    radius = size.value / 2f,
                ),
            ),
    )
}
