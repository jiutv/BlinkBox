package com.github.tvbox.osc.ui.activity

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.tvbox.osc.ui.component.BlinkChip
import com.github.tvbox.osc.ui.component.BlinkComponent
import com.github.tvbox.osc.ui.component.DetailInfoSheet
import com.github.tvbox.osc.ui.component.DetailSkeleton
import com.github.tvbox.osc.ui.component.EpisodeChip
import com.github.tvbox.osc.ui.component.PosterImage
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.ui.theme.PosterPalette
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.PipController
import com.github.tvbox.osc.player.PlayerOrientation
import com.github.tvbox.osc.ui.component.QuickSearchSheet
import com.github.tvbox.osc.ui.fragment.PlayFragment
import com.github.tvbox.osc.util.ClipboardHelper
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.ImgUtil
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.SearchHelper
import com.github.tvbox.osc.util.SubtitleHelper
import com.github.tvbox.osc.util.WatchLaterStore
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.lzy.okgo.OkGo
import com.orhanobut.hawk.Hawk
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.regex.Pattern

/**
 * 详情页（Compose）：影片信息 + 线路/剧集选择 + 预览播放。
 * 播放内核沿用 [PlayFragment]（View 体系），其余界面均为 Compose。
 */
class DetailActivity : ComposeActivity(), PipController.PipHost {

    override fun edgeToEdge(): Boolean = false

    companion object {
        private const val STATE_FULL_WINDOWS = "detail_full_windows"
        private const val STATE_ROTATE_LOCKED = "detail_rotate_locked"
        /** 进出全屏后延时把方向交还系统，避免刚切的方向被立即抖回 */
        private const val AUTO_ROTATE_DELAY_MS = 2000L
        private const val DETAIL_FALLBACK_SEARCH_TAG = "detail_fallback_search"
        const val EXTRA_DETAIL_FALLBACK_CANDIDATES = "detailFallbackCandidates"
        private const val DETAIL_FALLBACK_MAX_SEARCH = 20
        private const val DETAIL_FALLBACK_SEARCH_TIMEOUT_MS = 8000L
        private const val DETAIL_FALLBACK_DETAIL_TIMEOUT_MS = 6000L
        private const val SERIES_SPAN_COUNT = 4
    }

    // ===== 页面状态（Compose 读取） =====
    private var loading by mutableStateOf(true)
    private var empty by mutableStateOf(false)
    private var fullWindows by mutableStateOf(false)
    /** 画中画模式：只渲染播放器画面 */
    private var pipMode by mutableStateOf(false)
    /** 本次 onResume 后是否进入过画中画，用于识别画中画窗口被系统关闭 */
    private var pipActiveSinceResume = false
    /** 旋转锁定：锁定后手机怎么转都保持当前朝向 */
    private var rotateLocked by mutableStateOf(false)
    private var version by mutableStateOf(0)
    private var titleText by mutableStateOf("")
    private var metaText by mutableStateOf<List<String>>(emptyList())
    /** 详情信息卡：站点、类型、年份、地区、演员、导演等全部可见字段（在「简介」详情抽屉中展示） */
    private var detailRows by mutableStateOf<List<Pair<String, String>>>(emptyList())
    private var descText by mutableStateOf("")
    /** 简介详情抽屉是否打开 */
    private var detailInfoVisible by mutableStateOf(false)
    /** 详情头部展示字段：导演 / 演员 / 评分 / 备注 / 站点名 */
    private var directorText by mutableStateOf("")
    private var actorText by mutableStateOf("")
    private var scoreText by mutableStateOf("")
    private var noteText by mutableStateOf("")
    private var sourceNameText by mutableStateOf("")
    /** 简介是否展开（默认 3 行折叠） */
    private var descExpanded by mutableStateOf(false)
    private var playUrlText by mutableStateOf("")
    private var collectText by mutableStateOf("加入收藏")
    private var watchLaterText by mutableStateOf("加入待看")
    private var thumbPic by mutableStateOf("")
    private var groupOptions by mutableStateOf<List<String>>(emptyList())
    private var qualityList by mutableStateOf<List<String>>(emptyList())
    private var qualityPosition by mutableStateOf(0)
    private var selectedGroupPosition by mutableStateOf(0)
    private var seriesVisible by mutableStateOf(false)
    /** 当前视频是否竖屏（短剧常见），决定预览比例与全屏方向 */
    private var videoPortrait by mutableStateOf(false)
    /** 点播短剧：首次识别到竖屏视频后自动全屏竖屏播放，返回时直接回列表 */
    private var autoFullscreenPortrait = false

    // ===== 业务字段 =====
    private var sourceViewModel: SourceViewModel? = null
    private var mVideo: Movie.Video? = null
    private var vodInfo: VodInfo? = null
    private var previewVodInfo: VodInfo? = null
    private var routeSwitchSeries: VodInfo.VodSeries? = null
    var vodId: String? = null
    var sourceKey: String = ""
    var firstsourceKey: String = ""
    /** 首次进入时点击的站点，自动换源后保留用于展示原始站点 */
    private var detailOriginalSourceKey: String = ""
    private var fromCollect = false
    private var isReverse = false
    private var firstReverse = false
    private var preFlag = ""
    private var preFlagChangePending = false
    private var showPreview = Hawk.get(HawkConfig.SHOW_PREVIEW, true)
    private var vodName = ""
    private var vodPicture = ""
    private var previewOrientation = 0
    private var previewOrientationChanged = false
    private var isFirstLoad = true
    /** 横屏全屏退出中：等窗口真正转回竖屏后再切回详情页，避免横屏下先闪一下竖屏详情 */
    private var pendingExitFullscreen = false

    private val handler = Handler(Looper.getMainLooper())

    /** 预览态延时把方向交还系统；全屏态始终保持与视频匹配的方向 */
    private val autoRotateRunnable = Runnable {
        if (rotateLocked) return@Runnable
        if (fullWindows) {
            PlayerOrientation.enterFullscreen(this, isPortraitVideo())
        } else {
            PlayerOrientation.followSystem(this)
        }
    }

    /** 兜底完成退出全屏，防止个别设备未回调方向变化时卡在全屏 */
    private val finishExitFullscreenRunnable = Runnable {
        finishExitFullPreview()
    }

    // ===== 播放器宿主 =====
    private val playerContainerId = View.generateViewId()
    private var playerFragment: PlayFragment? = null
    private var pendingPlayBundle: Bundle? = null
    private var playerAttachPending = false

    // ===== 快搜 =====
    private var searchTitle = ""
    private var hadQuickStart = false
    private var quickSearchVodKey = ""
    private val quickSearchData = ArrayList<Movie.Video>()
    private val quickSearchWord = ArrayList<String>()
    private var quickSearchVisible by mutableStateOf(false)
    private var quickSearchResults by mutableStateOf<List<Movie.Video>>(emptyList())
    private var quickSearchWords by mutableStateOf<List<String>>(emptyList())
    private var quickSearchActiveWord by mutableStateOf("")
    private var quickSearchPending by mutableStateOf(0)
    private var searchExecutorService: ExecutorService? = null
    private var pauseRunnable: List<Runnable>? = null
    private var mCheckSources: HashMap<String, String>? = null

    // ===== 换源（fallback） =====
    private var detailFallbackSearchExecutor: ExecutorService? = null
    private val detailFallbackSourceOrder = ArrayList<String>()
    private val detailFallbackCandidates = ArrayList<Movie.Video>()
    private val detailFallbackCache = HashMap<String, MutableList<Movie.Video>>()
    private val detailFallbackUsedSourceKeys = HashMap<String, MutableSet<String>>()
    private val detailFallbackPendingSources = HashSet<String>()
    private val detailFallbackCandidateKeys = HashSet<String>()
    private val detailFallbackTriedKeys = HashSet<String>()
    private var detailFallbackEpisode: VodInfo.VodSeries? = null
    private var detailFallbackEpisodeIndex = -1
    private var detailFallbackActive = false
    private var detailFallbackSearching = false
    private var detailFallbackSearchCollecting = false
    private var detailFallbackSearchTimedOut = false
    private var detailFallbackDetailTimedOut = false
    private var detailFallbackSearchTimeoutScheduled = false
    private var detailFallbackKeepCurrentDetail = false
    private var detailFallbackLoadingCandidate = false
    private var detailFallbackRequestIndex = 0
    private var detailFallbackBatchIndex = 0
    private var detailFallbackNextSourceIndex = 0
    private var detailFallbackToken = ""
    private var detailFallbackBatchToken = ""
    private var detailFallbackTitle = ""
    private var detailFallbackExcludedSourceKey = ""

    private val detailFallbackTimeout = Runnable { finishDetailFallbackSearchOnTimeout() }
    private val detailFallbackDetailTimeout = Runnable { finishDetailFallbackDetailOnTimeout() }

    override fun init() {
        EventBus.getDefault().register(this)
        showPreview = Hawk.get(HawkConfig.SHOW_PREVIEW, true)
        sourceViewModel = ViewModelProvider(this).get(SourceViewModel::class.java)
        super.init()
        observeViewModel()
        initData()
        PipController.register(this)
        refreshPipParams()
    }

    // ================= 数据 =================

    private fun observeViewModel() {
        sourceViewModel?.detailResult?.observe(this) { absXml -> onDetailResult(absXml) }
        sourceViewModel?.detailFallbackSearchResult?.observe(this) { absXml ->
            onDetailFallbackSearchResult(absXml)
        }
    }

    private fun onDetailResult(absXml: AbsXml?) {
        if (detailFallbackActive && !detailFallbackLoadingCandidate) return
        if (absXml != null && !TextUtils.isEmpty(absXml.sourceKey)
            && absXml.sourceKey != sourceKey
            && !("push_fallback" == absXml.sourceKey && "push_agent" == sourceKey)
        ) {
            return
        }
        val videos = absXml?.movie?.videoList
        if (videos != null && videos.isNotEmpty()) {
            val fallbackResult = detailFallbackLoadingCandidate
            if (detailFallbackLoadingCandidate) {
                detailFallbackLoadingCandidate = false
                handler.removeCallbacks(detailFallbackDetailTimeout)
            }
            if (fallbackResult) {
                val fallbackSource = ApiConfig.get().getSource(sourceKey)
                val fallbackName = fallbackSource?.name ?: sourceKey
                toast("站点切换至$fallbackName")
            }
            loading = false
            empty = false
            val msg = absXml.msg
            if (!TextUtils.isEmpty(msg) && msg != "数据列表") {
                resetDetailFallback()
                toast(msg.orEmpty())
                loading = false
                empty = true
                return
            }
            showDetail(videos[0])
        } else {
            if (detailFallbackLoadingCandidate) {
                detailFallbackLoadingCandidate = false
                detailFallbackDetailTimedOut = true
                handler.removeCallbacks(detailFallbackDetailTimeout)
                loadNextDetailFallbackSource()
                return
            }
            handleEmptyDetail(absXml)
        }
    }

