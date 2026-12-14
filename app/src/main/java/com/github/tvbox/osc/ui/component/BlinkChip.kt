package com.github.tvbox.osc.ui.component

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    count: Int = 0
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val interaction = remember { MutableInteractionSource() }
    val shape = BlinkShapes.Capsule
    val container = if (selected) {
        modifier
            .clip(shape)
            .background(BlinkColors.SelectedChip)
    } else {
        modifier
            .clip(shape)
            .background(BlinkColors.GhostFill)
            .border(BlinkComponent.BorderWidth, BlinkColors.Stroke, shape)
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
        Text(
            text = text,
            color = if (selected) BlinkColors.OnSelectedChip else BlinkColors.TextPrimary,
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
                    .background(if (selected) BlinkColors.OnSelectedChip else theme.accent)
            )
        }
    }
}
