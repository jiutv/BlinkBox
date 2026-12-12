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
import com.github.tvbox.osc.ui.component.EmptyTip
import com.github.tvbox.osc.ui.component.GridPageHeader
import com.github.tvbox.osc.ui.component.VodGridCard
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
        Column(modifier = Modifier.fillMaxSize()) {
            GridPageHeader(
                title = "收藏夹",
                deleteMode = deleteMode,
                deleteTip = "点击封面删除当前收藏",
                onToggleDelete = { toggleDeleteMode() },
                onClearClick = { ConfirmClearDialog(mContext, "Collect").show() }
            )
            if (records.isEmpty()) {
                EmptyTip("暂无收藏")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 60.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items = records, key = { it.vodId + "_" + it.sourceKey }) { item ->
                        VodGridCard(
                            pic = item.pic,
                            title = item.name,
                            badge = ApiConfig.get().getSource(item.sourceKey)?.name ?: "",
                            deleteMode = deleteMode,
                            onClick = { onItemClicked(item) },
                            onLongClick = { onItemLongClicked(item) }
                        )
                    }
                }
            }
        }
    }
}