    private fun showDetail(video: Movie.Video) {
        mVideo = video
        video.id = vodId
        if (TextUtils.isEmpty(video.name)) video.name = vodName
        if (TextUtils.isEmpty(video.name)) video.name = "BlinkBox"
        if (TextUtils.isEmpty(video.pic) && vodPicture.isNotEmpty()) {
            video.pic = vodPicture
        }
        val info = VodInfo()
        vodInfo = info
        routeSwitchSeries = null
        info.setVideo(video)
        info.sourceKey = video.sourceKey
        sourceKey = video.sourceKey

        titleText = video.name ?: ""
        thumbPic = video.pic ?: ""
        val currentSourceKey = sourceKey.ifEmpty { video.sourceKey }
        val originalSourceKey = detailOriginalSourceKey.ifEmpty { currentSourceKey }
        val currentSourceName = (ApiConfig.get().getSource(currentSourceKey)?.name ?: "").ifEmpty { currentSourceKey }
        val originalSourceName = (ApiConfig.get().getSource(originalSourceKey)?.name ?: "").ifEmpty { originalSourceKey }
        val typeValue = cleanDetailValue(video.type)
        val categoryValue = cleanDetailValue(video.category)
        val tagValue = cleanDetailValue(video.tag)
        val scoreValue = cleanScore(video.score)
        val actors = removeHtmlTag(video.actor)
        val directors = removeHtmlTag(video.director)
        val writerValue = cleanDetailValue(video.writer)
        val noteValue = cleanDetailValue(video.note)
        val stateValue = cleanDetailValue(video.state).takeUnless { it == "0" }
        sourceNameText = currentSourceName
        directorText = directors.replace(Regex("\\s*[,，、/]\\s*"), " / ")
        actorText = actors.replace(Regex("\\s*[,，、/]\\s*"), " / ")
        scoreText = scoreValue
        noteText = noteValue

        val meta = ArrayList<String>()
        if (video.year != 0) meta.add("年份：" + video.year)
        if (!video.area.isNullOrEmpty()) meta.add("地区：" + cleanDetailValue(video.area))
        if (!video.lang.isNullOrEmpty()) meta.add("语言：" + cleanDetailValue(video.lang))
        if (typeValue.isNotEmpty()) meta.add("类型：$typeValue")
        metaText = meta

        // 标题下方直接显示：站点、导演、演员、简介（年份/地区/语言/类型已在标题下方展示，不再重复）
        val rows = ArrayList<Pair<String, String>>()
        fun addRow(label: String, value: String) {
            if (value.isNotBlank()) rows.add(label to value)
        }
        addRow("站点", currentSourceName)
        if (originalSourceName.isNotEmpty() && originalSourceName != currentSourceName) {
            addRow("原站点", originalSourceName)
        }
        addRow("导演", directors)
        addRow("演员", actors)
        addRow("编剧", writerValue)
        addRow("评分", scoreValue)
        if (categoryValue.isNotEmpty() && categoryValue != typeValue) addRow("分类", categoryValue)
        if (tagValue.isNotEmpty() && tagValue != typeValue && tagValue != categoryValue) {
            addRow("标签", tagValue)
        }
        addRow("备注", noteValue)
        if (stateValue != null && stateValue != noteValue) addRow("状态", stateValue)
        val totalValue = cleanDetailValue(video.total)
        if (totalValue.isNotEmpty()) {
            addRow("集数", if (totalValue.endsWith("集")) totalValue else "共 $totalValue 集")
        }
        addRow("时长", cleanDetailValue(video.duration))
        val pubdateValue = cleanDetailValue(video.pubdate)
        addRow("上映", pubdateValue)
        val lastValue = cleanDetailValue(video.last)
        if (lastValue.isNotEmpty() && lastValue != pubdateValue) addRow("更新", lastValue)
        detailRows = rows

        descText = removeHtmlTag(video.des)
        descExpanded = false
        detailInfoVisible = false

        val seriesMap = info.seriesMap
        if (seriesMap != null && seriesMap.isNotEmpty()) {
            // 恢复的全屏状态下不显示信息面板，退出全屏时再显示
            seriesVisible = !fullWindows
            empty = false
            val record = RoomDataManger.getVodInfo(sourceKey, vodId)
            if (record != null) {
                info.playIndex = Math.max(record.playIndex, 0)
                info.playFlag = record.playFlag
                info.playerCfg = record.playerCfg
                info.reverseSort = record.reverseSort
            } else {
                info.playIndex = 0
                info.playFlag = ""
                info.playerCfg = ""
                info.reverseSort = false
            }
            if (info.reverseSort) {
                info.reverse()
            }
            if (info.playFlag == null || !seriesMap.containsKey(info.playFlag)) {
                info.playFlag = seriesMap.keys.toTypedArray()[0] as String
            }
            restoreDetailFallbackEpisode()
            resetDetailFallback()
            val playing = info.seriesMap?.get(info.playFlag)
            if (!playing.isNullOrEmpty()) {
                info.playIndex = Math.max(0, Math.min(info.playIndex, playing.size - 1))
            }
            info.seriesFlags?.forEach { flag ->
                flag.selected = flag.name == info.playFlag
            }
            playUrlText = playing?.getOrNull(info.playIndex)?.url ?: ""
            refreshList()
            if (showPreview) {
                jumpToPlay()
            }
        } else {
            seriesVisible = false
            playUrlText = ""
            empty = true
            handleNoPlayableDetail()
        }
        version++
    }

    private fun removeHtmlTag(info: String?): String {
        if (TextUtils.isEmpty(info)) return ""
        var text = info!!.replace(Regex("\\[a=cr:(?:\\{.*?\\}|\\[.*?\\])/](.*?)\\[/a]"), "$1")
        text = android.text.Html.fromHtml(text, android.text.Html.FROM_HTML_MODE_LEGACY).toString()
        text = text.replace('\u00A0', ' ')
        // 合并多余空白但保留词间空格，避免演员 / 简介被挤成一整串
        return text.replace(Regex("\\s+"), " ").trim()
    }

    /** 清洗详情字段：去 HTML、合并空白，并过滤无意义的占位值 */
    private fun cleanDetailValue(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val value = removeHtmlTag(raw).trim()
        if (value.isEmpty()) return ""
        val lower = value.lowercase(Locale.ROOT)
        if (lower == "null" || lower == "undefined" || lower == "0") return ""
        return value
    }

    private fun cleanScore(raw: String?): String {
        val value = cleanDetailValue(raw)
        if (value.isEmpty()) return ""
        val score = value.toDoubleOrNull()
        if (score != null && score <= 0.0) return ""
        return value
    }

    private var vodIdLoaded = false

    private fun initData() {
        val bundle = intent?.extras ?: return
        vodName = bundle.getString("title", "").orEmpty()
        vodPicture = bundle.getString("picture", "").orEmpty()
        fromCollect = bundle.getBoolean("collect", false)
        val fallbackCandidates = bundle.getSerializable(EXTRA_DETAIL_FALLBACK_CANDIDATES)
        if (fallbackCandidates is ArrayList<*>) {
            @Suppress("UNCHECKED_CAST")
            cacheDetailFallbackCandidates(vodName, fallbackCandidates as ArrayList<Movie.Video>)
        }
        loadDetail(bundle.getString("id"), bundle.getString("sourceKey", "").orEmpty())
    }

    private fun loadDetail(vid: String?, key: String) {
        loadDetail(vid, key, false)
    }

    private fun loadDetail(vid: String?, key: String, fallback: Boolean) {
        if (!fallback) resetDetailFallback()
        vodId = vid
        sourceKey = key
        firstsourceKey = key
        if (!fallback || detailOriginalSourceKey.isEmpty()) detailOriginalSourceKey = key
        vodIdLoaded = true
        if (TextUtils.isEmpty(vid) || vid!!.startsWith("msearch:") || ApiConfig.get().getSource(sourceKey) == null) {
            handleNoPlayableDetail()
            return
        }
        if (!fallback) {
            loading = true
            empty = false
        }
        if (fallback && detailFallbackActive) {
            handler.removeCallbacks(detailFallbackDetailTimeout)
            handler.postDelayed(detailFallbackDetailTimeout, DETAIL_FALLBACK_DETAIL_TIMEOUT_MS)
        }
        sourceViewModel?.getDetail(sourceKey, vodId, fallback && detailFallbackActive)
        collectText = if (RoomDataManger.isVodCollect(sourceKey, vodId)) "取消收藏" else "加入收藏"
        watchLaterText = if (WatchLaterStore.contains(sourceKey, vodId)) "移出待看" else "加入待看"
    }

    private fun handleEmptyDetail(data: AbsXml?) {
        val shouldFinish = data != null && !TextUtils.isEmpty(data.msg)
        if (shouldFinish || fromCollect) {
            resetDetailFallback()
            if (shouldFinish) toast(data?.msg.orEmpty())
            finish()
            return
        }
        handleNoPlayableDetail()
    }

    private fun handleNoPlayableDetail() {
        if (detailFallbackActive) {
            detailFallbackLoadingCandidate = false
            loadNextDetailFallbackSource()
            return
        }
        startDetailFallback()
    }

    fun startDetailFallbackAfterLinesExhausted(): Boolean = startDetailFallback(false)

    private fun startDetailFallbackFromMenu() {
        if (!startDetailFallback(true)) {
            toast("暂无可切换的片源")
        }
    }

    private fun startDetailFallback(manual: Boolean): Boolean {
        val currentSource = ApiConfig.get().getSource(sourceKey)
        if (isFinishing || currentSource == null || !currentSource.isChangeable) {
            return false
        }
        if (detailFallbackActive) return true
        val info = vodInfo
        detailFallbackKeepCurrentDetail = mVideo != null && info != null && !info.seriesMap.isNullOrEmpty()
        handler.removeCallbacks(detailFallbackDetailTimeout)
        captureDetailFallbackEpisode()
        mVideo?.name?.takeIf { it.isNotEmpty() }?.let { vodName = it }
        if (TextUtils.isEmpty(vodName)) return false
        detailFallbackExcludedSourceKey = sourceKey
        detailFallbackTitle = vodName.trim()
        addDetailFallbackUsedSource(sourceKey)
        if (loadDetailFallbackCache()) return true
        LOG.i("echo-detail fallback " + (if (manual) "manual" else "after lines exhausted") + ": " + vodName)
        startDetailFallback()
        return detailFallbackActive
    }

    private fun startDetailFallback() {
        detailFallbackTitle = vodName.trim()
        if (TextUtils.isEmpty(detailFallbackTitle)) {
            showDetailEmpty()
            return
        }
        for (bean in ApiConfig.get().getSourceBeanList()) {
            if (bean.isSearchable && bean.isChangeable && bean.key != detailFallbackExcludedSourceKey && !isDetailFallbackSourceUsed(bean.key)) {
                detailFallbackSourceOrder.add(bean.key)
            }
        }
        if (detailFallbackSourceOrder.isEmpty()) {
            if (!detailFallbackKeepCurrentDetail) showDetailEmpty()
            return
        }
        detailFallbackActive = true
        detailFallbackSearching = true
        detailFallbackSearchCollecting = true
        detailFallbackSearchTimedOut = false
        detailFallbackDetailTimedOut = false
        detailFallbackSearchTimeoutScheduled = false
        detailFallbackLoadingCandidate = false
        detailFallbackBatchIndex = 0
        detailFallbackNextSourceIndex = 0
        detailFallbackToken = "detail_fallback_" + (++detailFallbackRequestIndex)
        detailFallbackTriedKeys.add(getDetailFallbackKey(sourceKey, vodId))
        LOG.i("echo-detail fallback search: $detailFallbackTitle, sources=${detailFallbackSourceOrder.size}")
        scheduleDetailFallbackSearch()
    }

