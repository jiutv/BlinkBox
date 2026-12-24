package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 首页分类页状态（数据由 HomeActivity 持有，Compose 只负责渲染）
 */
class HomeGridState(val sortData: MovieSort.SortData) {
    var videos by mutableStateOf<List<Movie.Video>>(emptyList())
    var page by mutableStateOf(1)
    var maxPage by mutableStateOf(1)
    var loading by mutableStateOf(false)
    var loadedOnce by mutableStateOf(false)
    var noMore by mutableStateOf(false)
    var filterCount by mutableStateOf(sortData.filterSelectCount())
    var filterVisible by mutableStateOf(false)
    val folderStack = ArrayList<FolderFrame>()
}

class HomeTab(val sortData: MovieSort.SortData) {
    val isUser: Boolean = sortData.id == "my0"
    val title: String = sortData.name.orEmpty()
    val grid: HomeGridState? = if (isUser) null else HomeGridState(sortData)
}

class FolderFrame(
    val sortId: String?,
    val flag: String?,
    val videos: List<Movie.Video>,
    val page: Int,
    val maxPage: Int,
    val noMore: Boolean
)

data class HomeAction(val key: String, val label: String, val icon: Int)

@Composable
fun HomeTopBar(
    name: String,
    onNameClick: () -> Unit,
    onNameLongClick: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        SitePill(
            name = name,
            onClick = onNameClick,
            onLongClick = onNameLongClick,
            modifier = Modifier.weight(1f, fill = false)
        )
        SearchFab(onClick = onSearch)
    }
}

/** 主页面底部导航栏：首页 / 短剧 / 直播 / 记录 / 我的（TV 端还有传输） */
@Composable
fun HomeBottomNav(
    actions: List<HomeAction>,
    onAction: (String) -> Unit,
    selectedKey: String = "",
    modifier: Modifier = Modifier
) {
    BlinkDock(
        items = actions.map { DockItem(it.key, it.label, it.icon) },
        selectedKey = selectedKey,
        onSelect = onAction,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space8)
    )
}

@Composable
fun HomeTabRow(
    titles: List<String>,
    filterCounts: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            horizontal = BlinkDimens.PageHorizontal,
            vertical = BlinkDimens.Space4
        ),
        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
    ) {
        items(count = titles.size) { index ->
            BlinkChip(
                text = titles[index],
                selected = index == selected,
                count = filterCounts.getOrElse(index) { 0 },
                onClick = { onSelect(index) }
            )
        }
    }
}

