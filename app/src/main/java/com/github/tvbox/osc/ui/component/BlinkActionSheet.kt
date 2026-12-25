package com.github.tvbox.osc.ui.component

import android.graphics.Color as AndroidColor
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.ui.theme.ThemeBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class SheetAction(
    val label: String,
    val iconRes: Int? = null,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/** 播放器内短剧历史/收藏抽屉中的条目 */
data class LibraryDramaItem(
    val seriesId: String,
    val title: String,
    val cover: String,
    val episodeLabel: String = "",
    val episodeCount: Int = 0,
    /** 本集观看进度百分比（0~100）；-1 表示暂无播放进度 */
    val progressPercent: Int = -1,
    val subtitle: String = "",
    val isCurrent: Boolean = false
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
 * 底部抽屉容器：从屏幕底部滑入/滑出（分屏栏样式，顶部圆角贴底）
 * [content] 的 close 回调可先播完收起动画再触发后续逻辑。
 */
@Composable
private fun BottomDrawer(
    onDismiss: () -> Unit,
    immersive: Boolean = true,
    content: @Composable (close: (afterClose: (() -> Unit)?) -> Unit) -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { shown = true }
    fun close(afterClose: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        shown = false
        scope.launch {
            delay(220L)
            onDismiss()
            afterClose?.invoke()
        }
    }
    Dialog(
        onDismissRequest = { close(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        if (immersive) ImmersiveDialogWindow()
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { close(null) }
            )
            AnimatedVisibility(
                visible = shown,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                content { afterClose -> close(afterClose) }
            }
        }
    }
}

/**
 * 右侧抽屉容器：横屏全屏时从右侧滑入，与左侧播放器分栏显示。
 * 参考直播播放器分栏逻辑：抽屉宽度占 42%，视频区同步缩小让位，不遮挡、不压暗，左侧仍可操作播放器。
 */
@Composable
private fun SideDrawer(
    onDismiss: () -> Unit,
    immersive: Boolean = true,
    content: @Composable (close: (afterClose: (() -> Unit)?) -> Unit) -> Unit
) {
    val configuration = LocalConfiguration.current
    val drawerWidth = (configuration.screenWidthDp * 0.42f).dp
    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { shown = true }
    fun close(afterClose: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        shown = false
        scope.launch {
            delay(220L)
            onDismiss()
            afterClose?.invoke()
        }
    }
    Dialog(
        onDismissRequest = { close(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SideDrawerWindow(immersive = immersive, drawerWidth = drawerWidth)
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = shown,
                enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                content { afterClose -> close(afterClose) }
            }
        }
    }
}

/** 右侧抽屉窗口：仅占据右侧抽屉区域，允许左侧播放器继续接收操作；沉浸页面保持隐藏系统栏 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SideDrawerWindow(immersive: Boolean, drawerWidth: androidx.compose.ui.unit.Dp) {
    val view = LocalView.current
    val density = LocalDensity.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setLayout(
            with(density) { drawerWidth.roundToPx() },
            WindowManager.LayoutParams.MATCH_PARENT
        )
        window.setGravity(Gravity.END or Gravity.TOP)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.setDimAmount(0f)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        if (immersive) {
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
}

/**
 * 选集抽屉：横屏全屏时从右侧滑入与播放器分栏，其余场景从底部上滑
 * 顶部把手 + 标题/集数信息 + 关闭按钮 + 5 列圆角剧集网格（自动定位到当前集）
 */
@Composable
fun EpisodeSheet(
    episodes: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    sideDrawer: Boolean = false
) {
    if (episodes.isEmpty()) return
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val sheetBackground = BlinkColors.Overlay
    val cellBackground = BlinkColors.GhostFill
    val safeSelected = selected.coerceIn(0, episodes.size - 1)
    val columns = if (sideDrawer) 4 else 5
    val maxGridHeight = (LocalConfiguration.current.screenHeightDp * 0.52f).dp.coerceAtLeast(180.dp)
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex =
            (((safeSelected / columns) - 1).coerceAtLeast(0)) * columns
    )
    val sheetContent: @Composable (close: (afterClose: (() -> Unit)?) -> Unit) -> Unit = { close ->
        Box(
            modifier = if (sideDrawer) {
                Modifier
                    .fillMaxSize()
                    .border(BlinkDimens.Stroke, BlinkColors.Divider)
            } else {
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(sheetBackground)
            }
        ) {
            if (sideDrawer) {
                ThemeBackdrop(modifier = Modifier.matchParentSize())
            }
            Column(
                modifier = Modifier
                    .then(if (sideDrawer) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { }
                    .navigationBarsPadding()
                    .padding(top = if (sideDrawer) BlinkDimens.Space8 else BlinkDimens.Space8)
            ) {
            if (!sideDrawer) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(BlinkComponent.SheetHandleWidth)
                        .height(BlinkComponent.SheetHandleHeight)
                        .clip(BlinkShapes.Capsule)
                        .background(BlinkColors.Divider)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space12,
                        top = if (sideDrawer) BlinkDimens.Space4 else BlinkDimens.Space12,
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
                        style = typography.caption.copy(fontSize = 13.sp),
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(BlinkColors.GhostFill)
                        .clickable { close(null) },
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
                    .then(
                        if (sideDrawer) {
                            Modifier.weight(1f)
                        } else {
                            Modifier.heightIn(max = maxGridHeight)
                        }
                    ),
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
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) theme.accent else cellBackground)
                            .clickable {
                                close { onSelect(index) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = episodes[index],
                            color = if (isSelected) BlinkColors.OnBrand else BlinkColors.TextPrimary,
                            style = typography.sub.copy(
                                fontSize = 15.sp,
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
    if (sideDrawer) {
        SideDrawer(onDismiss = onDismiss, content = sheetContent)
    } else {
        BottomDrawer(onDismiss = onDismiss, content = sheetContent)
    }
}

/** 横屏全屏右侧分栏选集面板：直接嵌在播放器 Compose 层内，与直播分屏一致 */
@Composable
fun EpisodeSidePanel(
    episodes: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit
) {
    if (episodes.isEmpty()) return
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val cellBackground = BlinkColors.GhostFill
    val safeSelected = selected.coerceIn(0, episodes.size - 1)
    val columns = 4
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex =
            (((safeSelected / columns) - 1).coerceAtLeast(0)) * columns
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .border(BlinkDimens.Stroke, BlinkColors.Divider)
    ) {
        ThemeBackdrop(modifier = Modifier.matchParentSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { }
                .padding(top = BlinkDimens.Space8)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space8,
                        top = BlinkDimens.Space8,
                        bottom = 6.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "选集",
                        color = BlinkColors.TextPrimary,
                        style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                    Text(
                        text = "共 ${episodes.size} 集 · 当前第 ${safeSelected + 1} 集",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption.copy(fontSize = 12.sp),
                        maxLines = 1
                    )
                }
                Text(
                    text = "✕",
                    color = BlinkColors.TextSecondary,
                    style = typography.sub,
                    modifier = Modifier
                        .clip(BlinkShapes.Capsule)
                        .clickable { onClose() }
                        .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4)
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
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
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) theme.accent else cellBackground)
                            .clickable { onSelect(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = episodes[index],
                            color = if (isSelected) BlinkColors.OnBrand else BlinkColors.TextPrimary,
                            style = typography.sub.copy(
                                fontSize = 15.sp,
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

/** 横屏全屏右侧分栏设置/操作面板：直接嵌在播放器 Compose 层内，与直播分屏一致 */
@Composable
fun ActionSidePanel(
    title: String,
    actions: List<SheetAction>,
    onClose: () -> Unit
) {
    if (actions.isEmpty()) return
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .border(BlinkDimens.Stroke, BlinkColors.Divider)
    ) {
        ThemeBackdrop(modifier = Modifier.matchParentSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { }
                .padding(top = BlinkDimens.Space8)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space8,
                        top = BlinkDimens.Space8,
                        bottom = 6.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.ifBlank { "设置" },
                    color = BlinkColors.TextPrimary,
                    style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "✕",
                    color = BlinkColors.TextSecondary,
                    style = typography.sub,
                    modifier = Modifier
                        .clip(BlinkShapes.Capsule)
                        .clickable { onClose() }
                        .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space2)
            ) {
                actions.forEach { action ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(BlinkComponent.SheetItemHeight)
                            .clickable {
                                onClose()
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
                            style = typography.sub.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** 设置面板中的单个选项 */
data class SettingsOption(
    val title: String,
    val selected: Boolean = false,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/** 设置面板中的分类（左侧列表）及其右侧选项 */
data class SettingsCategory(
    val title: String,
    val options: List<SettingsOption>
)

/**
 * 横屏分栏设置面板：参考直播设置抽屉的左右两栏结构
 * 左侧为功能分类，右侧为当前分类的可选项/操作项
 */
@Composable
fun TwoPaneSettingsPanel(
    title: String,
    categories: List<SettingsCategory>,
    onClose: () -> Unit,
    initialCategory: String? = null
) {
    if (categories.isEmpty()) return
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    var selectedIndex by remember(initialCategory) {
        val index = categories.indexOfFirst { it.title == initialCategory }
        mutableStateOf(if (index >= 0) index else 0)
    }
    val safeIndex = selectedIndex.coerceIn(0, categories.size - 1)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .border(BlinkDimens.Stroke, BlinkColors.Divider)
    ) {
        ThemeBackdrop(modifier = Modifier.matchParentSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { }
                .padding(top = BlinkDimens.Space8)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space8,
                        top = BlinkDimens.Space8,
                        bottom = 6.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.ifBlank { "设置" },
                    color = BlinkColors.TextPrimary,
                    style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "✕",
                    color = BlinkColors.TextSecondary,
                    style = typography.sub,
                    modifier = Modifier
                        .clip(BlinkShapes.Capsule)
                        .clickable { onClose() }
                        .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // 左侧分类
                Column(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    categories.forEachIndexed { index, category ->
                        val active = index == safeIndex
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (active) theme.accent.copy(alpha = 0.16f)
                                    else Color.Transparent
                                )
                                .clickable { selectedIndex = index }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = category.title,
                                color = if (active) theme.accent else BlinkColors.TextSecondary,
                                style = typography.sub.copy(
                                    fontSize = 15.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                // 右侧选项（按分类重置滚动位置）
                key(safeIndex) {
                    Column(
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val options = categories[safeIndex].options
                        if (options.isEmpty()) {
                            Text(
                                text = "暂无选项",
                                color = BlinkColors.TextTertiary,
                                style = typography.sub.copy(fontSize = 14.sp),
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        } else {
                            options.forEach { option ->
                                val selected = option.selected
                                val shape = RoundedCornerShape(14.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .background(
                                            if (selected) theme.accent.copy(alpha = 0.10f)
                                            else BlinkColors.GhostFill
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) theme.accent else BlinkColors.GhostFill,
                                            shape
                                        )
                                        .clickable { option.onClick() }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = option.title,
                                        color = when {
                                            option.destructive -> BlinkColors.Error
                                            selected -> theme.accent
                                            else -> BlinkColors.TextPrimary
                                        },
                                        style = typography.sub.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (selected) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "已选",
                                            color = theme.accent,
                                            fontSize = 13.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 更多/设置抽屉：横屏全屏时从右侧滑入分栏显示，其余场景从底部上滑 */
@Composable
fun BlinkActionSheet(
    title: String?,
    actions: List<SheetAction>,
    onDismiss: () -> Unit,
    immersive: Boolean = false,
    sideDrawer: Boolean = false
) {
    if (actions.isEmpty()) return
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val sheetBackground = BlinkColors.Overlay
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).dp.coerceAtLeast(180.dp)
    val sheetContent: @Composable (close: (afterClose: (() -> Unit)?) -> Unit) -> Unit = { close ->
        Box(
            modifier = if (sideDrawer) {
                Modifier
                    .fillMaxSize()
                    .border(BlinkDimens.Stroke, BlinkColors.Divider)
            } else {
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(sheetBackground)
            }
        ) {
            if (sideDrawer) {
                ThemeBackdrop(modifier = Modifier.matchParentSize())
            }
            Column(
                modifier = Modifier
                    .then(if (sideDrawer) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { }
                    .navigationBarsPadding()
                    .padding(
                        top = if (sideDrawer) BlinkDimens.Space8 else BlinkDimens.Space8,
                        bottom = if (sideDrawer) BlinkDimens.Space12 else BlinkDimens.Space8
                    )
            ) {
            if (!sideDrawer) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(BlinkComponent.SheetHandleWidth)
                        .height(BlinkComponent.SheetHandleHeight)
                        .clip(BlinkShapes.Capsule)
                        .background(BlinkColors.Divider)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space12,
                        top = if (sideDrawer) BlinkDimens.Space4 else BlinkDimens.Space12,
                        bottom = BlinkDimens.Space8
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.orEmpty().ifEmpty { "设置" },
                    color = BlinkColors.TextPrimary,
                    style = typography.headline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(BlinkColors.GhostFill)
                        .clickable { close(null) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✕",
                        color = BlinkColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
            // 选项较多时可滚动；横屏右侧抽屉中铺满剩余高度
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (sideDrawer) {
                            Modifier.weight(1f)
                        } else {
                            Modifier.heightIn(max = maxListHeight)
                        }
                    )
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space2)
            ) {
                actions.forEach { action ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(BlinkComponent.SheetItemHeight)
                            .clickable {
                                close { action.onClick() }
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
                            style = typography.sub.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            }
        }
    }
    if (sideDrawer) {
        SideDrawer(onDismiss = onDismiss, immersive = immersive, content = sheetContent)
    } else {
        BottomDrawer(onDismiss = onDismiss, immersive = immersive, content = sheetContent)
    }
}

/** 播放器内短剧历史 / 短剧收藏抽屉：从底部上滑的分屏栏列表；传入 onDelete 后支持长按删除 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DramaListSheet(
    title: String,
    items: List<LibraryDramaItem>,
    emptyText: String,
    onSelect: (LibraryDramaItem) -> Unit,
    onDismiss: () -> Unit,
    onDelete: ((LibraryDramaItem) -> Unit)? = null
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val sheetBackground = BlinkColors.Overlay
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.62f).dp.coerceAtLeast(200.dp)
    var pendingDelete by remember { mutableStateOf<LibraryDramaItem?>(null) }
    BottomDrawer(onDismiss = onDismiss) { close ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(sheetBackground)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { }
                .navigationBarsPadding()
                .padding(top = BlinkDimens.Space8, bottom = BlinkDimens.Space8)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(BlinkComponent.SheetHandleWidth)
                    .height(BlinkComponent.SheetHandleHeight)
                    .clip(BlinkShapes.Capsule)
                    .background(BlinkColors.Divider)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space12,
                        top = BlinkDimens.Space12,
                        bottom = BlinkDimens.Space8
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = BlinkColors.TextPrimary,
                        style = typography.headline,
                        maxLines = 1
                    )
                    Text(
                        text = if (onDelete != null) {
                            "共 ${items.size} 部 · 长按可删除记录"
                        } else {
                            "共 ${items.size} 部"
                        },
                        color = BlinkColors.TextTertiary,
                        style = typography.caption.copy(fontSize = 13.sp),
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(BlinkColors.GhostFill)
                        .clickable { close(null) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✕",
                        color = BlinkColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = emptyText,
                        color = BlinkColors.TextTertiary,
                        style = typography.sub.copy(fontSize = 15.sp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxListHeight),
                    contentPadding = PaddingValues(bottom = BlinkDimens.Space8)
                ) {
                    items(items, key = { it.seriesId }) { item ->
                        // 横向卡片：左侧封面 + 右侧剧名、集数/进度文案、进度条与「第X集/共N集」
                        val cardModifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = BlinkDimens.Space12, vertical = 5.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(BlinkColors.Card)
                        val clickableModifier = if (onDelete != null) {
                            cardModifier.combinedClickable(
                                onClick = { close { onSelect(item) } },
                                onLongClick = { pendingDelete = item }
                            )
                        } else {
                            cardModifier.clickable { close { onSelect(item) } }
                        }
                        Row(
                            modifier = clickableModifier.padding(BlinkDimens.Space12),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
                        ) {
                            PosterImage(
                                url = item.cover,
                                label = item.title,
                                modifier = Modifier
                                    .width(64.dp)
                                    .height(84.dp),
                                cornerRadius = 10.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                                ) {
                                    Text(
                                        text = item.title.ifBlank { "未命名短剧" },
                                        color = BlinkColors.TextPrimary,
                                        style = typography.sub.copy(
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (item.isCurrent) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(theme.accent.copy(alpha = 0.2f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "当前播放",
                                                color = theme.accent,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                val detailText = when {
                                    item.episodeLabel.isNotEmpty() && item.progressPercent >= 0 ->
                                        "${item.episodeLabel} · 看到 ${item.progressPercent}%"
                                    item.episodeLabel.isNotEmpty() -> item.episodeLabel
                                    else -> item.subtitle
                                }
                                Text(
                                    text = detailText,
                                    color = BlinkColors.TextSecondary,
                                    style = typography.caption.copy(fontSize = 14.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(5.dp)
                                            .clip(BlinkShapes.Capsule)
                                            .background(BlinkColors.GhostFill)
                                    ) {
                                        val fraction = if (item.progressPercent > 0) {
                                            (item.progressPercent / 100f).coerceIn(0f, 1f)
                                        } else {
                                            0f
                                        }
                                        if (fraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .fillMaxWidth(fraction)
                                                    .background(theme.accent)
                                            )
                                        }
                                    }
                                    if (item.episodeCount > 0) {
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = if (item.episodeLabel.isEmpty()) {
                                                "共${item.episodeCount}集"
                                            } else {
                                                "${item.episodeLabel}/共${item.episodeCount}集"
                                            },
                                            color = theme.accent,
                                            style = typography.caption.copy(fontSize = 12.sp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pendingDelete?.let { target ->
        DramaDeleteConfirmDialog(
            title = target.title.ifBlank { "未命名短剧" },
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                onDelete?.invoke(target)
            }
        )
    }
}

/** 播放器内长按历史条目后的删除确认弹窗 */
@Composable
private fun DramaDeleteConfirmDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val typography = LocalBlinkTypography.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ImmersiveDialogWindow()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clip(BlinkShapes.Dialog)
                    .background(BlinkColors.OverlayElevated)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { }
                    .padding(BlinkDimens.Space20),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
            ) {
                Text(
                    text = "删除观看记录",
                    color = BlinkColors.TextPrimary,
                    style = typography.body.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Text(
                    text = "确定删除《$title》的观看记录吗？",
                    color = BlinkColors.TextSecondary,
                    style = typography.caption.copy(fontSize = 14.sp, lineHeight = 20.sp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        BlinkDimens.Space8,
                        Alignment.End
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BlinkButton(
                        text = "取消",
                        onClick = onDismiss,
                        style = BlinkButtonStyle.Ghost,
                        contentPadding = PaddingValues(
                            horizontal = BlinkDimens.Space16,
                            vertical = BlinkDimens.Space8
                        )
                    )
                    Box(
                        modifier = Modifier
                            .clip(BlinkShapes.Capsule)
                            .background(BlinkColors.Error)
                            .clickable(onClick = onConfirm)
                            .defaultMinSize(minHeight = BlinkComponent.TouchTarget)
                            .padding(
                                horizontal = BlinkDimens.Space20,
                                vertical = BlinkDimens.Space8
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "删除",
                            color = Color.White,
                            style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** 快搜抽屉：从底部上滑，展示其他数据源的相关资源；点击词条重搜，点击结果切换源 */
@Composable
fun QuickSearchSheet(
    words: List<String>,
    activeWord: String,
    results: List<Movie.Video>,
    searching: Boolean,
    sourceNameProvider: (Movie.Video) -> String,
    onWordClick: (String) -> Unit,
    onSelect: (Movie.Video) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val sheetBackground = BlinkColors.Overlay
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.62f).dp.coerceAtLeast(200.dp)
    BottomDrawer(onDismiss = onDismiss) { close ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(sheetBackground)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { }
                .navigationBarsPadding()
                .padding(top = BlinkDimens.Space8, bottom = BlinkDimens.Space8)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(BlinkComponent.SheetHandleWidth)
                    .height(BlinkComponent.SheetHandleHeight)
                    .clip(BlinkShapes.Capsule)
                    .background(BlinkColors.Divider)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space12,
                        top = BlinkDimens.Space12,
                        bottom = BlinkDimens.Space8
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "快搜",
                        color = BlinkColors.TextPrimary,
                        style = typography.headline,
                        maxLines = 1
                    )
                    Text(
                        text = if (results.isEmpty() && !searching) {
                            "其他数据源中的相关资源，没有找到可以尝试选词重搜"
                        } else {
                            "其他数据源中的相关资源 · 共 ${results.size} 条"
                        },
                        color = BlinkColors.TextTertiary,
                        style = typography.caption.copy(fontSize = 13.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(BlinkColors.GhostFill)
                        .clickable { close(null) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✕",
                        color = BlinkColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
            if (words.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(
                            start = BlinkDimens.Space16,
                            end = BlinkDimens.Space16,
                            bottom = BlinkDimens.Space8
                        ),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                ) {
                    words.forEach { word ->
                        val active = word == activeWord
                        Box(
                            modifier = Modifier
                                .clip(BlinkShapes.Capsule)
                                .background(if (active) theme.accent else BlinkColors.GhostFill)
                                .clickable { onWordClick(word) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = word,
                                color = if (active) BlinkColors.OnBrand else BlinkColors.TextPrimary,
                                style = typography.caption.copy(
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if (results.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (searching) "正在搜索其他站点…" else "暂未找到相关资源，点击上方词条重搜",
                        color = BlinkColors.TextTertiary,
                        style = typography.sub.copy(fontSize = 15.sp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxListHeight),
                    contentPadding = PaddingValues(bottom = BlinkDimens.Space8)
                ) {
                    itemsIndexed(
                        items = results,
                        key = { index, item -> "${item.sourceKey}:${item.id}:$index" }
                    ) { _, video ->
                        val sourceName = sourceNameProvider(video)
                        val subtitle = listOfNotNull(
                            video.type?.takeIf { it.isNotBlank() },
                            if (video.year > 0) video.year.toString() else null,
                            video.note.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { close { onSelect(video) } }
                                .padding(horizontal = BlinkDimens.Space16, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                                ) {
                                    if (sourceName.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(theme.accent.copy(alpha = BlinkDimens.TagAlpha))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = sourceName,
                                                color = theme.accent,
                                                style = typography.caption.copy(
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Text(
                                        text = video.name.orEmpty().ifBlank { "未命名" },
                                        color = BlinkColors.TextPrimary,
                                        style = typography.sub.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        color = BlinkColors.TextTertiary,
                                        style = typography.caption.copy(fontSize = 12.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "›",
                                color = BlinkColors.TextTertiary,
                                fontSize = 18.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 影片详情抽屉：完整简介 + 全部字段信息（站点/导演/演员/编剧/评分/备注等）+ 链接复制 */
@Composable
fun DetailInfoSheet(
    title: String,
    poster: String,
    rows: List<Pair<String, String>>,
    desc: String,
    link: String,
    onCopyLink: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val sheetBackground = BlinkColors.Overlay
    val maxContentHeight = (LocalConfiguration.current.screenHeightDp * 0.68f).dp.coerceAtLeast(220.dp)
    var linkVisible by remember(link) { mutableStateOf(false) }
    BottomDrawer(onDismiss = onDismiss) { close ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(sheetBackground)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { }
                .navigationBarsPadding()
                .padding(top = BlinkDimens.Space8, bottom = BlinkDimens.Space8)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(BlinkComponent.SheetHandleWidth)
                    .height(BlinkComponent.SheetHandleHeight)
                    .clip(BlinkShapes.Capsule)
                    .background(BlinkColors.Divider)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.Space16,
                        end = BlinkDimens.Space12,
                        top = BlinkDimens.Space12,
                        bottom = BlinkDimens.Space8
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "影片详情",
                        color = BlinkColors.TextPrimary,
                        style = typography.headline,
                        maxLines = 1
                    )
                    Text(
                        text = title,
                        color = BlinkColors.TextTertiary,
                        style = typography.caption.copy(fontSize = 13.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(BlinkColors.GhostFill)
                        .clickable { close(null) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✕",
                        color = BlinkColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxContentHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = BlinkDimens.Space16)
                    .padding(bottom = BlinkDimens.Space12),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    if (poster.isNotBlank()) {
                        PosterImage(
                            url = poster,
                            label = title,
                            modifier = Modifier
                                .width(84.dp)
                                .height(118.dp),
                            cornerRadius = 10.dp,
                            fitContent = true
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = if (poster.isNotBlank()) BlinkDimens.Space12 else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                    ) {
                        rows.forEach { (label, value) ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Text(
                                    text = "$label：",
                                    color = BlinkColors.TextSecondary,
                                    style = typography.caption,
                                    maxLines = 1,
                                    modifier = Modifier.width(48.dp)
                                )
                                Text(
                                    text = value,
                                    color = BlinkColors.TextPrimary.copy(alpha = 0.9f),
                                    style = typography.caption,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
                ) {
                    Text(
                        text = if (linkVisible) "隐藏链接" else "显示链接",
                        color = theme.accent,
                        style = typography.caption.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        modifier = Modifier.clickable { linkVisible = !linkVisible }
                    )
                    Box(
                        modifier = Modifier
                            .clip(BlinkShapes.Capsule)
                            .background(theme.accent)
                            .clickable { onCopyLink() }
                            .padding(horizontal = BlinkDimens.Space16, vertical = BlinkDimens.Space8),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "复制链接",
                            color = BlinkColors.OnBrand,
                            style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1
                        )
                    }
                }
                if (linkVisible) {
                    Text(
                        text = link.ifBlank { "暂未获取到播放链接" },
                        color = BlinkColors.TextPrimary.copy(alpha = 0.9f),
                        style = typography.caption,
                        lineHeight = 17.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (desc.isNotBlank()) {
                    Text(
                        text = "简介",
                        color = BlinkColors.TextPrimary,
                        style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(top = BlinkDimens.Space4)
                    )
                    Text(
                        text = desc,
                        color = BlinkColors.TextPrimary.copy(alpha = 0.88f),
                        style = typography.caption,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

