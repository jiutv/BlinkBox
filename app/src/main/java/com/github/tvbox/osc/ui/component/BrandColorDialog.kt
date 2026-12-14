package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import com.github.tvbox.osc.ui.theme.BlinkAccent
import com.github.tvbox.osc.ui.theme.BlinkAccents
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 品牌色选择器：3 列色卡 + 自定义色值 */
@Composable
fun BrandColorDialog(
    current: Int,
    customHex: String,
    onPick: (Int) -> Unit,
    onPickCustom: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    var hexInput by remember { mutableStateOf(customHex) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(BlinkComponent.ThemeDialogWidth)
                .clip(BlinkShapes.Dialog)
                .background(BlinkColors.Overlay)
                .border(BlinkComponent.BorderWidth, BlinkColors.Stroke, BlinkShapes.Dialog)
                .padding(BlinkDimens.Space20)
        ) {
            Text(
                text = "品牌色",
                color = BlinkColors.TextPrimary,
                style = typography.body.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = "用于按钮、开关与图标强调",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier.padding(top = BlinkDimens.Space4)
            )
            Spacer(modifier = Modifier.height(BlinkDimens.Space16))
            BlinkAccents.all.chunked(3).forEachIndexed { index, row ->
                if (index > 0) Spacer(modifier = Modifier.height(BlinkDimens.Space12))
                Row(horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)) {
                    row.forEach { accent ->
                        AccentSwatchItem(
                            accent = accent,
                            selected = accent.id == current,
                            onClick = { onPick(accent.id) }
                        )
                    }
                    repeat(3 - row.size) {
                        Spacer(modifier = Modifier.width(BlinkComponent.AccentSwatchColumn))
                    }
                }
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space16))
            Text(
                text = "自定义色值",
                color = BlinkColors.TextTertiary,
                style = typography.caption
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = BlinkDimens.Space4),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val valid = BlinkAccents.parseHex(hexInput) != null
                BasicTextField(
                    value = hexInput,
                    onValueChange = { hexInput = it.take(7) },
                    singleLine = true,
                    textStyle = typography.sub.copy(color = BlinkColors.TextPrimary),
                    cursorBrush = SolidColor(theme.accent),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.fillMaxWidth()) {
                            if (hexInput.isEmpty()) {
                                Text(
                                    text = "#RRGGBB",
                                    color = BlinkColors.TextTertiary,
                                    style = typography.sub
                                )
                            }
                            innerTextField()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "应用",
                    color = if (valid) theme.accent else BlinkColors.TextTertiary,
                    style = typography.sub.copy(fontWeight = FontWeight.Medium),
                    modifier = Modifier
                        .padding(start = BlinkDimens.Space12)
                        .clickable(enabled = valid) { onPickCustom(hexInput) }
                )
            }
        }
    }
}

@Composable
private fun AccentSwatchItem(accent: BlinkAccent, selected: Boolean, onClick: () -> Unit) {
    val typography = LocalBlinkTypography.current
    Column(
        modifier = Modifier
            .width(BlinkComponent.AccentSwatchColumn)
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val brush = if (accent.id == BlinkAccents.ID_FOLLOW_POSTER) {
            Brush.linearGradient(listOf(BlinkAccents.Cyan.color, BlinkAccents.Purple.color))
        } else {
            SolidColor(accent.color)
        }
        Box(
            modifier = Modifier
                .size(BlinkComponent.AccentSwatch)
                .clip(CircleShape)
                .background(brush)
                .border(
                    width = if (selected) BlinkComponent.ThemePreviewBorder else BlinkComponent.BorderWidth,
                    color = if (selected) BlinkColors.TextPrimary else BlinkColors.Stroke,
                    shape = CircleShape
                )
        )
        Text(
            text = accent.name,
            color = if (selected) BlinkColors.TextPrimary else BlinkColors.TextSecondary,
            style = typography.caption,
            modifier = Modifier.padding(top = BlinkDimens.Space4)
        )
    }
}
