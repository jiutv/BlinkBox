package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/**
 * 搜索框：全圆玻璃胶囊，左图标 + 占位文字，高约 44。
 *
 * 传入 [onValueChange] 时作为可直接输入的搜索框，否则只作为搜索入口。
 */
@Composable
fun BlinkSearchBar(
    placeholder: String,
    modifier: Modifier = Modifier,
    value: String = "",
    onValueChange: ((String) -> Unit)? = null,
    onSearch: () -> Unit = {},
    onClick: () -> Unit = {}
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val interaction = remember { MutableInteractionSource() }
    val editable = onValueChange != null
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
                .then(
                    if (editable) {
                        Modifier
                    } else {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onClick
                        )
                    }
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
            if (editable) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange ?: {},
                    singleLine = true,
                    textStyle = typography.body.copy(color = BlinkColors.TextPrimary),
                    cursorBrush = SolidColor(theme.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    color = BlinkColors.TextTertiary,
                                    style = typography.body,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    text = placeholder,
                    color = BlinkColors.TextTertiary,
                    style = typography.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (editable && value.isNotEmpty()) {
                Icon(
                    painter = painterResource(id = R.drawable.icon_clear),
                    contentDescription = "清空输入",
                    tint = BlinkColors.TextSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { onValueChange?.invoke("") }
                )
            }
        }
    }
}
