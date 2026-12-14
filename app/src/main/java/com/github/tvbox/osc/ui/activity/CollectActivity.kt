package com.github.tvbox.osc.ui.activity

import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.cache.VodCollect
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
 * 收藏夹（Compose）
 */
class CollectActivity : ComposeActivity() {

    private var deleteMode by mutableStateOf(false)
    private var records by mutableStateOf<List<VodCollect>>(emptyList())
    private var sheetTitle by mutableStateOf("")
    private var sheetActions by mutableStateOf<List<SheetAction>>(emptyList())
    private var lastClickAt = 0L

    override fun init() {
        super.init()
        EventBus.getDefault().register(this)
        loadData()
    }

    private fun loadData() {
        records = RoomDataManger.getAllVodCollect()
    }

    private fun toggleDeleteMode() {
        HawkConfig.hotVodDelete = !HawkConfig.hotVodDelete
        deleteMode = HawkConfig.hotVodDelete
    }

    private fun onItemClicked(item: VodCollect) {
        val now = System.currentTimeMillis()
        if (now - lastClickAt < 600) return
        lastClickAt = now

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
            jumpActivity(DetailActivity::class.java, bundle)
        } else {
            val intent = Intent(mContext, SearchActivity::class.java)
            intent.putExtra("title", item.name)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            startActivity(intent)
        }
    }

    private fun onItemLongClicked(item: VodCollect) {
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
                title = "收藏夹",
                deleteMode = deleteMode,
                deleteTip = "点击封面删除当前收藏",
                onToggleDelete = { toggleDeleteMode() },
                onClearClick = { ConfirmClearDialog(mContext, "Collect").show() }
            )
            if (records.isEmpty()) {
                EmptyState(
                    title = "还没有收藏",
                    description = "去首页挑一部影片，收藏后会出现在这里",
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
                        key = { it.vodId + "_" + it.sourceKey },
                        contentType = { "poster" }
                    ) { item ->
                        VodPosterCard(
                            pic = item.pic,
                            title = item.name,
                            badge = ApiConfig.get().getSource(item.sourceKey)?.name ?: "",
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

    private fun showSheet(item: VodCollect) {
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
