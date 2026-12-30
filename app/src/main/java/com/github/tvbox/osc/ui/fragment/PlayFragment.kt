package com.github.tvbox.osc.ui.fragment

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.recyclerview.widget.DiffUtil
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.api.DanmakuApi
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.base.BaseActivity
import com.github.tvbox.osc.base.BaseLazyFragment
import com.github.tvbox.osc.bean.ParseBean
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.bean.Subtitle
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.CacheManager
import com.github.tvbox.osc.dlna.CastVideo
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.DesktopLyricService
import com.github.tvbox.osc.player.ExoPlayer
import com.github.tvbox.osc.player.IjkMediaPlayer
import com.github.tvbox.osc.player.MusicPlaybackService
import com.github.tvbox.osc.player.MyVideoView
import com.github.tvbox.osc.player.PipController
import com.github.tvbox.osc.player.PlayerOrientation
import com.github.tvbox.osc.player.TrackInfo
import com.github.tvbox.osc.player.TrackInfoBean
import com.github.tvbox.osc.player.controller.VodController
import com.github.tvbox.osc.player.danmu.DanmuLoadController
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter
import com.github.tvbox.osc.ui.activity.DetailActivity
import com.github.tvbox.osc.ui.activity.RecordActivity
import com.github.tvbox.osc.ui.component.ActionSidePanel
import com.github.tvbox.osc.ui.component.BlinkActionSheet
import com.github.tvbox.osc.ui.component.MusicMeta
import com.github.tvbox.osc.ui.component.MusicPlayerOverlay
import com.github.tvbox.osc.ui.component.MusicTrack
import com.github.tvbox.osc.ui.component.DramaListSheet
import com.github.tvbox.osc.ui.component.EpisodeSheet
import com.github.tvbox.osc.ui.component.EpisodeSidePanel
import com.github.tvbox.osc.ui.component.LibraryDramaItem
import com.github.tvbox.osc.ui.component.PlayerOverlay
import com.github.tvbox.osc.ui.component.SettingsCategory
import com.github.tvbox.osc.ui.component.SettingsOption
import com.github.tvbox.osc.ui.component.SheetAction
import com.github.tvbox.osc.ui.component.TwoPaneSettingsPanel
import com.github.tvbox.osc.ui.theme.TvBoxTheme
import com.github.tvbox.osc.ui.dialog.CastDeviceDialog
import com.github.tvbox.osc.ui.dialog.DanmuSettingDialog
import com.github.tvbox.osc.ui.dialog.EpisodeDialog
import com.github.tvbox.osc.ui.dialog.SearchDanmuDialog
import com.github.tvbox.osc.ui.dialog.SearchSubtitleDialog
import com.github.tvbox.osc.ui.dialog.SelectDialog
import com.github.tvbox.osc.ui.dialog.SubtitleDialog
import com.github.tvbox.osc.util.AdBlocker
import com.github.tvbox.osc.util.DanmuHelper
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.ImgUtil
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.LyricsLine
import com.github.tvbox.osc.util.LyricsRepository
import com.github.tvbox.osc.util.MD5
import com.github.tvbox.osc.util.MusicDislikeStore
import com.github.tvbox.osc.util.MusicSourceStore
import com.github.tvbox.osc.util.MusicLibraryStore
import com.github.tvbox.osc.util.MusicQueueStore
import com.github.tvbox.osc.util.MusicStreamResolver
import com.github.tvbox.osc.util.PlayerHelper
import com.github.tvbox.osc.util.PlayProgressStore
import com.github.tvbox.osc.util.SubtitleHelper
import com.github.tvbox.osc.util.VideoParseRuler
import com.github.tvbox.osc.util.XWalkUtils
import com.github.tvbox.osc.util.parser.SuperParse
import com.github.tvbox.osc.util.thunder.Jianpian
import com.github.tvbox.osc.util.thunder.Thunder
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.google.android.exoplayer2.text.Cue
import com.google.gson.JsonObject
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.HttpHeaders
import com.lzy.okgo.model.Response
import com.obsez.android.lib.filechooser.ChooserDialog
import com.orhanobut.hawk.Hawk
import master.flame.danmaku.ui.widget.DanmakuView
import me.jessyan.autosize.AutoSize
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.xwalk.core.XWalkJavascriptResult
import org.xwalk.core.XWalkResourceClient
import org.xwalk.core.XWalkSettings
import org.xwalk.core.XWalkUIClient
import org.xwalk.core.XWalkView
import org.xwalk.core.XWalkWebResourceRequest
import org.xwalk.core.XWalkWebResourceResponse
import tv.danmaku.ijk.media.player.IMediaPlayer
import tv.danmaku.ijk.media.player.IjkTimedText
import xyz.doikki.videoplayer.exo.CencMp4Registry
import xyz.doikki.videoplayer.player.AbstractPlayer
import xyz.doikki.videoplayer.player.ProgressManager
import xyz.doikki.videoplayer.player.VideoView
import com.github.tvbox.osc.util.DramaCollectStore
import com.github.tvbox.osc.util.DramaHistoryStore
import com.github.tvbox.osc.util.HongguoSource
import com.github.tvbox.osc.util.WatchLaterStore
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLEncoder
import java.util.LinkedHashMap
import java.util.LinkedList
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern

class PlayFragment : BaseLazyFragment() {

    companion object {
        private const val MSG_PARSE_TIMEOUT = 100
        private const val MSG_RESOLVE_PLAY_URL_TIMEOUT = 101
        private const val MSG_SWITCH_LINE_PLAY_TIMEOUT = 102
        private const val RESOLVE_PLAY_URL_TIMEOUT_MS = 15 * 1000L
        private const val SWITCH_LINE_PLAY_TIMEOUT_MS = 20 * 1000L
    }

    private lateinit var mPlayLoadTip: TextView
    private lateinit var mPlayLoadErr: ImageView
    private lateinit var mPlayLoading: ProgressBar
    private lateinit var mHandler: Handler
    private var mVideoView: MyVideoView? = null
    private var playerStage: View? = null
    private var mController: VodController? = null
    private var sourceViewModel: SourceViewModel? = null
    private var playResultObserver: Observer<JSONObject?>? = null
    private var qualityResult: JSONObject? = null
    private var mDanmuView: DanmakuView? = null
    private var danmuLoadController: DanmuLoadController? = null
    private val exoCues: MutableList<Cue> = ArrayList()
    private var exoInternalSubtitle = false

    private var exitingPreview = false
    private var audioPlayback by mutableStateOf(false)
    /** 音乐模式循环：0 顺序播放，1 列表循环，2 单曲循环 */
    private var musicRepeat by mutableStateOf(1)
    /** 音乐模式随机播放 */
    private var musicShuffle by mutableStateOf(false)
    /** 设置中的「音乐播放页」开关 */
    private var musicPageEnabled by mutableStateOf(Hawk.get(HawkConfig.MUSIC_PLAYER_PAGE, true))
    /** 音乐模式自动进入全屏只触发一次，避免从全屏返回详情后又被迫弹回全屏 */
    private var musicFullscreenRequested = false
    private var switchingPlayback = false
    private var reusePlayerOnSwitch = false
    private var releasePlayerOnSwitch = false
    private var previewMode = false
    /** 宿主不是 DetailActivity（如短剧独立播放页）时的旋转锁定状态 */
    private var rotationLockedHere = false
    private var playLyric: String? = null
    private var lyricCacheKey: String? = null
    private var playArtwork: String? = null

    private val videoDuration = -1L

    private var mVodInfo: VodInfo? = null
    private var pendingSetData: Pair<Bundle, VodInfo?>? = null
    private var hgPlaySeq = 0
    private var introOutroVisible by mutableStateOf(false)
    /** 片头片尾菜单模式：0 全部，1 仅片头，2 仅片尾 */
    private var introOutroMode by mutableStateOf(0)
    private var introOutroEnabled by mutableStateOf(true)
    /** 睡眠定时关闭面板显示状态 */
    private var sleepSheetVisible by mutableStateOf(false)
    /** 睡眠定时：剩余毫秒（定时模式） */
    private var sleepRemainingMs = 0L
    /** 睡眠定时：截止时间戳（定时模式） */
    private var sleepEndAt = 0L
    /** 睡眠定时：上次选择的分钟数，用于设置面板高亮 */
    private var sleepTimerMinutes = 0
    /** 睡眠定时：播完本集后关闭 */
    private var sleepOnComplete = false
    private var sleepRunnable: Runnable? = null
    /** 横屏全屏投屏侧边抽屉显示状态，用于让播放器画面同步缩小让位 */
    private var castDrawerVisible by mutableStateOf(false)
    /** 屏显开关：显示时间、网速与分辨率 */
    private var screenDisplayOn by mutableStateOf(false)
    /** 是否处于画中画模式：隐藏播放器覆盖层，只保留视频画面 */
    private var pipMode by mutableStateOf(false)
    /** 离开应用后延迟确认是否进入画中画，未进入再暂停播放 */
    private var pipPausePending: Runnable? = null
    /** 用户手动删除观看记录后，本次播放期间不再自动写回的短剧 ID */
    private var deletedHistorySeriesId: String? = null
    private var relatedVisible by mutableStateOf(false)
    private var relatedLoading = false
    private var relatedSheetItems by mutableStateOf<List<LibraryDramaItem>>(emptyList())
    private var hgPrefetchJob: Job? = null
    private var hongguoPlayback = false
    private var mVodPlayerCfg: JSONObject? = null
    private var sourceKey: String? = null
    private var sourceBean: SourceBean? = null
    /** 外部音乐队列（收藏/歌单/队列恢复）：每首歌自带来源与地址 */
    private var musicQueueOverride: List<MusicLibraryStore.Song>? = null
    /** 在线榜单队列的后台解析任务 */
    private var musicPrefetchJob: Job? = null
    /** 独立音乐播放页：强制显示音乐覆盖层，不受「音乐播放页」设置开关影响 */
    private var forceMusicPage by mutableStateOf(false)
    /** 上次因播放出错自动切歌的时间，避免错误连发时无限跳歌 */
    private var lastMusicAutoSkipAt = 0L
    /** 上次「播完自动下一首」的时间：控制条与覆盖层都可能回调完成事件，用它去重避免一次播完跳两首 */
    private var lastMusicAutoAdvanceAt = 0L
    /** 整条队列都解析不出地址时连续跳过的次数，超过队列长度就停下 */
    private var musicResolveFailStreak = 0
    private var lastQueuePersistAt = 0L
    /** 最近一次写入「最近播放」的歌曲标识，同一首歌不重复记录 */
    private var lastRecentSongKey: String? = null
    /** 桌面歌词开关状态 */
    private var desktopLyricOn by mutableStateOf(false)
    /** 桌面歌词刷新任务与当前歌曲歌词缓存 */
    private var desktopLyricJob: Job? = null
    private var desktopLyricLines: List<LyricsLine> = emptyList()
    private var desktopLyricKey: String? = null

    private var autoRetryCount = 0
    private var lastRetryTime = 0L

    private var allowSwitchPlayer = true
    private var hasAutoSwitchedPlayer = false
    private var autoSwitchedPlayerType = -1
    private var allowAutoSwitchLine = true
    private var playbackStarted = false
    private var playTimeoutBasePosition = 0L
    private var triedLineFlags: MutableSet<String> = HashSet()

    private var playSubtitle: String? = null
    private var subtitleCacheKey: String? = null
    private var progressKey: String? = null
    private var inheritProgressKey: String? = null
    private var inheritProgress = 0L
    private var parseFlag: String? = null
    /** 当前解析站点名称（直连播放时为空），用于播放器 OSD 显示 */
    private var parseNameState by mutableStateOf("")
    /** 当前是否可切换解析站点（解析列表非空且处于解析流程） */
    private var parseSelectableState by mutableStateOf(false)
    /** 解析站点选择面板显示状态 */
    private var parseSheetVisible by mutableStateOf(false)
    /** 当前播放站点名称（显示在播放器标题下方） */
    private var playerSiteName by mutableStateOf("")
    private var webUrl: String? = null
    private var webUserAgent: String? = null
    private var webHeaderMap: HashMap<String, String>? = null
    private var webPlayUrl: String? = null
    private var m3u8ProxyUrl: String? = null
    private var m3u8SourceUrl: String? = null

    private var mXwalkWebView: XWalkView? = null
    private var mSysWebView: WebView? = null
    private val loadedUrls: MutableMap<String, Boolean> = HashMap()
    private var loadFoundVideoUrls: LinkedList<String> = LinkedList()
    private var loadFoundVideoUrlsHeader = HashMap<String, HashMap<String, String>>()
    private val loadFoundCount = AtomicInteger(0)

    private var parseThreadPool: ExecutorService? = null

    override fun getLayoutResID(): Int = R.layout.activity_play

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun refresh(event: RefreshEvent) {
        if (event.type == RefreshEvent.TYPE_SUBTITLE_SIZE_CHANGE) {
            mController!!.mSubtitleView.setTextSize((event.obj as Int).toFloat())
        }
        if (event.type == RefreshEvent.TYPE_SET_DANMU_SETTINGS) {
            setDanmuViewSettings(event.obj is Boolean && event.obj as Boolean)
        } else if (event.type == RefreshEvent.TYPE_DANMU_REFRESH) {
            checkDanmu(if (event.obj is String) event.obj as String else "")
        }
    }

    override fun init() {
        initView()
        initDanmuView()
        initViewModel()
        initData()
    }

    private fun initDanmuView() {
        mDanmuView = findViewById<DanmakuView>(R.id.danmaku)
        danmuLoadController = DanmuLoadController(mVideoView, mController, mDanmuView)
    }

    private fun setDanmuViewSettings(reload: Boolean) {
        danmuLoadController?.applySettings(reload)
    }

    private fun checkDanmu(danmu: String) {
        checkDanmu(danmu, null)
    }

    private fun checkDanmu(danmu: String, callback: DanmuLoadController.LoadCallback?) {
        val controller = danmuLoadController ?: return
        val series = if (mVodInfo == null) null else getCurrentSeries(mVodInfo!!.playFlag, mVodInfo!!.playIndex)
        controller.check(danmu, if (mVodInfo == null) "" else mVodInfo!!.name, if (series == null) "" else series.name, callback)
    }

    private fun startDanmuIfReady() {
        danmuLoadController?.startIfReady()
    }

    private fun resetDanmuState() {
        danmuLoadController?.reset()
    }

    private fun reloadDanmuForPlayback() {
        danmuLoadController?.reloadForPlayback()
    }

    fun getSavedProgress(url: String): Long {
        var st = 0
        try {
            if (Hawk.get(HawkConfig.INTRO_OUTRO_SKIP, true)) {
                st = mVodPlayerCfg!!.getInt("st")
            }
        } catch (e: JSONException) {
            e.printStackTrace()
        }
        val skip = st * 1000L
        val theCache = CacheManager.getCache(MD5.string2MD5(url))
        if (theCache == null) {
            return skip
        }
        var rec = 0L
        if (theCache is Long) {
            rec = theCache
        } else if (theCache is String) {
            try {
                rec = theCache.toLong()
            } catch (e: NumberFormatException) {
                LOG.i("echo-String value is not a valid long.")
            }
        } else {
            LOG.i("echo-Value cannot be converted to long.")
        }
        return Math.max(rec, skip)
    }

