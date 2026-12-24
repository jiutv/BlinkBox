package com.github.tvbox.osc.ui.activity

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.lifecycleScope
import android.widget.Toast
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.ui.component.BlinkBackButton
import com.github.tvbox.osc.ui.component.BlinkButton
import com.github.tvbox.osc.ui.component.BlinkButtonStyle
import com.github.tvbox.osc.ui.component.BlinkChip
import com.github.tvbox.osc.ui.component.PosterImage
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.adaptiveSpanCount
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.util.ApkDramaItem
import com.github.tvbox.osc.util.DramaCollectStore
import com.github.tvbox.osc.util.DramaHistoryStore
import com.github.tvbox.osc.util.HongguoSource
import com.github.tvbox.osc.util.SearchHistoryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 短剧模块：只保留红果短剧，列表与分类均走 App 接口（匿名 SDK）。
 * 支持体裁切换、主题快捷分类、完整条件筛选与分页加载，点卡片拉取全部分集后选集播放。
 */
class DramaActivity : ComposeActivity() {

    private companion object {
        /** 首屏/切换筛选时连续预加载的页数（每页 18 部） */
        const val PREFETCH_PAGES = 4
        /** 每次下滑加载更多时连续拉取的页数 */
        const val LOAD_MORE_PAGES = 3
    }

    private var panelRows by mutableStateOf<List<HongguoSource.FilterGroup>>(emptyList())
    /** 当前选中的筛选条件，key 与筛选面板一致（genre / category_dim_theme 等） */
    private var selections by mutableStateOf<Map<String, String>>(emptyMap())
    private var dramas by mutableStateOf<List<ApkDramaItem>>(emptyList())
    private var cursor by mutableStateOf("")
    private var hasMore by mutableStateOf(false)
    private var loading by mutableStateOf(false)
    private var loadingMore by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var error by mutableStateOf(false)
    private var detailLoading by mutableStateOf(false)
    private var historyEntries by mutableStateOf<List<DramaHistoryStore.Entry>>(emptyList())
    private var favoriteIds by mutableStateOf<Set<String>>(emptySet())
    private var showFilterDialog by mutableStateOf(false)
    private var draftSelections by mutableStateOf<Map<String, String>>(emptyMap())
    private var requestSeq = 0

    // 搜索状态（红果 App 搜索接口）
    private var searchMode by mutableStateOf(false)
    private var searchInput by mutableStateOf("")
    private var searchQuery by mutableStateOf("")
    private var searchResults by mutableStateOf<List<ApkDramaItem>>(emptyList())
    private var searchCursor by mutableStateOf("")
    private var searchHasMore by mutableStateOf(false)
    private var searching by mutableStateOf(false)
    private var searchLoadingMore by mutableStateOf(false)
    private var searchStatus by mutableStateOf("")
    private var searchError by mutableStateOf(false)
    private var searchSeq = 0
    private var hotKeywords by mutableStateOf<List<String>>(emptyList())
    private var hotLoading by mutableStateOf(false)
    private var searchHistory by mutableStateOf<List<String>>(emptyList())
    private var suggestions by mutableStateOf<List<String>>(emptyList())
    private var suggestSeq = 0

    // 榜单状态（红果短剧榜单，按内容分类 + 榜单 + 分页；同榜单 10 分钟内缓存）
    private var rankMode by mutableStateOf(false)
    private var rankContents by mutableStateOf<List<HongguoSource.RankContentItem>>(emptyList())
    private var rankContent by mutableStateOf("")
    private var rankBoard by mutableStateOf("")
    private var rankItems by mutableStateOf<List<HongguoSource.RankDrama>>(emptyList())
    private var rankCursor by mutableStateOf("")
    private var rankHasMore by mutableStateOf(false)
    private var rankLoading by mutableStateOf(false)
    private var rankLoadingMore by mutableStateOf(false)
    private var rankStatus by mutableStateOf("")
    private var rankError by mutableStateOf(false)
    private var rankSeq = 0

    private data class RankCacheEntry(
        val contents: List<HongguoSource.RankContentItem>,
        val content: String,
        val board: String,
        val items: List<HongguoSource.RankDrama>,
        val cursor: String,
        val hasMore: Boolean,
        val at: Long
    )

    private val rankCache = HashMap<String, RankCacheEntry>()

    override fun init() {
        super.init()
        loadHistory()
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        // 从播放页返回后同步最新观看进度
        loadHistory()
    }

    private fun loadHistory() {
        historyEntries = DramaHistoryStore.recent(12)
        favoriteIds = DramaCollectStore.ids()
        searchHistory = SearchHistoryStore.recent()
    }

    /** 收藏/取消收藏短剧，列表与选集弹窗共用 */
    private fun toggleFavorite(drama: ApkDramaItem) {
        val adding = !favoriteIds.contains(drama.id)
        if (adding) {
            DramaCollectStore.add(
                seriesId = drama.id,
                title = drama.title,
                cover = drama.cover,
                category = drama.category,
                note = drama.note
            )
        } else {
            DramaCollectStore.remove(drama.id)
        }
        favoriteIds = DramaCollectStore.ids()
        Toast.makeText(this, if (adding) "已收藏短剧" else "已取消收藏", Toast.LENGTH_SHORT).show()
    }

    private fun successStatus(): String {
        val count = dramas.size
        if (count == 0) return "暂无短剧"
        return if (hasMore) "已加载 $count 部短剧 · 下滑加载更多" else "已加载 $count 部短剧 · 已全部加载"
    }

    private fun clearList() {
        dramas = emptyList()
        cursor = ""
        hasMore = false
    }

    private fun applyPage(page: HongguoSource.DramaPage, replace: Boolean) {
        val mapped = page.items.map { it.toApkDramaItem() }
        if (replace) {
            dramas = mapped
        } else {
            val known = dramas.map { it.id }.toHashSet()
            val fresh = mapped.filter { known.add(it.id) }
            if (fresh.isEmpty()) {
                hasMore = false
                cursor = page.cursor
                return
            }
            dramas = dramas + fresh
        }
        cursor = page.cursor
        hasMore = page.hasMore
    }

