package com.github.tvbox.osc.ui.activity

import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.component.BlinkActionSheet
import com.github.tvbox.osc.ui.component.EmptyState
import com.github.tvbox.osc.ui.component.GridPageHeader
import com.github.tvbox.osc.ui.component.SheetAction
import com.github.tvbox.osc.ui.component.VodPosterCard
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.R
import android.widget.Toast
import com.github.tvbox.osc.ui.dialog.ConfirmClearDialog
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * 历史记录（Compose）
 */
class HistoryActivity : ComposeActivity() {

    private var deleteMode by mutableStateOf(false)
    private var records by mutableStateOf<List<VodInfo>>(emptyList())
    private var sheetTitle by mutableStateOf("")
    private var sheetActions by mutableStateOf<List<SheetAction>>(emptyList())
    private var lastClickAt = 0L

    override fun init() {
        super.init()
        EventBus.getDefault().register(this)
        loadData()
    }

    private fun loadData() {
        records = RoomDataManger.getAllVodRecord(Int.MAX_VALUE).map { vodInfo ->
            if (!vodInfo.playNote.isNullOrEmpty()) {
                vodInfo.note = "上次看到" + vodInfo.playNote
            }
            vodInfo
        }
    }

    private fun toggleDeleteMode() {
        HawkConfig.hotVodDelete = !HawkConfig.hotVodDelete
        deleteMode = HawkConfig.hotVodDelete
    }

    private fun onItemClicked(item: VodInfo) {
        val now = System.currentTimeMillis()
        if (now - lastClickAt < 600) return
        lastClickAt = now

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
            jumpActivity(DetailActivity::class.java, bundle)
        } else if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            jumpActivity(FastSearchActivity::class.java, bundle)
        } else {
            jumpActivity(SearchActivity::class.java, bundle)
        }
    }

    private fun onItemLongClicked(item: VodInfo) {
        val bundle = Bundle().apply { putString("title", item.name) }
        if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            jumpActivity(FastSearchActivity::class.java, bundle)
        } else {
            jumpActivity(SearchActivity::class.java, bundle)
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
            toggleDeleteMode()
            return
        }
        super.onBackPressed()
    }

    override fun onDestroy() {
        super.onDestroy()
        EventBus.getDefault().unregister(this)
    }

    @Composable
    override fun Content() {
        val blink = LocalBlinkTheme.current
        Column(modifier = Modifier.fillMaxSize()) {
            GridPageHeader(
                title = "历史记录",
                deleteMode = deleteMode,
                deleteTip = "点击封面删除当前记录",
                onToggleDelete = { toggleDeleteMode() },
                onClearClick = { ConfirmClearDialog(mContext, "History").show() }
            )
            if (records.isEmpty()) {
                EmptyState(
                    title = "还没有观看记录",
                    description = "看过的影片会出现在这里，方便继续观看",
                    actionText = "去首页",
                    onAction = {
                        jumpActivity(HomeActivity::class.java)
                        finish()
                    }
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(blink.spanCount),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = BlinkDimens.PageHorizontal,
                        vertical = BlinkDimens.Space8
                    ),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.CardGap),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.CardGapLarge)
                ) {
                    items(
                        items = records,
                        key = { it.sourceKey + "_" + it.id },
                        contentType = { "poster" }
                    ) { item ->
                        VodPosterCard(
                            pic = item.pic,
                            title = item.name,
                            badge = ApiConfig.get().getSource(item.sourceKey)?.name ?: "搜",
                            note = item.note,
                            deleteMode = deleteMode,
                            onClick = { onItemClicked(item) },
                            onLongClick = { showSheet(item) }
                        )
                    }
                }
            }
        }
        if (sheetActions.isNotEmpty()) {
            BlinkActionSheet(
                title = sheetTitle,
                actions = sheetActions,
                onDismiss = { sheetActions = emptyList() }
            )
        }
    }

    private fun showSheet(item: VodInfo) {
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
                onClick = { onItemLongClicked(item) }
            )
        )
    }

    private fun copyLink(link: String?) {
        if (link.isNullOrEmpty()) return
        try {
            val manager = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("BlinkBox", link))
            Toast.makeText(this, "已复制链接", Toast.LENGTH_SHORT).show()
        } catch (th: Throwable) {
        }
    }
}
