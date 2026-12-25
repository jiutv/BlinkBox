package com.github.tvbox.osc.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.MotionSpec

private const val SKELETON_PULSE_MS = 900

/** 微光骨架块；精简动效下无脉冲，关闭动效后静止 */
@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = BlinkShapes.Radius12
) {
    val motion = LocalBlinkTheme.current.motion
    val alpha = if (motion.level == 2) {
        BlinkComponent.SkeletonStatic
    } else {
        val transition = rememberInfiniteTransition(label = "blinkSkeleton")
        val pulsed by transition.animateFloat(
            initialValue = BlinkComponent.SkeletonMin,
            targetValue = BlinkComponent.SkeletonMax,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = SKELETON_PULSE_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "blinkSkeletonAlpha"
        )
        pulsed
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(BlinkColors.OverlayElevated.copy(alpha = alpha))
    )
}

/** 首页骨架：hero + chips + 3×3 卡片 */
@Composable
fun HomeSkeleton(
    modifier: Modifier = Modifier,
    columns: Int = 3,
    rows: Int = 3
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = BlinkDimens.PageHorizontal),
        verticalArrangement = Arrangement.spacedBy(BlinkDimens.ModuleGap)
    ) {
        SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(BlinkComponent.HeroHeight),
            shape = PosterCorner
        )
        Row(horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)) {
            repeat(3) {
                SkeletonBox(
                    modifier = Modifier
                        .weight(1f)
                        .height(BlinkComponent.SkeletonChipHeight),
                    shape = BlinkShapes.Capsule
                )
            }
        }
        PosterSkeletonGrid(columns = columns, rows = rows)
    }
}

/** 海报网格骨架 */
@Composable
fun PosterSkeletonGrid(
    modifier: Modifier = Modifier,
    columns: Int = 3,
    rows: Int = 3
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGapLarge)
    ) {
        repeat(rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)) {
                repeat(columns) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
                    ) {
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(PosterAspectRatio),
                            shape = PosterCorner
                        )
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .height(BlinkComponent.SkeletonCaptionHeight),
                            shape = RoundedCornerShape(percent = 50)
                        )
                    }
                }
            }
        }
    }
}

/** 详情骨架：背景海报 + 底部玻璃面板 */
@Composable
fun DetailSkeleton(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF14110F))
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(BlinkDimens.PageHorizontal),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
        ) {
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(BlinkComponent.SkeletonTitleHeight),
                shape = BlinkShapes.Radius8
            )
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth(0.4f)
                    .height(BlinkComponent.SkeletonSubHeight),
                shape = BlinkShapes.Radius8
            )
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BlinkComponent.SkeletonButtonHeight),
                shape = BlinkShapes.Capsule
            )
            Row(horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)) {
                repeat(4) {
                    SkeletonBox(
                        modifier = Modifier
                            .weight(1f)
                            .height(BlinkComponent.EpisodeHeight),
                        shape = BlinkShapes.Radius8
                    )
                }
            }
        }
    }
}