    private fun captureDetailFallbackEpisode() {
        detailFallbackEpisode = null
        detailFallbackEpisodeIndex = -1
        val info = vodInfo ?: return
        val flag = info.playFlag ?: return
        val seriesList = info.seriesMap?.get(flag) ?: return
        if (seriesList.isEmpty()) return
        detailFallbackEpisodeIndex = Math.max(0, Math.min(info.playIndex, seriesList.size - 1))
        detailFallbackEpisode = seriesList[detailFallbackEpisodeIndex]
    }

    private fun restoreDetailFallbackEpisode() {
        val episode = detailFallbackEpisode ?: return
        val info = vodInfo ?: return
        if (detailFallbackEpisodeIndex < 0 || info.seriesMap == null) return
        val preferredFlag = info.playFlag
        val preferredList = info.seriesMap?.get(preferredFlag)
        var matchedIndex = findMatchingEpisodeIndex(episode, preferredList)
        if (matchedIndex >= 0) {
            info.playIndex = matchedIndex
            return
        }
        info.seriesFlags?.forEach { seriesFlag ->
            if (seriesFlag == null || TextUtils.isEmpty(seriesFlag.name) || preferredFlag == seriesFlag.name) {
                return@forEach
            }
            val seriesList = info.seriesMap?.get(seriesFlag.name)
            matchedIndex = findMatchingEpisodeIndex(episode, seriesList)
            if (matchedIndex >= 0) {
                info.playFlag = seriesFlag.name
                info.playIndex = matchedIndex
                return
            }
        }
        for (flag in info.seriesMap?.keys ?: emptySet<String>()) {
            if (preferredFlag == flag || containsSeriesFlag(flag)) continue
            val seriesList = info.seriesMap?.get(flag)
            matchedIndex = findMatchingEpisodeIndex(episode, seriesList)
            if (matchedIndex >= 0) {
                info.playFlag = flag
                info.playIndex = matchedIndex
                return
            }
        }
        if (!preferredList.isNullOrEmpty()) {
            info.playIndex = Math.max(0, Math.min(detailFallbackEpisodeIndex, preferredList.size - 1))
        }
    }

    private fun containsSeriesFlag(name: String): Boolean {
        val flags = vodInfo?.seriesFlags ?: return false
        return flags.any { it != null && it.name == name }
    }

    private fun onDetailFallbackSearchResult(data: AbsXml?) {
        if (!detailFallbackActive || !detailFallbackSearchCollecting || data == null) return
        if (detailFallbackBatchToken != data.searchToken) return
        detailFallbackPendingSources.remove(data.sourceKey)
        val videos = data.movie?.videoList
        if (videos != null) {
            for (video in videos) {
                if (video == null || TextUtils.isEmpty(video.id) || isDetailFallbackSourceUsed(video.sourceKey)) continue
                if (detailFallbackTitle != (video.name ?: "").trim()) continue
                val candidateKey = getDetailFallbackKey(video.sourceKey, video.id)
                if (!detailFallbackTriedKeys.contains(candidateKey) && detailFallbackCandidateKeys.add(candidateKey)) {
                    detailFallbackCandidates.add(video)
                    cacheDetailFallbackCandidate(video)
                }
            }
        }
        if (!detailFallbackLoadingCandidate && detailFallbackCandidates.isNotEmpty()
            && (!detailFallbackSearchTimedOut || detailFallbackDetailTimedOut)
        ) {
            LOG.i("echo-detail fallback candidates: " + detailFallbackCandidates.size)
            loadNextDetailFallbackSource()
        }
        if (!detailFallbackLoadingCandidate) {
            if (detailFallbackSearching) {
                scheduleDetailFallbackSearch()
            } else if (detailFallbackPendingSources.isEmpty()) {
                finishDetailFallbackSearchCollection()
            }
        }
    }

    private fun scheduleDetailFallbackSearch() {
        if (!detailFallbackActive || !detailFallbackSearching) return
        if (detailFallbackPendingSources.isNotEmpty() || detailFallbackLoadingCandidate) return
        if (detailFallbackNextSourceIndex >= detailFallbackSourceOrder.size) {
            detailFallbackSearching = false
            handler.removeCallbacks(detailFallbackTimeout)
            stopDetailFallbackSearchExecutor()
            LOG.i("echo-detail fallback candidates: " + detailFallbackCandidates.size)
            loadNextDetailFallbackSource()
            return
        }
        stopDetailFallbackSearchExecutor()
        val executor = Executors.newFixedThreadPool(DETAIL_FALLBACK_MAX_SEARCH)
        detailFallbackSearchExecutor = executor
        detailFallbackBatchToken = detailFallbackToken + "_batch_" + (++detailFallbackBatchIndex)
        val batchEnd = Math.min(detailFallbackNextSourceIndex + DETAIL_FALLBACK_MAX_SEARCH, detailFallbackSourceOrder.size)
        while (detailFallbackNextSourceIndex < batchEnd) {
            val searchKey = detailFallbackSourceOrder[detailFallbackNextSourceIndex++]
            val searchTitleValue = detailFallbackTitle
            val searchToken = detailFallbackBatchToken
            detailFallbackPendingSources.add(searchKey)
            executor.execute { sourceViewModel?.getDetailFallbackSearch(searchKey, searchTitleValue, searchToken) }
        }
        if (!detailFallbackSearchTimeoutScheduled) {
            detailFallbackSearchTimeoutScheduled = true
            handler.postDelayed(detailFallbackTimeout, DETAIL_FALLBACK_SEARCH_TIMEOUT_MS)
        }
    }

    private fun finishDetailFallbackSearchOnTimeout() {
        if (!detailFallbackActive || !detailFallbackSearching) return
        detailFallbackSearchTimeoutScheduled = false
        LOG.i("echo-detail fallback search timeout: $detailFallbackBatchToken")
        detailFallbackSearching = false
        detailFallbackSearchTimedOut = true
        detailFallbackNextSourceIndex = detailFallbackSourceOrder.size
        if (!detailFallbackLoadingCandidate) {
            LOG.i("echo-detail fallback candidates: " + detailFallbackCandidates.size)
            if (detailFallbackCandidates.isNotEmpty()) {
                loadNextDetailFallbackSource()
            } else {
                showDetailFallbackEmptyIfNeeded()
            }
        }
    }

    private fun loadNextDetailFallbackSource() {
        while (detailFallbackCandidates.isNotEmpty()) {
            val video = detailFallbackCandidates.removeAt(0)
            val candidateKey = getDetailFallbackKey(video.sourceKey, video.id)
            if (isDetailFallbackSourceUsed(video.sourceKey) || !detailFallbackTriedKeys.add(candidateKey)) {
                continue
            }
            LOG.i("echo-detail fallback source: " + video.sourceKey + ", id=" + video.id)
            detailFallbackLoadingCandidate = true
            detailFallbackDetailTimedOut = false
            addDetailFallbackUsedSource(video.sourceKey)
            vodName = video.name ?: ""
            vodPicture = video.pic ?: ""
            loadDetail(video.id, video.sourceKey, true)
            return
        }
        if (detailFallbackSearching || detailFallbackSearchCollecting) {
            if (detailFallbackPendingSources.isEmpty()) {
                if (detailFallbackSearching) {
                    scheduleDetailFallbackSearch()
                } else {
                    finishDetailFallbackSearchCollection()
                }
            }
            return
        }
        finishDetailFallbackWithoutResult()
    }

    private fun finishDetailFallbackSearchCollection() {
        if (!detailFallbackSearchCollecting) return
        detailFallbackSearchCollecting = false
        stopDetailFallbackSearchExecutor()
        OkGo.getInstance().cancelTag(DETAIL_FALLBACK_SEARCH_TAG)
        if (!detailFallbackLoadingCandidate) {
            finishDetailFallbackWithoutResult()
        }
    }

    private fun showDetailFallbackEmptyIfNeeded() {
        if (!detailFallbackKeepCurrentDetail) showDetailEmpty()
    }

    private fun finishDetailFallbackWithoutResult() {
        val keepCurrentDetail = detailFallbackKeepCurrentDetail
        resetDetailFallback()
        if (!keepCurrentDetail) showDetailEmpty()
    }

    private fun finishDetailFallbackDetailOnTimeout() {
        if (!detailFallbackActive || !detailFallbackLoadingCandidate) return
        LOG.i("echo-detail fallback detail timeout: $sourceKey")
        detailFallbackLoadingCandidate = false
        detailFallbackDetailTimedOut = true
        OkGo.getInstance().cancelTag("detail")
        loadNextDetailFallbackSource()
    }

    private fun getDetailFallbackKey(key: String?, id: String?): String =
        (key ?: "") + "|" + (id ?: "")

    private fun loadDetailFallbackCache(): Boolean {
        val cachedCandidates = detailFallbackCache[detailFallbackTitle]
        if (cachedCandidates.isNullOrEmpty()) return false
        for (video in cachedCandidates) {
            val source = ApiConfig.get().getSource(video.sourceKey)
            if (source == null || !source.isChangeable
                || video.sourceKey == detailFallbackExcludedSourceKey || isDetailFallbackSourceUsed(video.sourceKey)
            ) {
                continue
            }
            val candidateKey = getDetailFallbackKey(video.sourceKey, video.id)
            if (detailFallbackCandidateKeys.add(candidateKey)) {
                detailFallbackCandidates.add(video)
            }
        }
        if (detailFallbackCandidates.isEmpty()) return false
        detailFallbackActive = true
        detailFallbackLoadingCandidate = false
        detailFallbackTriedKeys.add(getDetailFallbackKey(sourceKey, vodId))
        LOG.i("echo-detail fallback cache: $detailFallbackTitle, candidates=${detailFallbackCandidates.size}")
        loadNextDetailFallbackSource()
        return true
    }

    private fun cacheDetailFallbackCandidates(title: String?, candidates: List<Movie.Video>?) {
        val safeTitle = (title ?: "").trim()
        if (TextUtils.isEmpty(safeTitle) || candidates.isNullOrEmpty()) return
        val cached = detailFallbackCache.getOrPut(safeTitle) { ArrayList() }
        for (video in candidates) {
            if (cached.size >= DETAIL_FALLBACK_MAX_SEARCH || video == null || TextUtils.isEmpty(video.id)
                || safeTitle != (video.name ?: "").trim()
            ) {
                continue
            }
            val candidateKey = getDetailFallbackKey(video.sourceKey, video.id)
            if (cached.none { candidateKey == getDetailFallbackKey(it.sourceKey, it.id) }) {
                cached.add(video)
            }
        }
    }