@Composable
fun HomeGridContent(
    state: HomeGridState,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onFilterToggle: (String, String) -> Unit,
    onItemClick: (Movie.Video) -> Unit,
    onItemLongClick: (Movie.Video) -> Unit,
    header: (@Composable () -> Unit)? = null,
    /** 额外底部留白，给悬浮导航让位 */
    bottomInset: Dp = 0.dp
) {
    val spanCount = LocalBlinkTheme.current.spanCount
    // 分页/多分类合并时源数据可能返回重复条目，先去重再渲染，避免 LazyGrid key 冲突崩溃
    val videos = state.videos.distinctBy { vodKey(it.id, it.sourceKey, it.name, it.pic) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(state) {
        gridState.scrollToItem(0)
    }
    LaunchedEffect(state.sortData, spanCount) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (last >= 0 && state.videos.isNotEmpty() &&
                    !state.loading && !state.noMore && last >= state.videos.size - 4
                ) {
                    onLoadMore()
                }
            }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 平板 / 宽屏下限制网格最大宽度并居中，避免超宽屏把卡片拉得过宽
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(spanCount),
            state = gridState,
            modifier = Modifier
                .widthIn(max = BlinkDimens.MaxGridWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = BlinkDimens.Space24 + bottomInset + navBottom),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
        ) {
        header?.let { banner ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "feed_banner") {
                banner()
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "feed_sort") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.PageHorizontal,
                        end = BlinkDimens.PageHorizontal,
                        top = BlinkDimens.Space8
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = state.sortData.name.orEmpty(),
                    color = BlinkColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.weight(1f))
                if (state.sortData.filters.isNotEmpty()) {
                    IconButton(onClick = { state.filterVisible = true }) {
                        Icon(
                            painter = painterResource(
                                id = if (state.filterCount > 0) R.drawable.icon_filter_color else R.drawable.icon_filter
                            ),
                            contentDescription = "筛选",
                            tint = if (state.filterCount > 0) MaterialTheme.colorScheme.primary else BlinkColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        when {
            state.videos.isEmpty() && !state.loadedOnce -> item(
                span = { GridItemSpan(maxLineSpan) },
                key = "feed_skeleton"
            ) {
                PosterSkeletonGrid(
                    columns = spanCount,
                    rows = 3,
                    modifier = Modifier.padding(horizontal = BlinkDimens.PageHorizontal)
                )
            }

            state.videos.isEmpty() -> item(
                span = { GridItemSpan(maxLineSpan) },
                key = "feed_empty"
            ) {
                EmptyState(
                    title = "暂无内容",
                    description = "换个分类或稍后重试",
                    actionText = "刷新",
                    onAction = onRefresh
                )
            }

            else -> {
                items(
                    count = videos.size,
                    key = { index ->
                        // key 带上下标，同一影片重复出现时也不会冲突
                        val video = videos[index]
                        vodKey(video.id, video.sourceKey, video.name, video.pic) + "#" + index
                    },
                    contentType = { "poster" }
                ) { index ->
                    val video = videos[index]
                    val column = index % spanCount
                    val rowLast = column == spanCount - 1 || index == videos.size - 1
                    Box(
                        modifier = Modifier.padding(
                            start = if (column == 0) BlinkDimens.PageHorizontal else 0.dp,
                            end = if (rowLast) BlinkDimens.PageHorizontal else 0.dp
                        )
                    ) {
                        VodGridCard(
                            pic = video.pic,
                            title = video.name.orEmpty(),
                            badge = video.note?.takeIf { it.isNotEmpty() },
                            badgeAtEnd = true,
                            onClick = { onItemClick(video) },
                            onLongClick = { onItemLongClick(video) }
                        )
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "feed_footer") {
                    LoadMoreFooter(loading = state.loading, noMore = state.noMore)
                }
            }
        }
    }
    }

    if (state.filterVisible) {
        HomeFilterDialog(
            state = state,
            onToggle = { key, value -> onFilterToggle(key, value) },
            onDismiss = { state.filterVisible = false }
        )
    }
}

@Composable
fun HomeUserContent(
    label: String,
    videos: List<Movie.Video>,
    deleteMode: Boolean,
    gridStyle: Boolean,
    onItemClick: (Movie.Video) -> Unit,
    onItemLongClick: (Movie.Video) -> Unit,
    header: (@Composable () -> Unit)? = null,
    /** 额外底部留白，给悬浮导航让位 */
    bottomInset: Dp = 0.dp
) {
    val hasHeader = header != null
    // 收藏/历史里同一影片可能来自不同记录，去重后再渲染，避免 LazyGrid key 冲突
    val videoItems = videos.distinctBy { vodKey(it.id, it.sourceKey, it.name, it.pic) }
    Column(modifier = Modifier.fillMaxSize()) {
        if (!gridStyle) header?.invoke()
        if (!hasHeader || deleteMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = label, color = BlinkColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (deleteMode) {
                    Text(
                        text = "长按可退出删除模式",
                        color = BlinkColors.TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
        if (videos.isEmpty()) {
            if (gridStyle) header?.invoke()
            EmptyState(
                title = "这里还是空的",
                description = "去首页挑一部影片，收藏后会出现在这里"
            )
        } else if (gridStyle) {
            val spanCount = LocalBlinkTheme.current.spanCount
            val userNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyVerticalGrid(
                columns = GridCells.Fixed(spanCount),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = BlinkDimens.MaxGridWidth)
                    .fillMaxSize(),
                contentPadding = if (hasHeader) {
                    // header（轮播 + 分类）需要全宽出血，卡片页边距在下面按列补齐
                    PaddingValues(bottom = 6.dp + bottomInset + userNavBottom)
                } else {
                    PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 6.dp,
                        bottom = 6.dp + bottomInset + userNavBottom
                    )
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                header?.let { h ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "user_banner") {
                        h()
                    }
                }
                items(
                    count = videoItems.size,
                    key = { index ->
                        val video = videoItems[index]
                        vodKey(video.id, video.sourceKey, video.name, video.pic) + "#" + index
                    },
                    contentType = { "poster" }
                ) { index ->
                    val video = videoItems[index]
                    val column = index % spanCount
                    val rowLast = column == spanCount - 1 || index == videoItems.size - 1
                    Box(
                        modifier = if (hasHeader) {
                            Modifier.padding(
                                start = if (column == 0) 12.dp else 0.dp,
                                end = if (rowLast) 12.dp else 0.dp
                            )
                        } else {
                            Modifier
                        }
                    ) {
                        VodGridCard(
                            pic = video.pic,
                            title = video.name.orEmpty(),
                            badge = video.note?.takeIf { it.isNotEmpty() },
                            badgeAtEnd = true,
                            deleteMode = deleteMode,
                            onClick = { onItemClick(video) },
                            onLongClick = { onItemLongClick(video) }
                        )
                    }
                }
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = videoItems,
                    key = { video -> vodKey(video.id, video.sourceKey, video.name, video.pic) },
                    contentType = { "poster" }
                ) { video ->
                    VodGridCard(
                        pic = video.pic,
                        title = video.name.orEmpty(),
                        badge = video.note?.takeIf { it.isNotEmpty() },
                        badgeAtEnd = true,
                        deleteMode = deleteMode,
                        onClick = { onItemClick(video) },
                        onLongClick = { onItemLongClick(video) },
                        modifier = Modifier.width(92.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeFilterDialog(
    state: HomeGridState,
    onToggle: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BlinkColors.Overlay
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "筛选",
                    color = BlinkColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                state.sortData.filters.forEach { filter ->
                    Text(
                        text = filter.name.orEmpty(),
                        color = BlinkColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(filter.values.entries.toList()) { entry ->
                            val active = state.sortData.filterSelect[filter.key] == entry.value
                            Surface(
                                onClick = { onToggle(filter.key, entry.value) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) MaterialTheme.colorScheme.primary else BlinkColors.GhostFill
                            ) {
                                Text(
                                    text = entry.key,
                                    color = if (active) BlinkColors.OnBrand else BlinkColors.TextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButtonChip(text = "关闭", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun LoadMoreFooter(loading: Boolean, noMore: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            loading -> CircularProgressIndicator(modifier = Modifier.size(18.dp))
            noMore -> Text(text = "没有更多了", color = BlinkColors.TextTertiary, fontSize = 12.sp)
            else -> Text(text = "继续上滑自动加载", color = BlinkColors.TextTertiary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun TextButtonChip(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = BlinkColors.GhostFill
    ) {
        Text(
            text = text,
            color = BlinkColors.TextPrimary,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CenterTip(text: String, showProgress: Boolean) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (showProgress) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp))
            }
            Text(
                text = text,
                color = BlinkColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
