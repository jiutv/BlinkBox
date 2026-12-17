package com.github.tvbox.osc.ui.activity

import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.AbsSortXml
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.ui.component.BlinkChip
import com.github.tvbox.osc.ui.component.HomeBottomNav
import com.github.tvbox.osc.ui.component.MainNav
import com.github.tvbox.osc.ui.component.PosterImage
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 短剧模块：启动时并行扫描所有站点，挑出有「短剧分类」的，顶部可切换。
 * 点击卡片直接进竖屏全屏播放（DramaPlayActivity），红果式自动连播 + 上下滑切集。
 */
class DramaActivity : ComposeActivity() {

    private lateinit var viewModel: SourceViewModel

    /** 所有已返回 sort 的站点：key=sourceKey, value=分类列表 */
    private val sortMap = HashMap<String, List<MovieSort.SortData>>()

    /** 有短剧分类的可用源（动态累加） */
    private var dramaSources by mutableStateOf<List<Pair<String, String>>>(emptyList())

    /** 当前选中的源 */
    private var currentSourceKey by mutableStateOf("")

    /** 当前源下过滤出的短剧分类；源没短剧分类时退化为该源全部分类 */
    private var cats by mutableStateOf<List<MovieSort.SortData>>(emptyList())
    private var selectedCat by mutableStateOf(0)
    private var videos by mutableStateOf<List<Movie.Video>>(emptyList())
    private var loading by mutableStateOf(false)
    private var noMore by mutableStateOf(false)
    private var tip by mutableStateOf("")
    private var debugInfo by mutableStateOf("")
    private var page = 1

    override fun init() {
        viewModel = ViewModelProvider(this).get(SourceViewModel::class.java)
        viewModel.sortResult.observe(this) { onSort(it) }
        viewModel.listResult.observe(this) { onList(it) }
        super.init()

        val homeKey = Hawk.get(HawkConfig.HOME_API, "") ?: ""
        val all = ApiConfig.get().sourceBeanList ?: emptyList()
        if (all.isEmpty()) {
            tip = "没有可用站点，请先在设置里添加"
            loading = false
            return
        }
        // 先默认首页源，等所有 sort 回来再动态补全可用短剧源
        currentSourceKey = homeKey
        // 并行拉所有站点的 sort
        all.forEach { bean ->
            viewModel.getSort(bean.key)
        }
    }

    private fun onSort(xml: AbsSortXml?) {
        val key = xml?.sourceKey ?: return
        val all = xml.classes?.sortList.orEmpty()
        sortMap[key] = all
        val drama = all.filter { isDramaCategory(it.name) }
        if (drama.isNotEmpty()) {
            val name = ApiConfig.get().getSource(key)?.name ?: key
            if (dramaSources.none { it.first == key }) {
                dramaSources = dramaSources + (key to name)
            }
        }
        // 所有源都纳入可选列表（哪怕没短剧分类，也可以退化为全部分类）
        if (dramaSources.none { it.first == key }) {
            val name = ApiConfig.get().getSource(key)?.name ?: key
            // 放在后面
        }
        if (key == currentSourceKey) {
            applyCurrentSource(all)
        } else if (currentSourceKey.isEmpty()) {
            currentSourceKey = key
            applyCurrentSource(all)
        }
        refreshDebugInfo()
    }

    private fun refreshDebugInfo() {
        val sourceAll = sortMap[currentSourceKey].orEmpty()
        val drama = sourceAll.filter { isDramaCategory(it.name) }
        val names = sourceAll.take(6).joinToString("/") { it.name.orEmpty() }
        debugInfo = buildString {
            append("src=").append(currentSourceKey).appendLine()
            append("totalSort=").append(sourceAll.size)
            append(" dramaMatch=").append(drama.size)
            append(" cats=").append(cats.size)
            if (cats.isNotEmpty()) append(" sel=").append(cats[selectedCat].name.orEmpty())
            appendLine()
            append("videos=").append(videos.size).append(" page=").append(page)
            if (sourceAll.isNotEmpty()) {
                appendLine()
                append("分类预览: ").append(names)
            }
        }
    }

    private fun applyCurrentSource(all: List<MovieSort.SortData>) {
        val drama = all.filter { isDramaCategory(it.name) }
        cats = if (drama.isNotEmpty()) drama else all
        tip = if (drama.isEmpty() && all.isNotEmpty()) "该站点没有「短剧」分类，已展示全部分类" else ""
        if (cats.isNotEmpty()) loadCategory(0)
        else {
            loading = false
            noMore = true
            videos = emptyList()
            tip = "该站点没有返回任何分类"
        }
        refreshDebugInfo()
    }

    private fun isDramaCategory(name: String?): Boolean {
        val text = name ?: return false
        return text.contains("短剧") || text.contains("短劇") ||
            text.contains("微短剧") || text.contains("竖屏") ||
            text.lowercase().contains("drama")
    }

    private fun switchSource(sourceKey: String) {
        if (sourceKey == currentSourceKey) return
        currentSourceKey = sourceKey
        val all = sortMap[sourceKey].orEmpty()
        applyCurrentSource(all)
    }

    private fun loadCategory(index: Int) {
        if (cats.isEmpty()) return
        selectedCat = index
        page = 1
        noMore = false
        videos = emptyList()
        loading = true
        viewModel.getList(currentSourceKey, cats[index], 1)
    }

    private fun loadMore() {
        if (loading || noMore || cats.isEmpty()) return
        loading = true
        viewModel.getList(currentSourceKey, cats[selectedCat], page)
    }

