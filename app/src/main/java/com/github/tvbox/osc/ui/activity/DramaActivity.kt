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
 * 短剧模块：
 * - 启动时并行扫描所有站点，找出有「短剧分类」的源
 * - 默认聚合展示所有短剧源的卡片（跨源去重 + 统一列表）
 * - 顶部源条：「全部」+ 各短剧源；切到某个源就只看它自己的
 * - 卡片点进 DramaPlayActivity，竖屏全屏自动连播
 */
class DramaActivity : ComposeActivity() {

    private lateinit var viewModel: SourceViewModel

    /** sourceKey → 分类列表 */
    private val sortMap = HashMap<String, List<MovieSort.SortData>>()
    /** 每个短剧源选中的分类（默认 index=0 的短剧分类） */
    private val selectedCatIndex = HashMap<String, Int>()
    /** 单源列表状态：sourceKey → 分页状态 */
    private val sourceListState = HashMap<String, SourcePageState>()

    /** 可用短剧源（按 key 去重，动态累加） */
    private var dramaSources by mutableStateOf<List<Pair<String, String>>>(emptyList())
    /** 当前选中的源 key；空代表「全部」聚合 */
    private var currentSourceKey by mutableStateOf<String?>(null)

    /** 聚合流（计算属性） */
    private var videos by mutableStateOf<List<Movie.Video>>(emptyList())
    private var loading by mutableStateOf(false)
    private var tip by mutableStateOf("")

    override fun init() {
        viewModel = ViewModelProvider(this).get(SourceViewModel::class.java)
        viewModel.sortResult.observe(this) { onSort(it) }
        viewModel.listResult.observe(this) { onList(it) }
        super.init()

        val all = ApiConfig.get().sourceBeanList ?: emptyList()
        if (all.isEmpty()) {
            tip = "没有可用站点，请先在设置里添加"
            loading = false
            return
        }
        all.forEach { viewModel.getSort(it.key) }
    }

    private fun isDramaCategory(name: String?): Boolean {
        val text = name ?: return false
        return text.contains("短剧") || text.contains("短劇") ||
            text.contains("微短剧") || text.contains("竖屏") ||
            text.lowercase().contains("drama")
    }

    private fun onSort(xml: AbsSortXml?) {
        val key = xml?.sourceKey ?: return
        val all = xml.classes?.sortList.orEmpty()
        sortMap[key] = all
        val drama = all.filter { isDramaCategory(it.name) }
        if (drama.isEmpty()) return // 不纳入短剧模块
        // 挑出名称短（通常是真正的短剧/微短剧分类）的那个，作为默认分类
        val best = drama.minByOrNull { it.name.orEmpty().length } ?: drama.first()
        val idx = all.indexOfFirst { it.id == best.id }
        selectedCatIndex[key] = idx.coerceAtLeast(0)

        val name = ApiConfig.get().getSource(key)?.name ?: key
        if (dramaSources.none { it.first == key }) {
            dramaSources = dramaSources + (key to name)
        }
        // 为这个源拉第一页
        sourceListState.getOrPut(key) { SourcePageState(key) }
            .also { if (!it.initialized) loadSourcePage(key, reset = true) }
        refreshAggregate()
    }

    private fun loadSourcePage(sourceKey: String, reset: Boolean) {
        val state = sourceListState[sourceKey] ?: return
        val cats = sortMap[sourceKey].orEmpty()
        val catIndex = selectedCatIndex[sourceKey] ?: 0
        if (cats.isEmpty() || catIndex !in cats.indices) return
        if (reset) {
            state.reset()
        }
        if (state.noMore || state.loading) return
        state.loading = true
        loading = true
        viewModel.getList(sourceKey, cats[catIndex], state.page)
    }

    private fun onList(xml: AbsXml?) {
        val sourceKey = xml?.sourceKey ?: return
        val state = sourceListState[sourceKey] ?: return
        state.loading = false
        loading = sourceListState.values.any { it.loading }
        val list = xml.movie?.videoList?.toList().orEmpty()
        if (list.isEmpty()) {
            state.noMore = true
        } else {
            state.videos.addAll(list)
            state.page += 1
        }
        refreshAggregate()
    }

