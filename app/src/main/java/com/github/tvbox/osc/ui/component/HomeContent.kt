package com.github.tvbox.osc.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme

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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeTopBar(
    name: String,
    onNameClick: () -> Unit,
    onNameLongClick: () -> Unit,
    onSearch: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .combinedClickable(onClick = onNameClick, onLongClick = onNameLongClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                painter = painterResource(id = R.drawable.icon_chevron_down),
                contentDescription = "选择站点",
                tint = Color(0xCCFFFFFF),
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(18.dp)
            )
        }
        IconButton(onClick = onSearch) {
            Icon(
                painter = painterResource(id = R.drawable.icon_search),
                contentDescription = "搜索",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** 首页底部导航栏：历史 / 直播 / 收藏 / 设置（TV 端还有传输） */
@Composable
fun HomeBottomNav(
    actions: List<HomeAction>,
    onAction: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xF2101219))
            .navigationBarsPadding()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEach { action ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onAction(action.key) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(id = action.icon),
                    contentDescription = action.label,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = action.label,
                    color = Color(0xCCFFFFFF),
                    fontSize = 10.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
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
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(count = titles.size) { index ->
            val title = titles[index]
            val active = index == selected
            val filterCount = filterCounts.getOrElse(index) { 0 }
            Surface(
                onClick = { onSelect(index) },
                shape = RoundedCornerShape(14.dp),
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = if (active) Color.Black else Color.White,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                    if (filterCount > 0) {
                        Text(
                            text = "·$filterCount",
                            color = if (active) Color.Black else MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(start = 2.dp)
                        )
                    }
                }
            }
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
    onItemLongClick: (Movie.Video) -> Unit
) {
    val spanCount = LocalBlinkTheme.current.density

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = state.sortData.name.orEmpty(),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.weight(1f))
            TextButtonChip(text = "刷新", onClick = onRefresh)
            if (state.sortData.filters.isNotEmpty()) {
                IconButton(onClick = { state.filterVisible = true }) {
                    Icon(
                        painter = painterResource(
                            id = if (state.filterCount > 0) R.drawable.icon_filter_color else R.drawable.icon_filter
                        ),
                        contentDescription = "筛选",
                        tint = if (state.filterCount > 0) MaterialTheme.colorScheme.primary else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.videos.isEmpty() && !state.loadedOnce -> CenterTip("正在加载...", showProgress = true)
                state.videos.isEmpty() && state.loadedOnce -> CenterTip("暂无数据", showProgress = false)
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(spanCount),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        count = state.videos.size,
                        key = { index ->
                            val video = state.videos[index]
                            vodKey(video.id, video.sourceKey, video.name, video.pic)
                        },
                        contentType = { "poster" }
                    ) { index ->
                        val video = state.videos[index]
                        VodGridCard(
                            pic = video.pic,
                            title = video.name,
                            note = video.note,
                            onClick = { onItemClick(video) },
                            onLongClick = { onItemLongClick(video) }
                        )
                    }
                    item {
                        LoadMoreFooter(
                            loading = state.loading,
                            noMore = state.noMore,
                            onClick = onLoadMore
                        )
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
    onItemLongClick: (Movie.Video) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (deleteMode) {
                Text(
                    text = "长按可退出删除模式",
                    color = Color(0xBBFFFFFF),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
        if (videos.isEmpty()) {
            CenterTip("暂无数据", showProgress = false)
        } else if (gridStyle) {
            val spanCount = LocalBlinkTheme.current.density
            LazyVerticalGrid(
                columns = GridCells.Fixed(spanCount),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    count = videos.size,
                    key = { index ->
                        val video = videos[index]
                        vodKey(video.id, video.sourceKey, video.name, video.pic)
                    },
                    contentType = { "poster" }
                ) { index ->
                    val video = videos[index]
                    VodGridCard(
                        pic = video.pic,
                        title = video.name,
                        note = video.note,
                        deleteMode = deleteMode,
                        onClick = { onItemClick(video) },
                        onLongClick = { onItemLongClick(video) }
                    )
                }
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = videos,
                    key = { video -> vodKey(video.id, video.sourceKey, video.name, video.pic) },
                    contentType = { "poster" }
                ) { video ->
                    VodGridCard(
                        pic = video.pic,
                        title = video.name,
                        note = video.note,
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
            color = Color(0xF232364E)
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "筛选",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                state.sortData.filters.forEach { filter ->
                    Text(
                        text = filter.name.orEmpty(),
                        color = Color(0xBBFFFFFF),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(filter.values.entries.toList()) { entry ->
                            val active = state.sortData.filterSelect[filter.key] == entry.value
                            Surface(
                                onClick = { onToggle(filter.key, entry.value) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) MaterialTheme.colorScheme.primary else Color(0x6632364E)
                            ) {
                                Text(
                                    text = entry.key,
                                    color = if (active) Color.Black else Color.White,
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
private fun LoadMoreFooter(loading: Boolean, noMore: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            loading -> CircularProgressIndicator(modifier = Modifier.size(18.dp))
            noMore -> Text(text = "没有更多了", color = Color(0x88FFFFFF), fontSize = 12.sp)
            else -> Surface(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                color = Color(0x6632364E)
            ) {
                Text(
                    text = "加载更多",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun TextButtonChip(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Color(0x6632364E)
    ) {
        Text(
            text = text,
            color = Color.White,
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
                color = Color(0xBBFFFFFF),
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
