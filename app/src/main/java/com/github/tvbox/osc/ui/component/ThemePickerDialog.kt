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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.BlinkThemePack
import com.github.tvbox.osc.ui.theme.BlinkThemePacks
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 主题选择弹层：3 列渐变预览卡，点击立即生效 */
@Composable
fun ThemePickerDialog(
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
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
                text = "选择主题",
                color = BlinkColors.TextPrimary,
                style = typography.body.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = "只改变背景与氛围，不影响品牌色",
                color = BlinkColors.TextTertiary,
                style = typography.caption,
                modifier = Modifier.padding(top = BlinkDimens.Space4)
            )
            Spacer(modifier = Modifier.height(BlinkDimens.Space16))
            BlinkThemePacks.all.chunked(3).forEachIndexed { index, row ->
                if (index > 0) Spacer(modifier = Modifier.height(BlinkDimens.Space12))
                Row(horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)) {
                    row.forEach { pack ->
                        ThemePreview(
                            pack = pack,
                            selected = pack.id == current,
                            onClick = { onPick(pack.id) }
                        )
                    }
                    repeat(3 - row.size) {
                        Spacer(modifier = Modifier.width(BlinkComponent.ThemePreviewWidth))
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePreview(pack: BlinkThemePack, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalBlinkTheme.current.accent
    val typography = LocalBlinkTypography.current
    Column(
        modifier = Modifier
            .width(BlinkComponent.ThemePreviewWidth)
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(
                    width = BlinkComponent.ThemePreviewWidth,
                    height = BlinkComponent.ThemePreviewHeight
                )
                .clip(RoundedCornerShape(BlinkComponent.ThemePreviewRadius))
                .background(Brush.linearGradient(pack.colors))
                .border(
                    width = if (selected) BlinkComponent.ThemePreviewBorder else BlinkComponent.BorderWidth,
                    color = if (selected) accent else BlinkColors.Stroke,
                    shape = RoundedCornerShape(BlinkComponent.ThemePreviewRadius)
                )
        ) {
            if (pack.glowAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(BlinkDimens.Space12)
                        .size(BlinkComponent.ChipDot)
                        .clip(BlinkShapes.Capsule)
                        .background(pack.glow.copy(alpha = 0.9f))
                )
            }
        }
        Text(
            text = pack.name,
            color = if (selected) accent else BlinkColors.TextSecondary,
            style = typography.caption,
            modifier = Modifier.padding(top = BlinkDimens.Space4)
        )
    }
}
