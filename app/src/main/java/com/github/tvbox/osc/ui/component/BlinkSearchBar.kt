package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 搜索入口：全圆玻璃胶囊 */
@Composable
fun BlinkSearchBar(
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    val interaction = remember { MutableInteractionSource() }
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(BlinkComponent.TouchTarget),
        shape = BlinkShapes.Capsule
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BlinkComponent.TouchTarget)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = BlinkDimens.Space16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.icon_search),
                contentDescription = null,
                tint = BlinkColors.TextSecondary,
                modifier = Modifier.size(BlinkComponent.IconGlyph)
            )
            Text(
                text = placeholder,
                color = BlinkColors.TextTertiary,
                style = typography.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
