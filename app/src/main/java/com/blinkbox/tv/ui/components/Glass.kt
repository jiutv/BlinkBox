package com.blinkbox.tv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import com.blinkbox.tv.ui.theme.BlinkDeep
import com.blinkbox.tv.ui.theme.BlinkInk
import com.blinkbox.tv.ui.theme.LocalAccent
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** 毛玻璃面板：直接叠在背景内容之上，产生实时的模糊与色彩折射。 */
fun Modifier.glass(
    hazeState: HazeState,
    strength: Float = 0.65f,
    shape: Shape = RoundedCornerShape(24.dp),
    borderAlpha: Float = 0.14f,
): Modifier = this
    .clip(shape)
    .hazeEffect(
        state = hazeState,
        style = HazeStyle(
            backgroundColor = Color(0xCC150F0A),
            tints = listOf(HazeTint(Color.White.copy(alpha = 0.04f + 0.08f * strength))),
            blurRadius = (16 + 20 * strength).dp,
            noiseFactor = 0.03f,
        ),
    )
    .border(1.dp, Color.White.copy(alpha = borderAlpha), shape)

/** 动态氛围光斑背景，壁纸可选。 */
@Composable
fun AmbientBackground(
    wallpaper: String,
    motion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val accent = LocalAccent.current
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
            .background(Brush.verticalGradient(listOf(BlinkInk, BlinkDeep, Color(0xFF0E0A07)))),
    ) {
        if (wallpaper.isNotBlank()) {
            AsyncImage(
                model = wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xCC05060A), Color(0xB305060A), Color(0xF205060A)),
                        ),
                    ),
            )
        }
        val screenWidth = LocalConfiguration.current.screenWidthDp.dp
        GlowBlob(
            color = accent.primary,
            size = 560.dp,
            position = Offset(screenWidth.value * 0.62f + drift * 60f, -120f + drift * 40f),
        )
        GlowBlob(
            color = accent.secondary,
            size = 480.dp,
            position = Offset(-140f - drift * 50f, 360.dp.value + drift * 70f),
        )
        GlowBlob(
            color = Color(0xFF5C3418),
            size = 620.dp,
            position = Offset(screenWidth.value * 0.35f, 600.dp.value - drift * 90f),
        )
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
                    colors = listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.value / 2f, size.value / 2f),
                    radius = size.value / 2f,
                ),
            ),
    )
}