    private fun cacheDetailFallbackCandidate(video: Movie.Video) {
        val cached = detailFallbackCache.getOrPut(detailFallbackTitle) { ArrayList() }
        val candidateKey = getDetailFallbackKey(video.sourceKey, video.id)
        if (cached.any { candidateKey == getDetailFallbackKey(it.sourceKey, it.id) }) return
        cached.add(video)
    }

    private fun addDetailFallbackUsedSource(key: String) {
        if (TextUtils.isEmpty(detailFallbackTitle) || TextUtils.isEmpty(key)) return
        val used = detailFallbackUsedSourceKeys.getOrPut(detailFallbackTitle) { HashSet() }
        used.add(key)
    }

    private fun isDetailFallbackSourceUsed(key: String?): Boolean {
        val used = detailFallbackUsedSourceKeys[detailFallbackTitle] ?: return false
        return used.contains(key)
    }

    private fun showDetailEmpty() {
        loading = false
        empty = true
    }

    private fun resetDetailFallback() {
        detailFallbackActive = false
        detailFallbackSearching = false
        detailFallbackSearchCollecting = false
        detailFallbackSearchTimedOut = false
        detailFallbackDetailTimedOut = false
        detailFallbackSearchTimeoutScheduled = false
        detailFallbackKeepCurrentDetail = false
        detailFallbackLoadingCandidate = false
        detailFallbackBatchIndex = 0
        detailFallbackNextSourceIndex = 0
        detailFallbackToken = ""
        detailFallbackBatchToken = ""
        detailFallbackTitle = ""
        detailFallbackExcludedSourceKey = ""
        detailFallbackSourceOrder.clear()
        detailFallbackCandidates.clear()
        detailFallbackPendingSources.clear()
        detailFallbackCandidateKeys.clear()
        detailFallbackTriedKeys.clear()
        detailFallbackEpisode = null
        detailFallbackEpisodeIndex = -1
        handler.removeCallbacks(detailFallbackTimeout)
        handler.removeCallbacks(detailFallbackDetailTimeout)
        stopDetailFallbackSearchExecutor()
        OkGo.getInstance().cancelTag(DETAIL_FALLBACK_SEARCH_TAG)
    }

    private fun stopDetailFallbackSearchExecutor() {
        detailFallbackSearchExecutor?.shutdownNow()
        detailFallbackSearchExecutor = null
    }

    // ================= 剧集 / 线路 =================

