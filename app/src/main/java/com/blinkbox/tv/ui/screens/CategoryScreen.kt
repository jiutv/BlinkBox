package com.blinkbox.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkbox.tv.model.CategoryPage
import com.blinkbox.tv.model.FilterGroup
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.ui.components.MediaCard
import com.blinkbox.tv.ui.theme.BlinkMuted
import com.blinkbox.tv.ui.theme.BlinkText
import com.blinkbox.tv.ui.theme.LocalAccent
import kotlinx.coroutines.launch

/**
 * 分类分页状态（参考 TVBox GridFragment 的分页状态机）：
 * - page / pageCount 驱动「是否还有下一页」，不再靠“返回空列表”猜；
 * - 用 epoch 丢弃切换筛选后返回的旧请求，避免晚到的结果污染列表；
 * - 用 Set 去重，重复页不进入列表，也不让它卡住分页；
 * - 失败只记录失败页，重试仍请求同一页，不会跳页或重复追加。
 */
private class CategoryPager(
    private val typeId: String,
    private val loadPage: suspend (String, Int, Map<String, String>) -> Result<CategoryPage>,
) {
    val items = mutableStateListOf<MediaItem>()
    var filters by mutableStateOf<List<FilterGroup>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var end by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var page by mutableStateOf(0)
        private set
    var pageCount by mutableStateOf(0)
        private set
    var total by mutableStateOf(0)
        private set

    private val seen = HashSet<String>()
    private var epoch = 0
    private var nextPage = 1
    private var failedPage = 0

    /** 首屏 / 切换筛选：清空后重新加载第一页 */
    suspend fun reload(extend: Map<String, String>) = load(1, extend, reset = true)

    /** 触底加载下一页 */
    suspend fun loadMore(extend: Map<String, String>) {
        if (loading || end) return
        load(nextPage, extend, reset = false)
    }

    /** 失败重试：仍请求失败的那一页 */
    suspend fun retry(extend: Map<String, String>) {
        if (loading) return
        load(failedPage.takeIf { it > 0 } ?: nextPage, extend, reset = false)
    }

    private suspend fun load(targetPage: Int, extend: Map<String, String>, reset: Boolean) {
        // 重新加载可以直接打断进行中的请求；普通翻页则排队等待
        if (loading && !reset) return
        val token = if (reset) ++epoch else epoch
        if (reset) {
            items.clear()
            seen.clear()
            page = 0
            pageCount = 0
            total = 0
            nextPage = 1
            failedPage = 0
            end = false
        }
        loading = true
        error = null
        val result = loadPage(typeId, targetPage, extend)
        // 期间筛选已切换，丢弃这次结果
        if (token != epoch) return
        result
            .onSuccess { data ->
                if (data.filters.isNotEmpty()) filters = data.filters
                if (data.total > 0) total = data.total
                if (data.pageCount > 0) pageCount = data.pageCount
                val fresh = data.items.filter { seen.add(it.siteKey + it.id) }
                items.addAll(fresh)
                page = targetPage
                nextPage = targetPage + 1
                failedPage = 0
                end = when {
                    data.items.isEmpty() -> true
                    // 接口明确给了总页数：到最后一页为止
                    pageCount > 0 -> targetPage >= pageCount
                    // 整页都是重复内容，说明接口不认分页，直接收尾，避免死循环
                    fresh.isEmpty() -> true
                    else -> false
                }
            }
            .onFailure {
                failedPage = targetPage
                error = it.message ?: "分类加载失败"
            }
        loading = false
    }
}

@Composable
fun CategoryScreen(
    title: String,
    typeId: String,
    onOpenDetail: (MediaItem) -> Unit,
    onBack: () -> Unit = {},
    loadPage: suspend (String, Int, Map<String, String>) -> Result<CategoryPage>,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    val pager = remember(typeId) { CategoryPager(typeId, loadPage) }
    val selected = remember(typeId) { mutableStateMapOf<String, String>() }
    val gridState = rememberLazyGridState()

    LaunchedEffect(typeId) {
        gridState.scrollToItem(0)
        pager.reload(selected.toMap())
    }

    // 触底自动翻页（参考 TVBox 的 loadMore 监听）：距离末尾 3 个位置时预加载
    val nearEnd by remember(gridState) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, pager.page, pager.end, pager.error) {
        if (!nearEnd || pager.page == 0 || pager.loading || pager.end || pager.error != null) {
            return@LaunchedEffect
        }
        pager.loadMore(selected.toMap())
    }

    val summary = when {
        pager.page == 0 && pager.loading -> "正在加载…"
        pager.total > 0 -> "共 ${pager.total} 部 · 已加载 ${pager.items.size} 部"
        pager.page > 0 -> "已加载 ${pager.items.size} 部"
        else -> ""
    }
    val pageLabel = when {
        pager.page == 0 -> ""
        pager.pageCount > 0 -> " · 第 ${pager.page}/${pager.pageCount} 页"
        else -> " · 第 ${pager.page} 页"
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 96.dp),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackButton(onBack = onBack)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(text = title, color = accent.primary, fontSize = 28.sp)
                        if (summary.isNotEmpty()) {
                            Text(
                                text = summary + pageLabel,
                                color = BlinkMuted,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
                if (pager.filters.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pager.filters.forEach { group ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = group.name,
                                    color = BlinkMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.width(64.dp),
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    items(group.values) { value ->
                                        FilterChip(
                                            text = value.name,
                                            active = selected[group.key].orEmpty() == value.value,
                                        ) {
                                            if (selected[group.key] == value.value) return@FilterChip
                                            selected[group.key] = value.value
                                            scope.launch {
                                                gridState.scrollToItem(0)
                                                pager.reload(selected.toMap())
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        gridItems(pager.items, key = { it.siteKey + it.id }) { item ->
            MediaCard(
                item = item,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onOpenDetail(item) },
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                when {
                    pager.loading -> CircularProgressIndicator(
                        color = accent.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(22.dp),
                    )

                    pager.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(pager.error.orEmpty(), color = BlinkMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        GhostButton(text = "重试") {
                            scope.launch { pager.retry(selected.toMap()) }
                        }
                    }

                    pager.end && pager.items.isNotEmpty() ->
                        Text("已经到底啦", color = BlinkMuted, fontSize = 12.sp)

                    pager.items.isEmpty() && pager.page > 0 -> Text(
                        text = "当前分类暂无内容，试试其他分类或切换片源",
                        color = BlinkMuted,
                        fontSize = 12.sp,
                    )

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun FilterChip(text: String, active: Boolean, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (active) accent.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (active) accent.primary else Color.White.copy(alpha = 0.75f),
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowBackIosNew,
            contentDescription = "返回",
            tint = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun GhostButton(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(140), label = "catG",
    )
    Box(
        Modifier
            .scale(scale)
            .clip(RoundedCornerShape(24.dp))
            .background(if (pressed) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = BlinkText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
