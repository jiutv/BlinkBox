package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

data class DockItem(val key: String, val label: String, val iconRes: Int)

/** 乳白色悬浮玻璃胶囊 Dock，选中项白色高亮胶囊 */
@Composable
fun BlinkDock(
    items: List<DockItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(BlinkComponent.DockHeight)
            .shadow(16.dp, shape)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        BlinkColors.DockBg,
                        BlinkColors.Card,
                        BlinkColors.DockBg
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(BlinkColors.Stroke, BlinkColors.Stroke.copy(alpha = 0.6f))
                ),
                shape = shape
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val selected = item.key == selectedKey
                val itemShape = RoundedCornerShape(24.dp)
                val interaction = remember(item.key) { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(itemShape)
                        .then(
                            if (selected) {
                                Modifier
                                    .background(BlinkColors.DockHighlight)
                                    .border(1.dp, BlinkColors.Stroke, itemShape)
                            } else {
                                Modifier
                            }
                        )
                        .pressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { onSelect(item.key) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(id = item.iconRes),
                        contentDescription = item.label,
                        tint = if (selected) BlinkColors.TextPrimary else BlinkColors.TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = item.label,
                        color = if (selected) BlinkColors.TextPrimary else BlinkColors.TextSecondary,
                        style = typography.caption.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}
