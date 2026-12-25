package com.github.tvbox.osc.ui.activity

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.lifecycleScope
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.cache.VodCollect
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.component.BlinkActionSheet
import com.github.tvbox.osc.ui.component.BlinkChip
import com.github.tvbox.osc.ui.component.BlinkComponent
import com.github.tvbox.osc.ui.component.EmptyState
import com.github.tvbox.osc.ui.component.HomeBottomNav
import com.github.tvbox.osc.ui.component.MainNav
import com.github.tvbox.osc.ui.component.SheetAction
import com.github.tvbox.osc.ui.component.VodPosterCard
import com.github.tvbox.osc.ui.dialog.ConfirmClearDialog
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.util.DramaCollectStore
import com.github.tvbox.osc.util.ClipboardHelper
import com.github.tvbox.osc.util.DetailPrefetcher
import com.github.tvbox.osc.util.DramaHistoryStore
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HongguoSource
import com.github.tvbox.osc.util.WatchLaterStore
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.google.gson.Gson
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * 记录页：历史与收藏合并为两个 Tab，底部沿用主页面导航。
 */
class RecordActivity : ComposeActivity() {

    companion object {
        const val EXTRA_TAB = "record_tab"
        const val TAB_HISTORY = 0
        const val TAB_COLLECT = 1
        const val TAB_DRAMA_HISTORY = 2
        const val TAB_DRAMA_COLLECT = 3
        const val TAB_WATCH_LATER = 4
    }

    private var tab by mutableStateOf(TAB_HISTORY)
    private var deleteMode by mutableStateOf(false)
    private var historyRecords by mutableStateOf<List<VodInfo>>(emptyList())
    private var collectRecords by mutableStateOf<List<VodCollect>>(emptyList())
    private var dramaHistoryRecords by mutableStateOf<List<DramaHistoryStore.Entry>>(emptyList())
    private var dramaCollectRecords by mutableStateOf<List<DramaCollectStore.Entry>>(emptyList())
    private var watchLaterRecords by mutableStateOf<List<WatchLaterStore.Entry>>(emptyList())
    private var dramaOpening by mutableStateOf(false)
    private var sheetTitle by mutableStateOf("")
    private var sheetActions by mutableStateOf<List<SheetAction>>(emptyList())
    private var lastClickAt = 0L

    override fun init() {
        super.init()
        tab = intent?.getIntExtra(EXTRA_TAB, TAB_HISTORY)
            ?.coerceIn(TAB_HISTORY, TAB_WATCH_LATER)
            ?: TAB_HISTORY
        EventBus.getDefault().register(this)
        loadData()
    }

    override fun onResume() {
        super.onResume()
        // 从播放页/短剧页返回后刷新记录与收藏
        loadData()
    }

    private fun loadData() {
        historyRecords = RoomDataManger.getAllVodRecord(Int.MAX_VALUE).map { info ->
            if (!info.playNote.isNullOrEmpty()) {
                info.note = "上次看到" + info.playNote
            }
            info
        }
        collectRecords = RoomDataManger.getAllVodCollect()
        dramaHistoryRecords = DramaHistoryStore.recent(100)
        dramaCollectRecords = DramaCollectStore.all()
        watchLaterRecords = WatchLaterStore.all()
    }

    private fun switchTab(index: Int) {
        if (tab == index) return
        tab = index
        sheetActions = emptyList()
        exitDeleteMode()
    }

    private fun toggleDeleteMode() {
        HawkConfig.hotVodDelete = !HawkConfig.hotVodDelete
        deleteMode = HawkConfig.hotVodDelete
    }

    private fun exitDeleteMode() {
        if (!deleteMode) return
        HawkConfig.hotVodDelete = false
        deleteMode = false
    }