    private fun initView() {
        EventBus.getDefault().register(this)
        screenDisplayOn = Hawk.get(HawkConfig.SCREEN_DISPLAY, View.GONE) == View.VISIBLE
        mHandler = Handler(Looper.getMainLooper(), Handler.Callback { msg ->
            when (msg.what) {
                MSG_PARSE_TIMEOUT -> {
                    stopParse()
                    errorWithRetry("嗅探错误", false)
                }

                MSG_RESOLVE_PLAY_URL_TIMEOUT -> handleResolvePlayUrlTimeout()
                MSG_SWITCH_LINE_PLAY_TIMEOUT -> handleSwitchLinePlayTimeout()
            }
            false
        })
        mVideoView = findViewById<MyVideoView>(R.id.mVideoView)
        playerStage = findViewById(R.id.player_stage)
        mVideoView?.setVideoSizeListener { width, height ->
            onVideoSizeChanged?.invoke(width, height)
            onPipStateChanged?.invoke()
        }
        mPlayLoadTip = findViewById<TextView>(R.id.play_load_tip)
        mPlayLoading = findViewById<ProgressBar>(R.id.play_loading)
        mPlayLoadErr = findViewById<ImageView>(R.id.play_load_error)

        mController = VodController(requireContext())
        // 手机端由 Compose 控制层接管界面，原生电视风格面板不再显示
        mController!!.setComposeOsd(true)
        val passThroughTouch = View.OnTouchListener { _, event ->
            mController?.onTouchEvent(event) ?: false
        }
        mPlayLoadTip.setOnTouchListener(passThroughTouch)
        mPlayLoadErr.setOnTouchListener(passThroughTouch)
        mController!!.mLyricView.setTextSize(if (previewMode) 16f else 24f)
        mController!!.setCanChangePosition(true)
        mController!!.setEnableInNormal(true)
        mController!!.setGestureEnabled(true)
        val progressManager = object : ProgressManager() {
            override fun saveProgress(url: String, progress: Long) {
                CacheManager.save(MD5.string2MD5(url), progress)
                if (webPlayUrl != null && progress > 0) {
                    markPlaybackStarted()
                    hideTipOnUiThread()
                }
            }

            override fun getSavedProgress(url: String): Long {
                return this@PlayFragment.getSavedProgress(url)
            }
        }
        mVideoView!!.setProgressManager(progressManager)
        mVideoView!!.addOnStateChangeListener(object : VideoView.SimpleOnStateChangeListener() {
            override fun onPlayStateChanged(playState: Int) {
                if (webPlayUrl != null && isStartedPlayState(playState)) {
                    markPlaybackStarted()
                    hideTipOnUiThread()
                }
                if (switchingPlayback) {
                    if (playState == VideoView.STATE_PLAYBACK_COMPLETED) {
                        LOG.i("echo-music keep session while resolving next episode")
                        return
                    } else if (playState == VideoView.STATE_ERROR) {
                        switchingPlayback = false
                        audioPlayback = false
                    } else if (isStartedPlayState(playState)) {
                        // 切歌后必须结束「切换中」状态：音频流偶尔取不到轨道信息，
                        // 之前会一直卡在切换中，导致播完的完成回调被吞掉，表现为不自动下一首
                        val audioOnly = getAudioOnlyPlayback()
                        if (audioOnly != null) audioPlayback = audioOnly
                        if (forceMusicPage && !audioPlayback) audioPlayback = true
                        switchingPlayback = false
                    }
                }
                // 音乐页：当前曲目取流/解码失败时按设置自动切下一首，避免卡在错误界面
                if (playState == VideoView.STATE_ERROR &&
                    ((audioPlayback && musicPageEnabled) || forceMusicPage) &&
                    MusicSourceStore.autoSkipBadSong()
                ) {
                    val now = System.currentTimeMillis()
                    if (now - lastMusicAutoSkipAt > 3000L) {
                        lastMusicAutoSkipAt = now
                        invalidateCurrentMusicUrl()
                        musicPlayNext(false)
                    }
                }
                if (!switchingPlayback) updateMusicSession()
                // 播完自动下一首兜底：音乐覆盖层会把控制条隐藏，完成回调不一定还能送到控制条，
                // 这里自己判断一次（musicPlayNext 内部按时间去重，不会和控制条重复跳歌）
                if (playState == VideoView.STATE_PLAYBACK_COMPLETED && !switchingPlayback &&
                    ((audioPlayback && musicPageEnabled) || forceMusicPage)
                ) {
                    playNext(true)
                }
                startDanmuIfReady()
                onPipStateChanged?.invoke()
            }
        })
        mController!!.setListener(object : VodController.VodControlListener {
            override fun showDanmuSetting() {
                val dialog = DanmuSettingDialog(requireContext())
                dialog.setDanmuSearchListener(object : DanmuSettingDialog.DanmuSearchListener {
                    override fun openSearchDanmuDialog() {
                        val searchDanmuDialog = SearchDanmuDialog(requireContext())
                        searchDanmuDialog.setDanmuLoader(object : SearchDanmuDialog.DanmuLoader {
                            override fun loadDanmu(danmu: String) {
                                if (!isAdded) return
                                checkDanmu(danmu)
                            }
                        })
                        val series = if (mVodInfo == null) null else getCurrentSeries(mVodInfo!!.playFlag, mVodInfo!!.playIndex)
                        searchDanmuDialog.setEpisode(if (series == null) "" else series.name)
                        searchDanmuDialog.setSearchWord(if (mVodInfo == null) "" else mVodInfo!!.name)
                        searchDanmuDialog.show()
                    }
                })
                dialog.show()
            }

            override fun toggleDanmu(): Boolean {
                return danmuLoadController != null && danmuLoadController!!.toggle()
            }

            override fun searchDanmuUi(longClick: Boolean) {
                val series = if (mVodInfo == null) null else getCurrentSeries(mVodInfo!!.playFlag, mVodInfo!!.playIndex)
                ApiConfig.get().searchDanmuUi(if (mVodInfo == null) "" else mVodInfo!!.name ?: "", if (series == null) "" else series.name ?: "", longClick)
            }

            override fun playNext(rmProgress: Boolean) {
                val preProgressKey = progressKey
                this@PlayFragment.playNext(rmProgress)
                if (rmProgress && preProgressKey != null) CacheManager.delete(MD5.string2MD5(preProgressKey), 0)
            }

            override fun playPre() {
                this@PlayFragment.playPrevious()
            }

            override fun showEpisodeDialog() {
                this@PlayFragment.showEpisodeDialog()
            }

            override fun changeParse(pb: ParseBean) {
                selectParseFromPanel(pb)
            }

            override fun updatePlayerCfg() {
                mVodInfo!!.playerCfg = mVodPlayerCfg!!.toString()
                // 原生倍速选择等入口同样写入全局记忆
                try {
                    val speed = mVodPlayerCfg!!.optDouble("sp", 1.0).toFloat()
                    if (speed in 0.5f..4.0f) Hawk.put(HawkConfig.PLAY_SPEED, speed)
                } catch (ignored: Throwable) {
                }
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_REFRESH, mVodPlayerCfg))
            }

            override fun replay(replay: Boolean) {
                autoRetryCount = 0
                hasAutoSwitchedPlayer = false
                triedLineFlags.clear()
                if (replay) {
                    play(true)
                } else {
                    reloadDanmuForPlayback()
                    if (webPlayUrl != null && webPlayUrl!!.isNotEmpty()) {
                        stopParse()
                        initParseLoadFound()
                        mVideoView?.release()
                        goPlayUrl(webPlayUrl!!, webHeaderMap)
                    } else {
                        play(false)
                    }
                }
            }

            override fun errReplay() {
                if (hongguoPlayback && !hasHongguoProgress()) {
                    // 红果加密流尚未真正起播就报错时，不再按“已开播”吞掉提示
                    cancelPlayTimeout()
                    stopMusicSessionForFailedPlayback()
                    if (isAdded) {
                        requireActivity().runOnUiThread(object : Runnable {
                            override fun run() {
                                setTip("视频播放出错，请重试", false, true)
                            }
                        })
                    }
                    return
                }
                errorWithRetry("视频播放出错", false)
            }

            override fun selectSubtitle() {
                try {
                    selectMySubtitle()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            override fun selectAudioTrack() {
                selectMyAudioTrack()
            }

            override fun selectVideoTrack() {
                selectMyVideoTrack()
            }

            override fun prepared() {
                initSubtitleView()
                mVideoView?.prepared()
                startDanmuIfReady()
            }

            override fun startPlayUrl(url: String, headers: HashMap<String, String>?) {
                if (!TextUtils.isEmpty(m3u8SourceUrl) && !isM3u8ProxyUrl(url)) clearM3u8ProxyUrl()
                goPlayUrl(url, headers)
            }

            override fun onM3u8ProxyUrl(proxyUrl: String, sourceUrl: String) {
                m3u8ProxyUrl = proxyUrl
                m3u8SourceUrl = sourceUrl
            }

            override fun clickCast() {
                showCastDialog()
            }

            override fun setAllowSwitchPlayer(isAllow: Boolean) {
                allowSwitchPlayer = isAllow
            }
        })
        mVideoView!!.setVideoController(mController)
        findViewById<ComposeView>(R.id.player_overlay)?.setContent {
            // 画中画模式下只显示视频画面，移除全部 Compose 控件与手势层
            if (!pipMode) {
            TvBoxTheme {
                // 音乐播放页需要显示系统状态栏/导航栏，视频全屏则保持隐藏
                LaunchedEffect(audioPlayback, musicPageEnabled, forceMusicPage) {
                    (activity as? BaseActivity)?.refreshSystemBars()
                }
                var moreVisible by remember { mutableStateOf(false) }
                var episodesVisible by remember { mutableStateOf(false) }
                var settingsVersion by remember { mutableStateOf(0) }
                var settingsInitialCategory by remember { mutableStateOf<String?>(null) }
                val config = LocalConfiguration.current
                val useSideDrawer = config.screenWidthDp > config.screenHeightDp &&
                    (activity as? BaseActivity)?.isImmersiveMode() == true
                // 参考直播播放器分栏逻辑：侧边抽屉打开时播放器区域同步缩到左侧
                val sidePanelOpen = useSideDrawer &&
                    (moreVisible || episodesVisible || introOutroVisible || castDrawerVisible || parseSheetVisible)
                val sideDrawerWidth by animateDpAsState(
                    targetValue = if (sidePanelOpen) (config.screenWidthDp * 0.42f).dp else 0.dp,
                    animationSpec = tween(240),
                    label = "player-side-drawer"
                )
                val density = LocalDensity.current
                SideEffect {
                    val right = with(density) { sideDrawerWidth.roundToPx() }
                    playerStage?.setPadding(0, 0, right, 0)
                }
                // 0 无；1 短剧历史；2 短剧收藏（播放器内底部抽屉）
                var librarySheet by remember { mutableStateOf(0) }
                Box(modifier = Modifier.fillMaxSize()) {
                if (((audioPlayback && musicPageEnabled) || forceMusicPage)) {
                    LaunchedEffect(Unit) {
                        if (!musicFullscreenRequested) {
                            musicFullscreenRequested = true
                            onAudioOnlyDetected?.invoke()
                        }
                        mController?.hide()
                    }
                    MusicPlayerOverlay(
                        modifier = Modifier.fillMaxSize(),
                        videoViewProvider = { mVideoView },
                        metaProvider = { buildMusicMeta() },
                        repeatMode = musicRepeat,
                        shuffle = musicShuffle,
                        onSelectMode = { shuffleMode, repeat ->
                            musicShuffle = shuffleMode
                            musicRepeat = repeat
                            updateMusicSession()
                            val label = when {
                                shuffleMode -> "随机播放"
                                repeat == 0 -> "顺序播放"
                                repeat == 1 -> "列表循环"
                                else -> "单曲循环"
                            }
                            Toast.makeText(mContext, label, Toast.LENGTH_SHORT).show()
                        },
                        onTogglePlay = {
                            val vv = mVideoView
                            if (vv != null) {
                                if (vv.isPlaying) vv.pause() else vv.start()
                                updateMusicSession()
                            }
                        },
                        onSeek = { pos ->
                            mVideoView?.seekTo(pos)
                            updateMusicSession()
                        },
                        onPrevious = { playPrevious() },
                        onNext = { playNext(false) },
                        onSelectTrack = { index -> selectMusicTrack(index) },
                        onPlayLibrary = { songs, index, queueName ->
                            playLibrarySongs(songs, index, queueName)
                        },
                        onQueuePlayNext = { index -> musicQueuePlayNext(index) },
                        onQueueRemove = { index -> musicQueueRemove(index) },
                        onQueueClear = { musicQueueClear() },
                        onQueueDislike = { index -> musicQueueDislike(index) },
                        onSetPlaybackSpeed = { speed -> setSpeedFromPanel(speed) },
                        desktopLyricEnabled = desktopLyricOn,
                        onToggleDesktopLyric = { toggleDesktopLyric() },
                        onBack = {
                            val custom = onPlayerBack
                            if (custom != null) {
                                custom()
                            } else {
                                val detail = activity as? DetailActivity
                                if (detail != null) {
                                    if (detail.isFullWindows()) detail.toggleFullPreview() else detail.finish()
                                } else {
                                    activity?.onBackPressed()
                                }
                            }
                        }
                    )
                } else {
                PlayerOverlay(
                    modifier = Modifier.padding(end = sideDrawerWidth),
                    videoViewProvider = { mVideoView },
                    controllerProvider = { mController },
                    // 全屏（含竖屏全屏）按常规播放处理：显示返回按钮，返回回到详情页
                    previewModeProvider = {
                        previewMode && (activity as? DetailActivity)?.isFullWindows() != true
                    },
                    titleProvider = {
                        // 短剧竖屏顶栏只显示当前集名（参考红果短剧），普通影片仍显示剧名+集名
                        if (currentDramaSeriesId().isNotEmpty()) {
                            currentEpisodeName().ifEmpty { currentPlayTitle() }
                        } else {
                            currentPlayTitle()
                        }
                    },
                    dramaNameProvider = {
                        if (currentDramaSeriesId().isNotEmpty()) {
                            mVodInfo?.name.orEmpty()
                        } else {
                            ""
                        }
                    },
                    parseNameProvider = { parseNameState },
                    parseSelectableProvider = { parseSelectableState },
                    onShowParse = { parseSheetVisible = true },
                    siteNameProvider = { playerSiteName },
                    speedProvider = { currentSpeedLabel() },
                    onShowEpisodes = { episodesVisible = true },
                    onShowIntroOutro = if (introOutroEnabled) {
                        {
                            introOutroMode = 0
                            introOutroVisible = true
                        }
                    } else {
                        null
                    },
                    onShowIntro = if (introOutroEnabled) {
                        {
                            introOutroMode = 1
                            introOutroVisible = true
                        }
                    } else {
                        null
                    },
                    onShowOutro = if (introOutroEnabled) {
                        {
                            introOutroMode = 2
                            introOutroVisible = true
                        }
                    } else {
                        null
                    },
                    onShowCast = { performControlClick(R.id.play_cast) },
                    onShowPip = if (onEnterPip != null && PipController.isSupported(mContext)) {
                        { onEnterPip?.invoke() }
                    } else {
                        null
                    },
                    onShowSpeed = {
                        if (useSideDrawer) {
                            settingsInitialCategory = "倍速"
                            moreVisible = true
                        } else {
                            performControlClick(R.id.play_speed)
                        }
                    },
                    onRotateToggle = {
                        val custom = onRotateRequested
                        if (custom != null) {
                            custom()
                        } else {
                            val detail = activity as? DetailActivity
                            if (detail != null) {
                                // 详情页预览态：进入全屏播放；全屏态：切换横竖屏
                                if (detail.isFullWindows()) {
                                    detail.toggleFullOrientation()
                                } else {
                                    detail.toggleFullPreview()
                                }
                            }
                        }
                    },
                    onShowMore = {
                        settingsInitialCategory = null
                        moreVisible = true
                    },
                    onShowDramaList = onDramaList,
                    screenDisplayEnabled = screenDisplayOn,
                    favoriteSupportedProvider = { currentDramaSeriesId().isNotEmpty() },
                    favoriteProvider = { isCurrentDramaFavorite() },
                    onToggleFavorite = { toggleCurrentDramaFavorite() },
                    onShowDramaHistory = {
                        recordCurrentDramaHistory(true)
                        librarySheet = 1
                    },
                    onShowDramaCollect = {
                        recordCurrentDramaHistory(true)
                        librarySheet = 2
                    },
                    onSwipeNext = { playNext(false) },
                    onSwipePrevious = { playPrevious() },
                    onPrevious = { playPrevious() },
                    onNext = { playNext(false) },
                    onBack = {
                        if (moreVisible || introOutroVisible || episodesVisible || sleepSheetVisible || parseSheetVisible) {
                            moreVisible = false
                            introOutroVisible = false
                            episodesVisible = false
                            sleepSheetVisible = false
                            parseSheetVisible = false
                        } else {
                            val custom = onPlayerBack
                            if (custom != null) {
                                custom()
                            } else {
                                val detail = activity as? DetailActivity
                                if (detail != null) {
                                    if (detail.isFullWindows()) {
                                        // 全屏返回：回到详情页
                                        detail.toggleFullPreview()
                                    } else {
                                        // 详情页预览态：返回退出详情页
                                        detail.finish()
                                    }
                                } else {
                                    mController?.hide()
                                }
                            }
                        }
                    }
                )
                // 横屏分栏面板打开时，点击左侧播放区域任意位置关闭侧边栏
                if (useSideDrawer && (moreVisible || episodesVisible || introOutroVisible || parseSheetVisible)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = sideDrawerWidth)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                moreVisible = false
                                episodesVisible = false
                                introOutroVisible = false
                                parseSheetVisible = false
                                settingsInitialCategory = null
                            }
                    )
                }
                if (!useSideDrawer && moreVisible) {
                    BlinkActionSheet(
                        title = "更多",
                        actions = buildMoreActions(),
                        onDismiss = {
                            moreVisible = false
                            restoreImmersive()
                        },
                        immersive = true
                    )
                }
                if (!useSideDrawer && parseSheetVisible) {
                    BlinkActionSheet(
                        title = "解析站点",
                        actions = buildParseActions(),
                        onDismiss = {
                            parseSheetVisible = false
                            restoreImmersive()
                        },
                        immersive = true
                    )
                }
                if (!useSideDrawer && sleepSheetVisible) {
                    BlinkActionSheet(
                        title = "定时关闭",
                        actions = buildSleepActions(),
                        onDismiss = {
                            sleepSheetVisible = false
                            restoreImmersive()
                        },
                        immersive = true
                    )
                }
                if (!useSideDrawer && introOutroVisible) {
                    BlinkActionSheet(
                        title = introOutroTitle(introOutroMode),
                        actions = buildIntroOutroActions(introOutroMode),
                        onDismiss = {
                            introOutroVisible = false
                            introOutroMode = 0
                            restoreImmersive()
                        },
                        immersive = true
                    )
                }
                if (!useSideDrawer && episodesVisible) {
                    val info = mVodInfo
                    val flag = info?.playFlag
                    val episodes = if (info != null && flag != null) {
                        info.seriesMap?.get(flag) ?: emptyList()
                    } else {
                        emptyList()
                    }
                    EpisodeSheet(
                        episodes = episodes.map { it.name ?: "" },
                        selected = (info?.playIndex ?: 0).coerceIn(0, (episodes.size - 1).coerceAtLeast(0)),
                        onSelect = { index ->
                            if (info != null && index != info.playIndex) {
                                triedLineFlags.clear()
                                info.playIndex = index
                                reusePlayerOnSwitch = true
                                play(false)
                            }
                        },
                        onDismiss = {
                            episodesVisible = false
                            restoreImmersive()
                        }
                    )
                }
                if (librarySheet != 0) {
                    val kind = librarySheet
                    var libraryRefresh by remember(kind) { mutableStateOf(0) }
                    val items = remember(kind, libraryRefresh) { buildLibraryItems(kind) }
                    val deleteHandler: ((LibraryDramaItem) -> Unit)? = if (kind == 1) {
                        { item ->
                            deleteHistoryItem(item)
                            libraryRefresh += 1
                        }
                    } else {
                        null
                    }
                    DramaListSheet(
                        title = if (kind == 1) "短剧历史" else "短剧收藏",
                        items = items,
                        emptyText = if (kind == 1) "还没有观看记录" else "还没有收藏短剧",
                        onSelect = { item -> onLibraryItemSelected(item, kind) },
                        onDismiss = {
                            librarySheet = 0
                            restoreImmersive()
                        },
                        onDelete = deleteHandler
                    )
                }
                if (relatedVisible) {
                    DramaListSheet(
                        title = "相关推荐",
                        items = relatedSheetItems,
                        emptyText = "暂无相关推荐",
                        onSelect = { item -> onLibraryItemSelected(item, 0) },
                        onDismiss = {
                            relatedVisible = false
                            restoreImmersive()
                        }
                    )
                }
                if (useSideDrawer) {
                    // 横屏全屏分栏面板：直接嵌在播放器上层，和直播分屏一致
                    val sideModifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(sideDrawerWidth)
                        .fillMaxHeight()
                    AnimatedVisibility(
                        visible = moreVisible,
                        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                        modifier = sideModifier
                    ) {
                        val version = settingsVersion
                        val categories = remember(version) {
                            buildVodSettingsCategories(
                                onRefresh = { settingsVersion += 1 },
                                onClosePanel = { moreVisible = false }
                            )
                        }
                        TwoPaneSettingsPanel(
                            title = "设置",
                            categories = categories,
                            initialCategory = settingsInitialCategory,
                            onClose = {
                                moreVisible = false
                                settingsInitialCategory = null
                            }
                        )
                    }
                    AnimatedVisibility(
                        visible = introOutroVisible,
                        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                        modifier = sideModifier
                    ) {
                        ActionSidePanel(
                            title = introOutroTitle(introOutroMode),
                            actions = buildIntroOutroActions(introOutroMode),
                            onClose = {
                                introOutroVisible = false
                                introOutroMode = 0
                            }
                        )
                    }
                    val info = mVodInfo
                    val flag = info?.playFlag
                    val episodes = if (info != null && flag != null) {
                        info.seriesMap?.get(flag) ?: emptyList()
                    } else {
                        emptyList()
                    }
                    AnimatedVisibility(
                        visible = episodesVisible && episodes.isNotEmpty(),
                        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                        modifier = sideModifier
                    ) {
                        EpisodeSidePanel(
                            episodes = episodes.map { it.name ?: "" },
                            selected = (info?.playIndex ?: 0).coerceIn(0, (episodes.size - 1).coerceAtLeast(0)),
                            onSelect = { index ->
                                episodesVisible = false
                                if (info != null && index != info.playIndex) {
                                    triedLineFlags.clear()
                                    info.playIndex = index
                                    reusePlayerOnSwitch = true
                                    play(false)
                                }
                            },
                            onClose = { episodesVisible = false }
                        )
                    }
                    AnimatedVisibility(
                        visible = parseSheetVisible,
                        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                        modifier = sideModifier
                    ) {
                        ActionSidePanel(
                            title = "解析站点",
                            actions = buildParseActions(),
                            onClose = { parseSheetVisible = false }
                        )
                    }
                }
                }
                }
            }
            }
        }
    }

    /** 横屏分栏设置面板数据：左侧分类 + 右侧选项（参考直播设置面板） */
    private fun buildVodSettingsCategories(
        onRefresh: () -> Unit,
        onClosePanel: () -> Unit
    ): List<SettingsCategory> {
        val cfg = mVodPlayerCfg ?: JSONObject()
        val categories = ArrayList<SettingsCategory>()

        val parseList = ApiConfig.get().getParseBeanList()
        if (parseList.isNotEmpty() && (parseNameState.isNotEmpty() || parseSelectableState)) {
            categories.add(
                SettingsCategory(
                    title = "解析站点",
                    options = parseList.map { pb ->
                        val name = parseBeanDisplayName(pb)
                        SettingsOption(
                            title = name,
                            selected = name == parseNameState || (parseNameState.isEmpty() && pb.isDefault)
                        ) {
                            selectParseFromPanel(pb)
                            onRefresh()
                        }
                    }
                )
            )
        }

        val lineFlags = getLineFlagsInDisplayOrder()
        if (lineFlags.isNotEmpty()) {
            categories.add(
                SettingsCategory(
                    title = "线路选择",
                    options = lineFlags.mapIndexed { index, flag ->
                        SettingsOption(
                            title = "线路${index + 1} · $flag",
                            selected = flag == mVodInfo?.playFlag
                        ) {
                            switchLineFromPanel(flag)
                            onRefresh()
                        }
                    }
                )
            )
        }

        val currentSpeed = cfg.optDouble("sp", 1.0)
        categories.add(
            SettingsCategory(
                title = "倍速",
                options = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.25f, 2.5f, 3.0f).map { speed ->
                    SettingsOption(
                        title = "${speed}x",
                        selected = Math.abs(currentSpeed - speed) < 0.01
                    ) {
                        setSpeedFromPanel(speed)
                        onRefresh()
                    }
                }
            )
        )

        categories.add(
            SettingsCategory(
                title = "定时关闭",
                options = buildSleepOptions(onRefresh)
            )
        )

        val vodInfo = mVodInfo
        if (vodInfo != null && !TextUtils.isEmpty(vodInfo.id)) {
            val key = vodInfo.sourceKey.ifEmpty { sourceKey.orEmpty() }
            val inWatchLater = WatchLaterStore.contains(key, vodInfo.id)
            categories.add(
                SettingsCategory(
                    title = "待看",
                    options = listOf(
                        SettingsOption(
                            title = if (inWatchLater) "移出待看" else "加入待看",
                            selected = inWatchLater
                        ) {
                            val added = WatchLaterStore.toggle(
                                key, vodInfo.id, vodInfo.name, vodInfo.pic, vodInfo.note
                            )
                            Toast.makeText(
                                mContext,
                                if (added) "已加入待看" else "已移出待看",
                                Toast.LENGTH_SHORT
                            ).show()
                            onRefresh()
                        }
                    )
                )
            )
        }

        val currentScale = cfg.optInt("sc", 0)
        categories.add(
            SettingsCategory(
                title = "画面比例",
                options = (0..5).map { scale ->
                    SettingsOption(
                        title = PlayerHelper.getScaleName(scale),
                        selected = scale == currentScale
                    ) {
                        setScaleFromPanel(scale)
                        onRefresh()
                    }
                }
            )
        )

        val codecs = ApiConfig.get().ijkCodes
        if (!codecs.isNullOrEmpty()) {
            val currentIjk = cfg.optString("ijk", "")
            categories.add(
                SettingsCategory(
                    title = "播放解码",
                    options = codecs.map { code ->
                        val name = code.name ?: ""
                        SettingsOption(
                            title = name,
                            selected = name == currentIjk
                        ) {
                            selectIjkCodec(cfg, name)
                            onRefresh()
                        }
                    }
                )
            )
        }

        val players = PlayerHelper.getExistPlayerTypes()
        if (!players.isNullOrEmpty()) {
            val currentPlayer = cfg.optInt("pl", 2)
            categories.add(
                SettingsCategory(
                    title = "播放器",
                    options = players.map { type ->
                        SettingsOption(
                            title = PlayerHelper.getPlayerName(type),
                            selected = type == currentPlayer
                        ) {
                            selectPlayerType(cfg, type)
                            onRefresh()
                        }
                    }
                )
            )
        }

        val trackInfo = getCurrentTrackInfo()
        val audioTracks = trackInfo?.audio
        if (!audioTracks.isNullOrEmpty()) {
            val selectedAudio = trackInfo.getAudioSelected(false)
            categories.add(
                SettingsCategory(
                    title = "音轨",
                    options = audioTracks.mapIndexed { index, bean ->
                        SettingsOption(
                            title = bean.name ?: "音轨 ${index + 1}",
                            selected = index == selectedAudio
                        ) {
                            switchAudioTrackFromPanel(bean, audioTracks)
                            onRefresh()
                        }
                    }
                )
            )
        }
        val videoTracks = trackInfo?.video
        if (!videoTracks.isNullOrEmpty()) {
            val selectedVideo = trackInfo.getVideoSelected(false)
            categories.add(
                SettingsCategory(
                    title = "视轨",
                    options = videoTracks.mapIndexed { index, bean ->
                        SettingsOption(
                            title = bean.name ?: "视轨 ${index + 1}",
                            selected = index == selectedVideo
                        ) {
                            switchVideoTrackFromPanel(bean, videoTracks)
                            onRefresh()
                        }
                    }
                )
            )
        }

        val subtitleSizeLabel = if (exoInternalSubtitle) {
            "${SubtitleHelper.getExoSubtitleScale()}%"
        } else {
            "${SubtitleHelper.getTextSize(mActivity)}"
        }
        categories.add(
            SettingsCategory(
                title = "字幕",
                options = listOf(
                    SettingsOption("选择 / 搜索字幕…") { selectMySubtitle() },
                    SettingsOption("关闭字幕", destructive = true) {
                        closeSubtitleFromPanel()
                        onRefresh()
                    },
                    SettingsOption("放大字幕（当前 $subtitleSizeLabel）") {
                        adjustSubtitleSize(2)
                        onRefresh()
                    },
                    SettingsOption("缩小字幕（当前 $subtitleSizeLabel）") {
                        adjustSubtitleSize(-2)
                        onRefresh()
                    },
                    SettingsOption("白色字幕") { setSubtitleViewTextStyle(0) },
                    SettingsOption("粉色字幕") { setSubtitleViewTextStyle(1) }
                )
            )
        )

        val danmuOpen = DanmuHelper.isOpen()
        val danmuOptions = ArrayList<SettingsOption>()
        danmuOptions.add(
            SettingsOption("开启弹幕", selected = danmuOpen) {
                setDanmuOpenFromPanel(true)
                onRefresh()
            }
        )
        danmuOptions.add(
            SettingsOption("关闭弹幕", selected = !danmuOpen) {
                setDanmuOpenFromPanel(false)
                onRefresh()
            }
        )
        val currentDanmuSpeed = DanmuHelper.getSpeed()
        for ((speed, label) in listOf(2.4f to "超慢", 1.8f to "慢", 1.5f to "适中", 1.0f to "快")) {
            danmuOptions.add(
                SettingsOption(
                    "弹幕速度：$label",
                    selected = Math.abs(currentDanmuSpeed - speed) < 0.01f
                ) {
                    setDanmuSpeedFromPanel(speed)
                    onRefresh()
                }
            )
        }
        val danmuSize = DanmuHelper.getSizeScale()
        for ((scale, label) in listOf(0.6f to "小", 0.8f to "中", 1.1f to "大")) {
            val selected = when (label) {
                "小" -> danmuSize < 0.7f
                "大" -> danmuSize >= 0.95f
                else -> danmuSize >= 0.7f && danmuSize < 0.95f
            }
            danmuOptions.add(
                SettingsOption("弹幕字号：$label", selected = selected) {
                    setDanmuSizeScaleFromPanel(scale)
                    onRefresh()
                }
            )
        }
        val danmuAlpha = DanmuHelper.getAlpha()
        for ((alpha, label) in listOf(0.5f to "低", 0.8f to "中", 1.0f to "高")) {
            val selected = when (label) {
                "低" -> danmuAlpha <= 0.6f
                "高" -> danmuAlpha >= 0.95f
                else -> danmuAlpha > 0.6f && danmuAlpha < 0.95f
            }
            danmuOptions.add(
                SettingsOption("弹幕不透明度：$label", selected = selected) {
                    setDanmuAlphaFromPanel(alpha)
                    onRefresh()
                }
            )
        }
        val danmuLine = DanmuHelper.getMaxLine()
        for (line in listOf(2, 3, 5)) {
            danmuOptions.add(
                SettingsOption("弹幕行数：${line}行", selected = danmuLine == line) {
                    setDanmuMaxLineFromPanel(line)
                    onRefresh()
                }
            )
        }
        val randomColor = DanmuHelper.useRandomColor()
        danmuOptions.add(
            SettingsOption("弹幕颜色：默认", selected = !randomColor) {
                setDanmuRandomColorFromPanel(false)
                onRefresh()
            }
        )
        danmuOptions.add(
            SettingsOption("弹幕颜色：随机", selected = randomColor) {
                setDanmuRandomColorFromPanel(true)
                onRefresh()
            }
        )
        danmuOptions.add(SettingsOption("搜索弹幕…") { openSearchDanmuDialogFromPanel() })
        categories.add(SettingsCategory("弹幕设置", danmuOptions))

        categories.add(
            SettingsCategory(
                title = "屏幕显示",
                options = listOf(
                    SettingsOption("开启屏显（时间 / 网速 / 分辨率）", selected = screenDisplayOn) {
                        setScreenDisplayFromPanel(true)
                        onRefresh()
                    },
                    SettingsOption("关闭屏显", selected = !screenDisplayOn) {
                        setScreenDisplayFromPanel(false)
                        onRefresh()
                    }
                )
            )
        )

        val prefOptions = ArrayList<SettingsOption>()
        prefOptions.add(SettingsOption("上一集") { playPrevious() })
        prefOptions.add(SettingsOption("下一集") { playNext(false) })
        prefOptions.add(SettingsOption("重试") { performControlClick(R.id.play_retry) })
        prefOptions.add(
            SettingsOption("相关推荐") {
                onClosePanel()
                loadRelatedDramas()
            }
        )
        prefOptions.add(
            SettingsOption(if (isRotationLocked()) "解除旋转锁定" else "锁定旋转") {
                toggleRotationLock()
                onRefresh()
            }
        )
        prefOptions.add(SettingsOption("切换横竖屏") { toggleOrientationFromPanel() })
        if (onEnterPip != null && PipController.isSupported(mActivity)) {
            prefOptions.add(
                SettingsOption("画中画（小窗播放）") {
                    onClosePanel()
                    onEnterPip?.invoke()
                }
            )
        }
        prefOptions.add(
            SettingsOption("投屏") {
                onClosePanel()
                performControlClick(R.id.play_cast)
            }
        )
        prefOptions.add(
            SettingsOption("刷新") {
                performControlClick(R.id.play_refresh)
                onClosePanel()
            }
        )
        categories.add(SettingsCategory("偏好设置", prefOptions))
        return categories
    }

    private fun setScreenDisplayFromPanel(enabled: Boolean) {
        screenDisplayOn = enabled
        Hawk.put(HawkConfig.SCREEN_DISPLAY, if (enabled) View.VISIBLE else View.GONE)
    }

    private fun updatePlayerCfgFromPanel(cfg: JSONObject) {
        try {
            mVodInfo?.playerCfg = cfg.toString()
            mController?.setPlayerConfig(cfg)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_REFRESH, cfg))
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun setScaleFromPanel(value: Int) {
        val cfg = mVodPlayerCfg ?: return
        try {
            cfg.put("sc", value)
            updatePlayerCfgFromPanel(cfg)
            mVideoView?.setScreenScaleType(value)
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun setSpeedFromPanel(value: Float) {
        val cfg = mVodPlayerCfg ?: return
        try {
            cfg.put("sp", value.toDouble())
            updatePlayerCfgFromPanel(cfg)
            mVideoView?.setSpeed(value)
            Hawk.put(HawkConfig.PLAY_SPEED, value)
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun getCurrentTrackInfo(): TrackInfo? {
        val mediaPlayer = mVideoView?.getMediaPlayer() ?: return null
        return when (mediaPlayer) {
            is IjkMediaPlayer -> (mediaPlayer as IjkMediaPlayer).getTrackInfo()
            is ExoPlayer -> (mediaPlayer as ExoPlayer).getTrackInfo()
            else -> null
        }
    }

    private fun switchAudioTrackFromPanel(value: TrackInfoBean, tracks: List<TrackInfoBean>) {
        val mediaPlayer = mVideoView?.getMediaPlayer() ?: return
        try {
            for (audio in tracks) {
                audio.selected = isSameTrack(audio, value)
            }
            mediaPlayer.pause()
            val progress = mediaPlayer.getCurrentPosition()
            if (mediaPlayer is IjkMediaPlayer) {
                (mediaPlayer as IjkMediaPlayer).setTrack(value.trackId, progressKey)
            }
            if (mediaPlayer is ExoPlayer) {
                (mediaPlayer as ExoPlayer).setTrack(value, progressKey)
            }
            Handler(Looper.getMainLooper()).postDelayed(object : Runnable {
                override fun run() {
                    if (mediaPlayer is IjkMediaPlayer) {
                        (mediaPlayer as IjkMediaPlayer).seekTo(progress)
                    }
                    mediaPlayer.start()
                }
            }, 200L)
        } catch (e: Exception) {
            LOG.e("切换音轨出错")
        }
    }

    private fun switchVideoTrackFromPanel(value: TrackInfoBean, tracks: List<TrackInfoBean>) {
        val mediaPlayer = mVideoView?.getMediaPlayer() ?: return
        try {
            for (track in tracks) {
                track.selected = isSameTrack(track, value)
            }
            mediaPlayer.pause()
            val progress = mediaPlayer.getCurrentPosition()
            if (mediaPlayer is IjkMediaPlayer) {
                (mediaPlayer as IjkMediaPlayer).setTrack(value.trackId)
            } else if (mediaPlayer is ExoPlayer) {
                (mediaPlayer as ExoPlayer).setTrack(value, "")
            }
            Handler(Looper.getMainLooper()).postDelayed(object : Runnable {
                override fun run() {
                    mediaPlayer.seekTo(progress)
                    mediaPlayer.start()
                }
            }, 200L)
        } catch (e: Exception) {
            LOG.e("echo-switch-video-track-error:" + e.message)
        }
    }

    private fun setDanmuSizeScaleFromPanel(scale: Float) {
        try {
            DanmuHelper.setSizeScale(scale)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SET_DANMU_SETTINGS, false))
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun setDanmuAlphaFromPanel(alpha: Float) {
        try {
            DanmuHelper.setAlpha(alpha)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SET_DANMU_SETTINGS, false))
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun setDanmuMaxLineFromPanel(line: Int) {
        try {
            DanmuHelper.setMaxLine(line)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SET_DANMU_SETTINGS, false))
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun setDanmuRandomColorFromPanel(random: Boolean) {
        try {
            DanmuHelper.setRandomColor(random)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SET_DANMU_SETTINGS, false))
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun replayWithPanelCfg(cfg: JSONObject, lockPlayer: Boolean = false) {
        try {
            updatePlayerCfgFromPanel(cfg)
            autoRetryCount = 0
            hasAutoSwitchedPlayer = false
            triedLineFlags.clear()
            if (lockPlayer) allowSwitchPlayer = false
            reloadDanmuForPlayback()
            if (webPlayUrl != null && webPlayUrl!!.isNotEmpty()) {
                stopParse()
                initParseLoadFound()
                mVideoView?.release()
                goPlayUrl(webPlayUrl!!, webHeaderMap)
            } else {
                play(false)
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun selectPlayerType(cfg: JSONObject, type: Int) {
        try {
            if (cfg.optInt("pl", -1) == type) return
            cfg.put("pl", type)
            replayWithPanelCfg(cfg, lockPlayer = true)
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun selectIjkCodec(cfg: JSONObject, name: String) {
        try {
            if (cfg.optString("ijk", "") == name) return
            cfg.put("ijk", name)
            if (cfg.optInt("pl", 2) == 1) {
                replayWithPanelCfg(cfg, lockPlayer = false)
            } else {
                updatePlayerCfgFromPanel(cfg)
                Toast.makeText(mContext, "已保存，切换到 IJK 播放器后生效", Toast.LENGTH_SHORT).show()
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun switchLineFromPanel(flag: String) {
        val info = mVodInfo ?: return
        if (flag == info.playFlag) return
        val targetList = info.seriesMap?.get(flag) ?: return
        if (targetList.isEmpty()) return
        val currentIndex = Math.max(info.playIndex, 0)
        val currentSeries = getCurrentSeries(info.playFlag, currentIndex)
        val nextIndex = findSameEpisodeIndex(currentSeries, targetList, currentIndex)
        val preProgressKey = progressKey
        val savedProgress = if (TextUtils.isEmpty(preProgressKey)) {
            0L
        } else {
            getSavedProgress(preProgressKey!!)
        }
        val preProgress = Math.max(savedProgress, mVideoView?.getCurrentPosition() ?: 0L)
        info.playFlag = flag
        info.playIndex = nextIndex
        autoRetryCount = 0
        allowSwitchPlayer = true
        hasAutoSwitchedPlayer = false
        inheritProgressKey = preProgressKey
        inheritProgress = preProgress
        reusePlayerOnSwitch = true
        triedLineFlags.clear()
        play(false)
    }

    private fun closeSubtitleFromPanel() {
        val controller = mController ?: return
        try {
            controller.mSubtitleView.visibility = View.GONE
            controller.mSubtitleView.destroy()
            controller.mSubtitleView.clearSubtitleCache()
            controller.mLyricView.visibility = View.GONE
            controller.mLyricView.destroy()
            controller.mLyricView.clearSubtitleCache()
            controller.mExoSubtitleView?.visibility = View.GONE
            exoInternalSubtitle = false
            Toast.makeText(mContext, "字幕已关闭", Toast.LENGTH_SHORT).show()
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun adjustSubtitleSize(delta: Int) {
        try {
            if (exoInternalSubtitle) {
                val scale = (SubtitleHelper.getExoSubtitleScale() + delta * 5).coerceIn(50, 200)
                SubtitleHelper.setExoSubtitleScale(scale)
                applyExoSubtitleSettings()
            } else {
                val size = (SubtitleHelper.getTextSize(mActivity) + delta).coerceIn(12, 60)
                SubtitleHelper.setTextSize(size)
                mController?.mSubtitleView?.setTextSize(size.toFloat())
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun setDanmuOpenFromPanel(open: Boolean) {
        try {
            DanmuHelper.setOpen(open)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SET_DANMU_SETTINGS, true))
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun setDanmuSpeedFromPanel(speed: Float) {
        try {
            DanmuHelper.setSpeed(speed)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SET_DANMU_SETTINGS, false))
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun openSearchDanmuDialogFromPanel() {
        try {
            val searchDanmuDialog = SearchDanmuDialog(requireContext())
            searchDanmuDialog.setDanmuLoader(object : SearchDanmuDialog.DanmuLoader {
                override fun loadDanmu(danmu: String) {
                    if (!isAdded) return
                    checkDanmu(danmu)
                }
            })
            val series = mVodInfo?.let { getCurrentSeries(it.playFlag, it.playIndex) }
            searchDanmuDialog.setEpisode(if (series == null) "" else series.name)
            searchDanmuDialog.setSearchWord(if (mVodInfo == null) "" else mVodInfo!!.name)
            searchDanmuDialog.show()
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    /** 睡眠定时是否已开启 */
    private fun isSleepTimerActive(): Boolean = sleepOnComplete || sleepRemainingMs > 0L

    /** 睡眠定时菜单标题（带剩余时间） */
    private fun sleepTimerMenuLabel(): String {
        if (!isSleepTimerActive()) return "定时关闭"
        if (sleepOnComplete) return "定时关闭 · 播完本集"
        if (sleepRemainingMs > 0L) {
            return "定时关闭 · 剩余 ${PlayProgressStore.formatTime(sleepRemainingMs)}"
        }
        return "定时关闭"
    }

    private fun startSleepTimer(minutes: Int) {
        if (!::mHandler.isInitialized || minutes <= 0) return
        cancelSleepTimer()
        sleepTimerMinutes = minutes
        val total = minutes * 60_000L
        sleepRemainingMs = total
        sleepEndAt = System.currentTimeMillis() + total
        val runnable = object : Runnable {
            override fun run() {
                if (sleepOnComplete || sleepRunnable !== this) return
                val left = sleepEndAt - System.currentTimeMillis()
                sleepRemainingMs = left.coerceAtLeast(0L)
                if (left <= 0L) {
                    triggerSleepTimer()
                } else {
                    mHandler.postDelayed(this, 1000L)
                }
            }
        }
        sleepRunnable = runnable
        mHandler.postDelayed(runnable, 1000L)
        Toast.makeText(mContext, "将在 $minutes 分钟后自动关闭播放", Toast.LENGTH_SHORT).show()
    }

    private fun startSleepOnComplete() {
        cancelSleepTimer()
        sleepOnComplete = true
        Toast.makeText(mContext, "本集播完后将自动暂停并退出播放", Toast.LENGTH_SHORT).show()
    }

    private fun cancelSleepTimer() {
        sleepRunnable?.let {
            if (::mHandler.isInitialized) mHandler.removeCallbacks(it)
        }
        sleepRunnable = null
        sleepRemainingMs = 0L
        sleepEndAt = 0L
        sleepTimerMinutes = 0
        sleepOnComplete = false
    }

    /** 睡眠定时到点（或播完本集）：暂停播放并退出到详情/列表 */
    private fun triggerSleepTimer() {
        cancelSleepTimer()
        sleepSheetVisible = false
        try {
            mVideoView?.pause()
        } catch (ignored: Throwable) {
        }
        try {
            MusicPlaybackService.stop(context, this)
        } catch (ignored: Throwable) {
        }
        if (!isAdded) return
        Toast.makeText(mContext, "定时关闭已生效，停止播放", Toast.LENGTH_SHORT).show()
        val act = activity
        if (act is DetailActivity) {
            if (act.isFullWindows()) {
                act.toggleFullPreview()
            } else {
                act.finish()
            }
            return
        }
        val custom = onPlayerBack
        if (custom != null) {
            custom()
        } else {
            act?.onBackPressed()
        }
    }

    private fun buildSleepActions(): List<SheetAction> {
        val actions = ArrayList<SheetAction>()
        if (sleepOnComplete) {
            actions.add(SheetAction(label = "关闭「播完本集」定时", destructive = true) {
                cancelSleepTimer()
                Toast.makeText(mContext, "已关闭定时关闭", Toast.LENGTH_SHORT).show()
            })
        } else if (sleepRemainingMs > 0L) {
            actions.add(
                SheetAction(
                    label = "关闭定时（剩余 ${PlayProgressStore.formatTime(sleepRemainingMs)}）",
                    destructive = true
                ) {
                    cancelSleepTimer()
                    Toast.makeText(mContext, "已关闭定时关闭", Toast.LENGTH_SHORT).show()
                }
            )
        }
        listOf(15, 30, 45, 60, 90, 120).forEach { minutes ->
            actions.add(SheetAction("${minutes} 分钟后关闭") { startSleepTimer(minutes) })
        }
        actions.add(SheetAction("播完本集后关闭") { startSleepOnComplete() })
        return actions
    }

    /** 设置面板里的睡眠定时选项 */
    private fun buildSleepOptions(onRefresh: () -> Unit): List<SettingsOption> {
        val options = ArrayList<SettingsOption>()
        if (sleepOnComplete) {
            options.add(SettingsOption(title = "关闭「播完本集」定时", destructive = true) {
                cancelSleepTimer()
                onRefresh()
            })
        } else if (sleepRemainingMs > 0L) {
            options.add(
                SettingsOption(
                    title = "关闭定时（剩余 ${PlayProgressStore.formatTime(sleepRemainingMs)}）",
                    destructive = true
                ) {
                    cancelSleepTimer()
                    onRefresh()
                }
            )
        }
        listOf(15, 30, 45, 60, 90, 120).forEach { minutes ->
            options.add(
                SettingsOption(
                    title = "${minutes} 分钟后关闭",
                    selected = sleepRemainingMs > 0L && sleepTimerMinutes == minutes
                ) {
                    startSleepTimer(minutes)
                    onRefresh()
                }
            )
        }
        options.add(
            SettingsOption(title = "播完本集后关闭", selected = sleepOnComplete) {
                startSleepOnComplete()
                onRefresh()
            }
        )
        return options
    }

    /** 当前播放站点名称，供播放器 OSD 展示 */
    private fun currentPlayerSiteName(): String {
        val bean = sourceBean
            ?: sourceKey?.let { ApiConfig.get().getSource(it) }
            ?: mVodInfo?.sourceKey?.takeIf { it.isNotEmpty() }?.let { ApiConfig.get().getSource(it) }
        return bean?.name?.trim().orEmpty().ifEmpty { sourceKey.orEmpty() }
    }

    /** 解析节点显示名：优先配置里的 name，其次按类型给出兜底名称 */
    private fun parseBeanDisplayName(pb: ParseBean): String {
        if (pb.name.isNotBlank()) return pb.name
        return when (pb.type) {
            1 -> "JSON解析"
            2 -> "网页嗅探"
            3 -> "聚合解析"
            4 -> "超级解析"
            else -> "网页解析"
        }
    }

    private fun buildParseActions(): List<SheetAction> {
        val actions = ArrayList<SheetAction>()
        val list = ApiConfig.get().getParseBeanList()
        if (list.isEmpty()) {
            actions.add(SheetAction("暂无可用解析站点") {})
            return actions
        }
        for (pb in list) {
            val name = parseBeanDisplayName(pb)
            val selected = name == parseNameState || (parseNameState.isEmpty() && pb.isDefault)
            actions.add(SheetAction((if (selected) "✓ " else "") + name) {
                selectParseFromPanel(pb)
            })
        }
        return actions
    }

    /** 切换解析站点：记忆为默认解析并立即用该节点重新解析当前播放地址 */
    private fun selectParseFromPanel(pb: ParseBean) {
        autoRetryCount = 0
        hasAutoSwitchedPlayer = false
        triedLineFlags.clear()
        parseNameState = parseBeanDisplayName(pb)
        parseSelectableState = ApiConfig.get().getParseBeanList().isNotEmpty()
        parseSheetVisible = false
        try {
            val old = ApiConfig.get().getDefaultParse()
            if (old != null && old !== pb) old.isDefault = false
            ApiConfig.get().setDefaultParse(pb)
        } catch (_: Throwable) {
        }
        doParse(pb)
    }

    private fun clearParseState() {
        parseNameState = ""
        parseSelectableState = false
        parseSheetVisible = false
    }

    /** 播放器「更多」菜单项 */
    private fun buildMoreActions(): List<SheetAction> {
        val actions = ArrayList<SheetAction>()
        val info = mVodInfo
        if (info != null && !TextUtils.isEmpty(info.id)) {
            val key = info.sourceKey.ifEmpty { sourceKey.orEmpty() }
            val inWatchLater = WatchLaterStore.contains(key, info.id)
            actions.add(SheetAction(if (inWatchLater) "移出待看" else "加入待看") {
                val added = WatchLaterStore.toggle(key, info.id, info.name, info.pic, info.note)
                Toast.makeText(
                    mContext,
                    if (added) "已加入待看" else "已移出待看",
                    Toast.LENGTH_SHORT
                ).show()
            })
        }
        if (parseNameState.isNotEmpty() && ApiConfig.get().getParseBeanList().isNotEmpty()) {
            actions.add(SheetAction("解析站点：${parseNameState}") { parseSheetVisible = true })
        }
        actions.add(SheetAction(sleepTimerMenuLabel()) { sleepSheetVisible = true })
        actions.add(SheetAction("下一集") { playNext(false) })
        actions.add(SheetAction("相关推荐") { loadRelatedDramas() })
        actions.add(
            SheetAction(
                if (isRotationLocked()) {
                    "解除旋转锁定"
                } else {
                    "锁定旋转"
                }
            ) { toggleRotationLock() }
        )
        actions.add(SheetAction("播放器") { performControlClick(R.id.play_player) })
        actions.add(SheetAction("画面比例") { performControlClick(R.id.play_scale) })
        actions.add(SheetAction("字幕") { performControlClick(R.id.zimu_select) })
        actions.add(SheetAction("弹幕设置") { performControlClick(R.id.danmu_setting) })
        actions.add(SheetAction("硬解码") { performControlClick(R.id.play_ijk) })
        if (onEnterPip != null && PipController.isSupported(mActivity)) {
            actions.add(SheetAction("画中画") { onEnterPip?.invoke() })
        }
        actions.add(SheetAction("投屏") { performControlClick(R.id.play_cast) })
        actions.add(SheetAction("刷新") { performControlClick(R.id.play_refresh) })
        return actions
    }

    private fun introOutroTitle(mode: Int): String = when (mode) {
        1 -> "片头"
        2 -> "片尾"
        else -> "片头片尾"
    }

    /** 播放器「片头 / 片尾」菜单项，mode 0 全部 / 1 仅片头 / 2 仅片尾 */
    private fun buildIntroOutroActions(mode: Int = 0): List<SheetAction> {
        val cfg = mVodPlayerCfg
        val st = cfg?.optInt("st", 0) ?: 0
        val et = cfg?.optInt("et", 0) ?: 0
        val pos = (mVideoView?.getCurrentPosition() ?: 0L).coerceAtLeast(0L)
        val dur = (mVideoView?.getDuration() ?: 0L).coerceAtLeast(0L)
        val remaining = if (dur > 0L) (dur - pos).coerceAtLeast(0L) else 0L
        val actions = ArrayList<SheetAction>()
        if (mode != 2) {
            actions.add(
                SheetAction("设为片头 · 当前 ${PlayProgressStore.formatTime(pos)}") {
                    setIntroAtCurrentPosition()
                }
            )
            if (st > 0) {
                actions.add(
                    SheetAction("清除片头（${PlayProgressStore.formatTime(st * 1000L)}）") {
                        clearIntroOutro(st = true, et = false)
                    }
                )
            }
        }
        if (mode != 1) {
            actions.add(
                SheetAction("设为片尾 · 剩余 ${PlayProgressStore.formatTime(remaining)}") {
                    setOutroAtCurrentPosition()
                }
            )
            if (et > 0) {
                actions.add(
                    SheetAction("清除片尾（跳过最后 ${PlayProgressStore.formatTime(et * 1000L)}）") {
                        clearIntroOutro(st = false, et = true)
                    }
                )
            }
        }
        if (mode == 0 && (st > 0 || et > 0)) {
            actions.add(
                SheetAction("重置片头片尾", destructive = true) {
                    clearIntroOutro(st = true, et = true)
                }
            )
        }
        return actions
    }

    /** 播放器内历史/收藏抽屉数据（打开抽屉时读取一次本地存储） */
    private fun buildLibraryItems(kind: Int): List<LibraryDramaItem> {
        val currentId = currentDramaSeriesId()
        return if (kind == 1) {
            DramaHistoryStore.recent(20).map { entry ->
                LibraryDramaItem(
                    seriesId = entry.seriesId,
                    title = entry.title,
                    cover = entry.cover,
                    episodeLabel = entry.episodeLabel(),
                    episodeCount = entry.episodeCount,
                    progressPercent = if (entry.durationMs > 0L) entry.progressPercent() else -1,
                    subtitle = "看到${entry.episodeLabel()}",
                    isCurrent = entry.seriesId == currentId
                )
            }
        } else {
            DramaCollectStore.all().map { entry ->
                val history = DramaHistoryStore.entry(entry.seriesId)
                val count = history?.episodeCount?.takeIf { it > 0 }
                    ?: Regex("\\d+").find(entry.note)?.value?.toIntOrNull()?.takeIf { it > 0 }
                    ?: 0
                LibraryDramaItem(
                    seriesId = entry.seriesId,
                    title = entry.title,
                    cover = entry.cover,
                    episodeLabel = history?.episodeLabel().orEmpty(),
                    episodeCount = count,
                    progressPercent = if (history != null && history.durationMs > 0L) {
                        history.progressPercent()
                    } else {
                        -1
                    },
                    subtitle = history?.let { "看到${it.episodeLabel()}" }
                        ?: entry.note.ifBlank { "已收藏" },
                    isCurrent = entry.seriesId == currentId
                )
            }
        }
    }

    /** 长按删除历史记录；删除当前正在播放的短剧时，本次播放期间不再自动写回该记录 */
    private fun deleteHistoryItem(item: LibraryDramaItem) {
        DramaHistoryStore.remove(item.seriesId)
        if (item.seriesId == currentDramaSeriesId()) {
            deletedHistorySeriesId = item.seriesId
        }
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
        if (isAdded) {
            Toast.makeText(mContext, "已删除观看记录", Toast.LENGTH_SHORT).show()
        }
    }

    /** 点击抽屉中的短剧：当前剧直接跳到对应集，其他剧拉取剧集后在同一播放器内切换 */
    private fun onLibraryItemSelected(item: LibraryDramaItem, kind: Int) {
        val currentId = currentDramaSeriesId()
        if (item.seriesId == currentId) {
            val info = mVodInfo ?: return
            val episodes = info.seriesMap?.get(info.playFlag) ?: return
            val target = if (kind == 1) {
                DramaHistoryStore.entry(item.seriesId)?.episodeIndex ?: info.playIndex
            } else {
                info.playIndex
            }
            val safeIndex = target.coerceIn(0, (episodes.size - 1).coerceAtLeast(0))
            if (safeIndex != info.playIndex) {
                triedLineFlags.clear()
                info.playIndex = safeIndex
                reusePlayerOnSwitch = true
                play(false)
            }
            return
        }
        openDramaFromLibrary(item.seriesId, item.title, item.cover)
    }

    /** 打开「相关推荐」抽屉：按当前短剧拉取相似作品，可在播放器内直接切换 */
    private fun loadRelatedDramas() {
        val seriesId = currentDramaSeriesId()
        if (seriesId.isEmpty()) {
            setTip("普通影片暂不支持相关推荐", false, true)
            return
        }
        if (relatedLoading) return
        val appContext = context?.applicationContext ?: return
        relatedLoading = true
        setTip("正在加载相关推荐…", true, false)
        lifecycleScope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    HongguoSource.relatedDramas(appContext, seriesId)
                }
                if (!isAdded) return@launch
                relatedLoading = false
                hideTip()
                if (list.isEmpty()) {
                    setTip("暂无相关推荐", false, true)
                    return@launch
                }
                relatedSheetItems = list.map { drama ->
                    LibraryDramaItem(
                        seriesId = drama.id,
                        title = drama.title,
                        cover = drama.cover,
                        episodeLabel = "",
                        episodeCount = drama.episodeCount,
                        progressPercent = -1,
                        subtitle = if (drama.episodeCount > 0) "共${drama.episodeCount}集" else "短剧",
                        isCurrent = drama.id == seriesId
                    )
                }
                relatedVisible = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (!isAdded) return@launch
                relatedLoading = false
                setTip("暂无相关推荐", false, true)
            }
        }
    }

    private fun openDramaFromLibrary(seriesId: String, title: String, cover: String) {
        val appContext = context?.applicationContext ?: return
        setTip("正在获取《$title》的剧集", true, false)
        lifecycleScope.launch {
            try {
                val episodes = withContext(Dispatchers.IO) {
                    HongguoSource.listEpisodes(appContext, seriesId)
                }
                if (!isAdded) return@launch
                val seriesList = ArrayList<VodInfo.VodSeries>()
                episodes.forEachIndexed { i, ep ->
                    val name = ep.name.ifBlank { "第${i + 1}集" }
                    seriesList.add(VodInfo.VodSeries(name, ep.url))
                }
                if (seriesList.isEmpty()) {
                    setTip("没有可播放的剧集", false, true)
                    return@launch
                }
                val flag = "APK解析"
                val info = VodInfo()
                info.id = "hongguo_$seriesId"
                info.name = title
                info.pic = cover
                info.sourceKey = "hongguo"
                info.playFlag = flag
                info.seriesFlags = ArrayList<VodInfo.VodSeriesFlag>().apply {
                    add(VodInfo.VodSeriesFlag(flag).apply { selected = true })
                }
                info.seriesMap = LinkedHashMap<String, MutableList<VodInfo.VodSeries>>().apply {
                    put(flag, seriesList)
                }
                val savedIndex = DramaHistoryStore.entry(seriesId)?.episodeIndex ?: 0
                info.playIndex = savedIndex.coerceIn(0, seriesList.size - 1)
                info.playNote = seriesList[info.playIndex].name ?: ""
                App.getInstance().setVodInfo(info)
                reusePlayerOnSwitch = true
                applySetData(Bundle().apply { putString("sourceKey", "hongguo") }, info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (!isAdded) return@launch
                setTip(e.message?.takeIf { it.isNotBlank() } ?: "切换短剧失败，请重试", false, true)
            }
        }
    }

    private fun showCastDialog() {
        if (TextUtils.isEmpty(webPlayUrl)) {
            Toast.makeText(mContext, "暂无可投屏播放地址", Toast.LENGTH_SHORT).show()
            return
        }
        val headers = if (webHeaderMap == null) null else HashMap(webHeaderMap!!)
        val video = CastVideo(getCastUrl(webPlayUrl!!), getCastTitle(), headers, getCastPosition())
        val dialog = CastDeviceDialog(requireActivity(), video)
        dialog.setOnCastListener(object : CastDeviceDialog.OnCastListener {
            override fun onCastSuccess() {
                mVideoView?.pause()
            }

            override fun onCastFailed() {
            }
        })
        val immersiveLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            (activity as? BaseActivity)?.isImmersiveMode() == true
        if (immersiveLandscape) {
            castDrawerVisible = true
        }
        dialog.setOnDismissListener { castDrawerVisible = false }
        dialog.show()
    }

    private fun getCastTitle(): String {
        val info = mVodInfo ?: return "BlinkBox"
        return try {
            val series = info.seriesMap!!.get(info.playFlag)!!.get(info.playIndex)
            info.name.orEmpty() + " " + series.name.orEmpty()
        } catch (e: Exception) {
            if (TextUtils.isEmpty(info.name)) "BlinkBox" else info.name.orEmpty()
        }
    }

    /** Compose 控制层用：当前播放标题（剧名 + 集名） */
    /** 当前集名称，如「第1集」；短剧顶栏与选集条展示用 */
    private fun currentEpisodeName(): String {
        val info = mVodInfo ?: return ""
        return try {
            info.seriesMap?.get(info.playFlag)?.getOrNull(info.playIndex)?.name.orEmpty()
        } catch (ignored: Throwable) {
            ""
        }
    }

    /** 选集/菜单弹层关闭后恢复沉浸状态：全屏播放始终隐藏系统栏，普通页面恢复显示系统栏 */
    private fun restoreImmersive() {
        try {
            if (!isAdded) return
            val activity = requireActivity()
            val base = activity as? com.github.tvbox.osc.base.BaseActivity
            if (base != null) {
                base.setKeepSystemBarsVisible(false)
            } else {
                PlayerOrientation.hideSystemBars(activity)
            }
        } catch (ignored: Throwable) {
        }
    }

    fun currentPlayTitle(): String {
        val info = mVodInfo ?: return ""
        val series = try {
            info.seriesMap?.get(info.playFlag)?.getOrNull(info.playIndex)
        } catch (ignored: Throwable) {
            null
        }
        val name = info.name.orEmpty()
        val note = series?.name.orEmpty()
        return when {
            name.isEmpty() -> note
            note.isEmpty() -> name
            else -> "$name · $note"
        }
    }

    /** Compose 控制层用：当前倍速文案 */
    fun currentSpeedLabel(): String {
        val speed = try {
            mVodPlayerCfg?.optDouble("sp", 1.0) ?: 1.0
        } catch (ignored: Throwable) {
            1.0
        }
        return if (Math.abs(speed - 1.0) < 0.01) "倍速" else "${speed}x"
    }

    /** Compose 控制层用：复用原生控制项的点击逻辑（倍速/选集/字幕/弹幕等） */
    fun performControlClick(idRes: Int) {
        mController?.findViewById<View>(idRes)?.performClick()
    }

    private fun getCastPosition(): Long {
        return try {
            if (mVideoView == null) 0L else mVideoView!!.getCurrentPosition()
        } catch (e: Exception) {
            0L
        }
    }

    private fun getCastUrl(url: String): String {
        if (TextUtils.isEmpty(url)) return url
        if (isM3u8ProxyUrl(url) && !TextUtils.isEmpty(m3u8SourceUrl)) return m3u8SourceUrl!!
        val local = ControlManager.get().getAddress(true)
        val server = ControlManager.get().getAddress(false)
        if (!TextUtils.isEmpty(local) && !TextUtils.isEmpty(server) && url.startsWith(local)) {
            return server + url.substring(local.length)
        }
        return url
    }

    private fun isM3u8ProxyUrl(url: String): Boolean {
        return !TextUtils.isEmpty(m3u8ProxyUrl) && url == m3u8ProxyUrl
    }

    private fun clearM3u8ProxyUrl() {
        m3u8ProxyUrl = null
        m3u8SourceUrl = null
    }

    //设置字幕
    fun setSubtitle(path: String?) {
        if (path != null && path.length > 0) {
            hideExoInternalSubtitle()
            // 设置字幕
            mController!!.mSubtitleView.visibility = View.GONE
            mController!!.mSubtitleView.setSubtitlePath(path)
            mController!!.mSubtitleView.visibility = View.VISIBLE
        }
    }

    fun selectMySubtitle() {
        val subtitleDialog = SubtitleDialog(requireContext())
        val mediaPlayer = mVideoView!!.getMediaPlayer()
        val hasInternal = mController!!.mSubtitleView.hasInternal || hasExoInternalSubtitle(mediaPlayer)
        if (hasInternal) {
            subtitleDialog.selectInternal.visibility = View.VISIBLE
        } else {
            subtitleDialog.selectInternal.visibility = View.GONE
        }
        subtitleDialog.setExoInternalSubtitle(mediaPlayer is ExoPlayer && exoInternalSubtitle)
        subtitleDialog.setSubtitleViewListener(object : SubtitleDialog.SubtitleViewListener {
            override fun setTextSize(size: Int) {
                mController!!.mSubtitleView.setTextSize(size.toFloat())
            }

            override fun setSubtitleDelay(milliseconds: Int) {
                if (mediaPlayer is ExoPlayer && exoInternalSubtitle) {
                    (mediaPlayer as ExoPlayer).setInternalSubtitleDelay(SubtitleHelper.getTimeDelay())
                } else {
                    mController!!.mSubtitleView.setSubtitleDelay(milliseconds)
                }
            }

            override fun selectInternalSubtitle() {
                selectMyInternalSubtitle()
            }

            override fun setTextStyle(style: Int) {
                setSubtitleViewTextStyle(style)
            }

            override fun setSubtitleScale(scale: Int) {
                if (mediaPlayer is ExoPlayer && exoInternalSubtitle) {
                    applyExoSubtitleSettings()
                }
            }

            override fun moveSubtitle(offset: Float) {
                if (mediaPlayer is ExoPlayer && exoInternalSubtitle) {
                    applyExoSubtitleSettings()
                }
            }
        })
        subtitleDialog.setSearchSubtitleListener(object : SubtitleDialog.SearchSubtitleListener {
            override fun openSearchSubtitleDialog() {
                val searchSubtitleDialog = SearchSubtitleDialog(requireContext())
                searchSubtitleDialog.setSubtitleLoader(object : SearchSubtitleDialog.SubtitleLoader {
                    override fun loadSubtitle(subtitle: Subtitle) {
                        if (!isAdded) return
                        requireActivity().runOnUiThread(object : Runnable {
                            override fun run() {
                                val zimuUrl = subtitle.url
                                LOG.i("echo-Remote Subtitle Url: $zimuUrl")
                                setSubtitle(zimuUrl)//设置字幕
                                searchSubtitleDialog.dismiss()
                            }
                        })
                    }
                })
                if (mVodInfo!!.playFlag.contains("Ali") || mVodInfo!!.playFlag.contains("parse")) {
                    searchSubtitleDialog.setSearchWord(mVodInfo!!.playNote)
                } else {
                    searchSubtitleDialog.setSearchWord(mVodInfo!!.name)
                }
                searchSubtitleDialog.show()
            }
        })
        subtitleDialog.setLocalFileChooserListener(object : SubtitleDialog.LocalFileChooserListener {
            override fun openLocalFileChooserDialog() {
                ChooserDialog(requireActivity())
                    .withFilter(false, false, "srt", "ass", "scc", "stl", "ttml")
                    .withStartFile("/storage/emulated/0/Download")
                    .withChosenListener(object : ChooserDialog.Result {
                        override fun onChoosePath(path: String, pathFile: File) {
                            LOG.i("echo-Local Subtitle Path: $path")
                            setSubtitle(path)//设置字幕
                        }
                    })
                    .build()
                    .show()
            }
        })
        subtitleDialog.show()
    }

    @SuppressLint("UseCompatLoadingForColorStateLists")
    fun setSubtitleViewTextStyle(style: Int) {
        if (style == 0) {
            mController!!.mSubtitleView.setTextColor(requireContext().resources.getColorStateList(R.color.color_FFFFFF))
        } else if (style == 1) {
            mController!!.mSubtitleView.setTextColor(requireContext().resources.getColorStateList(R.color.color_FFB6C1))
        }
    }

    private fun isSameTrack(left: TrackInfoBean, right: TrackInfoBean): Boolean {
        return left.renderId == right.renderId &&
                left.trackGroupId == right.trackGroupId &&
                left.trackId == right.trackId
    }

    fun selectMyAudioTrack() {
        val mediaPlayer = mVideoView!!.getMediaPlayer()
        var trackInfo: TrackInfo? = null
        if (mediaPlayer is IjkMediaPlayer) {
            trackInfo = (mediaPlayer as IjkMediaPlayer).getTrackInfo()
        }
        if (mediaPlayer is ExoPlayer) {
            trackInfo = (mediaPlayer as ExoPlayer).getTrackInfo()
        }
        if (trackInfo == null) {
            Toast.makeText(mContext, "没有音轨", Toast.LENGTH_SHORT).show()
            return
        }
        val bean = trackInfo.audio
        if (bean.size < 1) return
        val dialog = SelectDialog<TrackInfoBean>(requireActivity())
        dialog.setTip("切换音轨")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<TrackInfoBean> {
            override fun click(value: TrackInfoBean, pos: Int) {
                try {
                    for (audio in bean) {
                        audio.selected = isSameTrack(audio, value)
                    }
                    mediaPlayer.pause()
                    val progress = mediaPlayer.getCurrentPosition()//保存当前进度，ijk 切换轨道 会有快进几秒
                    if (mediaPlayer is IjkMediaPlayer) (mediaPlayer as IjkMediaPlayer).setTrack(value.trackId, progressKey)
                    if (mediaPlayer is ExoPlayer) (mediaPlayer as ExoPlayer).setTrack(value, progressKey)
                    Handler(Looper.getMainLooper()).postDelayed(object : Runnable {
                        override fun run() {
                            if (mediaPlayer is IjkMediaPlayer) (mediaPlayer as IjkMediaPlayer).seekTo(progress)
                            mediaPlayer.start()
                        }
                    }, 200L)
                    dialog.dismiss()
                } catch (e: Exception) {
                    LOG.e("切换音轨出错")
                }
            }

            override fun getDisplay(value: TrackInfoBean): String {
                return value.name
            }
        }, object : DiffUtil.ItemCallback<TrackInfoBean>() {
            override fun areItemsTheSame(oldItem: TrackInfoBean, newItem: TrackInfoBean): Boolean {
                return isSameTrack(oldItem, newItem)
            }

            override fun areContentsTheSame(oldItem: TrackInfoBean, newItem: TrackInfoBean): Boolean {
                return isSameTrack(oldItem, newItem)
            }
        }, bean, trackInfo.getAudioSelected(false))
        dialog.show()
    }

    fun selectMyVideoTrack() {
        val mediaPlayer = mVideoView!!.getMediaPlayer()
        var trackInfo: TrackInfo? = null
        if (mediaPlayer is IjkMediaPlayer) {
            trackInfo = (mediaPlayer as IjkMediaPlayer).getTrackInfo()
        } else if (mediaPlayer is ExoPlayer) {
            trackInfo = (mediaPlayer as ExoPlayer).getTrackInfo()
        }
        if (trackInfo == null || trackInfo.video.isEmpty()) {
            Toast.makeText(mContext, "没有视轨", Toast.LENGTH_SHORT).show()
            return
        }
        val tracks = trackInfo.video
        val dialog = SelectDialog<TrackInfoBean>(requireActivity())
        dialog.setTip("切换视轨")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<TrackInfoBean> {
            override fun click(value: TrackInfoBean, pos: Int) {
                try {
                    for (track in tracks) {
                        track.selected = isSameTrack(track, value)
                    }
                    mediaPlayer.pause()
                    val progress = mediaPlayer.getCurrentPosition()
                    if (mediaPlayer is IjkMediaPlayer) {
                        (mediaPlayer as IjkMediaPlayer).setTrack(value.trackId)
                    } else if (mediaPlayer is ExoPlayer) {
                        (mediaPlayer as ExoPlayer).setTrack(value, "")
                    }
                    Handler(Looper.getMainLooper()).postDelayed(object : Runnable {
                        override fun run() {
                            mediaPlayer.seekTo(progress)
                            mediaPlayer.start()
                        }
                    }, 200L)
                    dialog.dismiss()
                } catch (e: Exception) {
                    LOG.e("echo-switch-video-track-error:" + e.message)
                }
            }

            override fun getDisplay(value: TrackInfoBean): String {
                return value.name
            }
        }, object : DiffUtil.ItemCallback<TrackInfoBean>() {
            override fun areItemsTheSame(oldItem: TrackInfoBean, newItem: TrackInfoBean): Boolean {
                return isSameTrack(oldItem, newItem)
            }

            override fun areContentsTheSame(oldItem: TrackInfoBean, newItem: TrackInfoBean): Boolean {
                return isSameTrack(oldItem, newItem)
            }
        }, tracks, trackInfo.getVideoSelected(false))
        dialog.show()
    }

    fun selectMyInternalSubtitle() {
        val mediaPlayer = mVideoView!!.getMediaPlayer()
        var trackInfo: TrackInfo? = null
        if (mediaPlayer is IjkMediaPlayer) {
            trackInfo = (mediaPlayer as IjkMediaPlayer).getTrackInfo()
        } else if (mediaPlayer is ExoPlayer) {
            trackInfo = (mediaPlayer as ExoPlayer).getTrackInfo()
        }
        if (trackInfo == null) {
            Toast.makeText(mContext, "没有内置字幕", Toast.LENGTH_SHORT).show()
            return
        }
        val bean = trackInfo.subtitle
        if (bean.size < 1) return
        val dialog = SelectDialog<TrackInfoBean>(requireActivity())
        dialog.setTip("切换内置字幕")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<TrackInfoBean> {
            override fun click(value: TrackInfoBean, pos: Int) {
                try {
                    for (subtitle in bean) {
                        subtitle.selected = isSameTrack(subtitle, value)
                    }
                    if (mediaPlayer is IjkMediaPlayer) {
                        mediaPlayer.pause()
                        val progress = mediaPlayer.getCurrentPosition()
                        mController!!.mSubtitleView.destroy()
                        mController!!.mSubtitleView.clearSubtitleCache()
                        mController!!.mSubtitleView.isInternal = true
                        (mediaPlayer as IjkMediaPlayer).setTrack(value.trackId)
                        Handler(Looper.getMainLooper()).postDelayed(object : Runnable {
                            override fun run() {
                                mediaPlayer.seekTo(progress)
                                mediaPlayer.start()
                            }
                        }, 800L)
                    } else if (mediaPlayer is ExoPlayer) {
                        mController!!.mSubtitleView.visibility = View.GONE
                        mController!!.mSubtitleView.destroy()
                        mController!!.mSubtitleView.clearSubtitleCache()
                        mController!!.mSubtitleView.isInternal = false
                        exoInternalSubtitle = true
                        (mediaPlayer as ExoPlayer).setTrack(value, "")
                        (mediaPlayer as ExoPlayer).setInternalSubtitleDelay(SubtitleHelper.getTimeDelay())
                        mController!!.mExoSubtitleView.visibility = View.VISIBLE
                        applyExoSubtitleSettings()
                    }
                    dialog.dismiss()
                } catch (e: Exception) {
                    LOG.e("echo-switch-internal-subtitle-error:" + e.message)
                }
            }

            override fun getDisplay(value: TrackInfoBean): String {
                return value.name
            }
        }, object : DiffUtil.ItemCallback<TrackInfoBean>() {
            override fun areItemsTheSame(oldItem: TrackInfoBean, newItem: TrackInfoBean): Boolean {
                return isSameTrack(oldItem, newItem)
            }

            override fun areContentsTheSame(oldItem: TrackInfoBean, newItem: TrackInfoBean): Boolean {
                return isSameTrack(oldItem, newItem)
            }
        }, bean, trackInfo.getSubtitleSelected(false))
        dialog.show()
    }

    private fun hasExoInternalSubtitle(mediaPlayer: AbstractPlayer?): Boolean {
        if (mediaPlayer !is ExoPlayer) return false
        val trackInfo = (mediaPlayer as ExoPlayer).getTrackInfo()
        return trackInfo != null && trackInfo.subtitle.isNotEmpty()
    }

    private fun hideExoInternalSubtitle() {
        exoInternalSubtitle = false
        exoCues.clear()
        if (mController != null && mController!!.mExoSubtitleView != null) {
            mController!!.mExoSubtitleView.setCues(exoCues)
            mController!!.mExoSubtitleView.visibility = View.GONE
        }
    }

    private fun onExoCues(cues: List<Cue>?) {
        if (!isAdded || !exoInternalSubtitle) return
        exoCues.clear()
        if (cues != null) exoCues.addAll(cues)
        requireActivity().runOnUiThread(object : Runnable {
            override fun run() {
                applyExoSubtitleSettings()
            }
        })
    }

    private fun applyExoSubtitleSettings() {
        if (!exoInternalSubtitle || mController == null || mController!!.mExoSubtitleView == null) return
        val scale = SubtitleHelper.getExoSubtitleScale() / 100f
        val position = SubtitleHelper.getExoSubtitlePosition()
        mController!!.mExoSubtitleView.setFractionalTextSize(0.0533f * scale)
        mController!!.mExoSubtitleView.setBottomPaddingFraction(limit(0.08f + position / 100f, 0f, 0.9f))

        val displayCues = ArrayList<Cue>()
        for (cue in exoCues) {
            if (cue.bitmap == null) {
                displayCues.add(cue)
                continue
            }
            val builder = cue.buildUpon()
            if (cue.size != Cue.DIMEN_UNSET) {
                builder.setSize(limit(cue.size * scale, 0f, 1f))
            }
            if (cue.bitmapHeight != Cue.DIMEN_UNSET) {
                builder.setBitmapHeight(limit(cue.bitmapHeight * scale, 0f, 1f))
            }
            if (cue.line != Cue.DIMEN_UNSET) {
                builder.setLine(limit(cue.line - position / 100f, 0f, 1f), cue.lineType)
            }
            displayCues.add(builder.build())
        }
        mController!!.mExoSubtitleView.setCues(displayCues)
    }

    private fun limit(value: Float, min: Float, max: Float): Float {
        return Math.max(min, Math.min(max, value))
    }

    fun setTip(msg: String, loading: Boolean, err: Boolean) {
        if (!isAdded) return
        requireActivity().runOnUiThread(object : Runnable { //影魔
            override fun run() {
                mPlayLoadTip.text = msg
                mPlayLoadTip.visibility = View.VISIBLE
                mPlayLoading.visibility = if (loading) View.VISIBLE else View.GONE
                mPlayLoadErr.visibility = if (err) View.VISIBLE else View.GONE
            }
        })
    }

    fun hideTip() {
        mPlayLoadTip.visibility = View.GONE
        mPlayLoading.visibility = View.GONE
        mPlayLoadErr.visibility = View.GONE
    }

    fun hideTipOnUiThread() {
        if (!isAdded) return
        requireActivity().runOnUiThread(object : Runnable {
            override fun run() {
                hideTip()
            }
        })
    }

    fun errorWithRetry(err: String, finish: Boolean) {
        if (isPlaybackStarted()) {
            cancelPlayTimeout()
            hideTipOnUiThread()
            return
        }
        if (!autoRetry()) {
            stopMusicSessionForFailedPlayback()
            if (!isAdded) return
            requireActivity().runOnUiThread(object : Runnable {
                override fun run() {
                    if (finish) {
                        setTip(err, false, true)
                        Toast.makeText(mContext, err, Toast.LENGTH_SHORT).show()
                    } else {
                        setTip(err, false, true)
                    }
                }
            })
        }
    }

    private fun stopMusicSessionForFailedPlayback() {
        switchingPlayback = false
        audioPlayback = false
        MusicPlaybackService.stop(context, this)
    }

    fun playUrl(url: String, headers: HashMap<String, String>?) {
        startSwitchLinePlayTimeout()
        val targetUrl = attachProxySiteKey(url)
        if (!targetUrl.startsWith("data:application")) EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_REFRESH, targetUrl))//更新播放地址
        if (!Hawk.get(HawkConfig.M3U8_PURIFY, true)) {
            goPlayUrl(targetUrl, headers)
            return
        }
        val lowerUrl = targetUrl.lowercase()
        if (targetUrl.startsWith("http://127.0.0.1") ||
            !(lowerUrl.contains(".m3u") || lowerUrl.contains("type=m3u8") || lowerUrl.contains("format=m3u8"))
        ) {
            goPlayUrl(targetUrl, headers)
            return
        }
        if (DefaultConfig.noAd(mVodInfo!!.playFlag)) {
            goPlayUrl(targetUrl, headers)
            return
        }
        LOG.i("echo-playM3u8:$targetUrl")
        mController!!.playM3u8(targetUrl, headers)
    }

    fun goPlayUrl(url: String, headers: HashMap<String, String>?) {
        LOG.i("echo-goPlayUrl:$url")
        if (TextUtils.isEmpty(url)) {
            handleResolvePlayUrlFailed("获取播放地址为空")
            return
        }
        if (autoRetryCount == 0) webPlayUrl = url
        if (mActivity == null) return
        if (!isAdded) return
        val finalUrl = url
        requireActivity().runOnUiThread(object : Runnable {
            override fun run() {
                stopParse()
                if (mVideoView != null) {
                    var url = finalUrl
                    try {
                        val playerType = mVodPlayerCfg!!.getInt("pl")
                        if (playerType >= 10) {
                            mVideoView!!.release()
                            val vs = mVodInfo!!.seriesMap!!.get(mVodInfo!!.playFlag)!!.get(mVodInfo!!.playIndex)
                            val playTitle = mVodInfo!!.name + " " + vs.name
                            setTip("调用外部播放器" + PlayerHelper.getPlayerName(playerType) + "进行播放", true, false)
                            var callResult = false
                            val progress = getSavedProgress(progressKey!!)
                            callResult = PlayerHelper.runExternalPlayer(playerType, requireActivity(), url, playTitle, playSubtitle, headers, progress)
                            setTip("调用外部播放器" + PlayerHelper.getPlayerName(playerType) + (if (callResult) "成功" else "失败"), callResult, !callResult)
                            return
                        }
                    } catch (e: JSONException) {
                        e.printStackTrace()
                    }
                    playTimeoutBasePosition = getSavedProgress(progressKey!!)
                    val forceExoPlayer = url.startsWith("data:application/dash+xml;base64,") ||
                            url.contains(".mpd") || url.contains("type=mpd")
                    if (url.startsWith("data:application/dash+xml;base64,")) {
                        PlayerHelper.updateCfg(mVideoView, mVodPlayerCfg, 2)
                        App.getInstance().setDashData(url.split("base64,")[1])
                        url = ControlManager.get().getAddress(true) + "dash/proxy.mpd"
                    } else if (url.contains(".mpd") || url.contains("type=mpd")) {
                        PlayerHelper.updateCfg(mVideoView, mVodPlayerCfg, 2)
                    } else {
                        PlayerHelper.updateCfg(mVideoView, mVodPlayerCfg)
                    }
                    mController!!.hidePauseRoot()
                    val reusePlayer = !forceExoPlayer && mVideoView!!.getMediaPlayer() != null
                    if (!reusePlayer) hideTip()
                    if (!reusePlayer && mVideoView!!.getMediaPlayer() != null) {
                        mVideoView!!.release()
                    }
                    mVideoView!!.setProgressKey(progressKey)
                    if (headers != null) {
                        mVideoView!!.setUrl(url, headers)
                    } else {
                        mVideoView!!.setUrl(url)
                    }
                    startSwitchLinePlayTimeout()
                    if (reusePlayer) {
                        mVideoView!!.skipPositionWhenPlay(playTimeoutBasePosition.toInt())
                        mVideoView!!.replay(false)
                    } else {
                        mVideoView!!.start()
                    }
                    mController!!.resetSpeed()
                }
            }
        })
    }

    private fun attachProxySiteKey(url: String): String {
        if (TextUtils.isEmpty(url) || TextUtils.isEmpty(sourceKey)) return url
        if (!url.startsWith(ControlManager.get().getAddress(true) + "proxy?")) return url
        if (url.contains("siteKey=")) return url
        return try {
            url + (if (url.contains("?")) "&" else "?") + "siteKey=" + URLEncoder.encode(sourceKey!!, "UTF-8")
        } catch (th: Throwable) {
            url + (if (url.contains("?")) "&" else "?") + "siteKey=" + sourceKey
        }
    }

    private fun initSubtitleView() {
        var trackInfo: TrackInfo? = null
        val mediaPlayer = mVideoView!!.getMediaPlayer()
        mController!!.mLyricView.setTextSize(if (previewMode) 16f else 24f)
        mController!!.mLyricView.visibility = View.GONE
        mController!!.mLyricView.reset()
        mController!!.mLyricView.bindToMediaPlayer(mediaPlayer)
        mController!!.mLyricView.setMergeSameTime(true)
        mController!!.mLyricView.setLyricMode(true)
        mController!!.mLyricView.setPlaySubtitleCacheKey(lyricCacheKey)
        mController!!.mSubtitleView.hasInternal = false
        mController!!.mSubtitleView.isInternal = false
        hideExoInternalSubtitle()
        if (mediaPlayer is IjkMediaPlayer) {
            val ijkPlayer = mediaPlayer as IjkMediaPlayer
            trackInfo = ijkPlayer.getTrackInfo()
            if (trackInfo != null && trackInfo!!.subtitle.size > 0) {
                mController!!.mSubtitleView.hasInternal = true
            }
            //默认选中第一个音轨 一般第一个音轨是国语 && 加载上一次选中的
            ijkPlayer.loadDefaultTrack(trackInfo, progressKey)
            ijkPlayer.setOnTimedTextListener(object : IMediaPlayer.OnTimedTextListener {
                override fun onTimedText(mp: IMediaPlayer?, text: IjkTimedText?) {
                    if (text == null) return
                    if (mController!!.mSubtitleView.isInternal) {
                        val subtitle = com.github.tvbox.osc.subtitle.model.Subtitle()
                        subtitle.content = text.text
                        mController!!.mSubtitleView.onSubtitleChanged(subtitle)
                    }
                }
            })
        }
        if (mediaPlayer is ExoPlayer) {
            val exoPlayer = mediaPlayer as ExoPlayer
            trackInfo = exoPlayer.getTrackInfo()
            if (trackInfo != null && trackInfo!!.subtitle.isNotEmpty()) {
                mController!!.mSubtitleView.hasInternal = true
                exoInternalSubtitle = true
                mController!!.mExoSubtitleView.visibility = View.VISIBLE
                exoPlayer.setInternalSubtitleDelay(SubtitleHelper.getTimeDelay())
                exoPlayer.setOnCuesListener(object : ExoPlayer.OnCuesListener {
                    override fun onCues(cues: List<Cue>) {
                        onExoCues(cues)
                    }
                })
                applyExoSubtitleSettings()
            }
            exoPlayer.loadDefaultTrack(progressKey)
        }
        if (!TextUtils.isEmpty(playLyric)) {
            mController!!.mLyricView.setSubtitlePath(playLyric)
            mController!!.mLyricView.visibility = View.VISIBLE
        }
        mController!!.mSubtitleView.bindToMediaPlayer(mVideoView!!.getMediaPlayer())
        mController!!.mSubtitleView.setPlaySubtitleCacheKey(subtitleCacheKey)
        val subtitlePathCache = CacheManager.getCache(MD5.string2MD5(subtitleCacheKey!!)) as? String
        if (subtitlePathCache != null && subtitlePathCache.isNotEmpty()) {
            hideExoInternalSubtitle()
            mController!!.mSubtitleView.setSubtitlePath(subtitlePathCache)
        } else {
            val sub = playSubtitle
            if (sub != null && sub.length > 0) {
                hideExoInternalSubtitle()
                mController!!.mSubtitleView.setSubtitlePath(sub)
            } else {
                if (mController!!.mSubtitleView.hasInternal) {
                    if (mediaPlayer is ExoPlayer) {
                        (mediaPlayer as ExoPlayer).setInternalSubtitleDelay(SubtitleHelper.getTimeDelay())
                        exoInternalSubtitle = true
                        mController!!.mExoSubtitleView.visibility = View.VISIBLE
                        applyExoSubtitleSettings()
                    } else if (mediaPlayer is IjkMediaPlayer && trackInfo != null && trackInfo!!.subtitle.size > 0) {
                        mController!!.mSubtitleView.isInternal = true
                        val subtitleTrackList = trackInfo!!.subtitle
                        val selectedIndex = trackInfo!!.getSubtitleSelected(true)
                        var hasMandarin = false
                        for (subtitleTrackInfoBean in subtitleTrackList) {
                            if ("国语" == subtitleTrackInfoBean.language) {
                                hasMandarin = true
                                if (selectedIndex != subtitleTrackInfoBean.trackId) {
                                    (mediaPlayer as IjkMediaPlayer).setTrack(subtitleTrackInfoBean.trackId)
                                    break
                                }
                            }
                        }
                        if (!hasMandarin) {
                            (mediaPlayer as IjkMediaPlayer).setTrack(subtitleTrackList[0].trackId)
                        }
                    }
                }
            }
        }
    }

    private fun getSubtitleUrl(obj: JSONObject?): String {
        if (obj == null) return ""
        var url = obj.optString("url", "")
        if (!TextUtils.isEmpty(url) && !FileUtils.hasExtension(url)) {
            val format = obj.optString("format", "")
            val name = obj.optString("name", "字幕")
            var ext = ".srt"
            if ("text/x-ssa" == format) {
                ext = ".ass"
            } else if ("text/vtt" == format) {
                ext = ".vtt"
            } else if ("text/lrc" == format) {
                ext = ".lrc"
            }
            val filename = name + (if (name.lowercase(Locale.ROOT).endsWith(ext)) "" else ext)
            url += "#" + mController!!.encodeUrl(filename)
        }
        return url
    }

    private fun isLyricSubtitle(name: String?): Boolean {
        if (TextUtils.isEmpty(name)) return false
        val raw = name!!
        val value = raw.lowercase(Locale.ROOT)
        return value.contains("lyric") || value.contains("lrc") || raw.contains("歌词")
    }

    private fun clearLyricView() {
        if (mController == null || mController!!.mLyricView == null) return
        mController!!.mLyricView.visibility = View.GONE
        mController!!.mLyricView.destroy()
        mController!!.mLyricView.text = ""
    }

    private fun initViewModel() {
        sourceViewModel = ViewModelProvider(this).get(SourceViewModel::class.java)
        playResultObserver = object : Observer<JSONObject?> {
            override fun onChanged(info: JSONObject?) {
                    if (info == null) {
                        // playResult 支持以 null 表示解析失败/超时，避免非空参数触发 NPE
                        LOG.i("echo--getPlay--empty result")
                        mHandler.removeMessages(MSG_RESOLVE_PLAY_URL_TIMEOUT)
                        handleResolvePlayUrlFailed("获取播放信息失败")
                        return
                    }
                    try {
                        if (isStalePlayResult(info)) {
                            LOG.i("echo-ignore stale play result")
                            return
                        }
                        mHandler.removeMessages(MSG_RESOLVE_PLAY_URL_TIMEOUT)
                        publishQuality(info)
                        webPlayUrl = null
                        progressKey = info.optString("proKey", null)
                        val parse = info.optString("parse", "1") == "1"
                        val jx = info.optString("jx", "0") == "1"
                        playSubtitle = info.optString("subt", "")
                        playLyric = info.optString("lyric", "")
                        lyricCacheKey = info.optString("lyricKey", null)
                        if (TextUtils.isEmpty(lyricCacheKey) && !TextUtils.isEmpty(progressKey)) {
                            lyricCacheKey = progressKey + "-lyric"
                        }
                        val lyrics = info.optJSONArray("lyrics")
                        if (lyrics != null && lyrics.length() > 0) {
                            playLyric = getSubtitleUrl(lyrics.optJSONObject(0))
                        }
                        val subtitles = info.optJSONArray("subs")
                        if (subtitles != null) {
                            for (i in 0 until subtitles.length()) {
                                val obj = subtitles.optJSONObject(i) ?: continue
                                val url = getSubtitleUrl(obj)
                                val name = obj.optString("name", "")
                                if (isLyricSubtitle(name)) {
                                    if (TextUtils.isEmpty(playLyric)) playLyric = url
                                } else if (TextUtils.isEmpty(playSubtitle)) {
                                    playSubtitle = url
                                }
                            }
                        }
                        subtitleCacheKey = info.optString("subtKey", null)
                        val urlPrefix = info.optString("playUrl", "")
                        val flag = info.optString("flag")
                        val rawUrl = info.opt("url")
                        var url = if (rawUrl is JSONArray) rawUrl.toString() else rawUrl?.toString() ?: "null"
                        if (url.startsWith("[")) {
                            url = mController!!.firstUrlByArray(url)
                        }
                        var artwork = info.optString("artwork", "")
                        if (TextUtils.isEmpty(artwork) && !TextUtils.isEmpty(playLyric) && mVodInfo != null) {
                            artwork = mVodInfo!!.pic
                        }
                        playArtwork = artwork
                        mVideoView!!.setArtwork(playArtwork)
                        val msg = info.optString("msg", "")
                        if (!TextUtils.isEmpty(msg)) {
                            handleResolvePlayUrlFailed(msg)
                            return
                        }
                        val danmaku = info.optString("danmaku", "").trim()
                        val danmuProgressKey = progressKey
                        webUserAgent = null
                        webHeaderMap = null
                        val headers = getHeaders(info)
                        if (headers != null) {
                            webHeaderMap = headers
                            webUserAgent = getHeaderValue(headers, "user-agent")?.trim()
                        }
                        if (parse || jx) {
                            val userJxList = (urlPrefix.isEmpty() && ApiConfig.get().getVipParseFlags().contains(flag)) || jx
                            initParse(flag, userJxList, urlPrefix, url)
                        } else {
                            mController!!.showParse(false)
                            clearParseState()
                            playUrl(urlPrefix + url, headers)
                        }
                        if (TextUtils.isEmpty(danmaku)) {
                            checkDanmu("")
                            searchDanmu("")
                        } else {
                            checkDanmu(danmaku, DanmuLoadController.LoadCallback {
                                if (TextUtils.equals(danmuProgressKey, progressKey)) {
                                    searchDanmu("")
                                }
                            })
                        }
                    } catch (th: Throwable) {
                        handleResolvePlayUrlFailed("获取播放信息错误")
                    }
            }
        }
        sourceViewModel!!.playResult.observeForever(playResultObserver!!)
    }

    fun selectQuality(position: Int): Boolean {
        val quality = qualityResult ?: return false
        try {
            val urls = JSONArray(quality.optString("url"))
            val url = urls.optString(position * 2 + 1)
            if (TextUtils.isEmpty(url)) return false
            // 记忆本次选择的清晰度名称，下次起播自动优先
            val qualityName = urls.optString(position * 2)
            if (qualityName.isNotEmpty()) Hawk.put(HawkConfig.PLAY_QUALITY, qualityName)
            val urlPrefix = quality.optString("playUrl", "")
            val flag = quality.optString("flag")
            val parse = quality.optString("parse", "1") == "1"
            val jx = quality.optString("jx", "0") == "1"
            val headers = getHeaders(quality)
            if (parse || jx) {
                val userJxList = (urlPrefix.isEmpty() && ApiConfig.get().getVipParseFlags().contains(flag)) || jx
                initParse(flag, userJxList, urlPrefix, url)
            } else {
                mController!!.showParse(false)
                clearParseState()
                playUrl(urlPrefix + url, headers)
            }
            return true
        } catch (th: Throwable) {
            return false
        }
    }

    private fun publishQuality(info: JSONObject?) {
        try {
            val urls = JSONArray(if (info == null) "" else info.optString("url"))
            if (urls.length() < 4 || urls.length() % 2 != 0) throw JSONException("invalid quality urls")
            // 清晰度记忆：把上次选择的清晰度排到第一位，起播即按记忆线路，无需二次切换
            val savedName: String = Hawk.get(HawkConfig.PLAY_QUALITY, "")
            if (savedName.isNotEmpty()) {
                val pairCount = urls.length() / 2
                var matched = -1
                for (i in 0 until pairCount) {
                    if (urls.optString(i * 2) == savedName) {
                        matched = i
                        break
                    }
                }
                if (matched > 0) {
                    val reordered = JSONArray()
                    reordered.put(urls.optString(matched * 2))
                    reordered.put(urls.optString(matched * 2 + 1))
                    for (i in 0 until pairCount) {
                        if (i == matched) continue
                        reordered.put(urls.optString(i * 2))
                        reordered.put(urls.optString(i * 2 + 1))
                    }
                    info!!.put("url", reordered.toString())
                }
            }
            qualityResult = JSONObject(info!!.toString())
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_PLAY_QUALITY, qualityResult))
        } catch (th: Throwable) {
            qualityResult = null
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_PLAY_QUALITY, null))
        }
    }

    private fun searchDanmu(danmaku: String) {
        if (!TextUtils.isEmpty(danmaku) || !DanmakuApi.canSearch() || mVodInfo == null) return
        val series = getCurrentSeries(mVodInfo!!.playFlag, mVodInfo!!.playIndex)
        val key = progressKey
        DanmakuApi.search(mVodInfo!!.name, if (series == null) "" else series.name, object : DanmakuApi.SearchCallback {
            override fun onFound(url: String) {
                if (!TextUtils.equals(key, progressKey)) return
                checkDanmu(url)
            }

            override fun onNotFound() {
                if (!TextUtils.equals(key, progressKey)) return
                checkDanmu("")
            }
        })
    }

    fun isStalePlayResult(info: JSONObject): Boolean {
        if (mVodInfo == null || mVodInfo!!.seriesMap == null || TextUtils.isEmpty(progressKey)) return false
        val resultKey = info.optString("proKey", "")
        if (!TextUtils.isEmpty(resultKey) && progressKey != resultKey) return true
        val resultFlag = info.optString("flag", "")
        if (!TextUtils.isEmpty(resultFlag) && resultFlag != mVodInfo!!.playFlag) return true
        val sourceUrl = info.optString("key", "")
        if (!TextUtils.isEmpty(sourceUrl)) {
            val vs = getCurrentSeries(mVodInfo!!.playFlag, mVodInfo!!.playIndex)
            return vs != null && sourceUrl != vs.url
        }
        return false
    }

    fun setData(bundle: Bundle) {
//        mVodInfo = (VodInfo) bundle.getSerializable("VodInfo");
        val vodInfo = App.getInstance().getVodInfo()
        if (!isViewCreated || mController == null) {
            pendingSetData = bundle to vodInfo
            return
        }
        applySetData(bundle, vodInfo)
    }

    private fun applySetData(bundle: Bundle, vodInfo: VodInfo?) {
        mVodInfo = vodInfo
        sourceKey = bundle.getString("sourceKey")
        sourceBean = ApiConfig.get().getSource(sourceKey)
        playerSiteName = currentPlayerSiteName()
        ApiConfig.get().setCurrentPlaySourceKey(sourceKey)
        initPlayerCfg()
        triedLineFlags.clear()
        play(false)
    }

    override fun onFragmentResume() {
        super.onFragmentResume()
        val pending = pendingSetData ?: return
        pendingSetData = null
        if (!isViewCreated || mController == null) return
        applySetData(pending.first, pending.second)
    }

    private fun initData() {
        /*Intent intent = getIntent();
        if (intent != null && intent.getExtras() != null) {

        }*/
    }

    fun initPlayerCfg() {
        try {
            mVodPlayerCfg = JSONObject(mVodInfo!!.playerCfg)
        } catch (th: Throwable) {
            mVodPlayerCfg = JSONObject()
        }
        try {
            if (!mVodPlayerCfg!!.has("pl")) {
                val bean = sourceBean
                mVodPlayerCfg!!.put("pl", if (bean == null || bean.playerType == -1) Hawk.get(HawkConfig.PLAY_TYPE, 2) else bean.playerType)
            }
            if (mVodPlayerCfg!!.optInt("pl", 2) == 0) {
                mVodPlayerCfg!!.put("pl", 2)
            }
            mVodPlayerCfg!!.put("pr", Hawk.get(HawkConfig.PLAY_RENDER, 0))
            if (!mVodPlayerCfg!!.has("ijk")) {
                mVodPlayerCfg!!.put("ijk", Hawk.get(HawkConfig.IJK_CODEC, "硬解码"))
            }
            if (!mVodPlayerCfg!!.has("sc")) {
                mVodPlayerCfg!!.put("sc", Hawk.get(HawkConfig.PLAY_SCALE, 0))
            }
            if (!mVodPlayerCfg!!.has("sp")) {
                // 新影片默认沿用上次选择的倍速
                mVodPlayerCfg!!.put("sp", HawkConfig.playSpeed().toDouble())
            }
            if (!mVodPlayerCfg!!.has("st")) {
                mVodPlayerCfg!!.put("st", 0)
            }
            if (!mVodPlayerCfg!!.has("et")) {
                mVodPlayerCfg!!.put("et", 0)
            }
        } catch (th: Throwable) {
        }
        mController?.setPlayerConfig(mVodPlayerCfg)
        val enabled = Hawk.get(HawkConfig.INTRO_OUTRO_SKIP, true)
        introOutroEnabled = enabled
        mController?.setIntroOutroEnabled(enabled)
    }

    /** 与原生控制条一致的片头片尾逻辑：前半段可设片头，后半段可设片尾，配置随影片保存 */
    private fun setIntroAtCurrentPosition() {
        val cfg = mVodPlayerCfg ?: return
        val pos = mVideoView?.getCurrentPosition()?.coerceAtLeast(0L) ?: 0L
        val dur = mVideoView?.getDuration()?.coerceAtLeast(0L) ?: 0L
        if (dur <= 0L) {
            Toast.makeText(mContext, "当前视频时长未知，暂时无法设置片头", Toast.LENGTH_SHORT).show()
            return
        }
        if (pos > dur / 2) {
            Toast.makeText(mContext, "请在视频前半段设置片头", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            cfg.put("st", (pos / 1000L).toInt().coerceAtLeast(0))
            applyIntroOutroConfig()
            Toast.makeText(mContext, "片头已设置为 ${PlayProgressStore.formatTime(pos)}", Toast.LENGTH_SHORT).show()
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun setOutroAtCurrentPosition() {
        val cfg = mVodPlayerCfg ?: return
        val pos = mVideoView?.getCurrentPosition()?.coerceAtLeast(0L) ?: 0L
        val dur = mVideoView?.getDuration()?.coerceAtLeast(0L) ?: 0L
        if (dur <= 0L) {
            Toast.makeText(mContext, "当前视频时长未知，暂时无法设置片尾", Toast.LENGTH_SHORT).show()
            return
        }
        if (pos < dur / 2) {
            Toast.makeText(mContext, "请在视频后半段设置片尾", Toast.LENGTH_SHORT).show()
            return
        }
        val remainSec = ((dur - pos) / 1000L).toInt()
        if (remainSec <= 0) {
            Toast.makeText(mContext, "已接近片尾，无法设置片尾", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            cfg.put("et", remainSec)
            applyIntroOutroConfig()
            Toast.makeText(
                mContext,
                "片尾已设置：结束前 ${PlayProgressStore.formatTime(remainSec * 1000L)} 跳过",
                Toast.LENGTH_SHORT
            ).show()
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun clearIntroOutro(st: Boolean, et: Boolean) {
        val cfg = mVodPlayerCfg ?: return
        try {
            if (st) cfg.put("st", 0)
            if (et) cfg.put("et", 0)
            applyIntroOutroConfig()
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun applyIntroOutroConfig() {
        val cfg = mVodPlayerCfg ?: return
        mVodInfo?.playerCfg = cfg.toString()
        mController?.setPlayerConfig(cfg)
        mController?.resetSkipEnd()
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_REFRESH, cfg))
    }

    fun onBackPressed(): Boolean {
        val controller = mController ?: return false
        // 锁屏时返回键只解锁，不退出全屏
        if (controller.isLocked) {
            controller.setLocked(false)
            return true
        }
        // 不再强制转横屏：横竖屏由 DetailActivity.toggleFullOrientation / exitFullPreview 统一管理
        return controller.onBackPressed()
    }

    fun setExitingPreview(exitingPreview: Boolean) {
        this.exitingPreview = exitingPreview
    }

    private fun hasAudioOnlyPlayback(): Boolean {
        return getAudioOnlyPlayback() == true
    }

    /** 当前是否为纯音频（音乐）播放，宿主据此禁用画中画自动进入 */
    fun isAudioOnlyPlayback(): Boolean = audioPlayback || getAudioOnlyPlayback() == true

    private fun getAudioOnlyPlayback(): Boolean? {
        if (mVideoView == null) return null
        try {
            val mediaPlayer = mVideoView!!.getMediaPlayer()
            var trackInfo: TrackInfo? = null
            if (mediaPlayer is IjkMediaPlayer) {
                trackInfo = (mediaPlayer as IjkMediaPlayer).getTrackInfo()
            } else if (mediaPlayer is ExoPlayer) {
                trackInfo = (mediaPlayer as ExoPlayer).getTrackInfo()
            }
            if (trackInfo == null) return null
            return trackInfo!!.audio.isNotEmpty() && trackInfo!!.video.isEmpty()
        } catch (ignored: Throwable) {
            return null
        }
    }

    /** 设置外部音乐队列（收藏 / 歌单 / 队列恢复），每首歌携带自身来源与地址 */
    fun setExternalMusicQueue(songs: List<MusicLibraryStore.Song>?) {
        musicQueueOverride = songs
    }

    /** 强制显示音乐覆盖层（独立音乐播放页使用） */
    fun setForceMusicOverlay(force: Boolean) {
        forceMusicPage = force
    }

    /** 应用恢复的循环模式与随机播放状态 */
    fun applyMusicQueueOptions(repeatMode: Int, shuffle: Boolean) {
        musicRepeat = repeatMode.coerceIn(0, 2)
        musicShuffle = shuffle
    }

    /** 解析当前歌曲实际使用的播放源：外部歌曲优先自身来源，来源失效时回退直链 */
    private fun resolveMusicPlaySourceKey(song: MusicLibraryStore.Song?, rawUrl: String): String? {
        if (song == null) return sourceKey
        val key = song.sourceKey
        if (key == "push_fallback") return key
        if (key.isNotEmpty() && ApiConfig.get().getSource(key) != null) return key
        if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) return "push_fallback"
        return if (key.isNotEmpty()) key else sourceKey
    }

    /** 持久化音乐播放队列，供杀进程后恢复 */
    private fun persistMusicQueue(force: Boolean) {
        val info = mVodInfo ?: return
        val list = musicSeriesList() ?: return
        if (list.isEmpty()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastQueuePersistAt < 800L) return
        lastQueuePersistAt = now
        val queueName = info.name.orEmpty().ifBlank { "音乐播放" }
        val songs = list.mapIndexed { i, series ->
            val override = musicQueueOverride?.getOrNull(i)
            val title = series.name.orEmpty().ifBlank { "第 ${i + 1} 首" }
            val url = override?.url?.takeIf { it.isNotEmpty() } ?: series.url
            val source = override?.sourceKey?.takeIf { it.isNotEmpty() } ?: sourceKey.orEmpty()
            MusicLibraryStore.Song(
                id = MusicLibraryStore.songId(source, title, queueName, url),
                title = title,
                artist = queueName,
                url = url,
                artwork = info.pic.orEmpty(),
                sourceKey = source,
                addedAt = 0L,
                neteaseId = override?.neteaseId ?: 0L,
                songmid = override?.songmid.orEmpty()
            )
        }
        MusicQueueStore.save(
            MusicQueueStore.Snapshot(
                vodId = info.id.orEmpty().ifEmpty { "music_" + queueName.hashCode().toString(16) },
                queueName = queueName,
                artwork = info.pic.orEmpty(),
                playFlag = info.playFlag.ifEmpty { "音乐" },
                songs = songs,
                index = info.playIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)),
                repeatMode = musicRepeat,
                shuffle = musicShuffle,
                updatedAt = now
            )
        )
    }

    /** 播放器内直接切换到收藏 / 歌单 / 在线榜单队列（允许列表里存在待解析的空地址） */
    private fun playLibrarySongs(songs: List<MusicLibraryStore.Song>, index: Int, queueName: String) {
        if (songs.isEmpty()) {
            Toast.makeText(mContext, "该列表暂无可播放歌曲", Toast.LENGTH_SHORT).show()
            return
        }
        val start = index.coerceIn(0, songs.lastIndex)
        val artwork = songs.firstOrNull()?.artwork.orEmpty().ifEmpty { mVodInfo?.pic.orEmpty() }
        val snapshot = MusicQueueStore.snapshotFor(
            vodId = "music_lib_" + queueName.hashCode().toString(16) + "_" + songs.size,
            queueName = queueName,
            artwork = artwork,
            songs = songs,
            startIndex = start,
            repeatMode = musicRepeat,
            shuffle = musicShuffle
        )
        val info = MusicQueueStore.buildVodInfo(snapshot)
        musicQueueOverride = songs
        App.getInstance().setVodInfo(info)
        triedLineFlags.clear()
        reusePlayerOnSwitch = true
        applySetData(Bundle().apply { putString("sourceKey", info.sourceKey) }, info)
        Toast.makeText(mContext, "正在播放「$queueName」", Toast.LENGTH_SHORT).show()
    }

    /** 队列编辑后同步线路列表与外部歌曲队列，并把播放位置修正到同一首歌 */
    private fun applyMusicQueueEdit(
        series: MutableList<VodInfo.VodSeries>,
        songs: MutableList<MusicLibraryStore.Song>?,
        playIndex: Int
    ) {
        val info = mVodInfo ?: return
        info.seriesMap?.put(info.playFlag, series)
        musicQueueOverride = songs
        info.playIndex = playIndex.coerceIn(0, (series.size - 1).coerceAtLeast(0))
        persistMusicQueue(true)
    }

    /** 下一首播放：把队列里的某首歌挪到当前歌曲之后（参考落雪播放列表的「下一首播放」） */
    fun musicQueuePlayNext(index: Int) {
        val info = mVodInfo ?: return
        val list = musicSeriesList() ?: return
        if (index !in list.indices) return
        val current = info.playIndex.coerceIn(0, list.lastIndex)
        if (index == current) {
            Toast.makeText(mContext, "这首歌正在播放", Toast.LENGTH_SHORT).show()
            return
        }
        val series = list.toMutableList()
        val songs = musicQueueOverride?.toMutableList()
        val seriesItem = series.removeAt(index)
        var songItem: MusicLibraryStore.Song? = null
        if (songs != null && index < songs.size) songItem = songs.removeAt(index)
        // 移除后当前歌曲的新下标，插入点紧随其后
        val currentAfter = if (index < current) current - 1 else current
        val insertAt = (currentAfter + 1).coerceAtMost(series.size)
        series.add(insertAt, seriesItem)
        if (songs != null && songItem != null) {
            songs.add(insertAt.coerceAtMost(songs.size), songItem)
        }
        applyMusicQueueEdit(series, songs, currentAfter)
        Toast.makeText(mContext, "已设为下一首播放", Toast.LENGTH_SHORT).show()
    }

    /** 从播放队列中移除某首歌，当前播放的歌曲不允许移除 */
    fun musicQueueRemove(index: Int) {
        val info = mVodInfo ?: return
        val list = musicSeriesList() ?: return
        if (index !in list.indices || list.size <= 1) return
        val current = info.playIndex.coerceIn(0, list.lastIndex)
        if (index == current) {
            Toast.makeText(mContext, "当前播放的歌曲不能移除", Toast.LENGTH_SHORT).show()
            return
        }
        val series = list.toMutableList()
        val songs = musicQueueOverride?.toMutableList()
        series.removeAt(index)
        if (songs != null && index < songs.size) songs.removeAt(index)
        applyMusicQueueEdit(series, songs, if (index < current) current - 1 else current)
        Toast.makeText(mContext, "已从播放列表移除", Toast.LENGTH_SHORT).show()
    }

    /** 清空播放队列，只保留当前正在播放的歌曲 */
    fun musicQueueClear() {
        val info = mVodInfo ?: return
        val list = musicSeriesList() ?: return
        if (list.size <= 1) {
            Toast.makeText(mContext, "列表里只有当前这一首", Toast.LENGTH_SHORT).show()
            return
        }
        val current = info.playIndex.coerceIn(0, list.lastIndex)
        val keepSeries = list[current]
        val keepSong = musicQueueOverride?.getOrNull(current)
        val series = mutableListOf(keepSeries)
        val songs = if (musicQueueOverride == null) {
            null
        } else {
            mutableListOf<MusicLibraryStore.Song>().apply { if (keepSong != null) add(keepSong) }
        }
        applyMusicQueueEdit(series, songs, 0)
        Toast.makeText(mContext, "已清空播放列表", Toast.LENGTH_SHORT).show()
    }

    /** 把队列里的某首歌加入不喜欢列表（歌名 + 列表名），当前歌曲会被立即跳过 */
    fun musicQueueDislike(index: Int) {
        val info = mVodInfo ?: return
        val list = musicSeriesList() ?: return
        val series = list.getOrNull(index) ?: return
        val queueName = info.name.orEmpty()
        val title = series.name.orEmpty().ifBlank { queueName }
        if (title.isBlank()) return
        MusicDislikeStore.add(title, queueName)
        Toast.makeText(mContext, "已加入不喜欢：$title", Toast.LENGTH_SHORT).show()
        if (index == info.playIndex) musicPlayNext(false)
    }

    /** 当前队列里某首歌是否命中不喜欢规则 */
    private fun isMusicTrackDisliked(index: Int): Boolean {
        val info = mVodInfo ?: return false
        val list = musicSeriesList() ?: return false
        val series = list.getOrNull(index) ?: return false
        return MusicDislikeStore.isDisliked(series.name.orEmpty(), info.name.orEmpty())
    }

    /** 切换桌面歌词：没授权时先引导去开悬浮窗权限 */
    fun toggleDesktopLyric(): Boolean {
        val ctx = context ?: return false
        if (DesktopLyricService.isEnabled(ctx)) {
            DesktopLyricService.setEnabled(ctx, false)
            desktopLyricOn = false
            stopDesktopLyricTicker()
            Toast.makeText(mContext, "已关闭桌面歌词", Toast.LENGTH_SHORT).show()
            return false
        }
        if (!DesktopLyricService.hasPermission(ctx)) {
            Toast.makeText(mContext, "请先允许「显示在其他应用上层」权限", Toast.LENGTH_LONG).show()
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + ctx.packageName)
                )
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } catch (ignored: Throwable) {
            }
            return false
        }
        DesktopLyricService.setEnabled(ctx, true)
        desktopLyricOn = true
        startDesktopLyricTicker()
        Toast.makeText(mContext, "已开启桌面歌词，可拖动调整位置", Toast.LENGTH_SHORT).show()
        return true
    }

    private fun startDesktopLyricTicker() {
        if (desktopLyricJob?.isActive == true) return
        desktopLyricJob = lifecycleScope.launch {
            while (isActive) {
                val ctx = context ?: break
                if (!DesktopLyricService.isEnabled(ctx) || !audioPlayback) break
                val lines = ensureDesktopLyricLines()
                val pos = mVideoView?.currentPosition ?: 0L
                val index = lines.indexOfLast { it.timeMs <= pos + 60L }
                DesktopLyricService.update(if (index >= 0) lines[index].text else "♪")
                delay(500L)
            }
        }
    }

    private fun stopDesktopLyricTicker() {
        desktopLyricJob?.cancel()
        desktopLyricJob = null
    }

    /** 切歌时重新拉取歌词，同一首歌复用缓存 */
    private suspend fun ensureDesktopLyricLines(): List<LyricsLine> {
        val info = mVodInfo ?: return emptyList()
        val series = getCurrentSeries(info.playFlag, info.playIndex) ?: return emptyList()
        val title = series.name.orEmpty().ifBlank { info.name.orEmpty() }
        val artist = info.name.orEmpty()
        if (title.isBlank()) return emptyList()
        val key = title + "|" + artist
        if (key == desktopLyricKey) return desktopLyricLines
        desktopLyricKey = key
        desktopLyricLines = emptyList()
        val duration = mVideoView?.duration ?: 0L
        val lines = try {
            LyricsRepository.fetch(title, artist, duration)
        } catch (th: Throwable) {
            emptyList()
        }
        // 拉取期间又切歌了就不写回，避免串歌词
        if (key != desktopLyricKey) return desktopLyricLines
        desktopLyricLines = lines
        return lines
    }

    /** 记录最近播放：同一首歌只写一次，地址未解析也记录，播放时按 id 重新取流 */
    private fun recordRecentMusic() {
        val info = mVodInfo ?: return
        val series = getCurrentSeries(info.playFlag, info.playIndex) ?: return
        val queueName = info.name.orEmpty()
        val title = series.name.orEmpty().ifBlank { queueName }
        if (title.isBlank()) return
        val override = musicQueueOverride?.getOrNull(info.playIndex)
        val songSource = override?.sourceKey?.takeIf { it.isNotBlank() } ?: sourceKey.orEmpty()
        val key = MusicLibraryStore.songId(songSource, title, queueName, "")
        if (key == lastRecentSongKey) return
        lastRecentSongKey = key
        MusicLibraryStore.addRecent(
            MusicLibraryStore.Song(
                id = key,
                title = title,
                artist = queueName,
                url = override?.url?.takeIf { it.isNotBlank() } ?: series.url,
                artwork = override?.artwork?.takeIf { it.isNotBlank() } ?: info.pic.orEmpty(),
                sourceKey = songSource,
                addedAt = System.currentTimeMillis(),
                neteaseId = override?.neteaseId ?: 0L,
                songmid = override?.songmid.orEmpty()
            )
        )
    }

    /**
     * 队列预解析：在线榜单整榜入队时只有当前首有地址，这里按顺序把后面的歌逐首解析补上，
     * 保证顺序播放时切歌不用等（落雪就是按需取流，这里提前一点）。
     */
    private fun prefetchMusicQueue(fromIndex: Int) {
        val queue = musicQueueOverride ?: return
        musicPrefetchJob?.cancel()
        musicPrefetchJob = lifecycleScope.launch(Dispatchers.IO) {
            val order = ArrayList<Int>(queue.size)
            for (i in (fromIndex + 1) until queue.size) order.add(i)
            for (i in 0 until fromIndex) order.add(i)
            for (i in order) {
                if (!isActive) return@launch
                val song = musicQueueOverride?.getOrNull(i) ?: continue
                if (song.url.isNotBlank()) continue
                // 单曲取流失败（网络/脚本异常）不能打断整条预解析
                val resolved = try {
                    MusicStreamResolver.resolveSong(song)
                } catch (th: Throwable) {
                    null
                }
                if (resolved == null) continue
                val current = musicQueueOverride ?: return@launch
                if (current.getOrNull(i)?.url?.isNotBlank() == true) continue
                val updated = current.toMutableList()
                updated[i] = resolved.copy(
                    id = song.id,
                    artist = song.artist.ifBlank { resolved.artist },
                    artwork = song.artwork.ifBlank { resolved.artwork }
                )
                musicQueueOverride = updated
            }
        }
    }

    /** 预解析没跟上时兜底：同步解析当前曲并回写队列，失败返回空串 */
    private fun resolveQueueSongIfNeeded(index: Int): String {
        val queue = musicQueueOverride ?: return ""
        val song = queue.getOrNull(index) ?: return ""
        if (song.url.isNotBlank()) return song.url
        val resolved = try {
            MusicStreamResolver.resolveSong(song)
        } catch (th: Throwable) {
            null
        }
        if (resolved == null) return ""
        val updated = queue.toMutableList()
        updated[index] = resolved.copy(
            id = song.id,
            artist = song.artist.ifBlank { resolved.artist },
            artwork = song.artwork.ifBlank { resolved.artwork }
        )
        musicQueueOverride = updated
        return resolved.url
    }

    /** 播放出错时清掉当前曲的旧地址：很多在线直链会过期，留着下次还会继续失败 */
    private fun invalidateCurrentMusicUrl() {
        val info = mVodInfo ?: return
        val index = info.playIndex
        val series = musicSeriesList()?.getOrNull(index)
        val queue = musicQueueOverride
        val song = queue?.getOrNull(index)
        if (series != null) series.url = ""
        if (queue != null && song != null) {
            val updated = queue.toMutableList()
            updated[index] = song.copy(url = "")
            musicQueueOverride = updated
        }
    }

    private fun updateMusicSession() {
        if (switchingPlayback) return
        val audioOnly = getAudioOnlyPlayback()
        if (audioOnly != null) audioPlayback = audioOnly
        // 音乐模式持久化播放队列（杀进程后可恢复），与系统媒体会话能力无关
        val vvState = mVideoView?.getCurrentPlayState()
        if (audioPlayback && mVodInfo != null && mVideoView != null &&
            vvState != VideoView.STATE_ERROR && vvState != VideoView.STATE_IDLE) {
            persistMusicQueue(false)
            recordRecentMusic()
            if (desktopLyricOn) startDesktopLyricTicker()
        }
        if (!MusicPlaybackService.isSupported(context)) return
        if (audioPlayback && TextUtils.isEmpty(playArtwork) && mVodInfo != null && !TextUtils.isEmpty(mVodInfo!!.pic)) {
            playArtwork = mVodInfo!!.pic
            mVideoView!!.setArtwork(playArtwork)
        }
        if (mVodInfo == null || mVideoView == null || !audioPlayback ||
            mVideoView!!.getCurrentPlayState() == VideoView.STATE_ERROR) {
            MusicPlaybackService.stop(context, this)
            audioPlayback = false
            return
        }
        // 音乐模式单曲播完由自动切歌/单曲循环接管，这里保持音乐页与会话，避免界面闪回视频页
        if (mVideoView!!.getCurrentPlayState() == VideoView.STATE_PLAYBACK_COMPLETED) {
            return
        }
        val currentSeries = getCurrentSeries(mVodInfo!!.playFlag, mVodInfo!!.playIndex)
        val episode = if (currentSeries == null || TextUtils.isEmpty(currentSeries.name)) "" else currentSeries.name
        MusicPlaybackService.update(context, this,
            if (TextUtils.isEmpty(mVodInfo!!.name)) "BlinkBox" else mVodInfo!!.name,
            episode, mVodInfo!!.pic, mVideoView!!.getCurrentPosition(),
            mVideoView!!.getDuration(), mVideoView!!.isPlaying())
    }

    fun resumeFromMediaSession() {
        if (mVideoView != null) {
            mVideoView!!.start()
            updateMusicSession()
        }
    }

    fun pauseFromMediaSession() {
        if (mVideoView != null) {
            mVideoView!!.pause()
            updateMusicSession()
        }
    }

    fun stopFromMediaSession() {
        mVideoView?.pause()
        MusicPlaybackService.stop(context, this)
    }

    fun seekFromMediaSession(position: Long) {
        if (mVideoView != null) {
            mVideoView!!.seekTo(position)
            updateMusicSession()
        }
    }

    fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) {
            if (mController!!.onKeyEvent(event)) {
                return true
            }
        }
        return false
    }

    fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event != null) {
            if (mController!!.onKeyDown(keyCode, event)) {
                return true
            }
        }
        return false
    }

    fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (event != null) {
            if (mController!!.onKeyUp(keyCode, event)) {
                return true
            }
        }
        return false
    }

    override fun onPause() {
        super.onPause()
        if (audioPlayback) persistMusicQueue(true)
        val vv = mVideoView
        if (vv == null || exitingPreview || hasAudioOnlyPlayback() || pipMode) return
        val act = activity
        if (PipController.isInPip(act)) return
        // 预期会进入画中画时，延迟确认是否已进入，未进入再暂停
        if (act != null && isPipPlaybackActive() && PipController.isEnterExpected(act)) {
            val pending = Runnable {
                pipPausePending = null
                if (!isAdded || pipMode) return@Runnable
                if (PipController.isInPip(activity)) return@Runnable
                mVideoView?.pause()
            }
            pipPausePending?.let { mHandler.removeCallbacks(it) }
            pipPausePending = pending
            mHandler.postDelayed(pending, 800L)
            return
        }
        vv.pause()
    }

    override fun onResume() {
        super.onResume()
        exitingPreview = false
        musicPageEnabled = Hawk.get(HawkConfig.MUSIC_PLAYER_PAGE, true)
        desktopLyricOn = context?.let { DesktopLyricService.isEnabled(it) } ?: false
        pipPausePending?.let { mHandler.removeCallbacks(it) }
        pipPausePending = null
        val enabled = Hawk.get(HawkConfig.INTRO_OUTRO_SKIP, true)
        introOutroEnabled = enabled
        mController?.setIntroOutroEnabled(enabled)
        if (mVideoView != null) {
            mVideoView!!.resume()
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        if (hidden) {
            if (mVideoView != null) {
                mVideoView!!.pause()
            }
        } else {
            if (mVideoView != null) {
                mVideoView!!.resume()
            }
        }
        super.onHiddenChanged(hidden)
    }

    override fun onDestroyView() {
        cancelSleepTimer()
        sleepSheetVisible = false
        castDrawerVisible = false
        clearParseState()
        pipPausePending?.let { if (::mHandler.isInitialized) mHandler.removeCallbacks(it) }
        pipPausePending = null
        pipMode = false
        playerStage?.setPadding(0, 0, 0, 0)
        playerStage = null
        audioPlayback = false
        switchingPlayback = false
        MusicPlaybackService.stop(context, this)
        if (sourceViewModel != null && playResultObserver != null) {
            sourceViewModel!!.playResult.removeObserver(playResultObserver!!)
            playResultObserver = null
        }
        super.onDestroyView()
        ApiConfig.get().setCurrentPlaySourceKey("")
        cancelPlayTimeout()
        EventBus.getDefault().unregister(this)
        if (danmuLoadController != null) {
            danmuLoadController!!.destroy()
            danmuLoadController = null
        }
        if (mVideoView != null) {
            mVideoView!!.release()
            mVideoView = null
        }
        stopLoadWebView(true)
        stopParse()
        mController?.stopOther()
    }

    fun playNext(isProgress: Boolean) {
        // 睡眠定时「播完本集」：自动连播前拦截并退出
        if (isProgress && sleepOnComplete) {
            triggerSleepTimer()
            return
        }
        if (((audioPlayback && musicPageEnabled) || forceMusicPage)) {
            musicPlayNext(fromCompletion = isProgress)
            return
        }
        triedLineFlags.clear()
        val hasNext: Boolean
        if (mVodInfo == null || mVodInfo!!.seriesMap!!.get(mVodInfo!!.playFlag) == null) {
            hasNext = false
        } else {
            hasNext = mVodInfo!!.playIndex + 1 < mVodInfo!!.seriesMap!!.get(mVodInfo!!.playFlag)!!.size
        }
        if (!hasNext) {
            val custom = onNoNextEpisode
            if (custom != null) {
                custom()
            } else {
                Toast.makeText(requireContext(), "已经是最后一集了!", Toast.LENGTH_SHORT).show()
            }
            return
        } else {
            mVodInfo!!.playIndex = mVodInfo!!.playIndex + 1
        }
        reusePlayerOnSwitch = true
        play(false)
    }

    fun playPrevious() {
        if (((audioPlayback && musicPageEnabled) || forceMusicPage)) {
            musicPlayPrevious()
            return
        }
        triedLineFlags.clear()
        var hasPre = true
        if (mVodInfo == null || mVodInfo!!.seriesMap!!.get(mVodInfo!!.playFlag) == null) {
            hasPre = false
        } else {
            hasPre = mVodInfo!!.playIndex - 1 >= 0
        }
        if (!hasPre) {
            val custom = onNoPreviousEpisode
            if (custom != null) {
                custom()
            } else {
                Toast.makeText(requireContext(), "已经是第一集了!", Toast.LENGTH_SHORT).show()
            }
            return
        }
        mVodInfo!!.playIndex = mVodInfo!!.playIndex - 1
        reusePlayerOnSwitch = true
        play(false)
    }

    /** 当前歌曲列表（音乐模式下取播放线路的所有条目） */
    private fun musicSeriesList(): MutableList<VodInfo.VodSeries>? {
        val info = mVodInfo ?: return null
        val flag = info.playFlag ?: return null
        val list = info.seriesMap?.get(flag) ?: return null
        return list
    }

    private fun selectMusicTrack(index: Int) {
        val info = mVodInfo ?: return
        val list = musicSeriesList() ?: return
        if (index !in list.indices) return
        if (index == info.playIndex) {
            // 同一首歌正在播放 / 暂停时不打断；播完或出错后点同一首允许重新起播
            val state = mVideoView?.getCurrentPlayState()
            if (state != VideoView.STATE_PLAYBACK_COMPLETED && state != VideoView.STATE_ERROR) return
        }
        triedLineFlags.clear()
        info.playIndex = index
        reusePlayerOnSwitch = true
        play(false)
    }

    private fun buildMusicMeta(): MusicMeta {
        val info = mVodInfo
        val vodName = info?.name.orEmpty()
        val list = musicSeriesList()
        val size = list?.size ?: 0
        val index = (info?.playIndex ?: 0).coerceIn(0, (size - 1).coerceAtLeast(0))
        val currentName = list?.getOrNull(index)?.name.orEmpty()
        val title = currentName.ifBlank { vodName.ifBlank { "未知歌曲" } }
        val subtitle = when {
            vodName.isBlank() -> "BlinkBox 音乐"
            currentName.isNotBlank() && vodName != currentName -> vodName
            else -> if (size > 0) "音乐 · 第 ${index + 1} 首 / 共 $size 首" else "音乐"
        }
        val tracks = list?.mapIndexed { i, series ->
            val name = series.name.orEmpty().ifBlank { "第 ${i + 1} 首" }
            val override = musicQueueOverride?.getOrNull(i)
            MusicTrack(
                title = name,
                subtitle = if (vodName.isNotBlank() && vodName != name) vodName else "",
                url = override?.url?.takeIf { it.isNotEmpty() } ?: series.url,
                sourceKey = override?.sourceKey?.takeIf { it.isNotEmpty() } ?: sourceKey.orEmpty(),
                artwork = info?.pic.orEmpty()
            )
        } ?: emptyList()
        return MusicMeta(
            title = title,
            subtitle = subtitle,
            artwork = info?.pic,
            tracks = tracks,
            index = index,
            queueName = vodName
        )
    }

    /** 音乐队列跳到下一首已解析出地址的歌曲；全部未解析则逐首重试，连续失败整轮才停下 */
    private fun skipToNextPlayableMusic(from: Int) {
        val list = musicSeriesList() ?: return
        if (list.isEmpty()) return
        val next = (1..list.size).firstOrNull { step ->
            val idx = (from + step) % list.size
            (musicQueueOverride?.getOrNull(idx)?.url ?: list[idx].url).isNotBlank()
        }
        if (next != null) {
            musicResolveFailStreak = 0
            selectMusicTrack((from + next) % list.size)
            return
        }
        // 队列里暂时一首都没解析出来：继续试下一首（每首都会在后台重新解析），整整一轮都失败才提示
        musicResolveFailStreak++
        val nextIndex = (from + 1) % list.size
        if (musicResolveFailStreak < list.size && nextIndex != from) {
            selectMusicTrack(nextIndex)
            return
        }
        musicResolveFailStreak = 0
        Toast.makeText(requireContext(), "队列里的歌曲暂时都没解析到地址，稍后再试", Toast.LENGTH_SHORT).show()
    }

    private fun musicPlayNext(fromCompletion: Boolean) {
        val info = mVodInfo ?: return
        val list = musicSeriesList()
        if (list.isNullOrEmpty()) return
        if (fromCompletion) {
            // 控制条与播放页都会收到「播完」事件，1.2 秒内只处理一次，避免一口气跳过两首
            val now = System.currentTimeMillis()
            if (now - lastMusicAutoAdvanceAt < 1200L) return
            lastMusicAutoAdvanceAt = now
        }
        val current = info.playIndex.coerceIn(0, list.lastIndex)
        // 单曲循环：播完重播当前歌曲（手动点下一首仍切歌）
        if (fromCompletion && musicRepeat == 2) {
            mVideoView?.seekTo(0)
            mVideoView?.start()
            updateMusicSession()
            return
        }
        var target = -1
        if (musicShuffle && list.size > 1) {
            target = Random.nextInt(list.size)
            if (target == current) target = (current + 1) % list.size
        } else if (current + 1 < list.size) {
            target = current + 1
        } else if (musicRepeat != 0) {
            // 列表循环：最后一首播完/下一首回到第一首
            target = 0
        }
        if (target < 0) {
            val custom = onNoNextEpisode
            if (custom != null) {
                custom()
            } else if (!fromCompletion) {
                Toast.makeText(requireContext(), "已经是最后一首了!", Toast.LENGTH_SHORT).show()
            }
            if (fromCompletion) MusicPlaybackService.stop(context, this)
            return
        }
        // 命中了不喜欢规则就继续往后找，整整一轮都被跳过才停在当前歌
        var guard = 0
        while (guard < list.size && isMusicTrackDisliked(target)) {
            target = nextMusicIndex(target, list.size)
            guard++
        }
        if (guard >= list.size && isMusicTrackDisliked(target)) return
        selectMusicTrack(target)
    }

    /** 不喜欢跳过后计算下一个下标，顺序列表尾部按循环模式回绕 */
    private fun nextMusicIndex(from: Int, size: Int): Int {
        if (from + 1 < size) return from + 1
        return if (musicRepeat != 0) 0 else from
    }

    private fun musicPlayPrevious() {
        val vv = mVideoView
        val pos = vv?.currentPosition ?: 0L
        // 播放超过 5 秒时上一首先回到当前歌曲开头，符合常见音乐播放器习惯
        if (pos > 5_000L) {
            vv?.seekTo(0)
            vv?.start()
            updateMusicSession()
            return
        }
        val info = mVodInfo ?: return
        val list = musicSeriesList()
        if (list.isNullOrEmpty()) return
        val current = info.playIndex.coerceIn(0, list.lastIndex)
        var target = -1
        if (musicShuffle && list.size > 1) {
            target = Random.nextInt(list.size)
            if (target == current) target = (current + list.size - 1) % list.size
        } else if (current - 1 >= 0) {
            target = current - 1
        } else if (musicRepeat == 1) {
            target = list.lastIndex
        }
        if (target < 0) {
            val custom = onNoPreviousEpisode
            if (custom != null) {
                custom()
            } else {
                Toast.makeText(requireContext(), "已经是第一首了!", Toast.LENGTH_SHORT).show()
            }
            return
        }
        selectMusicTrack(target)
    }

    fun showEpisodeDialog() {
        if (!isAdded || mVodInfo == null || mVodInfo!!.seriesMap == null || TextUtils.isEmpty(mVodInfo!!.playFlag)) return
        val episodes = mVodInfo!!.seriesMap!!.get(mVodInfo!!.playFlag)
        if (episodes == null || episodes.isEmpty()) return
        val episodeCount = episodes.size
        val currentPosition = Math.max(0, Math.min(mVodInfo!!.playIndex, episodeCount - 1))
        // 当前集及前后各最多 60 集，不受集数分组限制。
        val startPosition = Math.max(0, currentPosition - 60)
        val endPosition = Math.min(episodeCount, currentPosition + 61)
        val dialogEpisodes = ArrayList(episodes.subList(startPosition, endPosition))
        val selectedPosition = currentPosition - startPosition
        val title = if (TextUtils.isEmpty(mVodInfo!!.name)) "选集" else mVodInfo!!.name + " 选集"
        val dialog = EpisodeDialog(requireContext(), title, dialogEpisodes, selectedPosition, object : EpisodeDialog.EpisodeSelectListener {
            override fun selectEpisode(position: Int) {
                val actualPosition = startPosition + position
                if (position < 0 || position >= dialogEpisodes.size ||
                    actualPosition >= episodes.size || actualPosition == mVodInfo!!.playIndex) return
                triedLineFlags.clear()
                mVodInfo!!.playIndex = actualPosition
                reusePlayerOnSwitch = true
                play(false)
            }
        })
        dialog.show()
    }

    private fun restoreAutoSwitchedPlayer() {
        if (autoSwitchedPlayerType < 0) return
        releasePlayerOnSwitch = true
        try {
            LOG.i("echo-autoRetry restore player: " + mVodPlayerCfg!!.optInt("pl", -1) + " -> " + autoSwitchedPlayerType)
            mVodPlayerCfg!!.put("pl", autoSwitchedPlayerType)
            mVodInfo!!.playerCfg = mVodPlayerCfg!!.toString()
            mController!!.setPlayerConfig(mVodPlayerCfg)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_REFRESH, mVodPlayerCfg))
        } catch (th: Throwable) {
            th.printStackTrace()
        } finally {
            autoSwitchedPlayerType = -1
        }
    }

    fun autoRetry(): Boolean {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastRetryTime > 60_000) {
            LOG.i("echo-reset-autoRetryCount")
            autoRetryCount = 0
            allowSwitchPlayer = true
            hasAutoSwitchedPlayer = false
            triedLineFlags.clear()
        }

        lastRetryTime = currentTime  // 更新上次调用时间
        if (loadFoundVideoUrls.size > 0) {
            autoRetryFromLoadFoundVideoUrls()
            return true
        }
        if (webPlayUrl != null) {
            if (allowSwitchPlayer && !hasAutoSwitchedPlayer) {
                LOG.i("echo-autoRetry switch player and replay current url")
                val playerType = mVodPlayerCfg!!.optInt("pl", -1)
                val switchSkipped = mController!!.switchPlayer()
                hasAutoSwitchedPlayer = true
                allowSwitchPlayer = false
                if (!switchSkipped) {
                    autoSwitchedPlayerType = playerType
                    stopParse()
                    initParseLoadFound()
                    mVideoView?.release()
                    playUrl(webPlayUrl!!, webHeaderMap)
                    return true
                }
            }
            LOG.i("echo-autoRetry current url failed after player switch, try next line")
            return tryNextLineIfEnabled()
        }
        return tryNextLineIfEnabled()
    }

    fun tryNextLineIfEnabled(): Boolean {
        restoreAutoSwitchedPlayer()
        if (allowAutoSwitchLine && Hawk.get(HawkConfig.AUTO_SWITCH_LINE, true)) return tryNextLine()
        LOG.i("echo-autoRetry line switching disabled")
        autoRetryCount = 0
        allowSwitchPlayer = true
        hasAutoSwitchedPlayer = false
        triedLineFlags.clear()
        return false
    }

    fun tryNextLine(): Boolean {
        if (mVodInfo == null || mVodInfo!!.seriesMap == null || mVodInfo!!.seriesMap!!.isEmpty()) {
            autoRetryCount = 0
            triedLineFlags.clear()
            return false
        }
        // 将当前线路标记为已尝试
        val currentFlag = mVodInfo!!.playFlag
        val currentIndex = Math.max(mVodInfo!!.playIndex, 0)
        val currentSeries = getCurrentSeries(currentFlag, currentIndex)
        if (!TextUtils.isEmpty(currentFlag)) {
            triedLineFlags.add(currentFlag!!)
        }
        val lineFlags = getLineFlagsInDisplayOrder()
        val currentLineIndex = findLineFlagIndex(lineFlags, currentFlag)
        val startLineIndex = if (currentLineIndex >= 0) currentLineIndex + 1 else 0
        // 查找下一条未尝试过的线路
        var nextFlag: String? = null
        var nextIndex = 0
        for (i in startLineIndex until lineFlags.size) {
            val flag = lineFlags[i]
            val seriesList = mVodInfo!!.seriesMap!!.get(flag)
            if (!triedLineFlags.contains(flag) && seriesList != null && seriesList.isNotEmpty()) {
                nextFlag = flag
                nextIndex = findSameEpisodeIndex(currentSeries, seriesList, currentIndex)
                break
            }
        }
        if (nextFlag == null) {
            // 所有线路都已尝试过
            LOG.i("echo-autoRetry all lines exhausted")
            triedLineFlags.clear()
            autoRetryCount = 0
            return requestDetailFallbackAfterLinesExhausted()
        }
        val flagToSwitch = nextFlag!!
        val preProgressKey = progressKey
        val savedProgress = if (TextUtils.isEmpty(preProgressKey)) 0L else getSavedProgress(preProgressKey!!)
        val preProgress = Math.max(savedProgress, if (mVideoView == null) 0L else mVideoView!!.getCurrentPosition())
        LOG.i("echo-autoRetry switch line: " + mVodInfo!!.playFlag + " -> " + flagToSwitch)
        // 显示切换线路提示
        if (isAdded) {
            requireActivity().runOnUiThread(object : Runnable {
                override fun run() {
                    Toast.makeText(mContext, "线路切换至" + flagToSwitch, Toast.LENGTH_SHORT).show()
                }
            })
        }
        // 切换到新线路
        mVodInfo!!.playFlag = flagToSwitch
        mVodInfo!!.playIndex = nextIndex
        autoRetryCount = 0
        allowSwitchPlayer = true
        hasAutoSwitchedPlayer = false
        inheritProgressKey = preProgressKey
        inheritProgress = preProgress
        reusePlayerOnSwitch = true
        play(false)
        return true
    }

    private fun requestDetailFallbackAfterLinesExhausted(): Boolean {
        val activity = activity
        if (activity !is DetailActivity) {
            return false
        }
        return (activity as DetailActivity).startDetailFallbackAfterLinesExhausted()
    }

    private fun getLineFlagsInDisplayOrder(): List<String> {
        val lineFlags = ArrayList<String>()
        if (mVodInfo == null || mVodInfo!!.seriesMap == null) {
            return lineFlags
        }
        if (mVodInfo!!.seriesFlags != null) {
            for (flag in mVodInfo!!.seriesFlags!!) {
                if (flag != null && !TextUtils.isEmpty(flag.name) && mVodInfo!!.seriesMap!!.containsKey(flag.name) && !lineFlags.contains(flag.name)) {
                    lineFlags.add(flag.name)
                }
            }
        }
        for (flag in mVodInfo!!.seriesMap!!.keys) {
            if (!TextUtils.isEmpty(flag) && !lineFlags.contains(flag)) {
                lineFlags.add(flag)
            }
        }
        return lineFlags
    }

    private fun findLineFlagIndex(lineFlags: List<String>?, currentFlag: String?): Int {
        if (lineFlags == null || TextUtils.isEmpty(currentFlag)) {
            return -1
        }
        for (i in lineFlags.indices) {
            if (currentFlag == lineFlags[i]) {
                return i
            }
        }
        return -1
    }

    private fun getCurrentSeries(flag: String?, index: Int): VodInfo.VodSeries? {
        if (flag == null || mVodInfo == null || mVodInfo!!.seriesMap == null) {
            return null
        }
        val currentList = mVodInfo!!.seriesMap!!.get(flag ?: return null)
        if (currentList == null || currentList.isEmpty()) {
            return null
        }
        val safeIndex = Math.max(0, Math.min(index, currentList.size - 1))
        return currentList[safeIndex]
    }

    private fun findSameEpisodeIndex(currentSeries: VodInfo.VodSeries?, targetList: List<VodInfo.VodSeries>?, fallbackIndex: Int): Int {
        if (targetList == null || targetList.isEmpty()) {
            return 0
        }
        if (targetList.size == 1) {
            return 0
        }
        if (currentSeries == null || TextUtils.isEmpty(currentSeries.name)) {
            return Math.max(0, Math.min(fallbackIndex, targetList.size - 1))
        }
        val currentEpisode = extractEpisodeNumber(currentSeries.name)
        var matchedIndex = -1
        var bestScore = 0
        for (i in targetList.indices) {
            val targetSeries = targetList[i]
            val score = getEpisodeMatchScore(currentSeries.name, currentEpisode, if (targetSeries == null) null else targetSeries.name)
            if (score > bestScore) {
                bestScore = score
                matchedIndex = i
            }
        }
        if (matchedIndex >= 0) {
            return matchedIndex
        }
        return Math.max(0, Math.min(fallbackIndex, targetList.size - 1))
    }

    private fun getEpisodeMatchScore(currentName: String?, currentEpisode: Int, targetName: String?): Int {
        if (TextUtils.isEmpty(currentName) || TextUtils.isEmpty(targetName)) {
            return 0
        }
        val current = currentName!!
        val target = targetName!!
        if (target.equals(current, ignoreCase = true)) {
            return 100
        }
        if (currentEpisode >= 0 && extractEpisodeNumber(target) == currentEpisode) {
            return 80
        }
        val currentLower = current.lowercase(Locale.ROOT)
        val targetLower = target.lowercase(Locale.ROOT)
        if (currentEpisode < 0 && current.length >= 2 && targetLower.contains(currentLower)) {
            return 70
        }
        if (currentEpisode < 0 && target.length >= 2 && currentLower.contains(targetLower)) {
            return 60
        }
        return 0
    }

    private fun extractEpisodeNumber(name: String?): Int {
        if (TextUtils.isEmpty(name)) {
            return -1
        }
        try {
            var text = name!!.replace("\\[.*?\\]|\\(.*?\\)".toRegex(), "")
            text = text.replace("\\b(19|20)\\d{2}\\b".toRegex(), "")
            text = text.lowercase(Locale.ROOT).replace("2160p|1080p|720p|480p|4k|h26[45]|x26[45]|mp4".toRegex(), "")
            val matcher = Pattern.compile("(?i)(?:ep|\\u7b2c|e|[\\-\\.\\s])\\s?(\\d{1,4})").matcher(text)
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1))
            }
            val number = text.replace("\\D+".toRegex(), "")
            if (!TextUtils.isEmpty(number)) {
                return Integer.parseInt(number)
            }
        } catch (ignored: Exception) {
        }
        return -1
    }

    fun autoRetryFromLoadFoundVideoUrls() {
        val videoUrl = loadFoundVideoUrls.poll()
        val header = loadFoundVideoUrlsHeader[videoUrl]
        playUrl(videoUrl, header)
    }

    fun initParseLoadFound() {
        loadFoundCount.set(0)
        loadFoundVideoUrls = LinkedList()
        loadFoundVideoUrlsHeader = HashMap()
    }

    fun setPlayTitle(show: Boolean) {
        if (show) {
            var playTitleInfo = ""
            if (mVodInfo != null) {
                playTitleInfo = mVodInfo!!.name + " " + mVodInfo!!.seriesMap!!.get(mVodInfo!!.playFlag)!!.get(mVodInfo!!.playIndex).name
            }
            mController!!.setTitle(playTitleInfo)
        } else {
            mController!!.setTitle("")
        }
    }

    fun play(reset: Boolean) {
        if (mVodInfo == null) return
        val reusePlayer = reusePlayerOnSwitch && !releasePlayerOnSwitch
        reusePlayerOnSwitch = false
        releasePlayerOnSwitch = false
        // 音乐页切歌：保持音乐界面与 audioPlayback 状态，避免切歌瞬间退回黑屏加载页
        val keepMusicOverlay = ((audioPlayback && musicPageEnabled) || forceMusicPage)
        switchingPlayback = true
        if (!keepMusicOverlay) audioPlayback = false
        playArtwork = ""
        exitingPreview = false
        val vs = mVodInfo!!.seriesMap!!.get(mVodInfo!!.playFlag)!!.get(mVodInfo!!.playIndex)
        // 外部音乐队列（收藏/歌单/恢复队列）按当前曲目覆盖播放源与地址
        val externalSong = musicQueueOverride?.getOrNull(mVodInfo!!.playIndex)
        val playRawUrl = externalSong?.url?.takeIf { it.isNotEmpty() } ?: vs.url
        // 在线榜单 / 歌单队列里还没解析的歌曲：取流要联网，必须放后台线程解析。
        // 之前在主线程同步解析会抛 NetworkOnMainThreadException，导致第一首之后全部解析失败被跳过
        if (playRawUrl.isBlank() && (musicQueueOverride != null || keepMusicOverlay)) {
            switchingPlayback = false
            if (!keepMusicOverlay) audioPlayback = false
            val index = mVodInfo!!.playIndex
            val title = vs.name.orEmpty().ifBlank { "当前歌曲" }
            Toast.makeText(requireContext(), "正在解析《$title》…", Toast.LENGTH_SHORT).show()
            if (musicQueueOverride != null) prefetchMusicQueue(index)
            lifecycleScope.launch(Dispatchers.IO) {
                // 取流涉及网络与脚本引擎，异常必须自己兜住，否则会一直停在「正在解析」
                val url = try {
                    if (musicQueueOverride != null) {
                        resolveQueueSongIfNeeded(index)
                    } else {
                        // 没有外部队列（例如恢复的本地队列）：按歌名重新取一次流
                        MusicStreamResolver.resolveByName(title, "")?.url.orEmpty()
                    }
                } catch (th: Throwable) {
                    ""
                }
                withContext(Dispatchers.Main) {
                    if (!isAdded || mVodInfo == null || mVodInfo!!.playIndex != index) return@withContext
                    if (url.isNotBlank()) {
                        val series = mVodInfo!!.seriesMap?.get(mVodInfo!!.playFlag)?.getOrNull(index)
                        if (series != null) series.url = url
                        reusePlayerOnSwitch = true
                        play(false)
                    } else {
                        Toast.makeText(requireContext(), "《$title》暂未解析到播放地址，已跳过", Toast.LENGTH_SHORT).show()
                        skipToNextPlayableMusic(index)
                    }
                }
            }
            return
        }
        if (musicQueueOverride != null) {
            musicResolveFailStreak = 0
            prefetchMusicQueue(mVodInfo!!.playIndex)
        }
        val playSourceKey = resolveMusicPlaySourceKey(externalSong, playRawUrl)
        val hgSeq = ++hgPlaySeq
        hgPrefetchJob?.cancel()
        hgPrefetchJob = null
        hongguoPlayback = false
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_REFRESH, mVodInfo))
        if (reusePlayer) {
            mPlayLoadTip.visibility = View.GONE
            mPlayLoadErr.visibility = View.GONE
            mPlayLoading.visibility = if (keepMusicOverlay) View.GONE else View.VISIBLE
        } else if (!keepMusicOverlay) {
            setTip("正在获取播放信息", true, false)
        }
        val playTitleInfo = mVodInfo!!.name + " " + vs.name
        mController!!.setTitle(playTitleInfo)

        stopParse()
        clearParseState()
        playbackStarted = false
        playTimeoutBasePosition = 0L
        webPlayUrl = null
        webHeaderMap = null
        initParseLoadFound()
        allowSwitchPlayer = true
        hasAutoSwitchedPlayer = false
        mController!!.stopOther()
        resetDanmuState()
        clearLyricView()
        mVideoView!!.clearArtwork()
        if (mVideoView != null) {
            if (reusePlayer) {
                val previousPosition = mVideoView!!.getCurrentPosition()
                if (previousPosition > 0 && !TextUtils.isEmpty(progressKey)) {
                    CacheManager.save(MD5.string2MD5(progressKey!!), previousPosition)
                }
                val mediaPlayer = mVideoView!!.getMediaPlayer()
                if (mediaPlayer != null) {
                    mediaPlayer.stop()
                }
            } else {
                mVideoView!!.release()
            }
        }
        // 不再每次起播清空 Glide 内存缓存：避免切集时封面/剧照重新下载与解码
        subtitleCacheKey = mVodInfo!!.sourceKey + "-" + mVodInfo!!.id + "-" + mVodInfo!!.playFlag + "-" + mVodInfo!!.playIndex + "-" + vs.name + "-subt"
        progressKey = mVodInfo!!.sourceKey + mVodInfo!!.id + mVodInfo!!.playFlag + mVodInfo!!.playIndex + vs.name
        startResolvePlayUrlTimeout()
        //重新播放清除现有进度
        if (reset) {
            CacheManager.delete(MD5.string2MD5(progressKey!!), 0)
            CacheManager.delete(MD5.string2MD5(subtitleCacheKey!!), 0)
        } else {
            inheritProgressIfNeeded()
            try {
                val playerType = mVodPlayerCfg!!.getInt("pl")
                if (playerType == 1) {
                    mController!!.mSubtitleView.visibility = View.VISIBLE
                } else {
                    mController!!.mSubtitleView.visibility = View.GONE
                }
            } catch (e: JSONException) {
                e.printStackTrace()
            }
        }

        if (playRawUrl.startsWith(HongguoSource.EPISODE_PREFIX)) {
            cancelPlayTimeout()
            playHongguoEpisode(playRawUrl.removePrefix(HongguoSource.EPISODE_PREFIX), hgSeq)
            return
        }
        if (Jianpian.isJpUrl(playRawUrl) == true) {//荐片地址特殊判断
            val jpUrl = playRawUrl
            mController!!.showParse(false)
            if (playRawUrl.startsWith("tvbox-xg:")) {
                playUrl(Jianpian.JPUrlDec(jpUrl.substring(9)), null)
            } else {
                playUrl(Jianpian.JPUrlDec(jpUrl), null)
            }
            return
        }
        if (Thunder.play(playRawUrl, object : Thunder.ThunderCallback {
            override fun status(code: Int, info: String) {
                if (code < 0) {
                    setTip(info, false, true)
                } else {
                    setTip(info, true, false)
                }
            }

            override fun list(urlMap: MutableMap<Int, String>?) {
            }

            override fun play(url: String) {
                playUrl(url, null)
            }
        })) {
            mController!!.showParse(false)
            return
        }
        sourceViewModel?.getPlay(playSourceKey, mVodInfo!!.playFlag, progressKey, playRawUrl, subtitleCacheKey)
    }

    private fun playHongguoEpisode(episodeId: String, seq: Int) {
        val appContext = context?.applicationContext ?: return
        // 加密视频只有 ExoPlayer 数据源能解密，禁止自动切换播放器
        allowSwitchPlayer = false
        // 已预取过（或刚播过）直接起播，不显示“正在获取红果播放地址”
        val cached = HongguoSource.cachedPlayOrNull(episodeId)
        if (cached != null) {
            startHongguoPlay(episodeId, cached, seq, appContext)
            return
        }
        setTip("正在获取红果播放地址", true, false)
        lifecycleScope.launch {
            try {
                val resolved = withContext(Dispatchers.IO) {
                    HongguoSource.resolvePlay(appContext, episodeId)
                }
                if (seq != hgPlaySeq || !isAdded) return@launch
                startHongguoPlay(episodeId, resolved, seq, appContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (seq != hgPlaySeq || !isAdded) return@launch
                setTip(e.message?.takeIf { it.isNotBlank() } ?: "获取红果播放地址失败", false, true)
            }
        }
    }

    private fun startHongguoPlay(
        episodeId: String,
        resolved: HongguoSource.ResolvedPlay,
        seq: Int,
        appContext: Context
    ) {
        if (seq != hgPlaySeq || !isAdded) return
        val headers = HashMap<String, String>()
        headers["User-Agent"] = HongguoSource.VIDEO_UA
        headers["Referer"] = HongguoSource.REFERER
        if (!resolved.keyHex.isNullOrEmpty()) {
            CencMp4Registry.registerKey(resolved.url, resolved.keyHex)
            if (!resolved.backupUrl.isNullOrEmpty()) {
                CencMp4Registry.registerKey(resolved.backupUrl, resolved.keyHex)
            }
        }
        try {
            mVodPlayerCfg?.put("pl", 2)
        } catch (_: Throwable) {
        }
        val currentSid = currentDramaSeriesId()
        if (deletedHistorySeriesId != null && currentSid.isNotEmpty() &&
            currentSid != deletedHistorySeriesId
        ) {
            deletedHistorySeriesId = null
        }
        hongguoPlayback = true
        recordCurrentDramaHistory(false)
        playUrl(resolved.url, headers)
        prefetchHongguoNext(episodeId, seq, appContext)
    }

    /** 当前集起播后后台预取下一集播放地址，切下一集时直接走缓存避免每次等待解析 */
    private fun prefetchHongguoNext(episodeId: String, seq: Int, appContext: Context) {
        val nextId = hongguoEpisodeIdAt(1) ?: return
        if (nextId == episodeId || HongguoSource.cachedPlayOrNull(nextId) != null) return
        hgPrefetchJob?.cancel()
        hgPrefetchJob = lifecycleScope.launch {
            // 稍等当前集缓冲稳定后再发起预取，避免抢占当前视频带宽
            delay(1500L)
            if (seq != hgPlaySeq || !isAdded) return@launch
            withContext(Dispatchers.IO) {
                HongguoSource.prefetchPlay(appContext, nextId)
            }
        }
    }

    private fun hongguoEpisodeIdAt(offset: Int): String? {
        val info = mVodInfo ?: return null
        val flag = info.playFlag ?: return null
        val episodes = info.seriesMap?.get(flag) ?: return null
        val index = info.playIndex + offset
        if (index < 0 || index >= episodes.size) return null
        val url = episodes[index].url
        if (!url.startsWith(HongguoSource.EPISODE_PREFIX)) return null
        return url.removePrefix(HongguoSource.EPISODE_PREFIX).takeIf { it.isNotBlank() }
    }

    private fun inheritProgressIfNeeded() {
        try {
            if (TextUtils.isEmpty(inheritProgressKey) || TextUtils.isEmpty(progressKey)) return
            if (TextUtils.equals(inheritProgressKey, progressKey)) return
            if (inheritProgress <= 0) return
            val targetCache = CacheManager.getCache(MD5.string2MD5(progressKey!!))
            if (targetCache == null) {
                CacheManager.save(MD5.string2MD5(progressKey!!), inheritProgress)
            }
        } finally {
            inheritProgressKey = null
            inheritProgress = 0L
        }
    }

    private fun initParse(flag: String, useParse: Boolean, playUrl: String, url: String) {
        parseFlag = flag
        webUrl = url
        var parseBean: ParseBean? = null
        mController!!.showParse(useParse)
        if (useParse) {
            // 默认解析为空时退回解析列表第一个，避免空指针
            parseBean = ApiConfig.get().getDefaultParse() ?: ApiConfig.get().getParseBeanList().firstOrNull()
        } else {
            if (playUrl.startsWith("json:")) {
                val bean = ParseBean()
                bean.type = 1
                bean.url = playUrl.substring(5)
                parseBean = bean
            } else if (playUrl.startsWith("parse:")) {
                val parseRedirect = playUrl.substring(6)
                for (pb in ApiConfig.get().getParseBeanList()) {
                    if (pb.name == parseRedirect) {
                        parseBean = pb
                        break
                    }
                }
            }
        }
        val resolved = parseBean ?: ParseBean().apply {
            type = 0
            this.url = playUrl
        }
        parseNameState = parseBeanDisplayName(resolved)
        parseSelectableState = ApiConfig.get().getParseBeanList().isNotEmpty()
        parseSheetVisible = false
        doParse(resolved)
    }

    private fun jsonParse(input: String, json: String): JSONObject? {
        val jsonPlayData = JSONObject(json)
        val playData = jsonPlayData.optJSONObject("data") ?: jsonPlayData
        var url = playData.optString("url", jsonPlayData.optString("url", ""))
        if (url.startsWith("//")) {
            url = "http:$url"
        }
        var parse = false
        if (url.startsWith("video://")) {
            url = url.substring(8)
            parse = true
        }
        url = DefaultConfig.checkReplaceProxy(url)
        if (!url.startsWith("http") && !url.startsWith("data:application")) {
            return null
        }
        parse = parse || playData.optInt("parse", jsonPlayData.optInt("parse", 0)) == 1
        val headers = JSONObject()
        val headerMap = getHeaders(jsonPlayData)
        val dataHeaderMap = getHeaders(playData)
        if (headerMap != null) putHeaders(headers, headerMap)
        if (dataHeaderMap != null) putHeaders(headers, dataHeaderMap)
        val ua = playData.optString("user-agent", jsonPlayData.optString("user-agent", ""))
        if (ua.trim().length > 0) {
            headers.put("User-Agent", " $ua")
        }
        val referer = playData.optString("referer", jsonPlayData.optString("referer", ""))
        if (referer.trim().length > 0) {
            headers.put("Referer", " $referer")
        }
        val taskResult = JSONObject()
        taskResult.put("header", headers)
        taskResult.put("url", url)
        taskResult.put("parse", if (parse) 1 else 0)
        return taskResult
    }

    private fun getHeaders(obj: JSONObject?): HashMap<String, String>? {
        if (obj == null) return null
        val headers = HashMap<String, String>()
        appendHeaders(headers, obj.opt("header"))
        appendHeaders(headers, obj.opt("headers"))
        return if (headers.isEmpty()) null else headers
    }

    private fun appendHeaders(headers: HashMap<String, String>, rawHeaders: Any?) {
        if (rawHeaders == null || rawHeaders === JSONObject.NULL) return
        try {
            var json: JSONObject? = null
            if (rawHeaders is JSONObject) {
                json = rawHeaders
            } else if (rawHeaders is String) {
                val text = rawHeaders.trim()
                if (!TextUtils.isEmpty(text)) {
                    json = JSONObject(text)
                }
            }
            val jsonObj = json ?: return
            val keys = jsonObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!TextUtils.isEmpty(key)) {
                    headers[key] = jsonObj.optString(key, "")
                }
            }
        } catch (ignored: Throwable) {
        }
    }

    private fun putHeaders(target: JSONObject?, headers: HashMap<String, String>?) {
        if (target == null || headers == null) return
        for (key in headers.keys) {
            target.put(key, headers[key])
        }
    }

    private fun getHeaderValue(headers: HashMap<String, String>?, name: String?): String? {
        if (headers == null || name == null) return null
        for (key in headers.keys) {
            if (name.equals(key, ignoreCase = true)) {
                return headers[key]
            }
        }
        return null
    }

    fun startResolvePlayUrlTimeout() {
        cancelPlayTimeout()
        mHandler.sendEmptyMessageDelayed(MSG_RESOLVE_PLAY_URL_TIMEOUT, getResolvePlayUrlTimeoutMs())
    }

    private fun getResolvePlayUrlTimeoutMs(): Long {
        if (sourceBean == null) return RESOLVE_PLAY_URL_TIMEOUT_MS
        return Math.max(RESOLVE_PLAY_URL_TIMEOUT_MS, (sourceBean!!.getPlayTimeoutSeconds() + 1L) * 1000L)
    }

    fun startSwitchLinePlayTimeout() {
        if (!allowAutoSwitchLine) {
            cancelPlayTimeout()
            return
        }
        cancelPlayTimeout()
        LOG.i("echo-switchLinePlay start timeout")
        mHandler.sendEmptyMessageDelayed(MSG_SWITCH_LINE_PLAY_TIMEOUT, SWITCH_LINE_PLAY_TIMEOUT_MS)
    }

    fun cancelSwitchLinePlayTimeout() {
        cancelPlayTimeout()
    }

    fun cancelPlayTimeout() {
        if (!::mHandler.isInitialized) return
        mHandler.removeMessages(MSG_RESOLVE_PLAY_URL_TIMEOUT)
        mHandler.removeMessages(MSG_SWITCH_LINE_PLAY_TIMEOUT)
    }

    fun setAutoSwitchLineEnabled(enabled: Boolean) {
        allowAutoSwitchLine = enabled
        if (!enabled) {
            cancelPlayTimeout()
            triedLineFlags.clear()
        }
    }

    fun setPreviewMode(previewMode: Boolean) {
        this.previewMode = previewMode
        if (mController != null) {
            mController!!.setPreviewMode(previewMode)
            mController!!.mLyricView.setTextSize(if (previewMode) 16f else 24f)
        }
    }

    /** 旋转锁定状态：详情页由 DetailActivity 托管，短剧独立播放页由本 Fragment 自行记录 */
    private fun isRotationLocked(): Boolean {
        val detail = activity as? DetailActivity
        if (detail != null) return detail.isRotateLocked()
        return rotationLockedHere
    }

    private fun toggleOrientationFromPanel() {
        val custom = onRotateRequested
        if (custom != null) {
            custom()
            return
        }
        val detail = activity as? DetailActivity
        if (detail != null) {
            if (detail.isFullWindows()) {
                detail.toggleFullOrientation()
            } else {
                detail.toggleFullPreview()
            }
        } else {
            performControlClick(R.id.landscape_portrait)
        }
    }

    private fun toggleRotationLock() {
        val act = activity
        val detail = act as? DetailActivity
        if (detail != null) {
            detail.toggleRotationLock()
            return
        }
        if (act == null) return
        rotationLockedHere = !rotationLockedHere
        if (rotationLockedHere) {
            PlayerOrientation.lock(act)
        } else {
            PlayerOrientation.enterFullscreen(act, isPortraitVideo())
        }
    }

    fun pauseForHidden() {
        cancelPlayTimeout()
        stopParse()
        playbackStarted = false
        if (mVideoView != null) {
            mVideoView!!.pause()
            mVideoView!!.release()
        }
        mController!!.stopOther()
        resetDanmuState()
        webPlayUrl = null
        webHeaderMap = null
        initParseLoadFound()
    }

    fun markPlaybackStarted() {
        playbackStarted = true
        cancelPlayTimeout()
    }

    fun isPlaybackStarted(): Boolean {
        if (mVideoView == null) return false
        // 红果加密流只有真正产生进度才算开播；缓冲就绪但画面不动时不能当作已开播，否则超时/错误会被吞掉
        if (hongguoPlayback && !hasHongguoProgress()) return false
        if (playbackStarted) return true
        val state = mVideoView!!.getCurrentPlayState()
        return isStartedPlayState(state) || hasPlaybackProgress(mVideoView!!.getCurrentPosition()) || mVideoView!!.isPlaying()
    }

    private fun hasHongguoProgress(): Boolean {
        if (mVideoView == null) return false
        return hasPlaybackProgress(mVideoView!!.getCurrentPosition())
    }

    /** 红果短剧播放时返回剧集 ID（来自 VodInfo.id 的 hongguo_ 前缀），普通影片返回空串 */
    private fun currentDramaSeriesId(): String {
        val id = mVodInfo?.id.orEmpty()
        return if (id.startsWith("hongguo_")) id.removePrefix("hongguo_") else ""
    }

    /** 起播或切集时立即写入观看记录，保证播放器内「历史」抽屉实时准确 */
    private fun recordCurrentDramaHistory(withProgress: Boolean) {
        val sid = currentDramaSeriesId()
        if (sid.isEmpty() || sid == deletedHistorySeriesId) return
        val info = mVodInfo ?: return
        val episodes = info.seriesMap?.get(info.playFlag)
        val series = episodes?.getOrNull(info.playIndex)
        val position = if (withProgress) currentPlaybackPosition() else 0L
        val duration = if (withProgress) currentPlaybackDuration() else 0L
        DramaHistoryStore.record(
            seriesId = sid,
            title = info.name.orEmpty(),
            cover = info.pic.orEmpty(),
            episodeIndex = info.playIndex,
            episodeName = series?.name ?: info.playNote.orEmpty(),
            episodeCount = episodes?.size ?: 0,
            positionMs = position,
            durationMs = duration
        )
    }

    fun currentPlaybackPosition(): Long {
        return mVideoView?.getCurrentPosition()?.coerceAtLeast(0L) ?: 0L
    }

    fun currentPlaybackDuration(): Long {
        return mVideoView?.getDuration()?.coerceAtLeast(0L) ?: 0L
    }

    fun isCurrentDramaFavorite(): Boolean {
        val sid = currentDramaSeriesId()
        return sid.isNotEmpty() && DramaCollectStore.contains(sid)
    }

    private fun toggleCurrentDramaFavorite() {
        val sid = currentDramaSeriesId()
        if (sid.isEmpty()) return
        val info = mVodInfo
        val adding = !DramaCollectStore.contains(sid)
        if (adding) {
            DramaCollectStore.add(
                seriesId = sid,
                title = info?.name.orEmpty(),
                cover = info?.pic.orEmpty()
            )
        } else {
            DramaCollectStore.remove(sid)
        }
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
        if (isAdded) {
            Toast.makeText(mContext, if (adding) "已收藏短剧" else "已取消收藏", Toast.LENGTH_SHORT).show()
        }
    }

    fun isStartedPlayState(state: Int): Boolean {
        return state == VideoView.STATE_PREPARED || state == VideoView.STATE_BUFFERED || state == VideoView.STATE_PLAYING
    }

    fun hasPlaybackProgress(progress: Long): Boolean {
        return progress > Math.max(playTimeoutBasePosition, 0L) + 1000
    }

    fun handleResolvePlayUrlTimeout() {
        LOG.i("echo-resolvePlayUrl timeout, try next line")
        sourceViewModel?.cancelPlayRequest()
        stopParse()
        if (!tryNextLineIfEnabled()) {
            stopMusicSessionForFailedPlayback()
            setTip("获取播放地址超时", false, true)
        }
    }

    fun handleResolvePlayUrlFailed(err: String) {
        LOG.i("echo-resolvePlayUrl failed, try next line: $err")
        sourceViewModel?.cancelPlayRequest()
        stopParse()
        if (tryNextLineIfEnabled()) return
        cancelPlayTimeout()
        stopMusicSessionForFailedPlayback()
        setTip(err, false, true)
    }

    fun handleSwitchLinePlayTimeout() {
        val state = if (mVideoView == null) -1 else mVideoView!!.getCurrentPlayState()
        LOG.i("echo-switchLinePlay timeout state: $state, started: $playbackStarted")
        if (isPlaybackStarted()) {
            cancelPlayTimeout()
            hideTipOnUiThread()
            return
        }
        LOG.i("echo-switchLinePlay timeout, try next line")
        stopParse()
        if (hasAutoSwitchedPlayer) {
            if (!tryNextLineIfEnabled()) {
                stopMusicSessionForFailedPlayback()
                setTip("播放超时", false, true)
            }
            return
        }
        if (!autoRetry()) {
            stopMusicSessionForFailedPlayback()
            setTip("播放超时", false, true)
        }
    }

    fun stopParse() {
        mHandler.removeMessages(MSG_PARSE_TIMEOUT)
        stopLoadWebView(false)
        OkGo.getInstance().cancelTag("play")
        OkGo.getInstance().cancelTag("json_jx")
        val pool = parseThreadPool
        if (pool != null) {
            try {
                pool.shutdown()
                parseThreadPool = null
            } catch (th: Throwable) {
                th.printStackTrace()
            }
        }
    }

    private fun doParse(pb: ParseBean) {
        stopParse()
        initParseLoadFound()
        if (pb.type == 4) {
            parseMix(pb, true)
        } else if (pb.type == 0) {
            setTip("正在嗅探播放地址", true, false)
            mHandler.removeMessages(MSG_PARSE_TIMEOUT)
            mHandler.sendEmptyMessageDelayed(MSG_PARSE_TIMEOUT, 20 * 1000L)
            if (pb.ext != null) {
                // 解析ext
                try {
                    val reqHeaders = HashMap<String, String>()
                    val jsonObject = JSONObject(pb.ext)
                    val headerMap = getHeaders(jsonObject)
                    if (headerMap != null) {
                        for (key in headerMap.keys) {
                            if (key.equals("user-agent", ignoreCase = true)) {
                                webUserAgent = headerMap[key]!!.trim()
                            } else {
                                reqHeaders[key] = headerMap[key]!!
                            }
                        }
                        if (reqHeaders.size > 0) webHeaderMap = reqHeaders
                    }
                } catch (e: Throwable) {
                    e.printStackTrace()
                }
            }
            loadWebView(pb.url + webUrl)
        } else if (pb.type == 1) { // json 解析
            setTip("正在解析播放地址", true, false)
            // 解析ext
            val reqHeaders = HttpHeaders()
            try {
                val jsonObject = JSONObject(pb.ext)
                val headerMap = getHeaders(jsonObject)
                if (headerMap != null) {
                    for (key in headerMap.keys) {
                        reqHeaders.put(key, headerMap[key])
                    }
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
            OkGo.get<String>(pb.url + mController!!.encodeUrl(webUrl))
                .tag("json_jx")
                .headers(reqHeaders)
                .execute(object : AbsCallback<String>() {
                    override fun convertResponse(response: okhttp3.Response): String {
                        val body = response.body()
                        return if (body != null) {
                            body.string()
                        } else {
                            throw IllegalStateException("网络请求错误")
                        }
                    }

                    override fun onSuccess(response: Response<String>) {
                        val json = response.body()
                        try {
                            val rs = jsonParse(webUrl!!, json)
                            val headers = getHeaders(rs)
                            val result = rs!!
                            if (result.optInt("parse", 0) == 1) {
                                webHeaderMap = headers
                                if (headers != null) {
                                    webUserAgent = getHeaderValue(headers, "user-agent")?.trim()
                                }
                                loadWebView(DefaultConfig.checkReplaceProxy(result.getString("url")))
                            } else {
                                playUrl(result.getString("url"), headers)
                            }
                        } catch (e: Throwable) {
                            e.printStackTrace()
                            errorWithRetry("解析错误", false)
//                                setTip("解析错误", false, true);
                        }
                    }

                    override fun onError(response: Response<String>) {
                        super.onError(response)
                        errorWithRetry("解析错误", false)
//                            setTip("解析错误", false, true);
                    }
                })
        } else if (pb.type == 2) { // json 扩展
            setTip("正在解析播放地址", true, false)
            parseThreadPool = Executors.newSingleThreadExecutor()
            val jxs = LinkedHashMap<String, String>()
            for (p in ApiConfig.get().getParseBeanList()) {
                if (p.type == 1) {
                    jxs[p.name] = p.mixUrl()
                }
            }
            parseThreadPool!!.execute(object : Runnable {
                override fun run() {
                    val rs = ApiConfig.get().jsonExt(pb.url, jxs, webUrl)
                    if (rs == null || !rs.has("url") || rs.optString("url").isEmpty()) {
//                        errorWithRetry("解析错误", false);
                        setTip("解析错误", false, true)
                    } else {
                        val result = rs
                        val headers = getHeaders(result)
                        if (result.has("jxFrom")) {
                            if (!isAdded) return
                            requireActivity().runOnUiThread(object : Runnable {
                                override fun run() {
                                    Toast.makeText(mContext, "解析来自:" + result.optString("jxFrom"), Toast.LENGTH_SHORT).show()
                                }
                            })
                        }
                        val parseWV = result.optInt("parse", 0) == 1
                        if (parseWV) {
                            val wvUrl = DefaultConfig.checkReplaceProxy(result.optString("url", ""))
                            loadUrl(wvUrl)
                        } else {
                            playUrl(result.optString("url", ""), headers)
                        }
                    }
                }
            })
        } else if (pb.type == 3) { // json 聚合
            parseMix(pb, false)
        }
    }

    private fun parseMix(pb: ParseBean, isSuper: Boolean) {
        setTip("正在解析播放地址", true, false)
        parseThreadPool = Executors.newSingleThreadExecutor()
        val jxs = LinkedHashMap<String, HashMap<String, String>>()
        val jsonJxs = LinkedHashMap<String, String>()
        var extendName = ""
        for (p in ApiConfig.get().getParseBeanList()) {
            val data = HashMap<String, String>()
            data["url"] = p.url ?: ""
            if (p.url == pb.url) {
                extendName = p.name
            }
            data["type"] = p.type.toString() + ""
            data["ext"] = p.ext ?: ""
            jxs[p.name] = data

            if (p.type == 1) {
                jsonJxs[p.name] = p.mixUrl()
            }
        }
        val finalExtendName = extendName
        parseThreadPool!!.execute(object : Runnable {
            override fun run() {
                if (isSuper) {
                    //并发执行 嗅探和json
                    val rs = SuperParse.parse(jxs, parseFlag + "123", webUrl)
                    if (!rs.has("url") || rs.optString("url").isEmpty()) {
                        setTip("解析错误", false, true)
                    } else {
                        if (rs.has("parse") && rs.optInt("parse", 0) == 1) {
                            if (rs.has("ua")) {
                                webUserAgent = rs.optString("ua").trim()
                            }
                            setTip("超级解析中", true, false)

                            if (!isAdded) return
                            requireActivity().runOnUiThread(object : Runnable {
                                override fun run() {
                                    val mixParseUrl = DefaultConfig.checkReplaceProxy(rs.optString("url", ""))
                                    stopParse()
                                    mHandler.removeMessages(MSG_PARSE_TIMEOUT)
                                    mHandler.sendEmptyMessageDelayed(MSG_PARSE_TIMEOUT, 20 * 1000L)
                                    loadWebView(mixParseUrl)
                                }
                            })
                            parseThreadPool!!.execute(object : Runnable {
                                override fun run() {
                                    val res = SuperParse.doJsonJx(webUrl)
                                    rsJsonJX(res, true)
                                }
                            })
                        } else {
                            rsJsonJX(rs, false)
                        }
                    }
                } else {
                    val rs = ApiConfig.get().jsonExtMix(parseFlag + "111", pb.url, finalExtendName, jxs, webUrl)
                    if (rs == null || !rs.has("url") || rs.optString("url").isEmpty()) {
//                        errorWithRetry("解析错误", false);
                        setTip("解析错误", false, true)
                    } else {
                        if (rs.has("parse") && rs.optInt("parse", 0) == 1) {
                            if (rs.has("ua")) {
                                webUserAgent = rs.optString("ua").trim()
                            }
                            if (!isAdded) return
                            requireActivity().runOnUiThread(object : Runnable {
                                override fun run() {
                                    val mixParseUrl = DefaultConfig.checkReplaceProxy(rs.optString("url", ""))
                                    stopParse()
                                    setTip("正在嗅探播放地址", true, false)
                                    mHandler.removeMessages(MSG_PARSE_TIMEOUT)
                                    mHandler.sendEmptyMessageDelayed(MSG_PARSE_TIMEOUT, 20 * 1000L)
                                    loadWebView(mixParseUrl)
                                }
                            })
                        } else {
                            rsJsonJX(rs, false)
                        }
                    }
                }
            }
        })
    }

    private fun rsJsonJX(rs: JSONObject?, isSuper: Boolean) {
        if (isSuper) {
            if (rs == null || !rs.has("url")) return
            stopLoadWebView(false)
        }
        val result = rs!!
        val headers = getHeaders(result)
        if (result.has("jxFrom")) {
            if (!isAdded) return
            requireActivity().runOnUiThread(object : Runnable {
                override fun run() {
                    Toast.makeText(mContext, "解析来自:" + result.optString("jxFrom"), Toast.LENGTH_SHORT).show()
                }
            })
        }
        playUrl(result.optString("url", ""), headers)
    }

    val player: MyVideoView?
        get() = mVideoView

    /** 视频宽高变化回调（详情页据此决定预览比例与全屏方向） */
    var onVideoSizeChanged: ((Int, Int) -> Unit)? = null

    /** 控制层返回键回调（短剧独立播放页用于退出播放）；为 null 时走详情页逻辑 */
    var onPlayerBack: (() -> Unit)? = null

    /** 控制层横竖屏切换回调；为 null 时走详情页逻辑 */
    var onRotateRequested: (() -> Unit)? = null

    /** 已经是最后一集时的回调（短剧流式播放用于切下一部剧）；为 null 时 Toast 提示 */
    var onNoNextEpisode: (() -> Unit)? = null

    /** 已经是第一集时的回调（短剧流式播放用于切上一部剧）；为 null 时 Toast 提示 */
    var onNoPreviousEpisode: (() -> Unit)? = null

    /** 控制层「剧单」入口；为 null 时不显示 */
    var onDramaList: (() -> Unit)? = null

    /** 进入画中画入口；由宿主 Activity 设置，为 null 时不显示画中画选项 */
    /** 检测到纯音频流时通知宿主（用于自动进入音乐播放页全屏） */
    var onAudioOnlyDetected: (() -> Unit)? = null
    var onEnterPip: (() -> Unit)? = null

    /** 播放状态或视频尺寸变化：通知宿主刷新画中画参数 */
    var onPipStateChanged: (() -> Unit)? = null

    /** 画中画模式切换：隐藏/恢复 Compose 控件层 */
    fun updatePipMode(inPip: Boolean) {
        if (pipMode == inPip) return
        pipMode = inPip
        if (inPip) {
            playerStage?.setPadding(0, 0, 0, 0)
            mController?.hide()
            hideTip()
        }
    }

    /** 当前是否处于可继续播放的状态（播放/缓冲/已就绪） */
    fun isPipPlaybackActive(): Boolean {
        val vv = mVideoView ?: return false
        if (vv.isPlaying) return true
        val state = vv.currentPlayState
        return state == VideoView.STATE_PREPARED ||
            state == VideoView.STATE_BUFFERED ||
            state == VideoView.STATE_BUFFERING
    }

    /** 画中画被关闭（系统 X/滑动或操作按钮）：立刻停掉声音 */
    fun pausePlaybackForPipClosed() {
        pipPausePending?.let { if (::mHandler.isInitialized) mHandler.removeCallbacks(it) }
        pipPausePending = null
        val vv = mVideoView ?: return
        try {
            vv.pause()
        } catch (ignored: Throwable) {
        }
        MusicPlaybackService.stop(context, this)
        onPipStateChanged?.invoke()
    }

    /** 画中画操作按钮：播放/暂停切换 */
    fun togglePipPlayback() {
        val vv = mVideoView ?: return
        if (vv.isPlaying) {
            vv.pause()
        } else {
            vv.start()
        }
        onPipStateChanged?.invoke()
    }

    /** 视频宽高比（宽/高），未知时按 16:9 */
    fun pipAspectRatio(): Float {
        val size = mVideoView?.videoSize
        if (size != null && size.size >= 2 && size[0] > 0 && size[1] > 0) {
            return size[0].toFloat() / size[1].toFloat()
        }
        return 16f / 9f
    }

    /** 视频画面在屏幕上的位置，用于画中画进出过渡动画 */
    fun pipSourceRectHint(): Rect? {
        val vv = mVideoView ?: return null
        val rect = Rect()
        return if (vv.getGlobalVisibleRect(rect) && !rect.isEmpty) rect else null
    }

    /** 当前视频是否竖屏；尺寸未知时按横屏处理 */
    fun isPortraitVideo(): Boolean {
        val size = mVideoView?.getVideoSize() ?: return false
        return size.size >= 2 && size[0] > 0 && size[1] > size[0]
    }

    fun getMediaInfo(): JsonObject {
        val info = JsonObject()
        if (mVideoView == null) return info
        try {
            val playState = mVideoView!!.getCurrentPlayState()
            val state: Int
            if (mVideoView!!.isPlaying()) state = 3
            else if (playState == VideoView.STATE_BUFFERING) state = 1
            else if (playState == VideoView.STATE_PAUSED || playState == VideoView.STATE_PREPARED ||
                playState == VideoView.STATE_BUFFERED) state = 2
            else state = -1
            info.addProperty("state", state)
            info.addProperty("speed", mVideoView!!.getSpeed())
            info.addProperty("duration", mVideoView!!.getDuration())
            info.addProperty("position", mVideoView!!.getCurrentPosition())
            info.addProperty("url", webPlayUrl ?: "")
            var title = ""
            var artist = ""
            var artwork = ""
            if (mVodInfo != null) {
                title = if (TextUtils.isEmpty(mVodInfo!!.name)) "" else mVodInfo!!.name.orEmpty()
                val series = getCurrentSeries(mVodInfo!!.playFlag, mVodInfo!!.playIndex)
                if (series != null && !TextUtils.isEmpty(series.name)) artist = series.name.orEmpty()
                artwork = if (TextUtils.isEmpty(mVodInfo!!.pic)) "" else mVodInfo!!.pic.orEmpty()
            }
            if (!TextUtils.isEmpty(playArtwork)) artwork = playArtwork!!
            info.addProperty("title", title)
            info.addProperty("artist", artist)
            info.addProperty("artwork", artwork)
        } catch (th: Throwable) {
            LOG.e("echo-media getMediaInfo error: " + th.message)
        }
        return info
    }

    // webview
    fun loadWebView(url: String) {
        if (mSysWebView == null && mXwalkWebView == null) {
            val useSystemWebView = Hawk.get(HawkConfig.PARSE_WEBVIEW, true)
            if (!useSystemWebView) {
                XWalkUtils.tryUseXWalk(mContext, object : XWalkUtils.XWalkState {
                    override fun success() {
                        initWebView(false)
                        loadUrl(url)
                    }

                    override fun fail() {
                        Toast.makeText(mContext, "XWalkView不兼容，已替换为系统自带WebView", Toast.LENGTH_SHORT).show()
                        initWebView(true)
                        loadUrl(url)
                    }

                    override fun ignore() {
                        Toast.makeText(mContext, "XWalkView运行组件未下载，已替换为系统自带WebView", Toast.LENGTH_SHORT).show()
                        initWebView(true)
                        loadUrl(url)
                    }
                })
            } else {
                initWebView(true)
                loadUrl(url)
            }
        } else {
            loadUrl(url)
        }
    }

    fun initWebView(useSystemWebView: Boolean) {
        if (useSystemWebView) {
            mSysWebView = MyWebView(mContext)
            configWebViewSys(mSysWebView!!)
        } else {
            mXwalkWebView = MyXWalkView(mContext)
            configWebViewX5(mXwalkWebView!!)
        }
    }

    fun loadUrl(url: String) {
        if (!isAdded) return
        requireActivity().runOnUiThread(object : Runnable {
            override fun run() {
                val xwalkView = mXwalkWebView
                if (xwalkView != null) {
                    xwalkView.stopLoading()
                    if (webUserAgent != null) {
                        xwalkView.getSettings().setUserAgentString(webUserAgent!!)
                    }
                    //xwalkView.clearCache(true);
                    val headers = webHeaderMap
                    if (headers != null) {
                        xwalkView.loadUrl(url, headers)
                    } else {
                        xwalkView.loadUrl(url)
                    }
                }
                val sysWebView = mSysWebView
                if (sysWebView != null) {
                    sysWebView.stopLoading()
                    if (webUserAgent != null) {
                        sysWebView.getSettings().setUserAgentString(webUserAgent!!)
                    }
                    //sysWebView.clearCache(true);
                    val headers = webHeaderMap
                    if (headers != null) {
                        sysWebView.loadUrl(url, headers)
                    } else {
                        sysWebView.loadUrl(url)
                    }
                }
            }
        })
    }

    fun stopLoadWebView(destroy: Boolean) {
        if (mActivity == null) return
        if (!isAdded) return
        requireActivity().runOnUiThread(object : Runnable {
            override fun run() {
                val xwalkView = mXwalkWebView
                if (xwalkView != null) {
                    xwalkView.stopLoading()
                    xwalkView.loadUrl("about:blank")
                    if (destroy) {
                        xwalkView.clearCache(true)
                        xwalkView.removeAllViews()
                        xwalkView.onDestroy()
                        mXwalkWebView = null
                    }
                }
                val sysWebView = mSysWebView
                if (sysWebView != null) {
                    sysWebView.stopLoading()
                    sysWebView.loadUrl("about:blank")
                    if (destroy) {
                        sysWebView.clearCache(true)
                        sysWebView.removeAllViews()
                        sysWebView.destroy()
                        mSysWebView = null
                    }
                }
            }
        })
    }

    fun checkVideoFormat(url: String): Boolean {
        try {
            if (url.contains("url=http") || url.contains(".html")) {
                return false
            }
            if (sourceBean!!.type == 3) {
                val sp = ApiConfig.get().getCSP(sourceBean)
                if (sp != null && sp.manualVideoCheck()) {
                    return sp.isVideoFormat(url)
                }
            }
            return VideoParseRuler.checkIsVideoForParse(webUrl, url)
        } catch (e: Exception) {
            return false
        }
    }

    inner class MyWebView(context: Context) : WebView(context) {
        override fun setOverScrollMode(mode: Int) {
            super.setOverScrollMode(mode)
            if (mContext is Activity) AutoSize.autoConvertDensityOfCustomAdapt(mContext as Activity, this@PlayFragment)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            return false
        }
    }

    inner class MyXWalkView(context: Context) : XWalkView(context) {
        override fun setOverScrollMode(mode: Int) {
            super.setOverScrollMode(mode)
            if (mContext is Activity) AutoSize.autoConvertDensityOfCustomAdapt(mContext as Activity, this@PlayFragment)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            return false
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configWebViewSys(webView: WebView?) {
        if (webView == null) {
            return
        }
        val layoutParams = if (Hawk.get(HawkConfig.DEBUG_OPEN, false)) {
            ViewGroup.LayoutParams(800, 400)
        } else {
            ViewGroup.LayoutParams(1, 1)
        }
        webView.setFocusable(false)
        webView.setFocusableInTouchMode(false)
        webView.clearFocus()
        webView.setOverScrollMode(View.OVER_SCROLL_ALWAYS)
        if (!isAdded) return
        requireActivity().addContentView(webView, layoutParams)
        /* 添加webView配置 */
        val settings = webView.getSettings()
        settings.setNeedInitialFocus(false)
        settings.setAllowContentAccess(true)
        settings.setAllowFileAccess(true)
        settings.setAllowUniversalAccessFromFileURLs(true)
        settings.setAllowFileAccessFromFileURLs(true)
        settings.setDatabaseEnabled(true)
        settings.setDomStorageEnabled(true)
        settings.setJavaScriptEnabled(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            settings.setMediaPlaybackRequiresUserGesture(false)
        }
        if (Hawk.get(HawkConfig.DEBUG_OPEN, false)) {
            settings.setBlockNetworkImage(false)
        } else {
            settings.setBlockNetworkImage(true)
        }
        settings.setUseWideViewPort(true)
        settings.setDomStorageEnabled(true)
        settings.setJavaScriptCanOpenWindowsAutomatically(true)
        settings.setSupportMultipleWindows(false)
        settings.setLoadWithOverviewMode(true)
        settings.setBuiltInZoomControls(true)
        settings.setSupportZoom(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW)
        }
//        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT)
        /* 添加webView配置 */
        //设置编码
        settings.setDefaultTextEncodingName("utf-8")
        settings.setUserAgentString(webView.getSettings().getUserAgentString())
//         settings.setUserAgentString(ANDROID_UA);

        webView.setWebChromeClient(object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                return false
            }

            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                return true
            }

            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
                return true
            }

            override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String, result: JsPromptResult): Boolean {
                return true
            }
        })
        val mSysWebClient = SysWebClient()
        webView.setWebViewClient(mSysWebClient)
        webView.setBackgroundColor(Color.BLACK)
    }

    private inner class SysWebClient : WebViewClient() {

        @SuppressLint("WebViewClientOnReceivedSslError")
        override fun onReceivedSslError(webView: WebView, sslErrorHandler: SslErrorHandler, sslError: SslError) {
            sslErrorHandler.proceed()
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            return false
        }

        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
            return false
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
        }

        override fun onPageFinished(view: WebView, url: String) {
            super.onPageFinished(view, url)
            LOG.i("echo-onPageFinished url:$url")
            if (url != "about:blank") {
                sourceBean?.let { mController!!.evaluateScript(it, url, view, null) }
            }
        }

        fun checkIsVideo(url: String, headers: HashMap<String, String>): WebResourceResponse? {
            if (url.endsWith("/favicon.ico")) {
                if (url.startsWith("http://127.0.0.1")) {
                    return WebResourceResponse("image/x-icon", "UTF-8", null)
                }
                return null
            }

            val isFilter = VideoParseRuler.isFilter(webUrl, url)
            if (isFilter) {
                LOG.i("shouldInterceptLoadRequest filter:$url")
                return null
            }

            val ad: Boolean
            if (!loadedUrls.containsKey(url)) {
                ad = AdBlocker.isAd(url)
                loadedUrls[url] = ad
            } else {
                ad = loadedUrls[url] == true
            }

            if (!ad) {
                if (checkVideoFormat(url)) {
                    loadFoundVideoUrls.add(url)
                    loadFoundVideoUrlsHeader[url] = headers
                    LOG.i("echo-loadFoundVideoUrl:$url")
                    if (loadFoundCount.incrementAndGet() == 1) {
                        stopLoadWebView(false)
                        SuperParse.stopJsonJx()
                        val foundUrl = loadFoundVideoUrls.poll()!!
                        mHandler.removeMessages(MSG_PARSE_TIMEOUT)
                        val cookie = CookieManager.getInstance().getCookie(foundUrl)
                        if (!TextUtils.isEmpty(cookie)) headers["Cookie"] = " $cookie"//携带cookie
                        playUrl(foundUrl, headers)
                    }
                }
            }

            return if (ad || loadFoundCount.get() > 0) AdBlocker.createEmptyResource() else null
        }

        override fun shouldInterceptRequest(view: WebView, url: String): WebResourceResponse? {
//            WebResourceResponse response = checkIsVideo(url, new HashMap<>());
            return null
        }

        @TargetApi(Build.VERSION_CODES.LOLLIPOP)
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            LOG.i("echo-shouldInterceptRequest url:$url")
            val webHeaders = HashMap<String, String>()
            val hds = request.requestHeaders
            if (hds != null && hds.keys.size > 0) {
                for (k in hds.keys) {
                    if (k.equals("user-agent", ignoreCase = true) ||
                        k.equals("referer", ignoreCase = true) ||
                        k.equals("origin", ignoreCase = true)) {
                        webHeaders[k] = " " + hds[k]
                    }
                }
            }
            return checkIsVideo(url, webHeaders)
        }

        override fun onLoadResource(webView: WebView, url: String) {
            super.onLoadResource(webView, url)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configWebViewX5(webView: XWalkView?) {
        if (webView == null) {
            return
        }
        val layoutParams = if (Hawk.get(HawkConfig.DEBUG_OPEN, false)) {
            ViewGroup.LayoutParams(800, 400)
        } else {
            ViewGroup.LayoutParams(1, 1)
        }
        webView.setFocusable(false)
        webView.setFocusableInTouchMode(false)
        webView.clearFocus()
        webView.setOverScrollMode(View.OVER_SCROLL_ALWAYS)
        if (!isAdded) return
        requireActivity().addContentView(webView, layoutParams)
        /* 添加webView配置 */
        val settings: XWalkSettings = webView.getSettings()
        settings.setAllowContentAccess(true)
        settings.setAllowFileAccess(true)
        settings.setAllowUniversalAccessFromFileURLs(true)
        settings.setAllowFileAccessFromFileURLs(true)
        settings.setDatabaseEnabled(true)
        settings.setDomStorageEnabled(true)
        settings.setJavaScriptEnabled(true)

        if (Hawk.get(HawkConfig.DEBUG_OPEN, false)) {
            settings.setBlockNetworkImage(false)
        } else {
            settings.setBlockNetworkImage(true)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            settings.setMediaPlaybackRequiresUserGesture(false)
        }
        settings.setUseWideViewPort(true)
        settings.setDomStorageEnabled(true)
        settings.setJavaScriptCanOpenWindowsAutomatically(true)
        settings.setSupportMultipleWindows(false)
        settings.setLoadWithOverviewMode(true)
        settings.setBuiltInZoomControls(true)
        settings.setSupportZoom(false)
//        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT)
        // settings.setUserAgentString(ANDROID_UA);

        webView.setBackgroundColor(Color.BLACK)
        webView.setUIClient(object : XWalkUIClient(webView) {
            override fun onConsoleMessage(view: XWalkView, message: String, lineNumber: Int, sourceId: String, messageType: XWalkUIClient.ConsoleMessageType): Boolean {
                return false
            }

            override fun onJsAlert(view: XWalkView, url: String, message: String, result: XWalkJavascriptResult): Boolean {
                return true
            }

            override fun onJsConfirm(view: XWalkView, url: String, message: String, result: XWalkJavascriptResult): Boolean {
                return true
            }

            override fun onJsPrompt(view: XWalkView, url: String, message: String, defaultValue: String, result: XWalkJavascriptResult): Boolean {
                return true
            }
        })
        val mX5WebClient = XWalkWebClient(webView)
        webView.setResourceClient(mX5WebClient)
    }

    private inner class XWalkWebClient(view: XWalkView) : XWalkResourceClient(view) {

        override fun onDocumentLoadedInFrame(view: XWalkView, frameId: Long) {
            super.onDocumentLoadedInFrame(view, frameId)
        }

        override fun onLoadStarted(view: XWalkView, url: String) {
            super.onLoadStarted(view, url)
        }

        override fun onLoadFinished(view: XWalkView, url: String) {
            super.onLoadFinished(view, url)
            LOG.i("echo-onLoadFinished url:$url")
            if (url != "about:blank") {
                sourceBean?.let { mController!!.evaluateScript(it, url, null, view) }
            }
        }

        override fun onProgressChanged(view: XWalkView, progressInPercent: Int) {
            super.onProgressChanged(view, progressInPercent)
        }

        override fun shouldInterceptLoadRequest(view: XWalkView, request: XWalkWebResourceRequest): XWalkWebResourceResponse? {
            val url = request.url.toString()
            LOG.i("echo-shouldInterceptLoadRequest url:$url")
            // suppress favicon requests as we don't display them anywhere
            if (url.endsWith("/favicon.ico")) {
                if (url.startsWith("http://127.0.0.1")) {
                    return createXWalkWebResourceResponse("image/x-icon", "UTF-8", null)
                }
                return null
            }

            val isFilter = VideoParseRuler.isFilter(webUrl, url)
            if (isFilter) {
                LOG.i("shouldInterceptLoadRequest filter:$url")
                return null
            }

            val ad: Boolean
            if (!loadedUrls.containsKey(url)) {
                ad = AdBlocker.isAd(url)
                loadedUrls[url] = ad
            } else {
                ad = loadedUrls[url] == true
            }
            if (!ad) {
                if (checkVideoFormat(url)) {
                    val webHeaders = HashMap<String, String>()
                    val hds = request.requestHeaders
                    if (hds != null && hds.keys.size > 0) {
                        for (k in hds.keys) {
                            if (k.equals("user-agent", ignoreCase = true) ||
                                k.equals("referer", ignoreCase = true) ||
                                k.equals("origin", ignoreCase = true)) {
                                webHeaders[k] = " " + hds[k]
                            }
                        }
                    }
                    loadFoundVideoUrls.add(url)
                    loadFoundVideoUrlsHeader[url] = webHeaders
                    LOG.i("echo-loadFoundVideoUrl:$url")
                    if (loadFoundCount.incrementAndGet() == 1) {
                        stopLoadWebView(false)
                        SuperParse.stopJsonJx()
                        mHandler.removeMessages(MSG_PARSE_TIMEOUT)
                        val foundUrl = loadFoundVideoUrls.poll()!!
                        val cookie = CookieManager.getInstance().getCookie(foundUrl)
                        if (!TextUtils.isEmpty(cookie)) webHeaders["Cookie"] = " $cookie"//携带cookie
                        playUrl(foundUrl, webHeaders)
                    }
                }
            }
            return if (ad || loadFoundCount.get() > 0) {
                createXWalkWebResourceResponse("text/plain", "utf-8", ByteArrayInputStream("".toByteArray()))
            } else {
                null
            }
        }

        override fun shouldOverrideUrlLoading(view: XWalkView, s: String): Boolean {
            return false
        }

        override fun onReceivedSslError(view: XWalkView, callback: ValueCallback<Boolean>, error: SslError) {
            callback.onReceiveValue(true)
        }
    }
}
