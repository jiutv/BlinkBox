package com.github.tvbox.osc.ui.activity

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.base.BaseActivity
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.player.PipController
import com.github.tvbox.osc.player.PlayerOrientation
import com.github.tvbox.osc.ui.fragment.PlayFragment
import com.github.tvbox.osc.util.ApkDramaEpisode
import com.github.tvbox.osc.util.DramaHistoryStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * 红果短剧播放页：只负责承载播放器，剧集列表由短剧页传入。
 * 播放中会自动记住当前短剧与集数；控制层「剧单」回到之前的短剧列表，不再叠加新页面。
 */
class DramaPlayActivity : BaseActivity(), PipController.PipHost {

    companion object {
        const val EXTRA_APK_TITLE = "apkTitle"
        const val EXTRA_APK_PICTURE = "apkPicture"
        const val EXTRA_APK_EPISODES = "apkEpisodes"
        const val EXTRA_APK_INDEX = "apkIndex"
        const val EXTRA_DRAMA_ID = "dramaId"
        const val EXTRA_FROM_LIST = "fromList"
    }

    private var dramaId = ""
    private var fromList = false
    private var started = false
    private var playerFragment: PlayFragment? = null
    private var loadingBox: View? = null
    private var loadingSpinner: View? = null
    private var loadingTip: TextView? = null
    /** 本次 onResume 后是否进入过画中画，用于识别画中画窗口被系统关闭 */
    private var pipActiveSinceResume = false

    override fun getLayoutResID(): Int = R.layout.activity_drama_play

    /** 短剧播放页保持沉浸全屏，仅控制层出现时临时显示系统栏 */
    override fun isImmersiveMode(): Boolean = true

    override fun init() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // 系统栏兜底黑色，避免极端情况下露出主题紫色状态栏
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        PlayerOrientation.hideSystemBars(this)

        loadingBox = findViewById(R.id.drama_loading_box)
        loadingSpinner = findViewById(R.id.drama_loading)
        loadingTip = findViewById(R.id.drama_loading_tip)
        findViewById<View>(R.id.drama_loading_back)?.setOnClickListener { finish() }