    private fun acceptClick(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastClickAt < 600) return false
        lastClickAt = now
        return true
    }

    private fun onHistoryClicked(item: VodInfo) {
        if (!acceptClick()) return
        if (deleteMode) {
            RoomDataManger.deleteVodRecord(item.sourceKey, item)
            loadData()
            return
        }
        val bundle = Bundle().apply {
            putString("id", item.id)
            putString("sourceKey", item.sourceKey)
            putString("title", item.name)
            putString("picture", item.pic)
        }
        if (ApiConfig.get().getSource(item.sourceKey) != null) {
            DetailPrefetcher.prefetch(item.sourceKey, item.pic)
            SourceViewModel.prefetchDetail(item.sourceKey, item.id)
            jumpActivity(DetailActivity::class.java, bundle)
        } else if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            jumpActivity(FastSearchActivity::class.java, bundle)
        } else {
            jumpActivity(SearchActivity::class.java, bundle)
        }
    }

    private fun onCollectClicked(item: VodCollect) {
        if (!acceptClick()) return
        if (deleteMode) {
            RoomDataManger.deleteVodCollect(item.id)
            loadData()
            return
        }
        if (ApiConfig.get().getSource(item.sourceKey) != null) {
            val bundle = Bundle().apply {
                putString("id", item.vodId)
                putString("sourceKey", item.sourceKey)
                putString("title", item.name)
                putString("picture", item.pic)
                putBoolean("collect", true)
            }
            DetailPrefetcher.prefetch(item.sourceKey, item.pic)
            SourceViewModel.prefetchDetail(item.sourceKey, item.vodId)
            jumpActivity(DetailActivity::class.java, bundle)
        } else {
            val bundle = Bundle().apply { putString("title", item.name) }
            jumpActivity(SearchActivity::class.java, bundle)
        }
    }

    /** 点击短剧记录/收藏：拉取红果分集后直接进入播放页 */
    private fun openDrama(seriesId: String, title: String, cover: String, startIndex: Int) {
        if (dramaOpening) return
        val id = seriesId.trim()
        if (id.isEmpty()) return
        dramaOpening = true
        lifecycleScope.launch {
            try {
                val episodes = withContext(Dispatchers.IO) {
                    HongguoSource.listEpisodes(this@RecordActivity, id)
                }
                val usable = episodes.filter { it.url.isNotBlank() }
                if (usable.isEmpty()) {
                    Toast.makeText(this@RecordActivity, "该短剧没有可播放的剧集", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val index = startIndex.coerceIn(0, usable.size - 1)
                val bundle = Bundle().apply {
                    putString(DramaPlayActivity.EXTRA_DRAMA_ID, id)
                    putBoolean(DramaPlayActivity.EXTRA_FROM_LIST, false)
                    putString(DramaPlayActivity.EXTRA_APK_TITLE, title.ifBlank { "短剧" })
                    putString(DramaPlayActivity.EXTRA_APK_PICTURE, cover)
                    putString(DramaPlayActivity.EXTRA_APK_EPISODES, Gson().toJson(usable))
                    putInt(DramaPlayActivity.EXTRA_APK_INDEX, index)
                }
                jumpActivity(DramaPlayActivity::class.java, bundle)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Toast.makeText(
                    this@RecordActivity,
                    e.message?.takeIf { it.isNotBlank() } ?: "获取剧集失败，请重试",
                    Toast.LENGTH_SHORT
                ).show()
            } finally {
                dramaOpening = false
            }
        }
    }

    private fun onDramaHistoryClicked(item: DramaHistoryStore.Entry) {
        if (!acceptClick()) return
        if (deleteMode) {
            DramaHistoryStore.remove(item.seriesId)
            loadData()
            return
        }
        openDrama(item.seriesId, item.title, item.cover, item.episodeIndex)
    }

    private fun onDramaCollectClicked(item: DramaCollectStore.Entry) {
        if (!acceptClick()) return
        if (deleteMode) {
            DramaCollectStore.remove(item.seriesId)
            loadData()
            return
        }
        val resumeIndex = DramaHistoryStore.entry(item.seriesId)?.episodeIndex ?: 0
        openDrama(item.seriesId, item.title, item.cover, resumeIndex)
    }

    private fun showDramaHistorySheet(item: DramaHistoryStore.Entry) {
        sheetTitle = item.title
        sheetActions = listOf(
            SheetAction(
                label = "继续播放",
                iconRes = R.drawable.icon_play,
                onClick = { openDrama(item.seriesId, item.title, item.cover, item.episodeIndex) }
            ),
            SheetAction(
                label = "删除",
                iconRes = R.drawable.icon_delete,
                destructive = true,
                onClick = {
                    DramaHistoryStore.remove(item.seriesId)
                    loadData()
                }
            )
        )
    }

    private fun showDramaCollectSheet(item: DramaCollectStore.Entry) {
        sheetTitle = item.title
        sheetActions = listOf(
            SheetAction(
                label = "播放",
                iconRes = R.drawable.icon_play,
                onClick = {
                    val resumeIndex = DramaHistoryStore.entry(item.seriesId)?.episodeIndex ?: 0
                    openDrama(item.seriesId, item.title, item.cover, resumeIndex)
                }
            ),
            SheetAction(
                label = "取消收藏",
                iconRes = R.drawable.icon_delete,
                destructive = true,
                onClick = {
                    DramaCollectStore.remove(item.seriesId)
                    loadData()
                }
            )
        )
    }

    private fun onWatchLaterClicked(item: WatchLaterStore.Entry) {
        if (!acceptClick()) return
        if (deleteMode) {
            WatchLaterStore.remove(item.sourceKey, item.id)
            loadData()
            return
        }
        if (ApiConfig.get().getSource(item.sourceKey) != null) {
            val bundle = Bundle().apply {
                putString("id", item.id)
                putString("sourceKey", item.sourceKey)
                putString("title", item.title)
                putString("picture", item.pic)
            }
            DetailPrefetcher.prefetch(item.sourceKey, item.pic)
            SourceViewModel.prefetchDetail(item.sourceKey, item.id)
            jumpActivity(DetailActivity::class.java, bundle)
        } else {
            searchSameName(item.title)
        }
    }

    private fun showWatchLaterSheet(item: WatchLaterStore.Entry) {
        sheetTitle = item.title
        sheetActions = listOf(
            SheetAction(
                label = "删除",
                iconRes = R.drawable.icon_delete,
                destructive = true,
                onClick = {
                    WatchLaterStore.remove(item.sourceKey, item.id)
                    loadData()
                }
            ),
            SheetAction(
                label = "复制链接",
                iconRes = R.drawable.icon_transfer,
                onClick = { copyLink(item.id) }
            ),
            SheetAction(
                label = "同名搜索",
                iconRes = R.drawable.icon_search,
                onClick = { searchSameName(item.title) }
            )
        )
    }

    private fun searchSameName(title: String?) {
        val bundle = Bundle().apply { putString("title", title.orEmpty()) }
        if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            jumpActivity(FastSearchActivity::class.java, bundle)
        } else {
            jumpActivity(SearchActivity::class.java, bundle)
        }
    }

    private fun showHistorySheet(item: VodInfo) {
        sheetTitle = item.name.orEmpty()
        sheetActions = listOf(
            SheetAction(
                label = "删除",
                iconRes = R.drawable.icon_delete,
                destructive = true,
                onClick = {
                    RoomDataManger.deleteVodRecord(item.sourceKey, item)
                    loadData()
                }
            ),
            SheetAction(
                label = "复制链接",
                iconRes = R.drawable.icon_transfer,
                onClick = { copyLink(item.id) }
            ),
            SheetAction(
                label = "同名搜索",
                iconRes = R.drawable.icon_search,
                onClick = { searchSameName(item.name) }
            )
        )
    }

    private fun showCollectSheet(item: VodCollect) {
        sheetTitle = item.name.orEmpty()
        sheetActions = listOf(
            SheetAction(
                label = "删除",
                iconRes = R.drawable.icon_delete,
                destructive = true,
                onClick = {
                    RoomDataManger.deleteVodCollect(item.id)
                    loadData()
                }
            ),
            SheetAction(
                label = "复制链接",
                iconRes = R.drawable.icon_transfer,
                onClick = { copyLink(item.vodId) }
            ),
            SheetAction(
                label = "同名搜索",
                iconRes = R.drawable.icon_search,
                onClick = { searchSameName(item.name) }
            )
        )
    }

    private fun copyLink(link: String?) {
        if (link.isNullOrEmpty()) return
        try {
            val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText("BlinkBox", link))
            ClipboardHelper.markHandled(link)
            Toast.makeText(this, "已复制链接", Toast.LENGTH_SHORT).show()
        } catch (th: Throwable) {
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onRefresh(event: RefreshEvent) {
        if (event.type == RefreshEvent.TYPE_HISTORY_REFRESH) {
            loadData()
        }
    }

    override fun onBackPressed() {
        if (deleteMode) {
            exitDeleteMode()
            return
        }
        super.onBackPressed()
    }

    override fun onDestroy() {
        super.onDestroy()
        EventBus.getDefault().unregister(this)
    }

    override fun extendBehindNavigationBar(): Boolean = true

    @Composable
    override fun Content() {
        val blink = LocalBlinkTheme.current
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                RecordHeader()
                when (tab) {
                    TAB_COLLECT -> CollectContent(spanCount = blink.spanCount)
                    TAB_DRAMA_HISTORY -> DramaHistoryContent(spanCount = blink.spanCount)
                    TAB_DRAMA_COLLECT -> DramaCollectContent(spanCount = blink.spanCount)
                    TAB_WATCH_LATER -> WatchLaterContent(spanCount = blink.spanCount)
                    else -> HistoryContent(spanCount = blink.spanCount)
                }
            }
            HomeBottomNav(
                actions = MainNav.items(this@RecordActivity),
                onAction = { key ->
                    if (key != MainNav.KEY_RECORD) {
                        exitDeleteMode()
                        MainNav.navigate(this@RecordActivity, key, MainNav.KEY_RECORD)
                    }
                },
                selectedKey = MainNav.KEY_RECORD,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        if (sheetActions.isNotEmpty()) {
            BlinkActionSheet(
                title = sheetTitle,
                actions = sheetActions,
                onDismiss = { sheetActions = emptyList() }
            )
        }
    }

    @Composable
    private fun navBottomInset(): Dp =
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    @Composable
    private fun RecordHeader() {
        val typography = LocalBlinkTypography.current
        val theme = LocalBlinkTheme.current
        val deleteHint = when (tab) {
            TAB_HISTORY -> "点击封面删除当前记录"
            TAB_COLLECT -> "点击封面删除当前收藏"
            TAB_DRAMA_HISTORY -> "点击封面删除短剧记录"
            TAB_WATCH_LATER -> "点击封面移出待看"
            else -> "点击封面取消短剧收藏"
        }
        val clearType = when (tab) {
            TAB_HISTORY -> "History"
            TAB_COLLECT -> "Collect"
            TAB_DRAMA_HISTORY -> "DramaHistory"
            TAB_WATCH_LATER -> "WatchLater"
            else -> "DramaCollect"
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = BlinkDimens.PageHorizontal,
                        vertical = BlinkDimens.Space12
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "记录",
                    color = BlinkColors.TextPrimary,
                    style = typography.headline
                )
                Spacer(modifier = Modifier.weight(1f))
                if (deleteMode) {
                    Text(
                        text = deleteHint,
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        modifier = Modifier.padding(end = BlinkDimens.Space8)
                    )
                }
                IconButton(onClick = { toggleDeleteMode() }) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_delete),
                        contentDescription = "删除模式",
                        tint = if (deleteMode) theme.accent else BlinkColors.TextPrimary,
                        modifier = Modifier.size(BlinkComponent.IconGlyph)
                    )
                }
                IconButton(onClick = {
                    ConfirmClearDialog(mContext, clearType).show()
                }) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_clear),
                        contentDescription = "清空",
                        tint = BlinkColors.TextPrimary,
                        modifier = Modifier.size(BlinkComponent.IconGlyph)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlinkChip(text = "历史", selected = tab == TAB_HISTORY, onClick = {
                    switchTab(TAB_HISTORY)
                })
                BlinkChip(text = "收藏", selected = tab == TAB_COLLECT, onClick = {
                    switchTab(TAB_COLLECT)
                })
                BlinkChip(text = "短剧历史", selected = tab == TAB_DRAMA_HISTORY, onClick = {
                    switchTab(TAB_DRAMA_HISTORY)
                })
                BlinkChip(text = "短剧收藏", selected = tab == TAB_DRAMA_COLLECT, onClick = {
                    switchTab(TAB_DRAMA_COLLECT)
                })
                BlinkChip(text = "待看", selected = tab == TAB_WATCH_LATER, onClick = {
                    switchTab(TAB_WATCH_LATER)
                })
            }
        }
    }

    @Composable
    private fun HistoryContent(spanCount: Int) {
        if (historyRecords.isEmpty()) {
            EmptyState(
                title = "还没有观看记录",
                description = "看过的影片会出现在这里，方便继续观看",
                actionText = "去首页",
                onAction = {
                    MainNav.navigate(this@RecordActivity, MainNav.KEY_HOME, MainNav.KEY_RECORD)
                }
            )
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(spanCount),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space8,
                bottom = BlinkComponent.DockHeight + BlinkDimens.Space24 + navBottomInset()
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGapLarge)
        ) {
            items(
                items = historyRecords,
                key = { it.sourceKey + "_" + it.id },
                contentType = { "poster" }
            ) { item ->
                VodPosterCard(
                    pic = item.pic,
                    title = item.name,
                    badge = ApiConfig.get().getSource(item.sourceKey)?.name ?: "搜",
                    note = item.note,
                    deleteMode = deleteMode,
                    onClick = { onHistoryClicked(item) },
                    onLongClick = { showHistorySheet(item) }
                )
            }
        }
    }

    @Composable
    private fun CollectContent(spanCount: Int) {
        if (collectRecords.isEmpty()) {
            EmptyState(
                title = "还没有收藏",
                description = "去首页挑一部影片，收藏后会出现在这里",
                actionText = "去首页",
                onAction = {
                    MainNav.navigate(this@RecordActivity, MainNav.KEY_HOME, MainNav.KEY_RECORD)
                }
            )
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(spanCount),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space8,
                bottom = BlinkComponent.DockHeight + BlinkDimens.Space24 + navBottomInset()
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGapLarge)
        ) {
            items(
                items = collectRecords,
                key = { it.vodId + "_" + it.sourceKey },
                contentType = { "poster" }
            ) { item ->
                VodPosterCard(
                    pic = item.pic,
                    title = item.name,
                    badge = ApiConfig.get().getSource(item.sourceKey)?.name ?: "",
                    deleteMode = deleteMode,
                    onClick = { onCollectClicked(item) },
                    onLongClick = { showCollectSheet(item) }
                )
            }
        }
    }

    @Composable
    private fun WatchLaterContent(spanCount: Int) {
        if (watchLaterRecords.isEmpty()) {
            EmptyState(
                title = "待看清单是空的",
                description = "在详情页点「加入待看」，或在首页长按影片加入，稍后在这里集中观看",
                actionText = "去首页",
                onAction = {
                    MainNav.navigate(this@RecordActivity, MainNav.KEY_HOME, MainNav.KEY_RECORD)
                }
            )
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(spanCount),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space8,
                bottom = BlinkComponent.DockHeight + BlinkDimens.Space24 + navBottomInset()
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGapLarge)
        ) {
            items(
                items = watchLaterRecords,
                key = { it.sourceKey + "_" + it.id },
                contentType = { "poster" }
            ) { item ->
                VodPosterCard(
                    pic = item.pic,
                    title = item.title,
                    badge = ApiConfig.get().getSource(item.sourceKey)?.name ?: "搜",
                    note = item.note.ifBlank { null },
                    deleteMode = deleteMode,
                    onClick = { onWatchLaterClicked(item) },
                    onLongClick = { showWatchLaterSheet(item) }
                )
            }
        }
    }

    @Composable
    private fun DramaHistoryContent(spanCount: Int) {
        if (dramaHistoryRecords.isEmpty()) {
            EmptyState(
                title = "还没有短剧观看记录",
                description = "看过的红果短剧会出现在这里，方便继续观看",
                actionText = "去短剧",
                onAction = {
                    MainNav.navigate(this@RecordActivity, MainNav.KEY_DRAMA, MainNav.KEY_RECORD)
                }
            )
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(spanCount),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space8,
                bottom = BlinkComponent.DockHeight + BlinkDimens.Space24 + navBottomInset()
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGapLarge)
        ) {
            items(
                items = dramaHistoryRecords,
                key = { it.seriesId },
                contentType = { "poster" }
            ) { item ->
                VodPosterCard(
                    pic = item.cover,
                    title = item.title,
                    badge = "红果短剧",
                    note = "上次看到${item.episodeLabel()}",
                    deleteMode = deleteMode,
                    onClick = { onDramaHistoryClicked(item) },
                    onLongClick = { showDramaHistorySheet(item) }
                )
            }
        }
    }

    @Composable
    private fun DramaCollectContent(spanCount: Int) {
        if (dramaCollectRecords.isEmpty()) {
            EmptyState(
                title = "还没有收藏短剧",
                description = "在短剧列表或选集弹窗点 ☆ 收藏，就会出现在这里",
                actionText = "去短剧",
                onAction = {
                    MainNav.navigate(this@RecordActivity, MainNav.KEY_DRAMA, MainNav.KEY_RECORD)
                }
            )
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(spanCount),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = BlinkDimens.PageHorizontal,
                end = BlinkDimens.PageHorizontal,
                top = BlinkDimens.Space8,
                bottom = BlinkComponent.DockHeight + BlinkDimens.Space24 + navBottomInset()
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGapLarge)
        ) {
            items(
                items = dramaCollectRecords,
                key = { it.seriesId },
                contentType = { "poster" }
            ) { item ->
                VodPosterCard(
                    pic = item.cover,
                    title = item.title,
                    badge = "红果短剧",
                    note = item.category.ifBlank { item.note },
                    deleteMode = deleteMode,
                    onClick = { onDramaCollectClicked(item) },
                    onLongClick = { showDramaCollectSheet(item) }
                )
            }
        }
    }
}
