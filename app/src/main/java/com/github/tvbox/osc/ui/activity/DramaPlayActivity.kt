package com.github.tvbox.osc.ui.activity

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.ViewModelProvider
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.base.BaseActivity
import com.github.tvbox.osc.bean.AbsSortXml
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.PlayerOrientation
import com.github.tvbox.osc.ui.fragment.PlayFragment
import com.github.tvbox.osc.util.ApkDramaEpisode
import com.github.tvbox.osc.util.DramaSites
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.greenrobot.eventbus.EventBus

/**
 * 短剧播放页（红果式）：
 * - 从底部导航「短剧」直接进入（无参）→ Feed 模式：自动找短剧源 → 拉列表 → 直接起播
 * - 从短剧剧单点某部（带 id/sourceKey）→ 单剧模式：直接起播该剧
 * 播完自动下一集；最后一集自动切下一部剧；控制层返回退出，剧单按钮打开剧单页。
 */
class DramaPlayActivity : BaseActivity() {

    companion object {
        const val EXTRA_SOURCE_KEY = "sourceKey"
        const val EXTRA_VOD_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_PICTURE = "picture"
        const val EXTRA_APK_TITLE = "apkTitle"
        const val EXTRA_APK_PICTURE = "apkPicture"
        const val EXTRA_APK_EPISODES = "apkEpisodes"
        const val EXTRA_APK_INDEX = "apkIndex"
    }

    private var feedMode = false
    private var apkMode = false

    // 单剧模式入参
    private var singleSourceKey = ""
    private var singleVodId = ""
    private var singleTitle = ""
    private var singlePicture = ""

    // Feed 模式状态
    private var feedCandidates: List<SourceBean> = emptyList()
    private var ruleMatchedKeys: Set<String> = emptySet()
    private var candidateIndex = 0
    private var currentSiteKey = ""
    private var feedCats: List<MovieSort.SortData> = emptyList()
    private var feedCatIndex = 0
    private var feedVideos: List<Movie.Video> = emptyList()
    private var feedPage = 1
    private var feedNoMore = false
    private var feedLoading = false
    private var feedVideoIndex = -1
    private var pendingPlayMore = false
    private var pendingPlayIndex = -1

    private var detailExpect = false
    private var detailRequestId = ""

    private var viewModel: SourceViewModel? = null
    private var playerFragment: PlayFragment? = null
    private var loadingBox: View? = null
    private var loadingSpinner: View? = null
    private var loadingTip: TextView? = null

    override fun getLayoutResID(): Int = R.layout.activity_drama_play

    override fun init() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        PlayerOrientation.hideSystemBars(this)

        loadingBox = findViewById(R.id.drama_loading_box)
        loadingSpinner = findViewById(R.id.drama_loading)
        loadingTip = findViewById(R.id.drama_loading_tip)

        singleSourceKey = intent?.getStringExtra(EXTRA_SOURCE_KEY).orEmpty()
        singleVodId = intent?.getStringExtra(EXTRA_VOD_ID).orEmpty()
        singleTitle = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        singlePicture = intent?.getStringExtra(EXTRA_PICTURE).orEmpty()

        val apkEpisodes = intent?.getStringExtra(EXTRA_APK_EPISODES).orEmpty()
        apkMode = apkEpisodes.isNotEmpty()
        feedMode = !apkMode && singleVodId.isEmpty()

        if (apkMode) {
            startApkDrama(apkEpisodes)
            return
        }

        val vm = ViewModelProvider(this).get(SourceViewModel::class.java)
        viewModel = vm
        vm.sortResult.observe(this) { onSort(it) }
        vm.listResult.observe(this) { onList(it) }
        vm.detailResult.observe(this) { onDetail(it) }