    private fun HongguoSource.Drama.toApkDramaItem() = ApkDramaItem(
        id = id,
        title = title,
        cover = cover,
        category = category,
        note = if (episodeCount > 0) "共${episodeCount}集" else "",
        episodes = emptyList()
    )

    /** 重新加载分类面板与列表（体裁切换、刷新、重置筛选时调用） */
    private fun refreshAll() {
        val seq = ++requestSeq
        loading = true
        loadingMore = false
        error = false
        clearList()
        status = "正在加载红果短剧…"
        val picked = selections
        val genre = picked["genre"].orEmpty()
        lifecycleScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) {
                    HongguoSource.loadFilterPanel(this@DramaActivity, genre)
                }
                if (seq != requestSeq) return@launch
                panelRows = rows
                fillListPages(
                    seq = seq,
                    picked = picked,
                    startCursor = null,
                    replaceFirst = true,
                    maxPages = PREFETCH_PAGES
                )
            } catch (e: CancellationException) {
                if (seq == requestSeq) {
                    loading = false
                    loadingMore = false
                }
                throw e
            } catch (e: Throwable) {
                if (seq != requestSeq) return@launch
                loading = false
                loadingMore = false
                error = true
                status = e.message ?: "加载失败，请重试"
            }
        }
    }

    /** 只重新加载列表（面板不变的分类/筛选变化时调用） */
    private fun refreshListOnly() {
        val seq = ++requestSeq
        loading = true
        loadingMore = false
        error = false
        clearList()
        status = "正在加载红果短剧…"
        val picked = selections
        lifecycleScope.launch {
            try {
                fillListPages(
                    seq = seq,
                    picked = picked,
                    startCursor = null,
                    replaceFirst = true,
                    maxPages = PREFETCH_PAGES
                )
            } catch (e: CancellationException) {
                if (seq == requestSeq) {
                    loading = false
                    loadingMore = false
                }
                throw e
            } catch (e: Throwable) {
                if (seq != requestSeq) return@launch
                loading = false
                loadingMore = false
                error = true
                status = e.message ?: "加载失败，请重试"
            }
        }
    }

    private fun loadMore() {
        if (loading || loadingMore || !hasMore) return
        val seq = requestSeq
        loadingMore = true
        error = false
        val picked = selections
        val nextCursor = cursor.ifEmpty { null }
        lifecycleScope.launch {
            try {
                fillListPages(
                    seq = seq,
                    picked = picked,
                    startCursor = nextCursor,
                    replaceFirst = false,
                    maxPages = LOAD_MORE_PAGES
                )
            } catch (e: CancellationException) {
                if (seq == requestSeq) loadingMore = false
                throw e
            } catch (e: Throwable) {
                if (seq != requestSeq) return@launch
                loadingMore = false
                error = true
                status = e.message ?: "加载更多失败，请重试"
            }
        }
    }

    /** 连续拉取多页并逐步追加到列表：第一页到达就立刻展示，后续页在后台补齐。 */
    private suspend fun fillListPages(
        seq: Int,
        picked: Map<String, String>,
        startCursor: String?,
        replaceFirst: Boolean,
        maxPages: Int
    ) {
        var nextCursor = startCursor
        var replace = replaceFirst
        for (i in 0 until maxPages) {
            val page = withContext(Dispatchers.IO) {
                HongguoSource.loadFilterPage(this@DramaActivity, picked, nextCursor)
            }
            if (seq != requestSeq) return
            applyPage(page, replace = replace)
            replace = false
            if (replaceFirst && i == 0) loading = false
            error = false
            status = successStatus()
            val canContinue = page.hasMore && page.cursor.isNotEmpty() && page.items.isNotEmpty()
            if (!canContinue) {
                hasMore = false
                cursor = page.cursor
                break
            }
            nextCursor = page.cursor
            if (i + 1 < maxPages) loadingMore = true
        }
        loadingMore = false
        loading = false
        status = successStatus()
    }

    private fun searchSuccessStatus(): String {
        val count = searchResults.size
        if (count == 0) return "没有找到「$searchQuery」相关短剧"
        return if (searchHasMore) "找到 $count 部相关短剧 · 下滑加载更多" else "找到 $count 部相关短剧"
    }

    private fun enterSearch() {
        searchMode = true
        if (searchResults.isEmpty() && !searching) {
            searchStatus = ""
            searchError = false
        }
        searchHistory = SearchHistoryStore.recent()
        if (hotKeywords.isEmpty() && !hotLoading) loadHotKeywords()
    }

    private fun exitSearch() {
        searchMode = false
    }

    private fun loadHotKeywords() {
        hotLoading = true
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                HongguoSource.hotSearchKeywords(this@DramaActivity)
            }
            hotKeywords = list
            hotLoading = false
        }
    }

    /** 输入变化时防抖请求联想词 */
    private fun onSearchInputChanged(value: String) {
        searchInput = value
        suggestions = emptyList()
        val seq = ++suggestSeq
        val prefix = value.trim()
        if (prefix.isEmpty()) return
        lifecycleScope.launch {
            delay(250L)
            if (seq != suggestSeq) return@launch
            val list = withContext(Dispatchers.IO) {
                HongguoSource.suggestKeywords(this@DramaActivity, prefix)
            }
            if (seq == suggestSeq) suggestions = list
        }
    }

    private fun clearSearchHistory() {
        SearchHistoryStore.clear()
        searchHistory = emptyList()
    }

    private fun submitSearch(inputKeyword: String = searchInput) {
        val text = inputKeyword.trim()
        searchInput = text
        if (text.isEmpty()) {
            searchStatus = "请输入要搜索的剧名"
            searchError = false
            searchResults = emptyList()
            searchHasMore = false
            return
        }
        SearchHistoryStore.add(text)
        searchHistory = SearchHistoryStore.recent()
        suggestions = emptyList()
        suggestSeq++
        val keyword = text
        searchQuery = keyword
        val seq = ++searchSeq
        searching = true
        searchLoadingMore = false
        searchError = false
        searchResults = emptyList()
        searchCursor = ""
        searchHasMore = false
        searchStatus = "正在搜索「$keyword」…"
        lifecycleScope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    HongguoSource.searchPage(this@DramaActivity, keyword, null)
                }
                if (seq != searchSeq) return@launch
                searchResults = page.items.map { it.toApkDramaItem() }
                searchCursor = page.cursor
                searchHasMore = page.hasMore
                searching = false
                searchError = false
                searchStatus = searchSuccessStatus()
            } catch (e: CancellationException) {
                if (seq == searchSeq) searching = false
                throw e
            } catch (e: Throwable) {
                if (seq != searchSeq) return@launch
                searching = false
                searchError = true
                searchStatus = e.message ?: "搜索失败，请重试"
            }
        }
    }

    private fun loadMoreSearch() {
        if (searching || searchLoadingMore || !searchHasMore) return
        val keyword = searchQuery.trim()
        if (keyword.isEmpty()) return
        val seq = searchSeq
        searchLoadingMore = true
        val nextCursor = searchCursor.ifEmpty { null }
        lifecycleScope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    HongguoSource.searchPage(this@DramaActivity, keyword, nextCursor)
                }
                if (seq != searchSeq) return@launch
                val known = searchResults.map { it.id }.toHashSet()
                val fresh = page.items.map { it.toApkDramaItem() }.filter { known.add(it.id) }
                searchResults = searchResults + fresh
                searchCursor = page.cursor
                searchHasMore = page.hasMore && fresh.isNotEmpty()
                searchLoadingMore = false
                searchError = false
                searchStatus = searchSuccessStatus()
            } catch (e: CancellationException) {
                if (seq == searchSeq) searchLoadingMore = false
                throw e
            } catch (e: Throwable) {
                if (seq != searchSeq) return@launch
                searchLoadingMore = false
                searchError = true
                searchStatus = e.message ?: "加载更多失败，请重试"
            }
        }
    }

    private fun changeGenre(value: String) {
        if (selections["genre"].orEmpty() == value) return
        selections = if (value.isEmpty()) emptyMap() else mapOf("genre" to value)
        refreshAll()
    }

    private fun selectCategory(key: String, value: String) {
        if (selections[key].orEmpty() == value) return
        val next = LinkedHashMap(selections)
        if (value.isEmpty()) next.remove(key) else next[key] = value
        selections = next
        refreshListOnly()
    }

    private fun confirmFilter() {
        showFilterDialog = false
        val oldGenre = selections["genre"].orEmpty()
        val newGenre = draftSelections["genre"].orEmpty()
        val changed = draftSelections != selections
        selections = draftSelections
        if (newGenre != oldGenre) {
            refreshAll()
        } else if (changed) {
            refreshListOnly()
        }
    }

    private fun enterRank() {
        if (searchMode) searchMode = false
        rankMode = true
        if (rankItems.isEmpty() && !rankLoading) loadRank(reset = true)
    }

    private fun exitRank() {
        rankMode = false
    }

    private fun rankSuccessStatus(): String {
        val count = rankItems.size
        if (count == 0) return "该榜单暂无短剧"
        return if (rankHasMore) "已加载 $count 部 · 下滑加载更多" else "已加载 $count 部 · 已全部加载"
    }

    private fun cachedRank(content: String, board: String): RankCacheEntry? {
        val now = System.currentTimeMillis()
        val fresh = { e: RankCacheEntry -> now - e.at < 10 * 60_000L }
        return if (board.isNotEmpty()) {
            rankCache["$content|$board"]?.takeIf(fresh)
        } else {
            rankCache.values.firstOrNull { it.content == content && fresh(it) }
        }
    }

    private fun loadRank(reset: Boolean, force: Boolean = false) {
        if (reset && !force) {
            val cached = cachedRank(rankContent, rankBoard)
            if (cached != null) {
                rankContents = cached.contents
                rankContent = cached.content
                rankBoard = cached.board
                rankItems = cached.items
                rankCursor = cached.cursor
                rankHasMore = cached.hasMore
                rankLoading = false
                rankLoadingMore = false
                rankError = false
                rankStatus = rankSuccessStatus()
                return
            }
        }
        val seq = ++rankSeq
        if (reset) {
            rankLoading = true
            rankLoadingMore = false
            rankError = false
            rankItems = emptyList()
            rankCursor = ""
            rankHasMore = false
            rankStatus = "正在加载短剧榜单…"
        } else {
            rankLoadingMore = true
            rankError = false
        }
        val reqContent = rankContent.ifBlank { null }
        val reqBoard = rankBoard.ifBlank { null }
        val reqCursor = if (reset) null else rankCursor.ifBlank { null }
        lifecycleScope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    HongguoSource.loadRankPage(this@DramaActivity, reqContent, reqBoard, reqCursor)
                }
                if (seq != rankSeq) return@launch
                if (page.contents.isNotEmpty()) rankContents = page.contents
                if (page.content.isNotEmpty()) rankContent = page.content
                rankBoard = page.board
                if (reset) {
                    rankItems = page.items
                    rankCursor = page.cursor
                    rankHasMore = page.hasMore
                } else {
                    val known = rankItems.map { it.drama.id }.toHashSet()
                    val fresh = page.items.filter { known.add(it.drama.id) }
                    rankItems = rankItems + fresh
                    rankCursor = page.cursor
                    rankHasMore = page.hasMore && fresh.isNotEmpty()
                }
                rankLoading = false
                rankLoadingMore = false
                rankError = false
                rankStatus = rankSuccessStatus()
                rankCache["$rankContent|$rankBoard"] = RankCacheEntry(
                    contents = rankContents,
                    content = rankContent,
                    board = rankBoard,
                    items = rankItems,
                    cursor = rankCursor,
                    hasMore = rankHasMore,
                    at = System.currentTimeMillis()
                )
            } catch (e: CancellationException) {
                if (seq == rankSeq) {
                    rankLoading = false
                    rankLoadingMore = false
                }
                throw e
            } catch (e: Throwable) {
                if (seq != rankSeq) return@launch
                rankLoading = false
                rankLoadingMore = false
                rankError = true
                rankStatus = e.message ?: "加载榜单失败，请重试"
            }
        }
    }

    private fun loadMoreRank() {
        if (rankLoading || rankLoadingMore || !rankHasMore) return
        loadRank(reset = false)
    }

    private fun selectRankContent(id: String) {
        if (rankContent == id) return
        rankContent = id
        rankBoard = ""
        loadRank(reset = true)
    }

    private fun selectRankBoard(id: String) {
        if (rankBoard == id) return
        rankBoard = id
        loadRank(reset = true)
    }

    /** 点影片直接播放：有观看记录从上次集数续播，否则从第 1 集开始 */
    private fun onDramaClick(
        drama: ApkDramaItem,
        fromSearch: Boolean,
        resumeIndex: Int? = null
    ) {
        if (detailLoading) return
        detailLoading = true
        val loadingTip = "正在获取《${drama.title}》的剧集…"
        if (fromSearch) {
            searchError = false
            searchStatus = loadingTip
        } else {
            error = false
            status = loadingTip
        }
        lifecycleScope.launch {
            try {
                val eps = withContext(Dispatchers.IO) {
                    HongguoSource.listEpisodes(this@DramaActivity, drama.id)
                }
                detailLoading = false
                val updated = drama.copy(episodes = eps)
                dramas = dramas.map { if (it.id == updated.id) updated else it }
                searchResults = searchResults.map { if (it.id == updated.id) updated else it }
                val savedIndex = resumeIndex
                    ?: DramaHistoryStore.entry(drama.id)?.episodeIndex
                    ?: 0
                if (fromSearch) {
                    searchError = false
                    searchStatus = searchSuccessStatus()
                } else {
                    error = false
                    status = successStatus()
                }
                openApkDrama(updated, savedIndex)
            } catch (e: CancellationException) {
                detailLoading = false
                throw e
            } catch (e: Throwable) {
                detailLoading = false
                val message = e.message ?: "获取剧集失败，请重试"
                if (fromSearch) {
                    searchError = true
                    searchStatus = message
                } else {
                    error = true
                    status = message
                }
            }
        }
    }

    private fun openApkDrama(drama: ApkDramaItem, episodeIndex: Int) {
        val episodes = drama.episodes
        if (episodes.isEmpty()) return
        val index = episodeIndex.coerceIn(0, episodes.size - 1)
        val usable = ArrayList<com.github.tvbox.osc.util.ApkDramaEpisode>()
        var outIndex = 0
        episodes.forEachIndexed { i, ep ->
            if (!ep.url.startsWith("playid:") && ep.url.isNotBlank()) {
                if (i == index) outIndex = usable.size
                usable.add(ep)
            }
        }
        if (usable.isEmpty()) return
        // 打开即写入观看记录，播放中切集后由播放页在 onPause 时更新
        DramaHistoryStore.record(
            seriesId = drama.id,
            title = drama.title,
            cover = drama.cover,
            episodeIndex = outIndex,
            episodeName = usable[outIndex].name,
            episodeCount = usable.size
        )
        val bundle = Bundle()
        bundle.putString(DramaPlayActivity.EXTRA_DRAMA_ID, drama.id)
        bundle.putBoolean(DramaPlayActivity.EXTRA_FROM_LIST, true)
        bundle.putString(DramaPlayActivity.EXTRA_APK_TITLE, drama.title)
        bundle.putString(DramaPlayActivity.EXTRA_APK_PICTURE, drama.cover)
        bundle.putString(
            DramaPlayActivity.EXTRA_APK_EPISODES,
            com.google.gson.Gson().toJson(usable)
        )
        bundle.putInt(DramaPlayActivity.EXTRA_APK_INDEX, outIndex)
        jumpActivity(DramaPlayActivity::class.java, bundle)
    }

    private fun genreOptions(): List<HongguoSource.FilterOption> {
        val row = panelRows.firstOrNull { it.key == "genre" }
        val options = row?.options.orEmpty()
        if (options.isNotEmpty()) return options
        return listOf(
            HongguoSource.FilterOption("真人剧", "short_play"),
            HongguoSource.FilterOption("漫剧", "comic_series"),
            HongguoSource.FilterOption("AI剧", "ai_series")
        )
    }

    private fun extraFilterCount(): Int {
        return selections.count { (key, value) ->
            key != "genre" && key != "category_dim_theme" && value.isNotBlank()
        }
    }

    @Composable
    override fun Content() {
        val typography = LocalBlinkTypography.current
        val historyMap = historyEntries.associateBy { it.seriesId }
        BackHandler(enabled = searchMode) { exitSearch() }
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                DramaHeader(
                    typography = typography,
                    searchMode = searchMode,
                    rankMode = rankMode,
                    loadedCount = dramas.size,
                    loading = if (rankMode) rankLoading else loading,
                    onBack = {
                        when {
                            searchMode -> exitSearch()
                            rankMode -> exitRank()
                            else -> finish()
                        }
                    },
                    onRefresh = { if (rankMode) loadRank(reset = true, force = true) else refreshAll() },
                    onExitRank = { exitRank() },
                    onToggleSearch = { if (searchMode) exitSearch() else enterSearch() }
                )
                if (searchMode) {
                    SearchBar(
                        typography = typography,
                        input = searchInput,
                        searching = searching,
                        onInput = { onSearchInputChanged(it) },
                        onSubmit = { submitSearch() }
                    )
                    val typing = searchInput.trim()
                    val showDiscovery = typing.isEmpty() && searchQuery.isBlank()
                    val showSuggestions = typing.isNotEmpty() && typing != searchQuery
                    if (showDiscovery) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            SearchDiscoveryPanel(
                                typography = typography,
                                history = searchHistory,
                                hot = hotKeywords,
                                hotLoading = hotLoading,
                                onPick = { submitSearch(it) },
                                onClearHistory = { clearSearchHistory() }
                            )
                        }
                    } else if (showSuggestions) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            SearchSuggestionPanel(
                                typography = typography,
                                keyword = typing,
                                suggestions = suggestions,
                                onPick = { submitSearch(it) }
                            )
                        }
                    } else {
                        SearchStatusBar(
                            typography = typography,
                            status = searchStatus,
                            loading = searching || searchLoadingMore || detailLoading,
                            error = searchError
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            DramaGridContent(
                                items = searchResults,
                                loading = searching,
                                loadingMore = searchLoadingMore,
                                error = searchError,
                                hasMore = searchHasMore,
                                status = searchStatus,
                                emptyText = "没有找到相关短剧",
                                historyMap = historyMap,
                                favoriteIds = favoriteIds,
                                onRetry = { submitSearch() },
                                onLoadMore = { loadMoreSearch() },
                                onItemClick = { onDramaClick(it, true) }
                            )
                        }
                    }
                } else if (rankMode) {
                    val visibleContents = rankContents.filter {
                        !it.id.contains("celebrity", ignoreCase = true) &&
                            !it.name.contains("演员")
                    }
                    RankContentBar(
                        options = visibleContents,
                        selected = rankContent,
                        onSelect = { selectRankContent(it) }
                    )
                    val boards = visibleContents.firstOrNull { it.id == rankContent }?.boards.orEmpty()
                    if (boards.isNotEmpty()) {
                        RankBoardBar(
                            boards = boards,
                            selected = rankBoard,
                            onSelect = { selectRankBoard(it) }
                        )
                    }
                    RankListContent(
                        typography = typography,
                        items = rankItems,
                        loading = rankLoading,
                        loadingMore = rankLoadingMore,
                        error = rankError,
                        hasMore = rankHasMore,
                        status = rankStatus,
                        historyMap = historyMap,
                        favoriteIds = favoriteIds,
                        onRetry = { loadRank(reset = true, force = true) },
                        onLoadMore = { loadMoreRank() },
                        onItemClick = { item ->
                            onDramaClick(
                                ApkDramaItem(
                                    id = item.drama.id,
                                    title = item.drama.title,
                                    cover = item.drama.cover,
                                    category = item.drama.category,
                                    note = if (item.drama.episodeCount > 0) "共${item.drama.episodeCount}集" else "",
                                    episodes = emptyList()
                                ),
                                false
                            )
                        }
                    )
                } else {
                    if (loading || error || detailLoading) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = BlinkDimens.PageHorizontal,
                                    vertical = BlinkDimens.Space2
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (loading || detailLoading) {
                                CircularProgressIndicator(
                                    color = BlinkColors.Brand,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                            }
                            Text(
                                text = status.ifEmpty { "正在加载红果短剧…" },
                                color = if (error) BlinkColors.Error else BlinkColors.TextSecondary,
                                style = typography.caption,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    GenreBar(
                        options = genreOptions(),
                        selected = selections["genre"].orEmpty(),
                        onSelect = { changeGenre(it) },
                        onOpenRank = { enterRank() }
                    )
                    val themeGroup = panelRows.firstOrNull { it.key == "category_dim_theme" }
                    CategoryBar(
                        group = themeGroup,
                        selected = selections["category_dim_theme"].orEmpty(),
                        extraCount = extraFilterCount(),
                        onSelect = { selectCategory("category_dim_theme", it) },
                        onOpenFilter = {
                            draftSelections = selections
                            showFilterDialog = true
                        }
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        DramaGridContent(
                            items = dramas,
                            loading = loading,
                            loadingMore = loadingMore,
                            error = error,
                            hasMore = hasMore,
                            status = status,
                            emptyText = "该分类暂无短剧，换个条件试试",
                            historyMap = historyMap,
                            favoriteIds = favoriteIds,
                            onRetry = { refreshAll() },
                            onLoadMore = { loadMore() },
                            onItemClick = { onDramaClick(it, false) }
                        )
                    }
                }
            }
        }
        if (showFilterDialog) {
            FilterDialog(
                rows = panelRows.filter { it.key != "genre" },
                draft = draftSelections,
                onDraftChange = { draftSelections = it },
                onReset = { draftSelections = emptyMap() },
                onConfirm = { confirmFilter() },
                onDismiss = { showFilterDialog = false }
            )
        }
    }

    @Composable
    private fun DramaHeader(
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        searchMode: Boolean,
        rankMode: Boolean,
        loadedCount: Int,
        loading: Boolean,
        onBack: () -> Unit,
        onRefresh: () -> Unit,
        onExitRank: () -> Unit,
        onToggleSearch: () -> Unit
    ) {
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
            BlinkBackButton(onClick = onBack)
            Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            Text(
                text = when {
                    searchMode -> "短剧搜索"
                    rankMode -> "短剧榜单"
                    else -> "已加载 $loadedCount 部短剧"
                },
                color = BlinkColors.TextPrimary,
                fontSize = if (searchMode) 22.sp else 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = BlinkDimens.Space8)
            )
            if (!searchMode) {
                BlinkChip(
                    text = if (loading) "刷新中" else "刷新列表",
                    selected = false,
                    onClick = { if (!loading) onRefresh() }
                )
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            }
            if (rankMode && !searchMode) {
                BlinkChip(
                    text = "返回列表",
                    selected = false,
                    onClick = onExitRank
                )
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            }
            BlinkChip(
                text = if (searchMode) "返回列表" else "搜索",
                selected = searchMode,
                onClick = onToggleSearch
            )
        }
    }

    @Composable
    private fun SearchBar(
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        input: String,
        searching: Boolean,
        onInput: (String) -> Unit,
        onSubmit: () -> Unit
    ) {
        val focusRequester = remember { FocusRequester() }
        val shape = BlinkShapes.Radius8
        LaunchedEffect(Unit) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space4),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(BlinkColors.GhostFill)
                    .border(BlinkDimens.Stroke, BlinkColors.Stroke, shape)
                    .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space8)
            ) {
                if (input.isEmpty()) {
                    Text(
                        text = "搜索红果短剧，如：重生、爱情…",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = onInput,
                    singleLine = true,
                    textStyle = typography.caption.copy(color = BlinkColors.TextPrimary),
                    cursorBrush = SolidColor(BlinkColors.Brand),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            BlinkButton(
                text = if (searching) "搜索中…" else "搜索",
                onClick = onSubmit,
                enabled = !searching,
                contentPadding = PaddingValues(
                    horizontal = BlinkDimens.Space12,
                    vertical = BlinkDimens.Space8
                )
            )
        }
    }

    @Composable
    private fun SearchStatusBar(
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        status: String,
        loading: Boolean,
        error: Boolean
    ) {
        if (status.isEmpty()) return
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space2),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = BlinkColors.Brand,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            }
            Text(
                text = status,
                color = if (error) BlinkColors.Error else BlinkColors.TextSecondary,
                style = typography.caption,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }

    /** 搜索页初始状态：搜索历史 + 热门搜索 */
    @Composable
    private fun SearchDiscoveryPanel(
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        history: List<String>,
        hot: List<String>,
        hotLoading: Boolean,
        onPick: (String) -> Unit,
        onClearHistory: () -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = BlinkDimens.Space4)
        ) {
            if (history.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BlinkDimens.PageHorizontal),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "搜索历史",
                        color = BlinkColors.TextSecondary,
                        style = typography.sub.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "清空",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption.copy(fontSize = 13.sp),
                        modifier = Modifier
                            .clickable(onClick = onClearHistory)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.height(BlinkDimens.Space4))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
                ) {
                    items(history, key = { "h_$it" }) { word ->
                        BlinkChip(
                            text = word,
                            selected = false,
                            onClick = { onPick(word) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(BlinkDimens.Space12))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "热门搜索",
                    color = BlinkColors.TextSecondary,
                    style = typography.sub.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f)
                )
                if (hotLoading) {
                    CircularProgressIndicator(
                        color = BlinkColors.Brand,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space4))
            if (hot.isEmpty() && !hotLoading) {
                Text(
                    text = "暂无热门搜索词",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption,
                    modifier = Modifier.padding(
                        horizontal = BlinkDimens.PageHorizontal,
                        vertical = BlinkDimens.Space8
                    )
                )
            } else {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
                ) {
                    items(hot, key = { "t_$it" }) { word ->
                        BlinkChip(
                            text = word,
                            selected = false,
                            onClick = { onPick(word) }
                        )
                    }
                }
            }
        }
    }

    /** 输入时的搜索联想词列表 */
    @Composable
    private fun SearchSuggestionPanel(
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        keyword: String,
        suggestions: List<String>,
        onPick: (String) -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPick(keyword) }
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "搜索「$keyword」",
                    color = BlinkColors.Brand,
                    style = typography.sub.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            suggestions.forEach { word ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(word) }
                        .padding(horizontal = BlinkDimens.PageHorizontal, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = word,
                        color = BlinkColors.TextPrimary,
                        style = typography.sub.copy(fontSize = 15.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    /** 榜单内容分类（全部 / 真人剧 / 漫剧 / AI剧…） */
    @Composable
    private fun RankContentBar(
        options: List<HongguoSource.RankContentItem>,
        selected: String,
        onSelect: (String) -> Unit
    ) {
        if (options.isEmpty()) return
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                horizontal = BlinkDimens.PageHorizontal,
                vertical = BlinkDimens.Space4
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
        ) {
            items(options, key = { "c_${it.id}" }) { option ->
                BlinkChip(
                    text = option.name.ifBlank { "全部" },
                    selected = selected == option.id,
                    onClick = { onSelect(option.id) }
                )
            }
        }
    }

    /** 当前内容分类下的各个榜单 */
    @Composable
    private fun RankBoardBar(
        boards: List<HongguoSource.RankBoardItem>,
        selected: String,
        onSelect: (String) -> Unit
    ) {
        if (boards.isEmpty()) return
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                horizontal = BlinkDimens.PageHorizontal,
                vertical = BlinkDimens.Space2
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
        ) {
            items(boards, key = { "b_${it.id}" }) { board ->
                BlinkChip(
                    text = board.name,
                    selected = selected == board.id,
                    onClick = { onSelect(board.id) }
                )
            }
        }
    }

    /** 短剧榜单列表：名次 + 封面 + 剧名/热度/集数，自动加载更多 */
    @Composable
    private fun RankListContent(
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        items: List<HongguoSource.RankDrama>,
        loading: Boolean,
        loadingMore: Boolean,
        error: Boolean,
        hasMore: Boolean,
        status: String,
        historyMap: Map<String, DramaHistoryStore.Entry>,
        favoriteIds: Set<String>,
        onRetry: () -> Unit,
        onLoadMore: () -> Unit,
        onItemClick: (HongguoSource.RankDrama) -> Unit
    ) {
        if (items.isEmpty() && loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = BlinkColors.Brand, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.height(BlinkDimens.Space8))
                    Text(
                        text = status.ifEmpty { "正在加载短剧榜单…" },
                        color = BlinkColors.TextSecondary,
                        style = typography.caption
                    )
                }
            }
            return
        }
        if (items.isEmpty() && error) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = status.ifEmpty { "加载榜单失败，请重试" },
                        color = BlinkColors.Error,
                        style = typography.sub
                    )
                    Spacer(modifier = Modifier.height(BlinkDimens.Space8))
                    BlinkButton(text = "重试", onClick = onRetry)
                }
            }
            return
        }
        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = status.ifEmpty { "该榜单暂无短剧" },
                    color = BlinkColors.TextSecondary,
                    style = typography.sub
                )
            }
            return
        }
        val listState = rememberLazyListState()
        LaunchedEffect(listState, items.size, hasMore, loading, loadingMore) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .distinctUntilChanged()
                .collect { last ->
                    if (hasMore && !loading && !loadingMore && last >= items.size - 3) {
                        onLoadMore()
                    }
                }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space4,
                bottom = BlinkDimens.Space12
            ),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
        ) {
            items(items, key = { "${it.drama.id}_${it.rank}" }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(BlinkShapes.Card)
                        .background(BlinkColors.Card)
                        .border(BlinkDimens.Stroke, BlinkColors.Stroke, BlinkShapes.Card)
                        .clickable { onItemClick(item) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.rank.toString(),
                        color = when (item.rank) {
                            1 -> Color(0xFFFFB300)
                            2 -> Color(0xFFB0BEC5)
                            3 -> Color(0xFFD7A86E)
                            else -> BlinkColors.TextTertiary
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.width(32.dp)
                    )
                    PosterImage(
                        url = item.drama.cover,
                        label = item.drama.title,
                        modifier = Modifier
                            .width(58.dp)
                            .height(78.dp),
                        cornerRadius = 8.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.drama.title,
                            color = BlinkColors.TextPrimary,
                            style = typography.sub.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val detail = listOfNotNull(
                            item.score.takeIf { it.isNotBlank() },
                            item.drama.episodeCount.takeIf { it > 0 }?.let { "共${it}集" },
                            historyMap[item.drama.id]?.let { "看到${it.episodeLabel()}" }
                        ).joinToString(" · ").ifEmpty { "短剧" }
                        Text(
                            text = detail,
                            color = BlinkColors.TextSecondary,
                            style = typography.caption.copy(fontSize = 13.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.drama.id in favoriteIds) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "★",
                            color = BlinkColors.Brand,
                            fontSize = 16.sp
                        )
                    }
                }
            }
            item(key = "rank_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = BlinkDimens.Space8),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        loadingMore -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                color = BlinkColors.Brand,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                            Text(
                                text = "加载更多…",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        }
                        hasMore -> Text(
                            text = "上滑加载更多",
                            color = BlinkColors.TextTertiary,
                            style = typography.caption
                        )
                        else -> Text(
                            text = "已加载全部",
                            color = BlinkColors.TextTertiary,
                            style = typography.caption
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun GenreBar(
        options: List<HongguoSource.FilterOption>,
        selected: String,
        onSelect: (String) -> Unit,
        onOpenRank: () -> Unit
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                horizontal = BlinkDimens.PageHorizontal,
                vertical = BlinkDimens.Space4
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
        ) {
            item {
                BlinkChip(
                    text = "榜单",
                    selected = false,
                    onClick = onOpenRank
                )
            }
            item {
                BlinkChip(
                    text = "全部",
                    selected = selected.isEmpty(),
                    onClick = { onSelect("") }
                )
            }
            items(count = options.size) { index ->
                val opt = options[index]
                BlinkChip(
                    text = opt.name,
                    selected = selected == opt.value,
                    onClick = { onSelect(opt.value) }
                )
            }
        }
    }

    @Composable
    private fun CategoryBar(
        group: HongguoSource.FilterGroup?,
        selected: String,
        extraCount: Int,
        onSelect: (String) -> Unit,
        onOpenFilter: () -> Unit
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = BlinkDimens.PageHorizontal,
                    end = BlinkDimens.Space8,
                    top = BlinkDimens.Space2,
                    bottom = BlinkDimens.Space4
                ),
                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
            ) {
                item {
                    BlinkChip(
                        text = "全部",
                        selected = selected.isEmpty(),
                        onClick = { onSelect("") }
                    )
                }
                val options = group?.options.orEmpty()
                items(count = options.size) { index ->
                    val opt = options[index]
                    BlinkChip(
                        text = opt.name,
                        selected = selected == opt.value,
                        onClick = { onSelect(opt.value) }
                    )
                }
            }
            Box(modifier = Modifier.padding(end = BlinkDimens.PageHorizontal)) {
                BlinkChip(
                    text = if (extraCount > 0) "筛选($extraCount)" else "筛选",
                    selected = extraCount > 0,
                    onClick = onOpenFilter
                )
            }
        }
    }

    @Composable
    private fun DramaGridContent(
        items: List<ApkDramaItem>,
        loading: Boolean,
        loadingMore: Boolean,
        error: Boolean,
        hasMore: Boolean,
        status: String,
        emptyText: String,
        historyMap: Map<String, DramaHistoryStore.Entry> = emptyMap(),
        favoriteIds: Set<String> = emptySet(),
        onRetry: () -> Unit,
        onLoadMore: () -> Unit,
        onItemClick: (ApkDramaItem) -> Unit
    ) {
        val typography = LocalBlinkTypography.current
        when {
            loading && items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = BlinkColors.Brand,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                        Text(
                            text = "正在加载…",
                            color = BlinkColors.TextSecondary,
                            style = typography.caption
                        )
                    }
                }
            }
            error && items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = BlinkDimens.PageHorizontal)
                    ) {
                        Text(
                            text = status.ifEmpty { "加载失败" },
                            color = BlinkColors.Error,
                            style = typography.caption,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(BlinkDimens.Space12))
                        BlinkButton(
                            text = "重试",
                            onClick = onRetry,
                            contentPadding = PaddingValues(
                                horizontal = BlinkDimens.Space20,
                                vertical = BlinkDimens.Space8
                            )
                        )
                    }
                }
            }
            items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = emptyText,
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
            }
            else -> {
                val gridState = rememberLazyGridState()
                LaunchedEffect(items.size, loading, loadingMore, hasMore) {
                    snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                        .distinctUntilChanged()
                        .collect { last ->
                            if (!loading && !loadingMore && hasMore && items.isNotEmpty() && last >= items.size - 4) {
                                onLoadMore()
                            }
                        }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(adaptiveSpanCount(2)),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = BlinkDimens.PageHorizontal,
                        end = BlinkDimens.PageHorizontal,
                        top = BlinkDimens.Space4,
                        bottom = BlinkDimens.Space24
                    ),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
                ) {
                    itemsIndexed(items, key = { idx, item -> "${item.id}_$idx" }) { _, item ->
                        ApkDramaCard(
                            item = item,
                            history = historyMap[item.id],
                            isFavorite = favoriteIds.contains(item.id),
                            onToggleFavorite = { toggleFavorite(item) },
                            onClick = { onItemClick(item) }
                        )
                    }
                    item(span = { GridItemSpan(2) }) {
                        GridFooter(
                            typography = typography,
                            loadingMore = loadingMore,
                            error = error,
                            hasMore = hasMore,
                            onLoadMore = onLoadMore
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun GridFooter(
        typography: com.github.tvbox.osc.ui.theme.BlinkTypography,
        loadingMore: Boolean,
        error: Boolean,
        hasMore: Boolean,
        onLoadMore: () -> Unit
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = BlinkDimens.Space12),
            contentAlignment = Alignment.Center
        ) {
            when {
                loadingMore -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = BlinkColors.Brand,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                        Text(
                            text = "正在加载更多…",
                            color = BlinkColors.TextSecondary,
                            style = typography.caption
                        )
                    }
                }
                error -> Text(
                    text = "加载更多失败，点击重试",
                    color = BlinkColors.Error,
                    style = typography.caption,
                    modifier = Modifier
                        .clip(BlinkShapes.Capsule)
                        .clickable { onLoadMore() }
                        .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space4)
                )
                hasMore -> Text(
                    text = "点击加载更多",
                    color = BlinkColors.TextSecondary,
                    style = typography.caption,
                    modifier = Modifier
                        .clip(BlinkShapes.Capsule)
                        .clickable { onLoadMore() }
                        .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space4)
                )
                else -> Text(
                    text = "已加载全部短剧",
                    color = BlinkColors.TextTertiary,
                    style = typography.caption
                )
            }
        }
    }

    @Composable
    private fun FilterDialog(
        rows: List<HongguoSource.FilterGroup>,
        draft: Map<String, String>,
        onDraftChange: (Map<String, String>) -> Unit,
        onReset: () -> Unit,
        onConfirm: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val typography = LocalBlinkTypography.current
        val shape = BlinkShapes.Card
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.94f)
                        .clip(shape)
                        .background(BlinkColors.OverlayElevated)
                        .border(BlinkDimens.Stroke, BlinkColors.Stroke, shape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { }
                        .padding(BlinkDimens.Space16)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "筛选",
                            color = BlinkColors.TextPrimary,
                            style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "✕",
                            color = BlinkColors.TextSecondary,
                            style = typography.sub,
                            modifier = Modifier
                                .clip(BlinkShapes.Capsule)
                                .clickable { onDismiss() }
                                .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4)
                        )
                    }
                    Spacer(modifier = Modifier.height(BlinkDimens.Space8))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        if (rows.isEmpty()) {
                            Text(
                                text = "暂无可选分类",
                                color = BlinkColors.TextTertiary,
                                style = typography.caption
                            )
                        }
                        rows.forEach { group ->
                            val selected = draft[group.key].orEmpty()
                            Text(
                                text = group.name,
                                color = BlinkColors.TextSecondary,
                                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.padding(top = BlinkDimens.Space8, bottom = BlinkDimens.Space4)
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap)
                            ) {
                                item {
                                    BlinkChip(
                                        text = "全部",
                                        selected = selected.isEmpty(),
                                        onClick = {
                                            val next = LinkedHashMap(draft)
                                            next.remove(group.key)
                                            onDraftChange(next)
                                        }
                                    )
                                }
                                items(count = group.options.size) { index ->
                                    val opt = group.options[index]
                                    BlinkChip(
                                        text = opt.name,
                                        selected = selected == opt.value,
                                        onClick = {
                                            val next = LinkedHashMap(draft)
                                            if (selected == opt.value) {
                                                next.remove(group.key)
                                            } else {
                                                next[group.key] = opt.value
                                            }
                                            onDraftChange(next)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(BlinkDimens.Space12))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                    ) {
                        BlinkButton(
                            text = "重置",
                            onClick = onReset,
                            style = BlinkButtonStyle.Ghost,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = BlinkDimens.Space8)
                        )
                        BlinkButton(
                            text = "确定",
                            onClick = onConfirm,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = BlinkDimens.Space8)
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun ApkDramaCard(
        item: ApkDramaItem,
        history: DramaHistoryStore.Entry? = null,
        isFavorite: Boolean = false,
        onToggleFavorite: (() -> Unit)? = null,
        onClick: () -> Unit
    ) {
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
                    url = item.cover,
                    label = item.title,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 12.dp
                )
                if (onToggleFavorite != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(0x99000000))
                            .clickable { onToggleFavorite() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isFavorite) "★" else "☆",
                            color = if (isFavorite) Color(0xFFFFD54F) else Color.White,
                            fontSize = 14.sp,
                            lineHeight = 14.sp
                        )
                    }
                }
                val note = item.note.takeIf { it.isNotEmpty() }
                    ?: if (item.episodes.isNotEmpty()) "共${item.episodes.size}集" else ""
                if (note.isNotEmpty()) {
                    Text(
                        text = note,
                        color = Color.White,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color(0xCC000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                if (item.category.isNotEmpty()) {
                    Text(
                        text = item.category,
                        color = Color.White,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .background(BlinkColors.Brand.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                if (history != null) {
                    Text(
                        text = "看到${history.episodeLabel()}",
                        color = Color.White,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(Color(0xCC000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(BlinkDimens.Space4))
            Text(
                text = item.title,
                color = BlinkColors.TextPrimary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

}
