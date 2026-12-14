package com.github.tvbox.osc.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

internal object BlinkComponent {
    val TouchTarget = 44.dp
    val BorderWidth = 1.dp
    val IconTile = 34.dp
    val IconTileRadius = 10.dp
    val IconGlyph = 18.dp
    val IconRow = 20.dp
    val ChipDot = 6.dp
    val ChipHeight = 32.dp
    val EpisodeWidth = 46.dp
    val EpisodeHeight = 34.dp
    val CardTitleGap = 6.dp
    val CardRadius = 16.dp
    val SkeletonMin = 0.30f
    val SkeletonMax = 0.70f
    const val SkeletonStatic = 0.5f
    val HeroHeight = 190.dp
    val SkeletonTitleHeight = 26.dp
    val SkeletonSubHeight = 13.dp
    val SkeletonButtonHeight = 44.dp
    val SkeletonChipHeight = 32.dp
    val SkeletonCaptionHeight = 11.dp
    val GlassBlur = 18.dp
    val SheetHandleWidth = 36.dp
    val SheetHandleHeight = 4.dp
    val SheetItemHeight = 48.dp
    val OsdPlaySize = 44.dp
    val OsdHeight = 46.dp
    val DockHeight = 58.dp
    val ContinueCoverWidth = 64.dp
    val ContinueCoverHeight = 86.dp
    val SettingRowHeight = 56.dp
    val SettingDividerIndent = 62.dp
    val SwitchTrackWidth = 44.dp
    val SwitchTrackHeight = 26.dp
    val SwitchThumb = 20.dp
    val SwitchInset = 3.dp
    val SectionBarWidth = 3.dp
    val SectionBarHeight = 12.dp
    val ThemeDialogWidth = 320.dp
    val ThemePreviewWidth = 84.dp
    val ThemePreviewHeight = 106.dp
    val ThemePreviewRadius = 12.dp
    val ThemePreviewBorder = 2.dp
    val SectionTitleSize = 12.sp
    val AccentSwatch = 56.dp
    val AccentSwatchColumn = 84.dp
    val BannerHeight = 400.dp
    val BannerCorner = 0.dp
    val BannerDot = 6.dp
    val BannerDotActiveWidth = 16.dp
    val BannerDotHeight = 4.dp
    const val BannerGradientStart = 0.38f
    const val BannerIntervalMs = 4000L
}

private const val GradientAngleDegrees = 120.0

internal fun brandBrush(colors: List<androidx.compose.ui.graphics.Color>, size: Size): Brush {
    val radians = Math.toRadians(GradientAngleDegrees)
    val dx = cos(radians).toFloat()
    val dy = sin(radians).toFloat()
    val span = max(size.width, size.height)
    val centerX = size.width / 2f
    val centerY = size.height / 2f
    return Brush.linearGradient(
        colors = colors,
        start = Offset(centerX - dx * span / 2f, centerY - dy * span / 2f),
        end = Offset(centerX + dx * span / 2f, centerY + dy * span / 2f)
    )
}

@Composable
internal fun Modifier.pressScale(interactionSource: InteractionSource): Modifier {
    val motion = LocalBlinkTheme.current.motion
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) motion.pressScale else 1f,
        animationSpec = motion.spec(),
        label = "blinkPressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** 品牌渐变底，仅用于主按钮 */
@Composable
internal fun Modifier.brandGradientBackground(shape: Shape = BlinkShapes.Capsule): Modifier {
    val gradient = LocalBlinkTheme.current.accentGradient
    return this
        .clip(shape)
        .drawWithCache {
            val brush = brandBrush(gradient, size)
            onDrawBehind { drawRect(brush) }
        }
}

/** 玻璃浮层：半透明底 + 1px 描边；API 31+ 且开关开启时叠加模糊 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = BlinkShapes.Capsule,
    content: @Composable BoxScope.() -> Unit
) {
    val blurEnabled = LocalBlinkTheme.current.blur
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .background(BlinkColors.Glass)
                .then(if (blurEnabled) Modifier.blur(BlinkComponent.GlassBlur) else Modifier)
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .border(BlinkComponent.BorderWidth, BlinkColors.Stroke, shape)
        )
        content()
    }
}
