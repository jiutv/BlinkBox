package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.theme.MediaColors as BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

/** 播放器控制条：玻璃底 + 圆形播放键 + 3dp 细进度 + 倍速/全屏 */
@Composable
fun OsdBar(
    progress: Float,
    playing: Boolean,
    onPlayToggle: () -> Unit,
    speedText: String,
    onSpeedClick: () -> Unit,
    onFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(BlinkComponent.OsdHeight),
        shape = BlinkShapes.Capsule
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BlinkComponent.OsdHeight)
                .padding(horizontal = BlinkDimens.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
        ) {
            Box(
                modifier = Modifier
                    .size(BlinkComponent.IconTile)
                    .then(if (playing) Modifier.brandGradientBackground(BlinkShapes.Capsule) else Modifier)
                    .then(
                        if (!playing) {
                            Modifier
                                .background(BlinkColors.GhostFill, BlinkShapes.Capsule)
                                .border(BlinkComponent.BorderWidth, BlinkColors.Stroke, BlinkShapes.Capsule)
                        } else {
                            Modifier
                        }
                    )
                    .clickable(onClick = onPlayToggle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.icon_play),
                    contentDescription = if (playing) "暂停" else "播放",
                    tint = if (playing) BlinkColors.OnBrand else theme.accent,
                    modifier = Modifier.size(BlinkComponent.IconGlyph)
                )
            }
            BlinkProgressBar(
                progress = progress,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = speedText,
                color = BlinkColors.TextPrimary,
                style = typography.caption,
                modifier = Modifier
                    .clickable(onClick = onSpeedClick)
                    .padding(horizontal = BlinkDimens.Space4)
            )
            Text(
                text = "全屏",
                color = BlinkColors.TextSecondary,
                style = typography.caption,
                modifier = Modifier
                    .clickable(onClick = onFullscreen)
                    .padding(horizontal = BlinkDimens.Space4)
            )
        }
    }
}

/** 手势提示气泡：亮度/音量/进度预览 */
@Composable
fun GestureHint(
    text: String,
    modifier: Modifier = Modifier
) {
    val typography = LocalBlinkTypography.current
    GlassSurface(modifier = modifier, shape = BlinkShapes.Capsule) {
        Text(
            text = text,
            color = BlinkColors.TextPrimary,
            style = typography.body,
            modifier = Modifier.padding(
                horizontal = BlinkDimens.Space16,
                vertical = BlinkDimens.Space8
            )
        )
    }
}