    @SuppressLint("NotifyDataSetChanged")
    private fun refreshList() {
        val info = vodInfo ?: return
        val flag = info.playFlag ?: return
        val list = info.seriesMap?.get(flag) ?: return
        if (list.size <= info.playIndex) info.playIndex = 0
        if (list.none { it.selected } && info.playIndex in list.indices) {
            list[info.playIndex].selected = true
        }
        if (info.playIndex in list.indices) {
            playUrlText = list[info.playIndex].url ?: ""
        }
        setSeriesGroupOptions()
        version++
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun setSeriesGroupOptions() {
        val info = vodInfo ?: return
        val list = info.seriesMap?.get(info.playFlag) ?: return
        val listSize = list.size
        val offset = SERIES_SPAN_COUNT
        val options = ArrayList<String>()
        var groupCount = if (offset == 3 || offset == 6) 30 else 20
        if (listSize > 100 && listSize <= 400) groupCount = 60
        if (listSize > 400) groupCount = 120
        if (listSize > 1) {
            val remainedOptionSize = listSize % groupCount
            val optionSize = listSize / groupCount
            for (i in 0 until optionSize) {
                if (info.reverseSort) {
                    options.add(String.format("%d - %d", listSize - (i * groupCount + 1) + 1, listSize - (i * groupCount + groupCount) + 1))
                } else {
                    options.add(String.format("%d - %d", i * groupCount + 1, i * groupCount + groupCount))
                }
            }
            if (remainedOptionSize > 0) {
                if (info.reverseSort) {
                    options.add(String.format("%d - %d", listSize - (optionSize * groupCount + 1) + 1, listSize - (optionSize * groupCount + remainedOptionSize) + 1))
                } else {
                    options.add(String.format("%d - %d", optionSize * groupCount + 1, optionSize * groupCount + remainedOptionSize))
                }
            }
            groupOptions = options
            selectedGroupPosition = Math.max(0, Math.min(info.playIndex / groupCount, options.size - 1))
        } else {
            groupOptions = emptyList()
        }
    }

    private fun updateQualityOptions(result: JSONObject?) {
        val options = ArrayList<String>()
        try {
            val value = result?.opt("url")
            val urls: JSONArray? = when (value) {
                is JSONArray -> value
                is String -> JSONArray(value)
                else -> null
            }
            urls?.let {
                var i = 0
                while (i + 1 < it.length()) {
                    options.add(it.optString(i))
                    i += 2
                }
            }
        } catch (ignored: Throwable) {
        }
        if (qualityList == options) {
            if (qualityPosition == 0) return
            qualityPosition = 0
            version++
            return
        }
        qualityList = options
        qualityPosition = 0
        val visible = showPreview && options.size > 1
        if (!visible) qualityList = emptyList()
        version++
    }

    private fun selectFlag(position: Int) {
        val info = vodInfo ?: return
        val flags = info.seriesFlags ?: return
        if (position !in flags.indices) return
        val newFlag = flags[position].name ?: return
        if (info.playFlag == newFlag) return
        val oldFlag = info.playFlag
        val oldIndex = info.playIndex
        var currentSeries = getPlayingSeries(previewVodInfo, previewVodInfo?.playFlag)
        val oldSeriesList = info.seriesMap?.get(oldFlag)
        if (currentSeries == null && previewVodInfo == null && oldIndex >= 0 && !oldSeriesList.isNullOrEmpty()) {
            val safeOldIndex = Math.max(0, Math.min(oldIndex, oldSeriesList.size - 1))
            currentSeries = oldSeriesList[safeOldIndex]
        }
        if (currentSeries == null) currentSeries = routeSwitchSeries
        flags.forEach { flag -> flag.selected = flag.name == newFlag }
        if (!oldSeriesList.isNullOrEmpty() && oldIndex in oldSeriesList.indices) {
            oldSeriesList[oldIndex].selected = false
        }
        info.playFlag = newFlag
        val newSeriesList = info.seriesMap?.get(newFlag)
        if (!newSeriesList.isNullOrEmpty()) {
            val index = findMatchingEpisodeIndex(currentSeries, newSeriesList)
            info.playIndex = index
            newSeriesList.forEach { it.selected = false }
            if (index >= 0) {
                newSeriesList[index].selected = true
                routeSwitchSeries = newSeriesList[index]
            } else if (currentSeries != null) {
                routeSwitchSeries = currentSeries
            }
        }
        refreshList()
    }

    private fun selectSeries(position: Int) {
        val info = vodInfo ?: return
        val flag = info.playFlag ?: return
        val list = info.seriesMap?.get(flag) ?: return
        if (position !in list.indices || list.isEmpty()) return
        var reload = false
        var isCurrentPlaying = !showPreview || isCurrentPreviewPlaying(position)
        if (info.playIndex != position) {
            list[position].selected = true
            info.playIndex = position
            routeSwitchSeries = list[position]
            reload = true
        }
        if (preFlagChangePending && preFlag.isNotEmpty() && info.playFlag != preFlag) {
            reload = true
        }
        if (showPreview && !isCurrentPlaying) {
            reload = true
        }
        list.forEachIndexed { index, series -> series.selected = index == info.playIndex }
        if (showPreview && !fullWindows && previewVodInfo != null && info.playFlag == previewVodInfo?.playFlag
            && (playerFragment?.player?.isPlaying == true || isCurrentPlaying)
        ) {
            enterFullPreview()
        }
        if (!showPreview || reload) {
            jumpToPlay()
            firstReverse = false
        }
        version++
    }

    private fun isCurrentPreviewPlaying(position: Int): Boolean {
        val info = vodInfo ?: return false
        val preview = previewVodInfo ?: return false
        if (!showPreview) return false
        val flag = info.playFlag ?: return false
        if (flag != preview.playFlag || preview.playIndex != position) return false
        val currentList = info.seriesMap?.get(flag) ?: return false
        if (position !in currentList.indices) return false
        val currentSeries = currentList[position]
        val previewSeries = getPlayingSeries(preview, preview.playFlag)
        return currentSeries != null && previewSeries != null && currentSeries.url == previewSeries.url
    }

    private fun getPlayingSeries(playingVodInfo: VodInfo?, flag: String?): VodInfo.VodSeries? {
        if (playingVodInfo == null || flag.isNullOrEmpty()) return null
        val playingList = playingVodInfo.seriesMap?.get(flag ?: return null) ?: return null
        if (playingList.isEmpty()) return null
        val safeIndex = Math.max(0, Math.min(playingVodInfo.playIndex, playingList.size - 1))
        return playingList[safeIndex]
    }

    private fun findMatchingEpisodeIndex(currentSeries: VodInfo.VodSeries?, targetList: List<VodInfo.VodSeries>?): Int {
        if (targetList.isNullOrEmpty()) return -1
        if (targetList.size == 1) return 0
        val currentName = currentSeries?.name
        if (currentName.isNullOrEmpty()) return -1
        val currentEpisode = extractEpisodeNumber(currentName)
        var matchedIndex = -1
        var bestScore = 0
        targetList.forEachIndexed { index, series ->
            val score = getEpisodeMatchScore(currentName, currentEpisode, series?.name)
            if (score > bestScore) {
                bestScore = score
                matchedIndex = index
            }
        }
        return matchedIndex
    }

    private fun getEpisodeMatchScore(currentName: String?, currentEpisode: Int, targetName: String?): Int {
        if (currentName.isNullOrEmpty() || targetName.isNullOrEmpty()) return 0
        if (targetName.equals(currentName, ignoreCase = true)) return 100
        if (currentEpisode >= 0 && extractEpisodeNumber(targetName) == currentEpisode) return 80
        val currentLower = currentName.lowercase(Locale.ROOT)
        val targetLower = targetName.lowercase(Locale.ROOT)
        if (currentEpisode < 0 && currentName.length >= 2 && targetLower.contains(currentLower)) return 70
        if (currentEpisode < 0 && targetName.length >= 2 && currentLower.contains(targetLower)) return 60
        return 0
    }

    private fun extractEpisodeNumber(name: String?): Int {
        if (TextUtils.isEmpty(name)) return -1
        return try {
            var text = name!!.replace(Regex("\\[.*?]|\\(.*?\\)"), "")
            text = text.replace(Regex("\\b(19|20)\\d{2}\\b"), "")
            text = text.lowercase(Locale.ROOT).replace(Regex("2160p|1080p|720p|480p|4k|h26[45]|x26[45]|mp4"), "")
            val matcher = Pattern.compile("(?i)(?:ep|第|e|[-.\\s])\\s?(\\d{1,4})").matcher(text)
            if (matcher.find()) {
                matcher.group(1).toInt()
            } else {
                val number = text.replace(Regex("\\D+"), "")
                if (number.isNotEmpty()) number.toInt() else -1
            }
        } catch (ignored: Exception) {
            -1
        }
    }

    private fun insertVod(key: String, info: VodInfo) {
        try {
            info.playNote = info.seriesMap?.get(info.playFlag)?.get(info.playIndex)?.name ?: ""
        } catch (ignored: Throwable) {
            info.playNote = ""
        }
        RoomDataManger.insertVodRecord(key, info)
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
    }

    // ================= 播放 =================

    private fun jumpToPlay() {
        val info = vodInfo ?: return
        val flag = info.playFlag ?: return
        val list = info.seriesMap?.get(flag) ?: return
        if (list.isEmpty()) return
        preFlag = flag
        preFlagChangePending = true
        playUrlText = list.getOrNull(info.playIndex)?.url ?: playUrlText
        insertVod(firstsourceKey, info)
        val bundle = Bundle()
        bundle.putString("sourceKey", sourceKey)
        App.getInstance().setVodInfo(info)
        updatePreviewVodInfo()
        ensurePlayFragment()
        val fragment = playerFragment ?: run {
            pendingPlayBundle = bundle
            return
        }
        if (showPreview) {
            App.getInstance().setVodInfo(previewVodInfo)
            fragment.setData(bundle)
        } else {
            fragment.setData(bundle)
            enterFullPreview()
        }
    }

    private fun updatePreviewVodInfo() {
        val info = vodInfo ?: return
        val preview = previewVodInfo ?: VodInfo()
        preview.id = info.id
        preview.name = info.name
        preview.pic = info.pic
        preview.sourceKey = info.sourceKey
        preview.playNote = info.playNote
        preview.seriesFlags = info.seriesFlags
        preview.seriesMap = info.seriesMap
        preview.playerCfg = info.playerCfg
        preview.playFlag = info.playFlag
        preview.playIndex = info.playIndex
        previewVodInfo = preview
    }

    fun getPlayFragment(): PlayFragment? = playerFragment

    /** 当前视频是否竖屏；播放器未就绪时按横屏处理 */
    private fun isPortraitVideo(): Boolean = playerFragment?.isPortraitVideo() == true

    private fun ensurePlayFragment() {
        if (playerFragment != null) return
        val container = findViewById<ViewGroup>(playerContainerId)
        if (container == null) {
            playerAttachPending = true
            return
        }
        val fragment = PlayFragment()
        playerFragment = fragment
        fragment.onVideoSizeChanged = { width, height ->
            if (width > 0 && height > 0) {
                runOnUiThread {
                    val portrait = height > width
                    if (portrait != videoPortrait) {
                        videoPortrait = portrait
                        if (portrait && !autoFullscreenPortrait && !PipController.isInPip(this) && !isFinishing) {
                            // 点播短剧（竖屏视频）：识别后直接自动进入竖屏全屏，不停留在详情页
                            autoFullscreenPortrait = true
                            if (!fullWindows) {
                                enterFullPreview()
                            } else {
                                handler.removeCallbacks(autoRotateRunnable)
                                PlayerOrientation.enterFullscreen(this, true)
                            }
                        } else if (fullWindows && !rotateLocked && !PipController.isInPip(this)) {
                            // 已全屏但方向与视频不符（例如尺寸回来晚于手动进全屏）时补一次
                            handler.removeCallbacks(autoRotateRunnable)
                            PlayerOrientation.enterFullscreen(this, portrait)
                        }
                    }
                    refreshPipParams()
                }
            }
        }
        fragment.onEnterPip = { enterPipMode() }
        fragment.onAudioOnlyDetected = {
            refreshPipParams()
            if (!fullWindows) enterMusicFullPreview()
        }
        fragment.onPipStateChanged = { runOnUiThread { refreshPipParams() } }
        supportFragmentManager.beginTransaction()
            .add(playerContainerId, fragment)
            .commitNowAllowingStateLoss()
        fragment.setPreviewMode(!fullWindows)
        fragment.setAutoSwitchLineEnabled(!fullWindows)
        pendingPlayBundle?.let {
            pendingPlayBundle = null
            fragment.setData(it)
        }
    }

    private fun attachPlayFragmentIfNeeded() {
        if (playerAttachPending) {
            playerAttachPending = false
            ensurePlayFragment()
        }
    }

    private fun releasePlayFragment() {
        val fragment = playerFragment ?: return
        playerFragment = null
        videoPortrait = false
        supportFragmentManager.beginTransaction().remove(fragment).commitNowAllowingStateLoss()
    }

    private fun isAudioOnlyMode(): Boolean = playerFragment?.isAudioOnlyPlayback() == true

    private fun enterFullPreview() {
        handler.removeCallbacks(autoRotateRunnable)
        setFullPreview(true)
        // 竖屏视频（短剧）与音乐播放铺满竖屏，横屏视频强制横屏；全屏期间不交还系统方向，避免自动翻回竖屏
        PlayerOrientation.enterFullscreen(this, isPortraitVideo() || isAudioOnlyMode())
    }

    /** 纯音频（音乐）模式进入全屏：固定竖屏展示音乐播放页 */
    private fun enterMusicFullPreview() {
        handler.removeCallbacks(autoRotateRunnable)
        setFullPreview(true)
        PlayerOrientation.enterFullscreen(this, true)
    }

    /** 播放器控制层用：预览 / 全屏切换 */
    fun toggleFullPreview() {
        if (fullWindows) exitFullPreview() else enterFullPreview()
    }

    /** 播放器控制层用：全屏竖屏 / 全屏横屏切换 */
    fun toggleFullOrientation() {
        if (!fullWindows) return
        // 手动切换方向时视为解除旋转锁定
        if (rotateLocked) rotateLocked = false
        handler.removeCallbacks(autoRotateRunnable)
        PlayerOrientation.rotate(this)
    }

    /** 播放器控制层用：旋转锁定开关（锁定后手机怎么转都保持当前朝向） */
    fun toggleRotationLock() {
        rotateLocked = !rotateLocked
        handler.removeCallbacks(autoRotateRunnable)
        if (rotateLocked) {
            PlayerOrientation.lock(this)
        } else if (fullWindows) {
            handler.removeCallbacks(autoRotateRunnable)
            PlayerOrientation.enterFullscreen(this, isPortraitVideo())
        } else {
            PlayerOrientation.exitFullscreen(this)
            scheduleFollowSystem()
        }
        toast(if (rotateLocked) "已锁定旋转" else "已解除旋转锁定")
        version++
    }

    fun isRotateLocked(): Boolean = rotateLocked

    /** 播放器控制层用：是否处于全屏 */
    fun isFullWindows(): Boolean = fullWindows

    /** 详情浏览态显示上下系统栏，进入全屏播放后沉浸隐藏 */
    override fun isImmersiveMode(): Boolean = fullWindows && !isAudioOnlyMode()

    /** 详情页与音乐页统一使用透明系统栏，内容通过内边距避让 */
    override fun useTransparentSystemBars(): Boolean = true

    /** 预览态延时把方向交还系统（2 秒），避免刚设置的方向被立即抖回；全屏态不交还 */
    private fun scheduleFollowSystem() {
        handler.removeCallbacks(autoRotateRunnable)
        if (rotateLocked || fullWindows) return
        if (!PlayerOrientation.isAutoRotateEnabled(this)) return
        handler.postDelayed(autoRotateRunnable, AUTO_ROTATE_DELAY_MS)
    }

    private fun exitFullPreview(portraitReached: Boolean = false) {
        if (!fullWindows || pendingExitFullscreen) return
        // 全屏可能是横屏，退出时回到竖屏详情页
        rotateLocked = false
        handler.removeCallbacks(autoRotateRunnable)
        PlayerOrientation.exitFullscreen(this)
        // 等窗口真正转回竖屏后再切回详情页并显示系统栏，避免横屏状态下先闪一下竖屏详情
        if (portraitReached || !PlayerOrientation.isLandscape(resources.configuration)) {
            finishExitFullPreview()
            return
        }
        pendingExitFullscreen = true
        handler.removeCallbacks(finishExitFullscreenRunnable)
        handler.postDelayed(finishExitFullscreenRunnable, 800L)
    }

    private fun finishExitFullPreview() {
        handler.removeCallbacks(finishExitFullscreenRunnable)
        pendingExitFullscreen = false
        if (!fullWindows) return
        val needRefreshSeries = previewOrientationChanged
        setFullPreview(false)
        previewOrientationChanged = false
        scheduleFollowSystem()
        if (needRefreshSeries) {
            refreshList()
        } else {
            syncSeriesSelectionAfterFullPreview()
        }
    }

    private fun syncSeriesSelectionAfterFullPreview() {
        val info = vodInfo ?: return
        val flag = info.playFlag ?: return
        val list = info.seriesMap?.get(flag) ?: return
        if (list.isEmpty()) return
        if (info.playIndex >= list.size) info.playIndex = list.size - 1
        setSeriesGroupOptions()
        version++
    }

    private fun setFullPreview(full: Boolean) {
        if (full) {
            previewOrientation = resources.configuration.orientation
            previewOrientationChanged = false
        }
        fullWindows = full
        refreshSystemBars()
        playerFragment?.let {
            it.setAutoSwitchLineEnabled(!full)
            it.setPreviewMode(!full)
            if (full && !showPreview) {
                // 全屏时恢复播放，避免预览隐藏后暂停
            }
        }
        if (full) {
            seriesVisible = false
        } else {
            val info = vodInfo
            val list = info?.seriesMap?.get(info.playFlag)
            seriesVisible = !list.isNullOrEmpty()
            if (!showPreview) playerFragment?.pauseForHidden()
        }
        toggleSubtitleTextSize()
        refreshPipParams()
        version++
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (PipController.isInPip(this)) return
        val nowLandscape = PlayerOrientation.isLandscape(newConfig)
        if (fullWindows && newConfig.orientation != previewOrientation) {
            previewOrientation = newConfig.orientation
            previewOrientationChanged = true
        }
        // 退出全屏：等窗口转到竖屏后再切换回详情页，避免中途闪烁
        if (pendingExitFullscreen && !nowLandscape) {
            finishExitFullPreview()
            return
        }
        // 部分 ROM 旋转后会重新拉出系统栏，方向变化后补一次沉浸；退出全屏时恢复显示
        if (fullWindows) refreshSystemBars()
        // 跟随物理旋转：改按视频方向判定目标朝向
        // 竖屏视频（短剧）：竖着进全屏，横放不自动退出（手动旋转是合理操作）
        // 横屏视频：横过来进全屏，转回竖屏自动退出
        if (!rotateLocked && PlayerOrientation.isAutoRotateEnabled(this)) {
            val portrait = isPortraitVideo() || isAudioOnlyMode()
            val wantFullscreen = if (portrait) !nowLandscape else nowLandscape
            when {
                wantFullscreen && !fullWindows
                    && showPreview
                    && playerFragment?.player?.isPlaying == true
                    -> enterFullPreview()
                !wantFullscreen && fullWindows && !portrait -> exitFullPreview(portraitReached = !nowLandscape)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 切回前台/旋转后系统栏可能回弹，全屏时补一次
        if (hasFocus && fullWindows) refreshSystemBars()
    }

    override fun onResume() {
        super.onResume()
        pipActiveSinceResume = false
        if (!PipController.isInPip(this)) onPipModeChanged(false)
        PipController.register(this)
        refreshPipParams()
        // 详情页也允许「横过来自动进全屏」
        if (!fullWindows && !PipController.isInPip(this)) scheduleFollowSystem()
    }

    private fun toggleSubtitleTextSize() {
        var subtitleTextSize = SubtitleHelper.getTextSize(this)
        if (!fullWindows) subtitleTextSize = (subtitleTextSize * 0.6f).toInt()
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SUBTITLE_SIZE_CHANGE, subtitleTextSize))
    }

    // ================= 快搜 =================

    private fun initCheckedSourcesForSearch() {
        mCheckSources = SearchHelper.getSourcesForSearch()
    }

    private fun startQuickSearch() {
        initCheckedSourcesForSearch()
        val currentVodKey = sourceKey + ":" + vodId
        if (hadQuickStart && quickSearchVodKey == currentVodKey) return
        hadQuickStart = true
        quickSearchVodKey = currentVodKey
        pauseRunnable = null
        OkGo.getInstance().cancelTag("quick_search")
        quickSearchWord.clear()
        searchTitle = mVideo?.name ?: ""
        quickSearchData.clear()
        quickSearchWord.addAll(SearchHelper.splitWords(searchTitle))
        quickSearchWords = quickSearchWord.toList()
        quickSearchActiveWord = searchTitle
        quickSearchResults = emptyList()
        searchResult()
    }

    private fun searchResult() {
        searchExecutorService?.shutdownNow()
        searchExecutorService = null
        val executor = Executors.newFixedThreadPool(5)
        searchExecutorService = executor
        val searchRequestList = ArrayList<SourceBean>()
        searchRequestList.addAll(ApiConfig.get().getSourceBeanList())
        val home = ApiConfig.get().getHomeSourceBean()
        searchRequestList.remove(home)
        searchRequestList.add(0, home)
        val siteKey = ArrayList<String>()
        for (bean in searchRequestList) {
            if (!bean.isSearchable || !bean.isQuickSearch) continue
            if (mCheckSources != null && !mCheckSources!!.containsKey(bean.key)) continue
            siteKey.add(bean.key)
        }
        quickSearchPending = siteKey.size
        for (key in siteKey) {
            executor.execute { sourceViewModel?.getQuickSearch(key, searchTitle) }
        }
    }

    private fun searchData(absXml: AbsXml?) {
        val videos = absXml?.movie?.videoList
        if (!videos.isNullOrEmpty()) {
            val data = ArrayList<Movie.Video>()
            for (video in videos) {
                if (video.sourceKey == sourceKey && video.id == vodId) continue
                data.add(video)
            }
            quickSearchData.addAll(data)
            quickSearchResults = quickSearchData.toList()
        }
        if (quickSearchPending > 0) quickSearchPending -= 1
    }

    private fun openQuickSearch() {
        if (quickSearchVisible) return
        startQuickSearch()
        quickSearchResults = quickSearchData.toList()
        quickSearchWords = quickSearchWord.toList()
        quickSearchActiveWord = searchTitle
        quickSearchVisible = true
        val pause = pauseRunnable
        if (!pause.isNullOrEmpty()) {
            val executor = Executors.newFixedThreadPool(5)
            searchExecutorService = executor
            quickSearchPending = pause.size
            for (runnable in pause) executor.execute(runnable)
            pauseRunnable = null
        }
    }

    private fun closeQuickSearch() {
        quickSearchVisible = false
        quickSearchPending = 0
        try {
            val executor = searchExecutorService
            if (executor != null) {
                pauseRunnable = executor.shutdownNow()
                searchExecutorService = null
            }
        } catch (ignored: Throwable) {
        }
    }

    private fun selectQuickSearchVideo(video: Movie.Video) {
        vodName = video.name ?: ""
        vodPicture = video.pic ?: ""
        loadDetail(video.id, video.sourceKey)
    }

    private fun switchSearchWord(word: String) {
        OkGo.getInstance().cancelTag("quick_search")
        quickSearchData.clear()
        quickSearchResults = emptyList()
        searchTitle = word
        quickSearchActiveWord = word
        searchResult()
    }

    // ================= 事件 =================

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun refresh(event: RefreshEvent) {
        when (event.type) {
            RefreshEvent.TYPE_REFRESH -> {
                when (val obj = event.obj) {
                    is VodInfo -> syncPlayingVodInfo(obj)
                    is Int -> {
                        val info = vodInfo
                        val list = info?.seriesMap?.get(info.playFlag)
                        if (list != null && obj in list.indices) {
                            list.forEachIndexed { index, series -> series.selected = index == obj }
                            info.playIndex = obj
                            routeSwitchSeries = list[obj]
                            insertVod(firstsourceKey, info)
                            isFirstLoad = false
                            version++
                        }
                    }

                    is JSONObject -> {
                        vodInfo?.playerCfg = obj.toString()
                        vodInfo?.let { insertVod(firstsourceKey, it) }
                    }

                    is String -> playUrlText = obj
                }
            }

            RefreshEvent.TYPE_PLAY_QUALITY -> {
                updateQualityOptions(event.obj as? JSONObject)
            }

            RefreshEvent.TYPE_QUICK_SEARCH_RESULT -> {
                try {
                    searchData(event.obj as? AbsXml)
                } catch (ignored: Exception) {
                    searchData(null)
                }
            }
        }
    }

    private fun syncPlayingVodInfo(playingVodInfo: VodInfo?) {
        val info = vodInfo ?: return
        if (playingVodInfo == null || info.seriesMap == null) return
        val newFlag = playingVodInfo.playFlag ?: return
        val newSeriesList = info.seriesMap?.get(newFlag) ?: return
        if (newSeriesList.isEmpty()) return
        val oldFlag = info.playFlag
        val oldIndex = info.playIndex
        val sameFlag = oldFlag == newFlag
        val playingSeries = getPlayingSeries(playingVodInfo, newFlag)
        val newIndex = findMatchingEpisodeIndex(playingSeries, newSeriesList)
        info.playFlag = newFlag
        info.playIndex = newIndex
        playingVodInfo.playerCfg?.let { info.playerCfg = it }
        info.seriesFlags?.forEach { flag -> flag.selected = flag.name == newFlag }
        info.seriesMap?.values?.forEach { seriesList ->
            seriesList?.forEach { series -> series.selected = false }
        }
        if (newIndex >= 0) {
            newSeriesList[newIndex].selected = true
            routeSwitchSeries = newSeriesList[newIndex]
            playUrlText = newSeriesList[newIndex].url ?: playUrlText
        }
        if (!(sameFlag && newIndex >= 0 && oldIndex >= 0 && oldIndex < newSeriesList.size)) {
            refreshList()
        }
        insertVod(firstsourceKey, info)
        isFirstLoad = false
        version++
    }

    // ================= 生命周期 =================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 恢复全屏 / 旋转锁定状态（super.onCreate 已调用 init()）
        if (savedInstanceState == null) return
        rotateLocked = savedInstanceState.getBoolean(STATE_ROTATE_LOCKED, false)
        if (!savedInstanceState.getBoolean(STATE_FULL_WINDOWS, false)) return
        setFullPreview(true)
        if (rotateLocked) {
            PlayerOrientation.lock(this)
        } else {
            handler.removeCallbacks(autoRotateRunnable)
            PlayerOrientation.enterFullscreen(this, isPortraitVideo())
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_FULL_WINDOWS, fullWindows)
        outState.putBoolean(STATE_ROTATE_LOCKED, rotateLocked)
        super.onSaveInstanceState(outState)
    }

