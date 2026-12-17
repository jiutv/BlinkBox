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
 * 短剧模块：直接从配置里的短剧站点拉分类列表，竖版大卡片，点卡片直接进竖屏全屏播放。
 * 分类匹配规则：站点分类名含「短剧 / 短劇 / 微短剧 / 竖屏」，匹配不到时退化为站点的全部分类。
 */
class DramaActivity : ComposeActivity() {

    private lateinit var viewModel: SourceViewModel

    private var sourceKey by mutableStateOf("")
    private var siteName by mutableStateOf("")
    private var cats by mutableStateOf<List<MovieSort.SortData>>(emptyList())
    private var selectedCat by mutableStateOf(0)
    private var videos by mutableStateOf<List<Movie.Video>>(emptyList())
    private var loading by mutableStateOf(false)
    private var noMore by mutableStateOf(false)
    private var tip by mutableStateOf("")
    private var page = 1

    override fun init() {
        viewModel = ViewModelProvider(this).get(SourceViewModel::class.java)
        viewModel.sortResult.observe(this) { onSort(it) }
        viewModel.listResult.observe(this) { onList(it) }
        super.init()
        sourceKey = Hawk.get(HawkConfig.HOME_API, "") ?: ""
        siteName = ApiConfig.get().homeSourceBean?.name.orEmpty()
        viewModel.getSort(sourceKey)
    }

    private fun onSort(xml: AbsSortXml?) {
        val all = xml?.classes?.sortList.orEmpty()
        if (all.isEmpty()) {
            loading = false
            tip = "读取站点分类失败，请检查站点配置"
            return
        }
        val drama = all.filter { isDramaCategory(it.name) }
        tip = if (drama.isEmpty()) "该站点没有「短剧」分类，已展示全部分类" else ""
        cats = if (drama.isNotEmpty()) drama else all
        loadCategory(0)
    }

    private fun isDramaCategory(name: String?): Boolean {
        val text = name ?: return false
        return text.contains("短剧") || text.contains("短劇") ||
            text.contains("微短剧") || text.contains("竖屏") ||
            text.lowercase().contains("drama")
    }

    private fun loadCategory(index: Int) {
        if (cats.isEmpty()) return
        selectedCat = index
        page = 1
        noMore = false
        videos = emptyList()
        loading = true
        viewModel.getList(cats[index], 1)
    }

    private fun loadMore() {
        if (loading || noMore || cats.isEmpty()) return
        loading = true
        viewModel.getList(cats[selectedCat], page)
    }

    private fun onList(xml: AbsXml?) {
        loading = false
        val list = xml?.movie?.videoList?.toList().orEmpty()
        if (list.isEmpty()) {
            noMore = true
            return
        }
        videos = (videos + list).distinctBy { "${it.id}_${it.sourceKey}" }
        page += 1
    }

    /** 点卡片直接进入竖屏全屏播放（红果式体验），不经过详情页 */
    private fun openDrama(video: Movie.Video) {
        val bundle = Bundle()
        bundle.putString(DramaPlayActivity.EXTRA_VOD_ID, video.id)
        bundle.putString(DramaPlayActivity.EXTRA_SOURCE_KEY, video.sourceKey ?: sourceKey)
        bundle.putString(DramaPlayActivity.EXTRA_TITLE, video.name)
        bundle.putString(DramaPlayActivity.EXTRA_PICTURE, video.pic)
        jumpActivity(DramaPlayActivity::class.java, bundle)
    }

    @Composable
    override fun Content() {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                DramaHeader(siteName = siteName)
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
                Box(modifier = Modifier.fillMaxSize()) {
                    when {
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
    private fun DramaHeader(siteName: String) {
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
            if (siteName.isNotEmpty()) {
                Text(
                    text = siteName,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
