package com.blinkbox.tv.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
 *
 * 同时持有筛选条件和网格滚动位置，首页内切换频道再切回来时可以原地恢复。
 */
@OptIn(ExperimentalFoundationApi::class)
internal class CategoryPager(
    private val typeId: String,
    private val loadPage: suspend (String, Int, Map<String, String>) -> Result<CategoryPage>,
    initialFilters: List<FilterGroup> = emptyList(),
) {
    val items = mutableStateListOf<MediaItem>()
    val selected = mutableStateMapOf<String, String>()
    val gridState = LazyGridState()

    var filters by mutableStateOf(initialFilters)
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

    /** 首次进入分类频道时加载；已有数据或正在加载时不重复请求 */
    suspend fun ensureLoaded() {
        if (page == 0 && !loading && error == null) reload()
    }

    /** 首屏 / 切换筛选：清空后重新加载第一页 */
    suspend fun reload() = load(1, selected.toMap(), reset = true)

    /** 触底加载下一页 */
    suspend fun loadMore() {
        if (loading || end) return
        load(nextPage, selected.toMap(), reset = false)
    }

    /** 失败重试：仍请求失败的那一页 */
    suspend fun retry() {
        if (loading) return
        load(failedPage.takeIf { it > 0 } ?: nextPage, selected.toMap(), reset = false)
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

/**
 * 首页内嵌的分类频道内容：没有返回按钮和页面标题，
 * 顶部标签栏由 HomeScreen 负责，这里只负责筛选 + 分页网格。
 */
@Composable
internal fun CategoryFeed(
    pager: CategoryPager,
    onOpenDetail: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(pager) { pager.ensureLoaded() }

    // 触底自动翻页（参考 TVBox 的 loadMore 监听）：距离末尾 3 个位置时预加载
    val nearEnd by remember(pager) {
        derivedStateOf {
            val info = pager.gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, pager.page, pager.end, pager.error) {
        if (!nearEnd || pager.page == 0 || pager.loading || pager.end || pager.error != null) {
            return@LaunchedEffect
        }
        pager.loadMore()
    }

    Column(modifier.fillMaxSize()) {
        if (pager.filters.isNotEmpty()) {
            CategoryFilterBar(
                pager = pager,
                onApplied = {
                    scope.launch {
                        pager.gridState.scrollToItem(0)
                        pager.reload()
                    }
                },
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            state = pager.gridState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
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
                                scope.launch { pager.retry() }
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
}

/** 筛选入口：只占一行，点开底部面板选择，避免挤占影片区域。 */
@Composable
private fun CategoryFilterBar(
    pager: CategoryPager,
    onApplied: () -> Unit,
) {
    val accent = LocalAccent.current
    var open by remember { mutableStateOf(false) }
    val activeCount = pager.selected.values.count { it.isNotBlank() }
    val summary = pager.filters.mapNotNull { group ->
        val value = pager.selected[group.key].orEmpty()
        if (value.isBlank()) {
            null
        } else {
            group.values.firstOrNull { it.value == value }?.name ?: value
        }
    }.joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(accent.primary.copy(alpha = 0.10f))
                .border(1.dp, accent.primary.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .clickable { open = true }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = accent.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (activeCount > 0) "筛选 $activeCount" else "筛选",
                color = accent.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = summary.ifEmpty { "全部分类" },
            color = if (summary.isEmpty()) BlinkMuted.copy(alpha = 0.75f) else BlinkText.copy(alpha = 0.88f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }

    if (open) {
        CategoryFilterSheet(
            pager = pager,
            onDismiss = { open = false },
            onConfirm = {
                open = false
                onApplied()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryFilterSheet(
    pager: CategoryPager,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // 草稿选择：点「确定」才应用到列表，直接关掉不影响当前结果
    val draft = remember { mutableStateMapOf<String, String>().apply { putAll(pager.selected) } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF21E1712),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Text(
                text = "筛选",
                color = BlinkText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(14.dp))
            pager.filters.forEach { group ->
                Text(text = group.name, color = BlinkMuted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(group.values) { value ->
                        FilterChip(
                            text = value.name,
                            active = draft[group.key].orEmpty() == value.value,
                        ) {
                            draft[group.key] = value.value
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    GhostButton(text = "重置") { draft.clear() }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    PrimaryButton(text = "确定") {
                        pager.selected.clear()
                        pager.selected.putAll(draft.filterValues { it.isNotBlank() })
                        scope.launch { sheetState.hide() }.invokeOnCompletion { onConfirm() }
                    }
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
                if (active) accent.primary.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.05f),
            )
            .border(
                1.dp,
                if (active) accent.primary.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.10f),
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (active) accent.primary else BlinkText.copy(alpha = 0.78f),
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
