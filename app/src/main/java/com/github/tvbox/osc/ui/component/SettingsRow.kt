package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 设置行：彩色图标方块 + 标题 + 副标题 + 右侧箭头或开关 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconRes: Int? = null,
    onClick: (() -> Unit)? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(BlinkShapes.Radius12)
            .clickable(enabled = onClick != null || onCheckedChange != null) {
                onClick?.invoke() ?: onCheckedChange?.invoke(!(checked ?: false))
            }
            .defaultMinSize(minHeight = BlinkComponent.TouchTarget)
            .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
    ) {
        if (iconRes != null) {
            Box(
                modifier = Modifier
                    .size(BlinkComponent.IconTile)
                    .clip(BlinkShapes.Radius12)
                    .background(theme.accent.copy(alpha = BlinkDimens.TagAlpha)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = theme.accent,
                    modifier = Modifier.size(BlinkComponent.IconGlyph)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space2)
        ) {
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                style = typography.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    color = BlinkColors.TextTertiary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        when {
            checked != null && onCheckedChange != null -> Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BlinkColors.OnBrand,
                    checkedTrackColor = theme.accent,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = BlinkColors.TextSecondary,
                    uncheckedTrackColor = BlinkColors.OverlayElevated,
                    uncheckedBorderColor = BlinkColors.Stroke
                )
            )

            onClick != null -> Icon(
                painter = painterResource(id = R.drawable.icon_chevron_down),
                contentDescription = null,
                tint = BlinkColors.TextTertiary,
                modifier = Modifier
                    .size(BlinkComponent.IconGlyph)
                    .rotate(-90f)
            )
        }
    }
}

/** 设置分组标题 */
@Composable
fun SettingsSectionTitle(text: String, modifier: Modifier = Modifier) {
    val typography = LocalBlinkTypography.current
    Text(
        text = text,
        color = BlinkColors.TextTertiary,
        style = typography.caption,
        modifier = modifier.padding(
            start = BlinkDimens.Space12,
            top = BlinkDimens.Space16,
            bottom = BlinkDimens.Space8
        )
    )
}