    override fun onBackPressed() {
        if (fullWindows) {
            if (playerFragment?.onBackPressed() == true) return
            exitFullPreview()
            return
        }
        if (showPreview) {
            try {
                playerFragment?.setPlayTitle(false)
                playerFragment?.setExitingPreview(true)
            } catch (ignored: Throwable) {
            }
        }
        super.onBackPressed()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!fullWindows && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && event.keyCode == KeyEvent.KEYCODE_MENU) {
            startDetailFallbackFromMenu()
            return true
        }
        if (fullWindows && playerFragment?.dispatchKeyEvent(event) == true) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (fullWindows && playerFragment?.onKeyDown(keyCode, event) == true) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (fullWindows && playerFragment?.onKeyUp(keyCode, event) == true) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onDestroy() {
        resetDetailFallback()
        handler.removeCallbacks(autoRotateRunnable)
        handler.removeCallbacks(finishExitFullscreenRunnable)
        PipController.unregister(this)
        super.onDestroy()
        try {
            searchExecutorService?.shutdownNow()
            searchExecutorService = null
        } catch (ignored: Throwable) {
        }
        OkGo.getInstance().cancelTag("fenci")
        OkGo.getInstance().cancelTag("detail")
        OkGo.getInstance().cancelTag("quick_search")
        releasePlayFragment()
        EventBus.getDefault().unregister(this)
    }

    private fun toast(msg: String) {
        if (msg.isEmpty()) return
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    // ================= 画中画 =================

    override val pipActivity: Activity
        get() = this

    private fun refreshPipParams() {
        PipController.updateParams(this)
    }

    override fun isPipPlaying(): Boolean =
        playerFragment?.isPipPlaybackActive() == true

    override fun canAutoEnterPip(): Boolean {
        // 音乐（纯音频）模式由后台媒体通知接管，不需要弹出画中画小窗
        if (isAudioOnlyMode()) return false
        return (fullWindows || showPreview) && isPipPlaying()
    }

    override fun togglePipPlayPause() {
        playerFragment?.togglePipPlayback()
        refreshPipParams()
    }

    override fun closeFromPip() {
        pipActiveSinceResume = false
        playerFragment?.pausePlaybackForPipClosed()
        finish()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || !pipActiveSinceResume) return
        // 仍在画中画且不是结束页面：保持播放；否则视为小窗被系统关闭（X / 滑掉），立即停声
        if (!isFinishing && !isDestroyed && PipController.isInPip(this)) return
        pipActiveSinceResume = false
        playerFragment?.pausePlaybackForPipClosed()
    }

    override fun pipAspectRatio(): Float =
        playerFragment?.pipAspectRatio() ?: (16f / 9f)

    override fun pipSourceRectHint(): Rect? = playerFragment?.pipSourceRectHint()

    override fun onPipModeChanged(isInPip: Boolean) {
        pipMode = isInPip
        if (isInPip) pipActiveSinceResume = true
        playerFragment?.updatePipMode(isInPip)
        if (isInPip) {
            handler.removeCallbacks(autoRotateRunnable)
        } else {
            refreshPipParams()
            if (fullWindows) refreshSystemBars()
            // 系统右上角 X 关闭小窗：页面若已退到后台，立即停声，避免只剩声音
            window.decorView.postDelayed({
                if (!isFinishing && !isDestroyed && !PipController.isInPip(this) &&
                    lifecycle.currentState != Lifecycle.State.RESUMED
                ) {
                    playerFragment?.pausePlaybackForPipClosed()
                }
            }, 350L)
        }
    }

