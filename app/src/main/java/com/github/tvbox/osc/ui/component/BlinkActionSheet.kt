package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography

data class SheetAction(
    val label: String,
    val iconRes: Int? = null,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/** 选集浮层：4 列剧集 chip，供播放器控制层使用 */
@Composable
fun EpisodeSheet(
    title: String,
    episodes: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (episodes.isEmpty()) return
    val typography = LocalBlinkTypography.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(BlinkDimens.Space12),
            verticalArrangement = Arrangement.Bottom
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(BlinkDimens.SheetRadius))
                    .background(BlinkColors.OverlayElevated)
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space16,
                        top = BlinkDimens.Space16,
                        bottom = BlinkDimens.Space12
                    )
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(BlinkComponent.SheetHandleWidth)
                        .height(BlinkComponent.SheetHandleHeight)
                        .clip(BlinkShapes.Capsule)
                        .background(BlinkColors.Stroke)
                )
                Text(
                    text = title,
                    color = BlinkColors.TextSecondary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        top = BlinkDimens.Space12,
                        bottom = BlinkDimens.Space12
                    )
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
                    contentPadding = PaddingValues(bottom = BlinkDimens.Space4)
                ) {
                    items(count = episodes.size, key = { it }) { index ->
                        EpisodeChip(
                            text = episodes[index],
                            selected = index == selected,
                            onClick = {
                                onDismiss()
                                onSelect(index)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .padding(top = BlinkDimens.Space8)
                    .fillMaxWidth()
                    .height(BlinkComponent.SheetItemHeight)
                    .clip(RoundedCornerShape(BlinkDimens.SheetRadius))
                    .background(BlinkColors.Overlay)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "取消",
                    color = BlinkColors.TextSecondary,
                    style = typography.sub
                )
            }
        }
    }
}

/** 长按菜单：20dp 圆角底部浮层 */
@Composable
fun BlinkActionSheet(
    title: String?,
    actions: List<SheetAction>,
    onDismiss: () -> Unit
) {
    if (actions.isEmpty()) return
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(BlinkDimens.Space12),
            verticalArrangement = Arrangement.Bottom
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(BlinkDimens.SheetRadius))
                    .background(BlinkColors.OverlayElevated)
                    .padding(vertical = BlinkDimens.Space8),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space2)
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = BlinkDimens.Space8)
                        .align(Alignment.CenterHorizontally)
                        .width(BlinkComponent.SheetHandleWidth)
                        .height(BlinkComponent.SheetHandleHeight)
                        .clip(BlinkShapes.Capsule)
                        .background(BlinkColors.Stroke)
                )
                if (!title.isNullOrEmpty()) {
                    Text(
                        text = title,
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(
                            horizontal = BlinkDimens.Space20,
                            vertical = BlinkDimens.Space8
                        )
                    )
                }
                // 选项较多时（横屏可用高度小）可滚动，避免溢出屏幕
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space2)
                ) {
                    actions.forEach { action ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(BlinkComponent.SheetItemHeight)
                                .clickable {
                                    onDismiss()
                                    action.onClick()
                                }
                                .padding(horizontal = BlinkDimens.Space20),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
                        ) {
                            if (action.iconRes != null) {
                                Icon(
                                    painter = painterResource(id = action.iconRes),
                                    contentDescription = null,
                                    tint = if (action.destructive) BlinkColors.Error else theme.accent,
                                    modifier = Modifier.size(BlinkComponent.IconRow)
                                )
                            }
                            Text(
                                text = action.label,
                                color = if (action.destructive) BlinkColors.Error else BlinkColors.TextPrimary,
                                style = typography.sub.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .padding(top = BlinkDimens.Space8)
                    .fillMaxWidth()
                    .height(BlinkComponent.SheetItemHeight)
                    .clip(RoundedCornerShape(BlinkDimens.SheetRadius))
                    .background(BlinkColors.Overlay)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "取消",
                    color = BlinkColors.TextSecondary,
                    style = typography.sub
                )
            }
        }
    }
}

