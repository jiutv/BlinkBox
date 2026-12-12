package com.github.tvbox.osc.ui.activity

import android.os.Bundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.dialog.ConfirmClearDialog
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.ImgUtil
import com.orhanobut.hawk.Hawk
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * 历史记录（Compose 版样板页）
 */
class HistoryActivity : ComposeActivity() {

    private var deleteMode by mutableStateOf(false)
    private var records by mutableStateOf<List<VodInfo>>(emptyList())
    private var lastClickAt = 0L

    override fun init() {
        super.init()
        EventBus.getDefault().register(this)
        loadData()
    }

    private fun loadData() {
        val all = RoomDataManger.getAllVodRecord(100)
        records = all.map { vodInfo ->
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
        // 防止手抖连点触发两次跳转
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
        val sourceBean = ApiConfig.get().getSource(item.sourceKey)
        if (sourceBean != null) {
            jumpActivity(DetailActivity::class.java, bundle)
        } else {
            if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
                jumpActivity(FastSearchActivity::class.java, bundle)
            } else {
                jumpActivity(SearchActivity::class.java, bundle)
            }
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
        Column(modifier = Modifier.fillMaxSize()) {
            HistoryHeader(
                deleteMode = deleteMode,
                onToggleDelete = { toggleDeleteMode() },
                onClearClick = { ConfirmClearDialog(mContext, "History").show() }
            )
            if (records.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = "暂无历史记录", color = Color(0xBBFFFFFF), fontSize = 26.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 60.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items = records, key = { it.sourceKey + "_" + it.id }) { item ->
                        HistoryCard(
                            item = item,
                            deleteMode = deleteMode,
                            onClick = { onItemClicked(item) },
                            onLongClick = { onItemLongClicked(item) }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun HistoryHeader(
        deleteMode: Boolean,
        onToggleDelete: () -> Unit,
        onClearClick: () -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 50.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "历史记录",
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.weight(1f))
            if (deleteMode) {
                Text(
                    text = "点击封面删除当前记录",
                    color = Color(0xBBFFFFFF),
                    fontSize = 24.sp,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }
            IconButton(onClick = onToggleDelete) {
                Icon(
                    painter = painterResource(id = R.drawable.icon_delete),
                    contentDescription = "删除模式",
                    tint = if (deleteMode) MaterialTheme.colorScheme.primary else Color.White,
                    modifier = Modifier.size(40.dp)
                )
            }
            IconButton(onClick = onClearClick) {
                Icon(
                    painter = painterResource(id = R.drawable.icon_clear),
                    contentDescription = "清空历史",
                    tint = Color.White,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun HistoryCard(
        item: VodInfo,
        deleteMode: Boolean,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surface)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(214f / 280f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x6632364E))
            ) {
                if (!item.pic.isNullOrEmpty()) {
                    // 复用现有 Glide 封装，避免引入新的图片库
                    AndroidView(
                        factory = { ctx ->
                            ImageView(ctx).apply {
                                scaleType = ImageView.ScaleType.FIT_XY
                            }
                        },
                        update = { imageView ->
                            ImgUtil.load(
                                item.pic,
                                imageView,
                                0,
                                ImgUtil.defaultWidth,
                                ImgUtil.defaultHeight,
                                item.name
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = item.name ?: "",
                        color = Color.White,
                        fontSize = 20.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                val sourceName = ApiConfig.get().getSource(item.sourceKey)?.name ?: "搜"
                Text(
                    text = sourceName,
                    color = Color.White,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(5.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
                if (deleteMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x66000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.icon_delete),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }
            }
            if (!item.note.isNullOrEmpty()) {
                Text(
                    text = item.note,
                    color = Color(0xBBFFFFFF),
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
            Text(
                text = item.name ?: "",
                color = Color.White,
                fontSize = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}