    fun enterPipMode() {
        if (PipController.isInPip(this)) return
        if (!PipController.isSupported(this)) {
            toast("当前设备不支持画中画")
            return
        }
        if (!PipController.enter(this)) {
            toast("无法进入画中画")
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

    // ================= UI =================

    @Composable
    override fun Content() {
        val typography = LocalBlinkTypography.current
        // 背景自适应色：取海报主色压暗后作为留白区域底色，避免出现黑边
        var backdropTint by remember { mutableStateOf<Color?>(null) }
        LaunchedEffect(thumbPic) {
            backdropTint = PosterPalette.accent(thumbPic)
        }
        // 详情页固定采用深色封面风格：海报主色压暗作为底色，白色文字浮在模糊封面上
        val backdropColor = backdropTint?.let { seed -> lerp(seed, Color.Black, 0.72f) } ?: Color(0xFF14110F)
        val backdropScrim = lerp(backdropColor, Color.Black, 0.25f)
        // 顶部留白与 16:9 预览播放器高度完全一致，避免播放器与详情之间露出海报主色条
        val configuration = LocalConfiguration.current
        val previewHeightDp = configuration.screenWidthDp * 9f / 16f
        val topSpace = if (showPreview) {
            previewHeightDp
        } else {
            maxOf(configuration.screenHeightDp * 0.32f, previewHeightDp)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (pipMode) Color.Black else backdropColor)
        ) {
            // 画中画模式隐藏详情页全部内容，只保留视频画面
            if (!pipMode) {
            // 封面铺满背景并轻度模糊，叠加深色渐变遮罩形成深色玻璃风格
            if (thumbPic.isNotEmpty()) {
                PosterImage(
                    url = thumbPic,
                    label = titleText,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = if (showPreview || fullWindows) topSpace.dp else 0.dp),
                    cornerRadius = 0.dp,
                    fitContent = false,
                    blurRadius = 20f
                )
            }
            // 压暗遮罩：顶部保留封面轮廓，向下逐步加深保证文字可读
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to backdropScrim.copy(alpha = 0.26f),
                                0.24f to backdropScrim.copy(alpha = 0.40f),
                                0.36f to backdropScrim.copy(alpha = 0.58f),
                                0.56f to backdropScrim.copy(alpha = 0.76f),
                                0.78f to backdropScrim.copy(alpha = 0.90f),
                                1f to backdropColor.copy(alpha = 0.97f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // 顶部留白：给预览画面留出展示空间，内容直接压在其上
                Spacer(modifier = Modifier.height(topSpace.dp))

                // 内容区：透明，直接叠在封面背景上（不再包一层信息面板）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val series = currentSeriesList()
                    val seriesVersion = version // 订阅剧集数据变化
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = BlinkDimens.PageHorizontal,
                            end = BlinkDimens.PageHorizontal,
                            top = BlinkDimens.Space20,
                            bottom = BlinkDimens.Space32
                        ),
                        verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
                    ) {
                        item(key = "detail_header") {
                            DetailHeader(
                                title = titleText,
                                meta = detailMetaLine(),
                                score = scoreText
                            )
                        }
                        item(key = "detail_poster_info") {
                            DetailPosterInfo(
                                poster = thumbPic,
                                title = titleText,
                                sourceName = sourceNameText,
                                note = noteText,
                                director = directorText,
                                actors = actorText
                            )
                        }
                        item(key = "detail_link") {
                            DetailLinkRow(link = playUrlText.replace("播放地址：", ""))
                        }
                        if (descText.isNotEmpty()) {
                            item(key = "detail_synopsis") {
                                DetailSynopsis(text = descText)
                            }
                        }
                        item(key = "detail_source") {
                            DetailSourceRow(
                                collected = collectText == "取消收藏",
                                onCollect = { toggleCollect() },
                                onInfo = { detailInfoVisible = true }
                            )
                        }
                        item(key = "detail_actions") {
                            DetailActionBar(
                                collected = collectText == "取消收藏",
                                watchLater = watchLaterText == "移出待看",
                                onCollect = { toggleCollect() },
                                onQuickSearch = { openQuickSearch() },
                                onPlay = { enterFullPreview() },
                                onWatchLater = { toggleWatchLater() }
                            )
                        }
                        if (seriesVisible) {
                            val flags = vodInfo?.seriesFlags ?: emptyList()
                            if (flags.isNotEmpty()) {
                                item(key = "detail_flags_$seriesVersion") {
                                    FlagRow(flags = flags, onSelect = { selectFlag(it) })
                                }
                            }
                            if (qualityList.isNotEmpty()) {
                                item(key = "detail_quality_$seriesVersion") {
                                    QualityRow(
                                        options = qualityList,
                                        selected = qualityPosition,
                                        onSelect = { position ->
                                            if (position == qualityPosition) {
                                                if (showPreview && !fullWindows && playerFragment?.player?.isPlaying == true) enterFullPreview()
                                                return@QualityRow
                                            }
                                            if (playerFragment?.selectQuality(position) == true) {
                                                qualityPosition = position
                                                version++
                                            }
                                        }
                                    )
                                }
                            }
                            item(key = "series_head_$seriesVersion") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "选集",
                                            color = DetailTextPrimary,
                                            style = typography.body.copy(
                                                fontWeight = FontWeight.Bold,
                                                shadow = OnImageShadow
                                            )
                                        )
                                        Text(
                                            text = "共 ${series.size} 集",
                                            color = DetailTextPrimary.copy(alpha = 0.82f),
                                            style = typography.caption.copy(shadow = OnImageShadow),
                                            modifier = Modifier.padding(start = BlinkDimens.Space8)
                                        )
                                    }
                                    ActionTile(
                                        text = if (isReverse) "倒序" else "正序",
                                        onClick = { toggleReverse() }
                                    )
                                }
                            }
                            if (groupOptions.isNotEmpty()) {
                                item(key = "detail_group_$seriesVersion") {
                                    GroupRow(
                                        options = groupOptions,
                                        selected = selectedGroupPosition,
                                        onSelect = { selectedGroupPosition = it }
                                    )
                                }
                            }
                            // 根据分页选中位置过滤当前页集数
                            val offset = SERIES_SPAN_COUNT
                            var groupCount = if (offset == 3 || offset == 6) 30 else 20
                            if (series.size > 100 && series.size <= 400) groupCount = 60
                            if (series.size > 400) groupCount = 120
                            // 切线路/换剧时分集数量可能骤减，分组下标会越界，必须夹紧后再切片
                            val pageStart = if (groupOptions.isNotEmpty()) {
                                (selectedGroupPosition * groupCount).coerceIn(0, series.size)
                            } else {
                                0
                            }
                            val pageEnd = if (groupOptions.isNotEmpty()) {
                                (pageStart + groupCount).coerceIn(pageStart, series.size)
                            } else {
                                series.size
                            }
                            val pageSeries = if (groupOptions.isNotEmpty()) {
                                series.subList(pageStart, pageEnd)
                            } else {
                                series
                            }
                            val rows = pageSeries.chunked(SERIES_SPAN_COUNT)
                            items(
                                count = rows.size,
                                key = { index -> "series_${seriesVersion}_${index}_$selectedGroupPosition" },
                                contentType = { "series_row" }
                            ) { rowIndex ->
                                val row = rows[rowIndex]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                                ) {
                                    row.forEachIndexed { column, item ->
                                        val index = pageStart + rowIndex * SERIES_SPAN_COUNT + column
                                        EpisodeChip(
                                            text = item.name ?: "",
                                            selected = index == (vodInfo?.playIndex ?: 0),
                                            onClick = { selectSeries(index) },
                                            modifier = Modifier.weight(1f),
                                            onDark = true
                                        )
                                    }
                                    repeat(SERIES_SPAN_COUNT - row.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 详情数据未回来前的骨架，避免白屏
            if (loading) {
                DetailSkeleton()
            }
            }

            // 预览/全屏播放器（画中画时铺满整个窗口）
            if (pipMode || showPreview || fullWindows) {
                val pipOrFull = pipMode || fullWindows
                // 还没挂播放器时，用封面占位而不是纯黑
                val coverPlaceholder = !pipOrFull && playerFragment == null && thumbPic.isNotEmpty()
                Box(
                    modifier = (if (pipOrFull) {
                        Modifier.fillMaxSize()
                    } else {
                        // 与电影/电视剧一致：统一 16:9 全宽预览，竖屏内容在预览框内自适应留黑边
                        Modifier
                            .statusBarsPadding()
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                    })
                        .background(if (coverPlaceholder) Color.Transparent else Color.Black)
                ) {
                    if (coverPlaceholder) {
                        PosterImage(
                            url = thumbPic,
                            label = titleText,
                            modifier = Modifier.fillMaxSize(),
                            cornerRadius = 0.dp,
                            fitContent = true
                        )
                    }
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                id = playerContainerId
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                post { attachPlayFragmentIfNeeded() }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (!pipOrFull && playerFragment == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable { enterFullPreview() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "点击播放",
                                color = DetailTextPrimary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            if (!pipMode) {
                when {
                    loading -> LoadingView()
                    empty -> EmptyView(onBack = { finish() })
                }
                // 仅在还没有播放器画面（加载/占位）时提供返回；预览播放时由播放器控制层自带随控制层显隐的返回
                if (!fullWindows && (!showPreview || playerFragment == null)) Text(
                    text = "‹",
                    color = DetailTextPrimary,
                    fontSize = 26.sp,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(
                            start = BlinkDimens.PageHorizontal,
                            top = BlinkDimens.Space8
                        )
                        .clip(BlinkShapes.Capsule)
                        .background(DetailGlassFill)
                        .clickable { finish() }
                        .padding(horizontal = BlinkDimens.Space16, vertical = BlinkDimens.Space4)
                )
            }

            if (quickSearchVisible) {
                QuickSearchSheet(
                    words = quickSearchWords,
                    activeWord = quickSearchActiveWord,
                    results = quickSearchResults,
                    searching = quickSearchPending > 0,
                    sourceNameProvider = { video ->
                        ApiConfig.get().getSource(video.sourceKey)?.name ?: video.sourceKey
                    },
                    onWordClick = { switchSearchWord(it) },
                    onSelect = { selectQuickSearchVideo(it) },
                    onDismiss = { closeQuickSearch() }
                )
            }

            if (detailInfoVisible) {
                DetailInfoSheet(
                    title = titleText.ifBlank { "影片详情" },
                    rows = detailRows,
                    desc = descText,
                    link = playUrlText.replace("播放地址：", ""),
                    onCopyLink = { copyPlayUrl() },
                    onDismiss = { detailInfoVisible = false }
                )
            }
        }
    }

    private fun currentSeriesList(): List<VodInfo.VodSeries> {
        val info = vodInfo ?: return emptyList()
        val flag = info.playFlag ?: return emptyList()
        return info.seriesMap?.get(flag) ?: emptyList()
    }

    /** 简介上方的元信息：年份 · 地区 · 语言 · 类型 */
    private fun detailMetaLine(): String {
        val wanted = metaText.mapNotNull { raw ->
            val key = raw.substringBefore("：")
            if (key == "年份" || key == "地区" || key == "语言" || key == "类型") {
                raw.substringAfter("：").takeIf { value ->
                    value.isNotBlank() &&
                        !value.contains("{") &&
                        !value.contains("[") &&
                        !value.contains("\"") &&
                        !value.contains('$')
                }
            } else {
                null
            }
        }
        return wanted.joinToString(" · ")
    }

    private fun toggleReverse() {
        val info = vodInfo ?: return
        val map = info.seriesMap ?: return
        if (map.isEmpty()) return
        info.reverseSort = !info.reverseSort
        isReverse = !isReverse
        info.reverse()
        if (info.playIndex >= 0) {
            val size = map[info.playFlag]?.size ?: 0
            info.playIndex = (size - 1) - info.playIndex
        }
        firstReverse = !firstReverse
        setSeriesGroupOptions()
        version++
    }

    private fun toggleCollect() {
        val info = vodInfo ?: return
        if (collectText == "加入收藏") {
            RoomDataManger.insertVodCollect(sourceKey, info)
            toast("已加入收藏夹")
            collectText = "取消收藏"
        } else {
            RoomDataManger.deleteVodCollect(sourceKey, info)
            toast("已移除收藏夹")
            collectText = "加入收藏"
        }
    }

    private fun toggleWatchLater() {
        val info = vodInfo
        val id = info?.id ?: vodId
        if (TextUtils.isEmpty(id)) {
            toast("影片信息加载中，请稍后再试")
            return
        }
        val key = info?.sourceKey ?: sourceKey
        val title = info?.name ?: titleText
        val pic = info?.pic ?: thumbPic
        val added = WatchLaterStore.toggle(key, id, title, pic, info?.note)
        watchLaterText = if (added) "移出待看" else "加入待看"
        toast(if (added) "已加入待看" else "已移出待看")
    }

    private fun copyPlayUrl() {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val url = playUrlText.replace("播放地址：", "")
        manager.setPrimaryClip(ClipData.newPlainText(null, url))
        ClipboardHelper.markHandled(url)
        toast("已复制")
    }

}

// ================= 子组件 =================

/** 详情页固定深色封面风格：亮色文字与半透明深色玻璃 */
private val DetailTextPrimary = Color(0xFFF8F4F1)
private val DetailTextSecondary = Color(0xFFC9BDB6)
private val DetailGlassFill = Color(0x1FFFFFFF)
private val DetailGlassStroke = Color(0x33FFFFFF)

/** 叠在封面上的文字阴影，深色背景下增强可读性 */
private val OnImageShadow = Shadow(
    color = Color.Black.copy(alpha = 0.55f),
    offset = Offset(0f, 1.5f),
    blurRadius = 6f
)

/** 详情头部：左侧标题/年份，右侧评分与星级 */
@Composable
private fun DetailHeader(
    title: String,
    meta: String,
    score: String
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = DetailTextPrimary,
                style = typography.headline.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = OnImageShadow
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    color = DetailTextSecondary,
                    style = typography.caption.copy(shadow = OnImageShadow),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = BlinkDimens.Space4)
                )
            }
        }
        val scoreValue = score.trim().toFloatOrNull()
        if (scoreValue != null && scoreValue > 0f) {
            val filledStars = kotlin.math.round((scoreValue / 2f).coerceIn(0f, 5f)).toInt()
            Column(
                modifier = Modifier.padding(start = BlinkDimens.Space12),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = score.trim(),
                    color = DetailTextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    repeat(5) { index ->
                        Text(
                            text = if (index < filledStars) "★" else "☆",
                            color = if (index < filledStars) theme.accent else DetailTextSecondary.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** 封面 + 站点/导演/演员信息块：封面在左，演员点击展开全部 */
@Composable
private fun DetailPosterInfo(
    poster: String,
    title: String,
    sourceName: String,
    note: String,
    director: String,
    actors: String
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    var actorsExpanded by remember(actors) { mutableStateOf(false) }
    val infoStyle = typography.caption.copy(shadow = OnImageShadow)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        if (poster.isNotEmpty()) {
            PosterImage(
                url = poster,
                label = title,
                modifier = Modifier
                    .width(84.dp)
                    .height(118.dp),
                cornerRadius = 10.dp,
                fitContent = true
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = if (poster.isNotEmpty()) BlinkDimens.Space12 else 0.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(12.dp)
                        .clip(BlinkShapes.Capsule)
                        .background(theme.accent)
                )
                Text(
                    text = sourceName,
                    color = DetailTextSecondary,
                    style = infoStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (note.isNotBlank()) {
                    Text(
                        text = "|",
                        color = DetailTextSecondary.copy(alpha = 0.5f),
                        style = infoStyle
                    )
                    Text(
                        text = note,
                        color = DetailTextSecondary,
                        style = infoStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (director.isNotEmpty()) {
                Text(
                    text = "导演: $director",
                    color = DetailTextSecondary,
                    style = infoStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (actors.isNotEmpty()) {
                Text(
                    text = "演员: $actors",
                    color = DetailTextSecondary,
                    style = infoStyle,
                    maxLines = if (actorsExpanded) Int.MAX_VALUE else 2,
                    overflow = if (actorsExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .clickable { actorsExpanded = !actorsExpanded }
                )
            }
        }
    }
}

/** 简介上方的链接显示开关 */
@Composable
private fun DetailLinkRow(link: String) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    var linkVisible by remember(link) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (linkVisible) "隐藏链接" else "显示链接",
            color = theme.accent,
            style = typography.caption.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                shadow = OnImageShadow
            ),
            modifier = Modifier.clickable { linkVisible = !linkVisible }
        )
        if (linkVisible) {
            Text(
                text = link.ifBlank { "暂未获取到播放链接" },
                color = DetailTextSecondary,
                style = typography.caption.copy(fontSize = 12.sp),
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

/** 简介：默认 3 行，点击文字展开全部 / 收起 */
@Composable
private fun DetailSynopsis(text: String) {
    val typography = LocalBlinkTypography.current
    var expanded by remember(text) { mutableStateOf(false) }
    Text(
        text = text,
        color = DetailTextPrimary.copy(alpha = 0.88f),
        style = typography.caption.copy(shadow = OnImageShadow),
        lineHeight = 18.sp,
        maxLines = if (expanded) Int.MAX_VALUE else 3,
        overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    )
}

/** 收藏与详情入口：收藏 | 详情 › */
@Composable
private fun DetailSourceRow(
    collected: Boolean,
    onCollect: () -> Unit,
    onInfo: () -> Unit
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val textStyle = typography.caption.copy(fontSize = 12.sp)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (collected) "已收藏" else "收藏",
            color = if (collected) theme.accent else DetailTextSecondary,
            style = textStyle.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            modifier = Modifier.clickable(onClick = onCollect)
        )
        Text(
            text = " | ",
            color = DetailTextSecondary.copy(alpha = 0.5f),
            style = textStyle
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(onClick = onInfo)
        ) {
            Text(
                text = "详情",
                color = DetailTextSecondary,
                style = textStyle.copy(fontWeight = FontWeight.Medium),
                maxLines = 1
            )
            Text(
                text = " ›",
                color = DetailTextSecondary,
                style = textStyle,
                maxLines = 1
            )
        }
    }
}

/** 操作栏：收藏 / 快搜 / 播放器 / 待看，图标 + 文字横排（复制已移至详情抽屉） */
@Composable
private fun DetailActionBar(
    collected: Boolean,
    watchLater: Boolean,
    onCollect: () -> Unit,
    onQuickSearch: () -> Unit,
    onPlay: () -> Unit,
    onWatchLater: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
    ) {
        DetailActionItem(
            iconRes = R.drawable.icon_collect,
            label = if (collected) "已收藏" else "收藏",
            active = collected,
            onClick = onCollect,
            modifier = Modifier.weight(1f)
        )
        DetailActionItem(
            iconRes = R.drawable.icon_search,
            label = "快搜",
            onClick = onQuickSearch,
            modifier = Modifier.weight(1f)
        )
        DetailActionItem(
            iconRes = R.drawable.icon_drama,
            label = "播放器",
            onClick = onPlay,
            modifier = Modifier.weight(1f)
        )
        DetailActionItem(
            iconRes = R.drawable.icon_history,
            label = if (watchLater) "已待看" else "待看",
            active = watchLater,
            onClick = onWatchLater,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DetailActionItem(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false
) {
    val theme = LocalBlinkTheme.current
    val typography = LocalBlinkTypography.current
    val tint = if (active) theme.accent else DetailTextPrimary
    Column(
        modifier = modifier
            .clip(BlinkShapes.Radius12)
            .clickable(onClick = onClick)
            .padding(vertical = BlinkDimens.Space8),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = label,
            color = tint.copy(alpha = 0.92f),
            style = typography.caption.copy(fontSize = 11.sp),
            maxLines = 1,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun ActionTile(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val typography = LocalBlinkTypography.current
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(BlinkShapes.Radius12)
            .background(DetailGlassFill)
            .border(BlinkComponent.BorderWidth, DetailGlassStroke, BlinkShapes.Radius12)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = DetailTextPrimary,
            style = typography.caption,
            maxLines = 1
        )
    }
}

/** 简介上方的元信息：年份 · 地区 · 语言 · 类型 */

@Composable
private fun FlagRow(flags: List<VodInfo.VodSeriesFlag>, onSelect: (Int) -> Unit) {
    val typography = LocalBlinkTypography.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "线路",
            color = DetailTextPrimary,
            style = typography.body.copy(
                fontWeight = FontWeight.Bold,
                shadow = OnImageShadow
            ),
            modifier = Modifier.padding(bottom = BlinkDimens.Space8)
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
        ) {
            items(count = flags.size, key = { flags[it].name ?: it.toString() }) { index ->
                val flag = flags[index]
                BlinkChip(
                    text = flag.name ?: "",
                    selected = flag.selected,
                    onClick = { onSelect(index) },
                    onDark = true
                )
            }
        }
    }
}

@Composable
private fun GroupRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(count = options.size, key = { options[it] }) { index ->
            BlinkChip(
                text = options[index],
                selected = index == selected,
                onClick = { onSelect(index) },
                onDark = true
            )
        }
    }
}

@Composable
private fun QualityRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(count = options.size, key = { options[it] }) { index ->
            BlinkChip(
                text = options[index],
                selected = index == selected,
                onClick = { onSelect(index) },
                onDark = true
            )
        }
    }
}

@Composable
private fun LoadingView() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF14110F)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp))
            Text(
                text = "正在加载详情...",
                color = DetailTextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun EmptyView(onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF14110F)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = "暂无内容", color = DetailTextSecondary, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                onClick = onBack,
                shape = RoundedCornerShape(12.dp),
                color = DetailGlassFill
            ) {
                Text(
                    text = "返回",
                    color = DetailTextPrimary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                )
            }
        }
    }
}