        if (feedMode) {
            startFeed()
        } else {
            startSingle()
        }
    }

    // ====================== APK 解析结果播放 ======================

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
        info.id = "apk_${title.hashCode()}_${valid.size}"
        info.name = title
        info.pic = pic
        info.sourceKey = "push_fallback"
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
        val bundle = Bundle()
        bundle.putString("sourceKey", info.sourceKey)
        ensurePlayFragment()?.setData(bundle)
    }

    // ====================== 单剧模式 ======================

    private fun startSingle() {
        if (singleSourceKey.isEmpty() || singleVodId.isEmpty()) {
            failTip("短剧信息缺失")
            return
        }
        showLoading(if (singleTitle.isEmpty()) "正在加载短剧…" else "正在加载《$singleTitle》…")
        detailRequestId = singleVodId
        detailExpect = true
        viewModel?.getDetail(singleSourceKey, singleVodId)
    }

    // ====================== Feed 模式 ======================

    private fun startFeed() {
        val ruleSites = DramaSites.enabledSites()
        ruleMatchedKeys = ruleSites.map { it.key }.toSet()
        val all = ApiConfig.get().sourceBeanList ?: emptyList()
        // 规则命中的站点优先，其余站点兜底（有些站点分类叫短剧但站名不含“短”）
        feedCandidates = ruleSites + all.filter { bean -> ruleSites.none { it.key == bean.key } }
        if (feedCandidates.isEmpty()) {
            failTip("没有可用站点，请先配置源")
            return
        }
        candidateIndex = 0
        tryNextCandidate()
    }

    private fun tryNextCandidate() {
        if (candidateIndex >= feedCandidates.size) {
            failTip("没有找到可用的短剧源\n可在设置 → 短剧源里调整")
            return
        }
        val site = feedCandidates[candidateIndex]
        candidateIndex += 1
        currentSiteKey = site.key
        feedCats = emptyList()
        feedCatIndex = 0
        feedVideos = emptyList()
        feedPage = 1
        feedNoMore = false
        feedLoading = false
        feedVideoIndex = -1
        pendingPlayMore = false
        pendingPlayIndex = -1
        showLoading("正在寻找短剧源…")
        viewModel?.getSort(site.key)
    }

    private fun isDramaCategory(name: String?): Boolean {
        val text = name ?: return false
        return text.contains("短剧") || text.contains("短劇") ||
            text.contains("微短剧") || text.contains("竖屏") ||
            text.lowercase().contains("drama")
    }

    private fun onSort(xml: AbsSortXml?) {
        if (!feedMode) return
        val key = currentSiteKey
        if (key.isEmpty()) return
        val dataKey = xml?.sourceKey
        if (!dataKey.isNullOrEmpty() && dataKey != key) return
        val all = xml?.classes?.sortList.orEmpty()
        if (all.isEmpty()) {
            tryNextCandidate()
            return
        }
        val drama = all.filter { isDramaCategory(it.name) }
        val cats = when {
            drama.isNotEmpty() -> drama
            ruleMatchedKeys.contains(key) -> all
            else -> emptyList()
        }
        if (cats.isEmpty()) {
            tryNextCandidate()
            return
        }
        feedCats = cats
        feedCatIndex = 0
        feedPage = 1
        feedNoMore = false
        feedLoading = true
        showLoading("正在加载短剧…")
        viewModel?.getList(key, cats[0], 1)
    }

    private fun onList(xml: AbsXml?) {
        if (!feedMode) return
        val key = currentSiteKey
        if (key.isEmpty()) return
        val dataKey = xml?.sourceKey
        if (!dataKey.isNullOrEmpty() && dataKey != key) return
        feedLoading = false
        val list = xml?.movie?.videoList?.toList().orEmpty()
        if (list.isEmpty()) {
            if (feedVideos.isEmpty()) {
                tryNextCandidate()
                return
            }
            feedNoMore = true
            if (pendingPlayMore) {
                pendingPlayMore = false
                pendingPlayIndex = -1
                showFeedEndTip()
            }
            return
        }
        val merged = ArrayList(feedVideos)
        merged.addAll(list)
        feedVideos = merged.distinctBy { "${it.sourceKey.ifEmpty { key }}_${it.id}" }
        feedPage += 1
        if (feedVideoIndex < 0) {
            playFeedVideo(0)
        } else if (pendingPlayMore) {
            val target = pendingPlayIndex
            pendingPlayMore = false
            pendingPlayIndex = -1
            playFeedVideo(target)
        }
    }

    private fun loadMoreFeed() {
        if (feedLoading || feedNoMore) return
        if (feedCats.isEmpty() || currentSiteKey.isEmpty()) return
        feedLoading = true
        viewModel?.getList(currentSiteKey, feedCats[feedCatIndex.coerceIn(0, feedCats.size - 1)], feedPage)
    }

    private fun playFeedVideo(index: Int) {
        if (index < 0) return
        if (detailExpect) return
        if (index >= feedVideos.size) {
            if (!feedNoMore) {
                pendingPlayMore = true
                pendingPlayIndex = index
                loadMoreFeed()
            } else {
                showFeedEndTip()
            }
            return
        }
        val video = feedVideos[index]
        feedVideoIndex = index
        // 触底前预取下一页
        if (index >= feedVideos.size - 3 && !feedNoMore && !feedLoading) {
            loadMoreFeed()
        }
        val siteKey = video.sourceKey.takeIf { it.isNotEmpty() } ?: currentSiteKey
        val title = video.name.orEmpty()
        detailRequestId = video.id.orEmpty()
        detailExpect = true
        showLoading(if (title.isEmpty()) "正在加载短剧…" else "正在加载《$title》…")
        viewModel?.getDetail(siteKey, detailRequestId)
    }

    private fun showFeedEndTip() {
        Toast.makeText(this, "已看完全部短剧", Toast.LENGTH_SHORT).show()
    }

    // ====================== 详情 → 起播 ======================

    private fun onDetail(absXml: AbsXml?) {
        if (isFinishing || isDestroyed) return
        if (!detailExpect) return
        detailExpect = false
        val video = absXml?.movie?.videoList?.firstOrNull()
        if (video == null) {
            if (feedMode) {
                playFeedVideo(feedVideoIndex + 1)
            } else {
                failTip("短剧加载失败，请返回重试")
            }
            return
        }
        val info = VodInfo()
        info.setVideo(video)
        info.id = if (feedMode) {
            video.id.takeIf { !it.isNullOrEmpty() } ?: detailRequestId
        } else {
            singleVodId
        }
        if (TextUtils.isEmpty(info.name)) info.name = if (feedMode) video.name else singleTitle
        if (TextUtils.isEmpty(info.pic)) info.pic = if (feedMode) video.pic else singlePicture
        info.sourceKey = if (TextUtils.isEmpty(video.sourceKey)) {
            if (feedMode) currentSiteKey else singleSourceKey
        } else {
            video.sourceKey
        }
        val seriesMap = info.seriesMap
        if (seriesMap.isNullOrEmpty()) {
            if (feedMode) {
                playFeedVideo(feedVideoIndex + 1)
            } else {
                failTip("该短剧没有可播放的剧集")
            }
            return
        }
        val record = readRecord(info.sourceKey, info.id)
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
            if (feedMode) {
                playFeedVideo(feedVideoIndex + 1)
            } else {
                failTip("该短剧没有可播放的剧集")
            }
            return
        }
        info.playIndex = info.playIndex.coerceIn(0, series.size - 1)
        info.seriesFlags?.forEach { it.selected = it.name == info.playFlag }
        seriesMap.values.forEach { list -> list.forEach { it.selected = false } }
        series[info.playIndex].selected = true
        info.playNote = series[info.playIndex].name ?: ""

        hideLoading()
        App.getInstance().setVodInfo(info)
        saveRecord(info)
        val bundle = Bundle()
        bundle.putString("sourceKey", info.sourceKey)
        ensurePlayFragment()?.setData(bundle)
    }

    private fun readRecord(key: String, id: String?): VodInfo? = try {
        if (id.isNullOrEmpty()) null else RoomDataManger.getVodInfo(key, id)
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

    // ====================== 播放器宿主 ======================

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
        // 控制层返回：直接退出短剧播放
        fragment.onPlayerBack = { finish() }
        fragment.onRotateRequested = { PlayerOrientation.rotate(this) }
        // 控制层「剧单」：打开短剧剧单页
        fragment.onDramaList = {
            startActivity(Intent(this, DramaActivity::class.java))
        }
        // Feed 模式：最后一集自动切下一部剧，第一集下滑切上一部剧
        fragment.onNoNextEpisode = {
            if (feedMode) {
                playFeedVideo(feedVideoIndex + 1)
            }
        }
        fragment.onNoPreviousEpisode = {
            if (feedMode && feedVideoIndex > 0) {
                playFeedVideo(feedVideoIndex - 1)
            }
        }
        supportFragmentManager.beginTransaction()
            .add(container.id, fragment)
            .commitNowAllowingStateLoss()
        fragment.setPreviewMode(false)
        fragment.setAutoSwitchLineEnabled(true)
        return fragment
    }

    // ====================== 加载提示 ======================

    private fun showLoading(message: String) {
        loadingBox?.visibility = View.VISIBLE
        loadingSpinner?.visibility = View.VISIBLE
        loadingTip?.text = message
    }

    private fun hideLoading() {
        loadingBox?.visibility = View.GONE
    }

    private fun failTip(message: String) {
        loadingBox?.visibility = View.VISIBLE
        loadingSpinner?.visibility = View.GONE
        loadingTip?.text = "$message\n按返回键退出"
    }

    // ====================== 生命周期 ======================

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
