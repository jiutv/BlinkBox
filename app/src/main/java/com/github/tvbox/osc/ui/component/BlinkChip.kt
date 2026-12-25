package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 分类筛选 chips：选中反白实心，未选中半透明 + 描边，可带数量点 */
@Composable
fun BlinkChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int = 0,
    /** 深色封面/视频背景上使用亮色文字与半透明玻璃底 */
    onDark: Boolean = false
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val interaction = remember { MutableInteractionSource() }
    val shape = if (onDark) BlinkShapes.Radius8 else BlinkShapes.Capsule
    val container = if (selected) {
        val base = modifier
            .clip(shape)
            .background(
                if (onDark) theme.accent.copy(alpha = 0.20f) else BlinkColors.SelectedChip
            )
        if (onDark) {
            base.border(BlinkComponent.BorderWidth, theme.accent.copy(alpha = 0.45f), shape)
        } else {
            base
        }
    } else {
        modifier
            .clip(shape)
            .background(if (onDark) Color.White.copy(alpha = 0.08f) else BlinkColors.GhostFill)
            .border(
                BlinkComponent.BorderWidth,
                if (onDark) Color.White.copy(alpha = 0.14f) else BlinkColors.Stroke,
                shape
            )
    }
    Row(
        modifier = container
            .defaultMinSize(minHeight = BlinkComponent.ChipHeight)
            .pressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space4)
    ) {
        val selectedTextColor = if (onDark) theme.accent else BlinkColors.OnSelectedChip
        val normalTextColor = if (onDark) Color.White.copy(alpha = 0.78f) else BlinkColors.TextPrimary
        Text(
            text = text,
            color = if (selected) selectedTextColor else normalTextColor,
            style = typography.sub.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            maxLines = 1
        )
        if (count > 0) {
            Box(
                modifier = Modifier
                    .size(BlinkComponent.ChipDot)
                    .clip(BlinkShapes.Capsule)
                    .background(if (selected) selectedTextColor else theme.accent)
            )
        }
    }
}

/**
 * 功能/筛选胶囊：选中时品牌色描边 + 品牌文字，未选中半透明底。
 *
 * 用于搜索源、视图切换、分源筛选等「开关型」轻量操作，
 * 与 [BlinkChip]（可反白实心、带数量点）区分。
 */
@Composable
fun BlinkFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = BlinkShapes.Capsule,
        color = if (selected) theme.accent.copy(alpha = BlinkDimens.TagAlpha) else BlinkColors.GhostFill,
        border = BorderStroke(
            BlinkDimens.Stroke,
            if (selected) theme.accent.copy(alpha = 0.45f) else BlinkColors.Stroke
        )
    ) {
        Text(
            text = text,
            color = if (selected) theme.accent else BlinkColors.TextPrimary,
            style = typography.caption,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.padding(
                horizontal = BlinkDimens.Space12,
                vertical = BlinkDimens.Space4
            )
        )
    }
}
