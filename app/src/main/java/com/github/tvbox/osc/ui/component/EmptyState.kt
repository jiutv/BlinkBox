package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Text
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 空状态：标题 + 说明 + 一个可执行动作 */
@Composable
fun EmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val typography = LocalBlinkTypography.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = BlinkDimens.ModuleGap),
        verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            color = BlinkColors.TextPrimary,
            style = typography.headline,
            textAlign = TextAlign.Center
        )
        Text(
            text = description,
            color = BlinkColors.TextSecondary,
            style = typography.sub,
            textAlign = TextAlign.Center
        )
        if (!actionText.isNullOrEmpty() && onAction != null) {
            BlinkButton(
                text = actionText,
                onClick = onAction,
                style = BlinkButtonStyle.Ghost,
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .padding(top = BlinkDimens.Space8)
            )
        }
    }
}
