package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 统一弹窗：20dp 圆角，标题 15/600，正文 12 次文字，右下 text + primary */
@Composable
fun BlinkDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissText: String = "取消",
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val typography = LocalBlinkTypography.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = BlinkShapes.Dialog,
            color = BlinkColors.Overlay
        ) {
            Column(
                modifier = Modifier.padding(BlinkDimens.Space20),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
            ) {
                Text(
                    text = title,
                    color = BlinkColors.TextPrimary,
                    style = typography.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                )
                Text(
                    text = message,
                    color = BlinkColors.TextSecondary,
                    style = typography.caption
                )
                content?.invoke(this)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        BlinkDimens.Space8,
                        Alignment.End
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BlinkButton(
                        text = dismissText,
                        onClick = onDismiss,
                        style = BlinkButtonStyle.Text,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = BlinkDimens.Space12,
                            vertical = BlinkDimens.Space8
                        )
                    )
                    BlinkButton(
                        text = confirmText,
                        onClick = onConfirm,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = BlinkDimens.Space20,
                            vertical = BlinkDimens.Space8
                        )
                    )
                }
            }
        }
    }
}
