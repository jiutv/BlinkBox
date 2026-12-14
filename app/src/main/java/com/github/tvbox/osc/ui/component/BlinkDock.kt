package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

data class DockItem(val key: String, val label: String, val iconRes: Int)

/** 悬浮玻璃胶囊 Dock，选中项白 10% 底 */
@Composable
fun BlinkDock(
    items: List<DockItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(BlinkComponent.DockHeight),
        shape = BlinkShapes.Capsule
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BlinkComponent.DockHeight)
                .padding(horizontal = BlinkDimens.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space4)
        ) {
            items.forEach { item ->
                val selected = item.key == selectedKey
                val interaction = remember(item.key) { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(BlinkShapes.Capsule)
                        .then(
                            if (selected) Modifier.background(BlinkColors.SelectedDock) else Modifier
                        )
                        .pressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { onSelect(item.key) }
                        .padding(vertical = BlinkDimens.Space8),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space2)
                ) {
                    Icon(
                        painter = painterResource(id = item.iconRes),
                        contentDescription = item.label,
                        tint = if (selected) theme.accent else BlinkColors.TextSecondary,
                        modifier = Modifier.size(BlinkComponent.IconRow)
                    )
                    Text(
                        text = item.label,
                        color = if (selected) BlinkColors.TextPrimary else BlinkColors.TextSecondary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
