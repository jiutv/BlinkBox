package com.github.tvbox.osc.ui.activity

import android.os.Bundle
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.base.BaseActivity
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.PlayerOrientation
import com.github.tvbox.osc.ui.fragment.PlayFragment
import com.github.tvbox.osc.viewmodel.SourceViewModel
import org.greenrobot.eventbus.EventBus

/**
 * 短剧独立播放页：点短剧卡片直接竖屏全屏起播，不经过详情页。
 * 交互对齐红果：进入即播放、播完自动下一集、上下滑动切集、控制层返回回到短剧列表。
 */
class DramaPlayActivity : BaseActivity() {

    companion object {
        const val EXTRA_SOURCE_KEY = "sourceKey"
        const val EXTRA_VOD_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_PICTURE = "picture"
    }

    private var sourceKey = ""
    private var vodId = ""
    private var vodTitle = ""
    private var vodPicture = ""

    private var playerFragment: PlayFragment? = null
    private var loadingBox: View? = null
    private var loadingTip: TextView? = null

    override fun getLayoutResID(): Int = R.layout.activity_drama_play

    override fun init() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        PlayerOrientation.hideSystemBars(this)

        sourceKey = intent?.getStringExtra(EXTRA_SOURCE_KEY).orEmpty()
        vodId = intent?.getStringExtra(EXTRA_VOD_ID).orEmpty()
        vodTitle = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        vodPicture = intent?.getStringExtra(EXTRA_PICTURE).orEmpty()

        loadingBox = findViewById(R.id.drama_loading_box)
        loadingTip = findViewById(R.id.drama_loading_tip)

        if (sourceKey.isEmpty() || vodId.isEmpty()) {
            failTip("短剧信息缺失")
            return
        }
        loadingTip?.text = if (vodTitle.isEmpty()) "正在加载短剧…" else "正在加载《$vodTitle》…"
        val vm = ViewModelProvider(this).get(SourceViewModel::class.java)
        vm.detailResult.observe(this) { onDetail(it) }
        vm.getDetail(sourceKey, vodId)
    }

    private fun onDetail(absXml: AbsXml?) {
        if (isFinishing || isDestroyed) return
        val video = absXml?.movie?.videoList?.firstOrNull()
        if (video == null) {
            failTip("短剧加载失败，请返回重试")
            return
        }
        val info = VodInfo()
        info.setVideo(video)
        info.id = vodId
        if (TextUtils.isEmpty(info.name)) info.name = vodTitle
        if (TextUtils.isEmpty(info.pic)) info.pic = vodPicture
        info.sourceKey = if (TextUtils.isEmpty(video.sourceKey)) sourceKey else video.sourceKey
        val seriesMap = info.seriesMap
        if (seriesMap.isNullOrEmpty()) {
            failTip("该短剧没有可播放的剧集")
            return
        }
        val record = readRecord(info.sourceKey)
        if (record != null) {
            info.playIndex = record.playIndex.coerceAtLeast(0)
            if (record.playFlag.isNotEmpty() && seriesMap.containsKey(record.playFlag)) {
                info.playFlag = record.playFlag
            }
            if (record.playerCfg.isNotEmpty()) info.playerCfg = record.playerCfg
        }
        if (!seriesMap.containsKey(info.playFlag)) {
            info.playFlag = seriesMap.keys.first()
        }
        val series = seriesMap[info.playFlag].orEmpty()
        if (series.isEmpty()) {
            failTip("该短剧没有可播放的剧集")
            return
        }
        info.playIndex = info.playIndex.coerceIn(0, series.size - 1)
        info.seriesFlags?.forEach { it.selected = it.name == info.playFlag }
        seriesMap.values.forEach { list -> list.forEach { it.selected = false } }
        series[info.playIndex].selected = true
        info.playNote = series[info.playIndex].name ?: ""

        loadingBox?.visibility = View.GONE
        App.getInstance().setVodInfo(info)
        saveRecord(info)
        val bundle = Bundle()
        bundle.putString("sourceKey", info.sourceKey)
        ensurePlayFragment()?.setData(bundle)
    }

    private fun readRecord(key: String): VodInfo? = try {
        if (vodId.isEmpty()) null else RoomDataManger.getVodInfo(key, vodId)
    } catch (ignored: Throwable) {
        null
    }

    private fun saveRecord(info: VodInfo) {
        try {
            RoomDataManger.insertVodRecord(info.sourceKey, info)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
        } catch (ignored: Throwable) {
        }
    }

    private fun ensurePlayFragment(): PlayFragment? {
        playerFragment?.let { return it }
        val container = findViewById<ViewGroup>(R.id.drama_player_container) ?: return null
        val fragment = PlayFragment()
        playerFragment = fragment
        fragment.onVideoSizeChanged = { width, height ->
            if (width > 0 && height > 0) {
                runOnUiThread { PlayerOrientation.enterFullscreen(this, height > width) }
            }
        }
        // 控制层「返回」直接退出短剧播放，回到短剧列表
        fragment.onPlayerBack = { finish() }
        fragment.onRotateRequested = { PlayerOrientation.rotate(this) }
        supportFragmentManager.beginTransaction()
            .add(container.id, fragment)
            .commitNowAllowingStateLoss()
        fragment.setPreviewMode(false)
        fragment.setAutoSwitchLineEnabled(true)
        return fragment
    }

    private fun failTip(message: String) {
        loadingBox?.visibility = View.VISIBLE
        findViewById<View>(R.id.drama_loading)?.visibility = View.GONE
        loadingTip?.text = "$message\n按返回键回到短剧列表"
    }

    override fun onBackPressed() {
        // 控制层可见时先收起控制层，否则退出播放
        if (playerFragment?.onBackPressed() == true) return
        super.onBackPressed()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (playerFragment?.dispatchKeyEvent(event) == true) return true
        return super.dispatchKeyEvent(event)
    }
}