    private fun onList(xml: AbsXml?) {
        val dataKey = xml?.sourceKey ?: currentSourceKey
        val filtered = dataKey != currentSourceKey
        loading = false
        val list = xml?.movie?.videoList?.toList().orEmpty()
        if (list.isEmpty()) {
            noMore = true
        } else if (!filtered) {
            videos = (videos + list).distinctBy { "${it.sourceKey}_${it.id}" }
            page += 1
        }
        if (filtered) {
            tip = "串源丢弃: list.src=$dataKey current=$currentSourceKey"
        } else if (list.isEmpty()) {
            tip = tip.ifEmpty { "当前分类没有返回列表数据" }
        }
        refreshDebugInfo()
    }

    /** 点卡片直接进竖屏全屏播放（红果式），不经过详情页 */
    private fun openDrama(video: Movie.Video) {
        val bundle = Bundle()
        bundle.putString(DramaPlayActivity.EXTRA_VOD_ID, video.id)
        // 优先用 video 自带的 sourceKey，它是站点解析时写进去的；兜底用当前页选中的源
        bundle.putString(
            DramaPlayActivity.EXTRA_SOURCE_KEY,
            video.sourceKey.takeIf { it.isNotEmpty() } ?: currentSourceKey
        )
        bundle.putString(DramaPlayActivity.EXTRA_TITLE, video.name)
        bundle.putString(DramaPlayActivity.EXTRA_PICTURE, video.pic)
        jumpActivity(DramaPlayActivity::class.java, bundle)
    }

    @Composable
    override fun Content() {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                DramaHeader(
                    sourceName = currentSourceKey.let { key ->
                        ApiConfig.get().getSource(key)?.name.orEmpty()
                    }
                )
                if (dramaSources.size > 1) {
                    SourceBar(
                        sources = dramaSources,
                        currentKey = currentSourceKey,
                        onSelect = { switchSource(it) }
                    )
                }
                if (cats.size > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(
                            horizontal = BlinkDimens.PageHorizontal,
                            vertical = BlinkDimens.Space4
                        ),
                        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
                    ) {
                        items(count = cats.size) { index ->
                            BlinkChip(
                                text = cats[index].name.orEmpty(),
                                selected = index == selectedCat,
                                count = 0,
                                onClick = { if (index != selectedCat) loadCategory(index) }
                            )
                        }
                    }
                }
                if (tip.isNotEmpty()) {
                    Text(
                        text = tip,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(
                            start = BlinkDimens.PageHorizontal,
                            end = BlinkDimens.PageHorizontal,
                            top = BlinkDimens.Space4
                        )
                    )
                }
                if (debugInfo.isNotEmpty()) {
                    Text(
                        text = debugInfo,
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 10.sp,
                        modifier = Modifier.padding(
                            start = BlinkDimens.PageHorizontal,
                            end = BlinkDimens.PageHorizontal,
                            top = BlinkDimens.Space2
                        )
                    )
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        sortMap.isEmpty() && loading -> CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = BlinkColors.Brand
                        )
                        videos.isEmpty() && loading -> CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = BlinkColors.Brand
                        )
                        videos.isEmpty() -> Text(
                            text = "暂无短剧内容",
                            color = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.align(Alignment.Center)
                        )
                        else -> DramaGrid(
                            videos = videos,
                            loading = loading,
                            onLoadMore = { loadMore() },
                            onItemClick = { openDrama(it) }
                        )
                    }
                }
            }
            HomeBottomNav(
                actions = MainNav.items(this@DramaActivity),
                onAction = { MainNav.navigate(this@DramaActivity, it, MainNav.KEY_DRAMA) },
                selectedKey = MainNav.KEY_DRAMA,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    @Composable
    private fun DramaHeader(sourceName: String) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = BlinkDimens.PageHorizontal,
                    end = BlinkDimens.PageHorizontal,
                    top = BlinkDimens.Space12,
                    bottom = BlinkDimens.Space4
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "短剧",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.weight(1f))
            if (sourceName.isNotEmpty()) {
                Text(
                    text = sourceName,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun SourceBar(
        sources: List<Pair<String, String>>,
        currentKey: String,
        onSelect: (String) -> Unit
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                horizontal = BlinkDimens.PageHorizontal,
                vertical = BlinkDimens.Space2
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
        ) {
            items(count = sources.size) { index ->
                val (key, name) = sources[index]
                BlinkChip(
                    text = name,
                    selected = key == currentKey,
                    count = 0,
                    onClick = { onSelect(key) }
                )
            }
        }
    }

    @Composable
    private fun DramaGrid(
        videos: List<Movie.Video>,
        loading: Boolean,
        onLoadMore: () -> Unit,
        onItemClick: (Movie.Video) -> Unit
    ) {
        val gridState = rememberLazyGridState()
        LaunchedEffect(selectedCat) {
            gridState.scrollToItem(0)
        }
        LaunchedEffect(selectedCat, videos.size) {
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .distinctUntilChanged()
                .collect { last ->
                    if (!loading && last >= videos.size - 4) onLoadMore()
                }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space8,
                bottom = 96.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
        ) {
            items(count = videos.size) { index ->
                DramaCard(video = videos[index], onClick = { onItemClick(videos[index]) })
            }
        }
    }

    @Composable
    private fun DramaCard(video: Movie.Video, onClick: () -> Unit) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
            ) {
                PosterImage(
                    url = video.pic.orEmpty(),
                    label = video.name.orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 12.dp
                )
                val note = video.note?.takeIf { it.isNotEmpty() }
                if (!note.isNullOrEmpty()) {
                    Text(
                        text = note,
                        color = Color.White,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(
                                color = Color(0xCC000000),
                                shape = RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space4))
            Text(
                text = video.name.orEmpty(),
                color = Color.White,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