        dramaId = intent?.getStringExtra(EXTRA_DRAMA_ID).orEmpty()
        fromList = intent?.getBooleanExtra(EXTRA_FROM_LIST, false) == true
        startApkDrama(intent?.getStringExtra(EXTRA_APK_EPISODES).orEmpty())
        PipController.register(this)
        refreshPipParams()
    }

    private fun startApkDrama(episodesJson: String) {
        val title = intent?.getStringExtra(EXTRA_APK_TITLE).orEmpty().ifEmpty { "短剧" }
        val pic = intent?.getStringExtra(EXTRA_APK_PICTURE).orEmpty()
        val startIndex = intent?.getIntExtra(EXTRA_APK_INDEX, 0) ?: 0
        val episodes: List<ApkDramaEpisode> = try {
            Gson().fromJson(episodesJson, object : TypeToken<List<ApkDramaEpisode>>() {}.type) ?: emptyList()
        } catch (ignored: Throwable) {
            emptyList()
        }
        val valid = episodes.filter { it.url.isNotBlank() }
        if (valid.isEmpty()) {
            failTip("没有可播放的剧集")
            return
        }
        val series = ArrayList<VodInfo.VodSeries>()
        valid.forEachIndexed { i, ep ->
            val name = ep.name.ifBlank { "第${i + 1}集" }
            series.add(VodInfo.VodSeries(name, ep.url))
        }
        val flag = "APK解析"
        val info = VodInfo()
        info.id = if (dramaId.isNotEmpty()) "hongguo_$dramaId" else "apk_${title.hashCode()}_${valid.size}"
        info.name = title
        info.pic = pic
        info.sourceKey = if (dramaId.isNotEmpty()) "hongguo" else "push_fallback"
        info.playFlag = flag
        info.seriesFlags = ArrayList<VodInfo.VodSeriesFlag>().apply {
            add(VodInfo.VodSeriesFlag(flag).apply { selected = true })
        }
        info.seriesMap = LinkedHashMap<String, MutableList<VodInfo.VodSeries>>().apply {
            put(flag, series)
        }
        info.playIndex = startIndex.coerceIn(0, series.size - 1)
        info.playNote = series[info.playIndex].name ?: ""
        hideLoading()
        App.getInstance().setVodInfo(info)
        started = true
        rememberEpisode(info)
        val bundle = Bundle()
        bundle.putString("sourceKey", info.sourceKey)
        ensurePlayFragment()?.setData(bundle)
    }

    private fun rememberEpisode(info: VodInfo) {
        // 播放器内从历史/收藏切换短剧后，以当前播放的 VodInfo.id 为准记录到对应短剧
        val id = info.id.orEmpty()
        val seriesId = if (id.startsWith("hongguo_")) id.removePrefix("hongguo_") else dramaId
        if (seriesId.isEmpty()) return
        val episodes = info.seriesMap?.get(info.playFlag)
        val series = episodes?.getOrNull(info.playIndex)
        DramaHistoryStore.record(
            seriesId = seriesId,
            title = info.name.orEmpty(),
            cover = info.pic.orEmpty(),
            episodeIndex = info.playIndex,
            episodeName = series?.name ?: info.playNote.orEmpty(),
            episodeCount = episodes?.size ?: 0,
            positionMs = playerFragment?.currentPlaybackPosition() ?: 0L,
            durationMs = playerFragment?.currentPlaybackDuration() ?: 0L
        )
    }

    private fun ensurePlayFragment(): PlayFragment? {
        playerFragment?.let { return it }
        val container = findViewById<ViewGroup>(R.id.drama_player_container) ?: return null
        val fragment = PlayFragment()
        playerFragment = fragment
        fragment.onVideoSizeChanged = { width, height ->
            if (width > 0 && height > 0) {
                runOnUiThread {
                    if (!PipController.isInPip(this)) {
                        PlayerOrientation.enterFullscreen(this, height > width)
                    }
                    refreshPipParams()
                }
            }
        }
        fragment.onEnterPip = { enterPipMode() }
        fragment.onPipStateChanged = { runOnUiThread { refreshPipParams() } }
        // 控制层返回：回到短剧列表（或退出播放）
        fragment.onPlayerBack = { finish() }
        fragment.onRotateRequested = { PlayerOrientation.rotate(this) }
        // 控制层「剧单」：来自列表时直接返回已有列表页，避免叠加新的列表/播放页
        fragment.onDramaList = {
            if (fromList) {
                finish()
            } else {
                // 从记录页等其他入口进入时，切到剧单页并结束当前播放页，避免返回栈里残留播放页
                startActivity(Intent(this, DramaActivity::class.java))
                finish()
            }
        }
        supportFragmentManager.beginTransaction()
            .add(container.id, fragment)
            .commitNowAllowingStateLoss()
        fragment.setPreviewMode(false)
        fragment.setAutoSwitchLineEnabled(true)
        return fragment
    }

    private fun hideLoading() {
        loadingBox?.visibility = View.GONE
    }

    private fun failTip(message: String) {
        loadingBox?.visibility = View.VISIBLE
        loadingSpinner?.visibility = View.GONE
        loadingTip?.text = "$message\n按返回键退出"
    }

    override fun onPause() {
        // 播放中切换集数（自动下一集/选集）后，退出或切后台时同步最新进度
        if (started) {
            App.getInstance().getVodInfo()?.let { rememberEpisode(it) }
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        pipActiveSinceResume = false
        if (!PipController.isInPip(this)) playerFragment?.updatePipMode(false)
        PipController.register(this)
        refreshPipParams()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || !pipActiveSinceResume) return
        if (!isFinishing && !isDestroyed && PipController.isInPip(this)) return
        pipActiveSinceResume = false
        playerFragment?.pausePlaybackForPipClosed()
    }

    override fun onDestroy() {
        PipController.unregister(this)
        super.onDestroy()
    }

    // ================= 画中画 =================

    override val pipActivity: Activity
        get() = this

    private fun refreshPipParams() {
        PipController.updateParams(this)
    }

    override fun isPipPlaying(): Boolean =
        playerFragment?.isPipPlaybackActive() == true

    override fun togglePipPlayPause() {
        playerFragment?.togglePipPlayback()
        refreshPipParams()
    }

    override fun closeFromPip() {
        pipActiveSinceResume = false
        playerFragment?.pausePlaybackForPipClosed()
        finish()
    }

    override fun pipAspectRatio(): Float =
        playerFragment?.pipAspectRatio() ?: (16f / 9f)

    override fun pipSourceRectHint(): Rect? = playerFragment?.pipSourceRectHint()

    override fun onPipModeChanged(isInPip: Boolean) {
        if (isInPip) pipActiveSinceResume = true
        playerFragment?.updatePipMode(isInPip)
        if (isInPip) {
            loadingBox?.visibility = View.GONE
        } else {
            refreshPipParams()
            window.decorView.postDelayed({
                if (!isFinishing && !isDestroyed && !PipController.isInPip(this) &&
                    lifecycle.currentState != Lifecycle.State.RESUMED
                ) {
                    playerFragment?.pausePlaybackForPipClosed()
                }
            }, 350L)
        }
    }

    private fun enterPipMode() {
        if (PipController.isInPip(this)) return
        if (!PipController.isSupported(this)) {
            android.widget.Toast.makeText(this, "当前设备不支持画中画", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (!PipController.enter(this)) {
            android.widget.Toast.makeText(this, "无法进入画中画", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !PipController.isInPip(this) &&
            canAutoEnterPip()
        ) {
            PipController.enter(this)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        onPipModeChanged(isInPictureInPictureMode)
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