    private fun refreshAggregate() {
        val target = currentSourceKey
        if (target.isNullOrEmpty()) {
            // 全部：聚合所有短剧源
            val merged = ArrayList<Movie.Video>()
            val seen = HashSet<String>()
            // 按源名排序稳定输出
            dramaSources.forEach { (key, _) ->
                sourceListState[key]?.videos?.forEach { v ->
                    val dedup = "${v.sourceKey ?: key}_${v.id}"
                    if (seen.add(dedup)) merged.add(v)
                }
            }
            videos = merged
            tip = if (merged.isEmpty() && dramaSources.isNotEmpty()) "短剧源正在加载或暂无内容" else ""
        } else {
            videos = sourceListState[target]?.videos?.toList().orEmpty()
        }
    }

    private fun switchSource(key: String?) {
        currentSourceKey = key
        refreshAggregate()
    }

    /** 聚合触底：让正在展示的每个源各自翻下一页 */
    private fun loadMoreVisibleSources() {
        if (loading) return
        val targets = if (currentSourceKey.isNullOrEmpty()) {
            dramaSources.map { it.first }
        } else {
            listOf(currentSourceKey!!)
        }
        var triggered = false
        targets.forEach { key ->
            val st = sourceListState[key] ?: return@forEach
            if (!st.noMore && !st.loading) {
                loadSourcePage(key, reset = false)
                triggered = true
            }
        }
        if (!triggered) {
            // 所有源都没更多，隐藏 loadMore 提示
        }
    }

    private fun openDrama(video: Movie.Video) {
        val bundle = Bundle()
        bundle.putString(DramaPlayActivity.EXTRA_VOD_ID, video.id)
        bundle.putString(
            DramaPlayActivity.EXTRA_SOURCE_KEY,
            video.sourceKey?.takeIf { it.isNotEmpty() }
                ?: currentSourceKey
                ?: sourceListState.entries.firstOrNull { it.value.videos.any { v -> v.id == video.id } }?.key
                ?: ""
        )
        bundle.putString(DramaPlayActivity.EXTRA_TITLE, video.name)
        bundle.putString(DramaPlayActivity.EXTRA_PICTURE, video.pic)
        jumpActivity(DramaPlayActivity::class.java, bundle)
    }

    @Composable
    override fun Content() {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                DramaHeader()
                if (dramaSources.isNotEmpty()) {
                    SourceBar(
                        sources = listOf(null to "全部") + dramaSources,
                        currentKey = currentSourceKey,
                        onSelect = { switchSource(it) }
                    )
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        dramaSources.isEmpty() -> CircularProgressIndicator(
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
                            onLoadMore = { loadMoreVisibleSources() },
                            onItemClick = { openDrama(it) }
                        )
                    }
                    if (tip.isNotEmpty()) {
                        Text(
                            text = tip,
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 12.sp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = BlinkDimens.Space4)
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
    private fun DramaHeader() {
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
            val cur = currentSourceKey
            val name = if (cur == null) "全部源" else ApiConfig.get().getSource(cur)?.name.orEmpty()
            val count = if (cur == null) dramaSources.size else 1
            Text(
                text = "★ $name · ${count}个源",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    private fun SourceBar(
        sources: List<Pair<String?, String>>,
        currentKey: String?,
        onSelect: (String?) -> Unit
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
                    onClick = { if (key != currentKey) onSelect(key) }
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
        LaunchedEffect(currentSourceKey) { gridState.scrollToItem(0) }
        LaunchedEffect(videos.size, loading) {
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .distinctUntilChanged()
                .collect { last ->
                    if (!loading && last >= videos.size - 4 && videos.isNotEmpty()) {
                        onLoadMore()
                    }
                }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space4,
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
                val srcName = sourceKeyShort(video.sourceKey)
                if (srcName.isNotEmpty()) {
                    Text(
                        text = srcName,
                        color = Color.White,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .background(
                                color = BlinkColors.Brand.copy(alpha = 0.85f),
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

    private fun sourceKeyShort(key: String?): String {
        if (key.isNullOrEmpty()) return ""
        val name = ApiConfig.get().getSource(key)?.name ?: key
        // 取第一个 / 或空格前的片段，短的好看
        val slash = name.indexOf('/')
        val space = name.indexOf(' ')
        val cut = listOf(slash, space).filter { it > 0 }.minOrNull() ?: name.length
        return name.substring(0, cut).take(8)
    }

    /** 单源分页状态 */
    private class SourcePageState(val key: String) {
        var initialized = false
        var loading = false
        var noMore = false
        var page = 1
        val videos = ArrayList<Movie.Video>()
        fun reset() {
            initialized = true
            loading = false
            noMore = false
            page = 1
            videos.clear()
        }
    }
}
