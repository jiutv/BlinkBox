package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 强调标签（如 4K）：仅强调标签使用品牌色 */
@Composable
fun Tag(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    Box(
        modifier = modifier
            .clip(BlinkShapes.Capsule)
            .background(if (highlighted) theme.accent.copy(alpha = BlinkDimens.TagAlpha) else BlinkColors.Scrim)
            .border(
                BlinkComponent.BorderWidth,
                if (highlighted) theme.accent else Color.White.copy(alpha = 0.24f),
                BlinkShapes.Capsule
            )
            .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space2),
    ) {
        Text(
            text = text,
            color = if (highlighted) theme.accent else Color.White,
            style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1
        )
    }
}

/** 3dp 圆角细进度条 */
@Composable
fun BlinkProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = BlinkDimens.ProgressHeight,
    trackColor: androidx.compose.ui.graphics.Color = BlinkColors.OverlayElevated
) {
    val theme = LocalBlinkTheme.current
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(shape)
                .background(theme.accent)
        )
    }
}

/** 选集 chip：46x34、8dp 圆角，当前集品牌色 14% 底 + 品牌描边 */
@Composable
fun EpisodeChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val shape = BlinkShapes.Radius8
    Box(
        modifier = modifier
            .height(BlinkComponent.EpisodeHeight)
            .clip(shape)
            .background(if (selected) theme.accent.copy(alpha = BlinkDimens.TagAlpha) else BlinkColors.GhostFill)
            .border(
                BlinkComponent.BorderWidth,
                if (selected) theme.accent else BlinkColors.Stroke,
                shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = BlinkDimens.Space12),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) theme.accent else BlinkColors.TextPrimary,
            style = typography.sub.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            maxLines = 1
        )
    }
}
