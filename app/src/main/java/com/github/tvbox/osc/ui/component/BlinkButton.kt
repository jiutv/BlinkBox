package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 页面左上角通用返回按钮 */
@Composable
fun BlinkBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "返回"
) {
    Box(
        modifier = modifier
            .size(BlinkComponent.TouchTarget)
            .clip(CircleShape)
            .background(BlinkColors.Glass)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = R.drawable.icon_back),
            contentDescription = contentDescription,
            tint = BlinkColors.TextPrimary,
            modifier = Modifier.size(BlinkComponent.IconGlyph)
        )
    }
}

enum class BlinkButtonStyle { Primary, Ghost, Text }

@Composable
fun BlinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BlinkButtonStyle = BlinkButtonStyle.Primary,
    enabled: Boolean = true,
    iconRes: Int? = null,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = BlinkDimens.Space20,
        vertical = BlinkDimens.Space12
    )
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val interaction = remember { MutableInteractionSource() }
    val shape = BlinkShapes.Capsule
    val styled = when (style) {
        BlinkButtonStyle.Primary -> modifier.brandGradientBackground(shape)
        BlinkButtonStyle.Ghost -> modifier
            .clip(shape)
            .background(BlinkColors.GhostFill)
            .border(BlinkComponent.BorderWidth, BlinkColors.Stroke, shape)
        BlinkButtonStyle.Text -> modifier.clip(shape)
    }
    val contentColor = when (style) {
        BlinkButtonStyle.Primary -> BlinkColors.OnBrand
        BlinkButtonStyle.Ghost -> BlinkColors.TextPrimary
        BlinkButtonStyle.Text -> theme.accent
    }
    Row(
        modifier = styled
            .defaultMinSize(minHeight = BlinkComponent.TouchTarget)
            .pressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = if (enabled) contentColor else BlinkColors.TextTertiary,
                modifier = Modifier.size(BlinkComponent.IconGlyph)
            )
        }
        Text(
            text = text,
            color = if (enabled) contentColor else BlinkColors.TextTertiary,
            style = typography.body.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
