package com.github.tvbox.osc.ui.component

import android.graphics.Color as AndroidColor
import android.view.View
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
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

/** 让 Dialog 窗口也保持全屏沉浸，避免打开选集/菜单时顶部露出系统状态栏 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ImmersiveDialogWindow() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
    }
}

/**
 * 选集面板：参考红果短剧的深色底部弹层
 * 顶部把手 + 标题/集数信息 + 关闭按钮 + 5 列圆角剧集网格（自动定位到当前集）
 */
@Composable
fun EpisodeSheet(
    episodes: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (episodes.isEmpty()) return
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val sheetBackground = Color(0xFF1B1B1E)
    val cellBackground = Color(0x14FFFFFF)
    val safeSelected = selected.coerceIn(0, episodes.size - 1)
    val columns = 5
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex =
            (((safeSelected / columns) - 1).coerceAtLeast(0)) * columns
    )
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ImmersiveDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = BlinkDimens.Space12)
                .padding(bottom = BlinkDimens.Space12),
            verticalArrangement = Arrangement.Bottom
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(BlinkDimens.SheetRadius))
                    .background(sheetBackground)
                    .padding(top = BlinkDimens.Space8)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(BlinkComponent.SheetHandleWidth)
                        .height(BlinkComponent.SheetHandleHeight)
                        .clip(BlinkShapes.Capsule)
                        .background(Color(0x33FFFFFF))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = BlinkDimens.Space16,
                            end = BlinkDimens.Space12,
                            top = BlinkDimens.Space12,
                            bottom = BlinkDimens.Space12
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "选集",
                            color = BlinkColors.TextPrimary,
                            style = typography.headline,
                            maxLines = 1
                        )
                        Text(
                            text = "共 ${episodes.size} 集 · 当前第 ${safeSelected + 1} 集",
                            color = BlinkColors.TextTertiary,
                            style = typography.caption,
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(0x1FFFFFFF))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕",
                            color = BlinkColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
                    contentPadding = PaddingValues(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space16,
                        top = BlinkDimens.Space4,
                        bottom = BlinkDimens.Space16
                    )
                ) {
                    items(count = episodes.size, key = { it }) { index ->
                        val isSelected = index == safeSelected
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) theme.accent else cellBackground)
                                .clickable {
                                    onDismiss()
                                    onSelect(index)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = episodes[index],
                                color = if (isSelected) BlinkColors.OnBrand else BlinkColors.TextPrimary,
                                style = typography.sub.copy(
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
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
        ImmersiveDialogWindow()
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

