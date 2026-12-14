package com.github.tvbox.osc.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/**
 * 设置页专用强调色：跟随当前主题推荐色，未设置时回落到全局品牌色。
 */
val LocalSettingsAccent = compositionLocalOf<Color?> { null }

/**
 * 设置行：图标块 + 标题 + 「当前值 · 说明」，右侧箭头或开关。
 *
 * 当前值与说明放在第二行，避免标题与取值挤在一行被省略。
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    subtitle: String? = null,
    iconRes: Int? = null,
    iconTint: Color? = null,
    onClick: (() -> Unit)? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    showDivider: Boolean = true
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val accent = LocalSettingsAccent.current ?: theme.accent
    val detail = listOfNotNull(
        value?.takeIf { it.isNotEmpty() },
        subtitle?.takeIf { it.isNotEmpty() }
    ).joinToString(" · ")
    val clickable = onClick != null || onCheckedChange != null
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (clickable) {
                        Modifier.clickable { onClick?.invoke() ?: onCheckedChange?.invoke(!(checked ?: false)) }
                    } else {
                        Modifier
                    }
                )
                .heightIn(min = BlinkComponent.SettingRowHeight)
                .padding(horizontal = BlinkDimens.Space16, vertical = BlinkDimens.Space8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (iconRes != null) {
                Box(
                    modifier = Modifier
                        .size(BlinkComponent.IconTile)
                        .clip(RoundedCornerShape(BlinkComponent.IconTileRadius))
                        .background((iconTint ?: accent).copy(alpha = BlinkDimens.IconTileAlpha)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = null,
                        tint = iconTint ?: accent,
                        modifier = Modifier.size(BlinkComponent.IconGlyph)
                    )
                }
                Box(modifier = Modifier.size(BlinkDimens.Space12))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = BlinkColors.TextPrimary,
                    style = typography.sub.copy(
                        color = BlinkColors.TextPrimary,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (detail.isNotEmpty()) {
                    Text(
                        text = detail,
                        color = BlinkColors.TextSecondary,
                        style = typography.caption.copy(color = BlinkColors.TextSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = BlinkDimens.Space2)
                    )
                }
            }
            Box(modifier = Modifier.size(BlinkDimens.Space12))
            when {
                checked != null && onCheckedChange != null -> BlinkSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    accent = accent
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
        if (showDivider) {
            Box(
                modifier = Modifier
                    .padding(start = BlinkComponent.SettingDividerIndent)
                    .fillMaxWidth()
                    .height(BlinkDimens.Stroke)
                    .background(BlinkColors.Divider)
            )
        }
    }
}

/** 令牌化开关：开启为品牌色轨道 + 品牌色圆点 */
@Composable
private fun BlinkSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, accent: Color) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) accent.copy(alpha = 0.45f) else BlinkColors.GhostFill,
        animationSpec = LocalBlinkTheme.current.motion.spec(),
        label = "switchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) accent else BlinkColors.TextSecondary,
        animationSpec = LocalBlinkTheme.current.motion.spec(),
        label = "switchThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) {
            BlinkComponent.SwitchTrackWidth - BlinkComponent.SwitchThumb - BlinkComponent.SwitchInset
        } else {
            BlinkComponent.SwitchInset
        },
        animationSpec = LocalBlinkTheme.current.motion.spec(),
        label = "switchOffset"
    )
    Box(
        modifier = Modifier
            .size(width = BlinkComponent.SwitchTrackWidth, height = BlinkComponent.SwitchTrackHeight)
            .clip(BlinkShapes.Capsule)
            .background(trackColor)
            .border(
                width = BlinkDimens.Stroke,
                color = if (checked) accent.copy(alpha = 0.55f) else BlinkColors.Stroke,
                shape = BlinkShapes.Capsule
            )
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(BlinkComponent.SwitchThumb)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

/** 设置分组标题：品牌色竖条 + 弱文字 */
@Composable
fun SettingsSectionTitle(text: String, modifier: Modifier = Modifier) {
    val typography = LocalBlinkTypography.current
    Row(
        modifier = modifier.padding(
            start = BlinkDimens.Space4,
            top = BlinkDimens.Space24,
            bottom = BlinkDimens.Space8
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = BlinkComponent.SectionBarWidth, height = BlinkComponent.SectionBarHeight)
                .clip(BlinkShapes.Capsule)
                .background(LocalBlinkTheme.current.accent)
        )
        Box(modifier = Modifier.size(BlinkDimens.Space8))
        Text(
            text = text,
            color = BlinkColors.TextSecondary,
            style = typography.caption.copy(
                fontSize = BlinkComponent.SectionTitleSize,
                fontWeight = FontWeight.Medium,
                color = BlinkColors.TextSecondary
            )
        )
    }
}
