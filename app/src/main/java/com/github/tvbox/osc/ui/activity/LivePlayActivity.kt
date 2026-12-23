package com.github.tvbox.osc.ui.activity

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Base64
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.catvod.crawler.Spider
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.Epginfo
import com.github.tvbox.osc.bean.LiveChannelGroup
import com.github.tvbox.osc.bean.LiveChannelItem
import com.github.tvbox.osc.bean.LiveDayListGroup
import com.github.tvbox.osc.bean.LiveEpgDate
import com.github.tvbox.osc.bean.LivePlayerManager
import com.github.tvbox.osc.bean.LiveSettingGroup
import com.github.tvbox.osc.bean.LiveSettingItem
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.PipController
import com.github.tvbox.osc.player.PlayerOrientation
import com.github.tvbox.osc.player.controller.LiveController
import com.github.tvbox.osc.ui.component.BlinkButton
import com.github.tvbox.osc.ui.component.BlinkButtonStyle
import com.github.tvbox.osc.ui.component.BlinkChip
import com.github.tvbox.osc.ui.component.BlinkComponent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.github.tvbox.osc.ui.component.BlinkProgressBar
import com.github.tvbox.osc.ui.component.EmptyState
import com.github.tvbox.osc.ui.component.GlassSurface
import com.github.tvbox.osc.ui.component.Tag
import com.github.tvbox.osc.ui.component.WebLiveChannel
import com.github.tvbox.osc.ui.component.WebLiveStage
import com.github.tvbox.osc.ui.component.WebViewLiveController
import com.github.tvbox.osc.ui.component.isWebLiveUrl
import com.github.tvbox.osc.ui.dialog.LivePasswordDialog
import com.github.tvbox.osc.ui.theme.MediaColors as BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.ui.theme.ThemeBackdrop
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.EpgUtil
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.ImgUtil
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.OkGoHelper
import com.github.tvbox.osc.util.PlayerHelper
import com.github.tvbox.osc.util.live.TxtSubscribe
import com.google.gson.JsonArray
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import com.google.gson.JsonObject
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import org.xml.sax.InputSource
import xyz.doikki.videoplayer.exo.ExoMediaSourceHelper
import xyz.doikki.videoplayer.player.AbstractPlayer
import xyz.doikki.videoplayer.player.VideoView
import xyz.doikki.videoplayer.util.PlayerUtils
import java.io.StringReader
import java.net.URLEncoder
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Calendar
import java.util.Date
import java.util.HashMap
import java.util.Hashtable
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.regex.Matcher
import java.util.regex.Pattern
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 电视直播播放页（Kotlin + Jetpack Compose）。
 *
 * 播放内核仍使用 [VideoView]（View 体系，通过 AndroidView 承载），
 * 其余界面（信息条、频道面板、节目单面板、设置面板、时移控制条、换台快照等）全部为 Compose。
 */
class LivePlayActivity : ComposeActivity(), PipController.PipHost {

    override fun edgeToEdge(): Boolean = false

    companion object {
        private const val PANEL_NONE = 0
        private const val PANEL_CHANNEL = 1
        private const val PANEL_EPG = 2
        private const val PANEL_SETTING = 3

        private const val EPG_LOAD_DELAY = 1200L
        private const val RESOLUTION_INFO_MAX_RETRY = 10
        private const val RESOLUTION_INFO_RETRY_DELAY = 300L
        private const val POST_TIMEOUT = 6000L
        private const val LONG_PRESS_DELAY = 800L
        private const val CONTROLS_HIDE_DELAY = 3500L
        private const val DEFAULT_EPG_ADDRESS = "http://epg.51zmt.top:8000/api/diyp/?ch={name}&date={date}"
        private val CATCHUP_TOKEN_PATTERN = Pattern.compile("(\\$?\\{[^}]*\\})")
        private val CATCHUP_TAG_PATTERN = Pattern.compile("\\{([^}]*)\\}")

        @JvmField
        var context: Context? = null

        @JvmField
        var currentChannelGroupIndex = 0

        @JvmField
        var formatDate: SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd")

        @JvmField
        var formatDate1: SimpleDateFormat = SimpleDateFormat("MM-dd")

        @JvmField
        var day: String = formatDate.format(Date())

        @JvmField
        var nowday: Date = Date()

        @JvmField
        var playUrl: String? = null

        // 时移时间差值（回看总时长，单位秒）
        private var shiyi_time_c = 0

        @JvmStatic
        fun getTime(startTime: String, endTime: String): Long {
            val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
            var eTime = 0L
            try {
                eTime = df.parse(endTime)?.time ?: 0L
            } catch (e: ParseException) {
                e.printStackTrace()
            }
            var sTime = 0L
            try {
                sTime = df.parse(startTime)?.time ?: 0L
            } catch (e: ParseException) {
                e.printStackTrace()
            }
            return (eTime - sTime) / 1000
        }
    }

    // ================= Compose 状态 =================

    private var panelState by mutableStateOf(PANEL_NONE)
    private var channelGroups by mutableStateOf<List<LiveChannelGroup>>(emptyList())
    private var channelList by mutableStateOf<List<LiveChannelItem>>(emptyList())
    private var selectedGroupIndex by mutableStateOf(-1)
    private var focusedGroupIndex by mutableStateOf(-1)
    private var selectedChannelIndex by mutableStateOf(-1)
    private var focusedChannelIndex by mutableStateOf(-1)
    private var channelPanelZone by mutableStateOf(1)
    // 网页直播（webview:// / video://）
    private var webLiveActive by mutableStateOf(false)
    private var webController by mutableStateOf<WebViewLiveController?>(null)

    private var epgList by mutableStateOf<List<Epginfo>>(emptyList())
    private var epgDates by mutableStateOf<List<LiveEpgDate>>(emptyList())
    private var selectedEpgDateIndex by mutableStateOf(0)
    private var selectedEpgIndex by mutableStateOf(-1)
    private var focusedEpgIndex by mutableStateOf(-1)
    private var epgPanelZone by mutableStateOf(1)
    private var epgCanBack by mutableStateOf(false)
    private var epgLoading by mutableStateOf(false)
    private var shiyiEpgIndex by mutableStateOf(-1)
    private var shiyiEpgDate by mutableStateOf<String?>(null)
    private var shiyiActive by mutableStateOf(false)

    private var settingGroups by mutableStateOf<List<LiveSettingGroup>>(emptyList())
    private var settingItems by mutableStateOf<List<LiveSettingItem>>(emptyList())
    private var selectedSettingGroupIndex by mutableStateOf(-1)
    private var focusedSettingGroupIndex by mutableStateOf(-1)
    private var selectedSettingItemIndex by mutableStateOf(-1)
    private var focusedSettingItemIndex by mutableStateOf(-1)
    private var settingPanelZone by mutableStateOf(0)

    private var loadingLive by mutableStateOf(false)
    private var emptyLive by mutableStateOf(false)

    private var channelNumText by mutableStateOf("")
    private var channelNameText by mutableStateOf("")
    private var sourceText by mutableStateOf("")
    private var curEpgTimeText by mutableStateOf("暂无信息")
    private var curEpgNameText by mutableStateOf("精彩节目")
    private var nextEpgTimeText by mutableStateOf("暂无信息")
    private var nextEpgNameText by mutableStateOf("暂无节目预告信息")
    private var channelLogoUrl by mutableStateOf("")

    private var epgBarVisible by mutableStateOf(false)
    private var netSpeedText by mutableStateOf("")
    private var clockText by mutableStateOf("")
    private var resolutionText by mutableStateOf("")
    private var topStatusVisible by mutableStateOf(false)
    private var batteryLevel by mutableStateOf(-1)
    private var liveFullscreen by mutableStateOf(false)
    private var controlsVisible by mutableStateOf(true)
    private var fullscreenSettingsOpen by mutableStateOf(false)
    private var fullscreenChannelsOpen by mutableStateOf(false)

    private var showChannelNo by mutableStateOf(false)
    private var channelNoText by mutableStateOf("")
    private var showSnapshot by mutableStateOf(false)
    private var snapshotBitmap by mutableStateOf<Bitmap?>(null)

    private var showTimeshiftBar by mutableStateOf(false)
    private var playing by mutableStateOf(false)
    /** 画中画模式：隐藏全部控制层，只显示视频画面 */
    private var pipMode by mutableStateOf(false)
    /** 离开应用后延迟确认是否进入画中画，未进入再暂停 */
    private var pipPausePending: Runnable? = null
    private var timeshiftDuration by mutableStateOf(0)
    private var timeshiftPosition by mutableStateOf(0)
    private var timeshiftSliderValue by mutableStateOf(0f)
    private var sliderDragging = false

    // ================= 业务字段 =================

    private var mVideoView: VideoView<AbstractPlayer>? = null
    private val handler = Handler(Looper.getMainLooper())
    private val mmHandler = Handler(Looper.getMainLooper())

    private var resolutionInfoRetryCount = 0
    private var resolutionInfoPending = false
    private var exitingLivePlay = false
    /** 本次 onResume 后是否进入过画中画，用于识别画中画窗口被系统关闭 */
    private var pipActiveSinceResume = false

    private val liveChannelGroupList = ArrayList<LiveChannelGroup>()
    private var liveSettingGroupList: List<LiveSettingGroup> = emptyList()
    private var currentLiveChannelIndex = -1
    private var currentLiveLookBackIndex = -1
    private var currentLiveChangeSourceTimes = 0
    private var allowLiveSwitchPlayer = true
    private var currentLiveChannelItem: LiveChannelItem? = null
    private var pendingLiveRefreshChannelName: String? = null
    private var pendingLiveRefreshSourceIndex = -1
    private var refreshingLiveChannelList = false
    private var liveConfigRequestId = 0
    private val livePlayerManager = LivePlayerManager()
    private val channelGroupPasswordConfirmed = ArrayList<Int>()

    // EPG
    private var channel_Name: LiveChannelItem? = null
    private val hsEpg = Hashtable<String, ArrayList<Epginfo>>()
    private var epgdata: List<Epginfo> = emptyList()
    private var firstLiveEpgLoad = true
    private var epgStringAddress = ""
    private var catchup: JsonObject? = null
    private var logoUrl: String? = null
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd")
    private val liveDayList = ArrayList<LiveDayListGroup>()

    private var isSHIYI = false
    private var isBack by mutableStateOf(false)

    private var mLastChannelGroupIndex = -1
    private var mLastChannelList: List<LiveChannelItem> = emptyList()
    private var loadingLiveConfigOnEnter = false
    private var selectedChannelNumber = 0
    private var mLongPressRunnable: Runnable? = null

    // ================= 生命周期 =================

    /** 竖屏直播页显示上下系统栏，进入横屏全屏播放后沉浸隐藏 */
    override fun isImmersiveMode(): Boolean = liveFullscreen

    override fun init() {
        context = this
        epgStringAddress = getConfiguredEpgAddress()
        Hawk.put(HawkConfig.NOW_DATE, formatDate.format(Date()))
        day = formatDate.format(Date())
        nowday = Date()
        initEpgDateView()
        initDayList()
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this)
        }
        super.init()
        PipController.register(this)
        refreshPipParams()
        handler.post { startLiveInit(0) }
    }

    private fun startLiveInit(retry: Int) {
        if (mVideoView == null) {
            // Compose 首次组合尚未创建播放器时稍后重试
            if (retry < 30) handler.postDelayed({ startLiveInit(retry + 1) }, 30)
            return
        }
        initLiveChannelList()
        initLiveSettingGroupList()
        Hawk.put(HawkConfig.PLAYER_IS_LIVE, true)
    }

    override fun onResume() {
        super.onResume()
        exitingLivePlay = false
        pipActiveSinceResume = false
        pipPausePending?.let { handler.removeCallbacks(it) }
        pipPausePending = null
        if (pipMode && !PipController.isInPip(this)) onPipModeChanged(false)
        PipController.register(this)
        if (webLiveActive) webController?.resume() else mVideoView?.resume()
        registerBatteryReceiver()
        if (!pipMode) showPlayerControls()
        refreshPipParams()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(batteryReceiver)
        } catch (ignored: Throwable) {
        }
        if (webLiveActive) {
            if (!PipController.isInPip(this)) webController?.pause()
            return
        }
        if (exitingLivePlay || PipController.isInPip(this)) return
        // 预期会进入画中画时，延迟确认是否已进入，未进入再暂停
        if (isPipPlaybackActive() && PipController.isEnterExpected(this)) {
            val pending = Runnable {
                pipPausePending = null
                if (isFinishing || isDestroyed || PipController.isInPip(this)) return@Runnable
                mVideoView?.pause()
            }
            pipPausePending?.let { handler.removeCallbacks(it) }
            pipPausePending = pending
            handler.postDelayed(pending, 800L)
            return
        }
        mVideoView?.pause()
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) {
                batteryLevel = (level * 100 / scale).coerceIn(0, 100)
            }
        }
    }

    private fun registerBatteryReceiver() {
        try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(batteryReceiver, filter)
            }
        } catch (ignored: Throwable) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        PipController.unregister(this)
        pipPausePending?.let { handler.removeCallbacks(it) }
        pipPausePending = null
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this)
        }
        Hawk.put(HawkConfig.PLAYER_IS_LIVE, false)
        hideSwitchChannelSnapshot()
        stopWebLive()
        mVideoView?.release()
        mVideoView = null
        handler.removeCallbacks(mLoadEpgRun)
        handler.removeCallbacks(mUpdateResolutionInfoRun)
        handler.removeCallbacks(mHideResolutionInfoRun)
        handler.removeCallbacks(mUpdateTimeRun)
        handler.removeCallbacks(mUpdateNetSpeedRun)
        handler.removeCallbacks(mConnectTimeoutChangeSourceRun)
        handler.removeCallbacks(mHidePanelRun)
        handler.removeCallbacks(mHideSettingLayoutRun)
        handler.removeCallbacks(mHideEpgBarRun)
        handler.removeCallbacks(mHideTimeshiftRun)
        handler.removeCallbacks(mPlaySelectedChannel)
        handler.removeCallbacks(mTimeshiftTickRun)
        handler.removeCallbacks(mHideControlsRun)
        mLongPressRunnable?.let { mmHandler.removeCallbacks(it) }
    }

    // ================= 画中画 =================

    override val pipActivity: Activity
        get() = this

    private fun refreshPipParams() {
        PipController.updateParams(this)
    }

    private fun isPipPlaybackActive(): Boolean {
        if (webLiveActive) return false
        val vv = mVideoView ?: return false
        if (vv.isPlaying) return true
        val state = vv.currentPlayState
        return state == VideoView.STATE_PREPARED ||
            state == VideoView.STATE_BUFFERED ||
            state == VideoView.STATE_BUFFERING
    }

    override fun isPipPlaying(): Boolean = isPipPlaybackActive()

    override fun togglePipPlayPause() {
        val vv = mVideoView ?: return
        if (vv.isPlaying) {
            vv.pause()
        } else {
            vv.start()
        }
        playing = mVideoView?.isPlaying == true
        refreshPipParams()
    }

    override fun closeFromPip() {
        exitingLivePlay = true
        pipActiveSinceResume = false
        if (webLiveActive) webController?.pause() else mVideoView?.pause()
        finish()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || !pipActiveSinceResume) return
        if (!isFinishing && !isDestroyed && PipController.isInPip(this)) return
        pipActiveSinceResume = false
        exitingLivePlay = true
        pipPausePending?.let { handler.removeCallbacks(it) }
        pipPausePending = null
        if (webLiveActive) webController?.pause() else mVideoView?.pause()
    }

    override fun pipAspectRatio(): Float {
        val size = mVideoView?.videoSize
        if (size != null && size.size >= 2 && size[0] > 0 && size[1] > 0) {
            return size[0].toFloat() / size[1].toFloat()
        }
        return 16f / 9f
    }

    override fun pipSourceRectHint(): Rect? {
        val vv = mVideoView ?: return null
        val rect = Rect()
        return if (vv.getGlobalVisibleRect(rect) && !rect.isEmpty) rect else null
    }

    override fun onPipModeChanged(isInPip: Boolean) {
        pipMode = isInPip
        if (isInPip) pipActiveSinceResume = true
        if (isInPip) {
            fullscreenSettingsOpen = false
            fullscreenChannelsOpen = false
            showTimeshiftBar = false
            epgBarVisible = false
            controlsVisible = false
            handler.removeCallbacks(mHideControlsRun)
            handler.removeCallbacks(mHideTimeshiftRun)
            handler.removeCallbacks(mHideEpgBarRun)
        } else {
            refreshPipParams()
            showPlayerControls()
            window.decorView.postDelayed({
                if (!isFinishing && !isDestroyed && !PipController.isInPip(this) &&
                    lifecycle.currentState != Lifecycle.State.RESUMED
                ) {
                    exitingLivePlay = true
                    pipPausePending?.let { handler.removeCallbacks(it) }
                    pipPausePending = null
                    if (webLiveActive) webController?.pause() else mVideoView?.pause()
                }
            }, 350L)
        }
    }

    private fun enterPipMode() {
        if (PipController.isInPip(this)) return
        if (webLiveActive) {
            Toast.makeText(this, "网页直播暂不支持画中画", Toast.LENGTH_SHORT).show()
            return
        }
        if (!PipController.isSupported(this)) {
            Toast.makeText(this, "当前设备不支持画中画", Toast.LENGTH_SHORT).show()
            return
        }
        if (mVideoView?.currentPlayState == VideoView.STATE_IDLE) {
            Toast.makeText(this, "当前没有可播放的频道", Toast.LENGTH_SHORT).show()
            return
        }
        if (!PipController.enter(this)) {
            Toast.makeText(this, "无法进入画中画", Toast.LENGTH_SHORT).show()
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
        if (liveFullscreen) {
            if (fullscreenChannelsOpen) {
                fullscreenChannelsOpen = false
                showPlayerControls()
            } else if (fullscreenSettingsOpen) {
                fullscreenSettingsOpen = false
                showPlayerControls()
            } else {
                toggleLiveFullscreen()
            }
            return
        }
        if (panelState != PANEL_NONE) {
            closePanel()
            return
        }
        if (showTimeshiftBar) {
            showProgressBars(false)
            return
        }
        if (isBack) {
            isBack = false
            playPreSource()
            return
        }
        handler.removeCallbacks(mConnectTimeoutChangeSourceRun)
        handler.removeCallbacks(mUpdateNetSpeedRun)
        exitingLivePlay = true
        super.onBackPressed()
    }

    // ================= 定时任务 =================

    private val mLoadEpgRun = Runnable {
        if (channel_Name != null && epgDates.isNotEmpty() && selectedEpgDateIndex >= 0) {
            getEpg(Date())
        }
    }

    private val mHidePanelRun = Runnable {
        if (panelState == PANEL_CHANNEL || panelState == PANEL_EPG) {
            panelState = PANEL_NONE
            updateTopStatusVisibility()
        }
    }

    private val mHideSettingLayoutRun = Runnable {
        if (panelState == PANEL_SETTING) {
            panelState = PANEL_NONE
            selectedSettingGroupIndex = -1
            updateTopStatusVisibility()
        }
    }

    private val mHideEpgBarRun = Runnable {
        epgBarVisible = false
        updateTopStatusVisibility()
    }

    private val mHideTimeshiftRun = Runnable {
        showTimeshiftBar = false
        updateTopStatusVisibility()
    }

    private fun schedulePanelHide() {
        // 手机布局下底部列表常驻，不再定时自动关闭
        handler.removeCallbacks(mHidePanelRun)
    }

    private fun scheduleSettingHide() {
        handler.removeCallbacks(mHideSettingLayoutRun)
    }

    private fun scheduleEpgBarHide() {
        handler.removeCallbacks(mHideEpgBarRun)
        handler.postDelayed(mHideEpgBarRun, POST_TIMEOUT)
    }

    private fun scheduleTimeshiftHide() {
        handler.removeCallbacks(mHideTimeshiftRun)
        handler.postDelayed(mHideTimeshiftRun, POST_TIMEOUT)
    }

    private val mTimeshiftTickRun = object : Runnable {
        override fun run() {
            val vv = mVideoView
            if (vv != null) {
                val pos = PlayerUtils.safeTimeMs(vv.currentPosition)
                timeshiftPosition = pos
                if (!sliderDragging) {
                    timeshiftSliderValue = if (timeshiftDuration > 0) pos.toFloat() / timeshiftDuration.toFloat() else 0f
                }
                playing = vv.isPlaying
            }
            if (showTimeshiftBar) handler.postDelayed(this, 1000)
        }
    }

    private val mPlaySelectedChannel = Runnable {
        val channelNumber = selectedChannelNumber
        selectedChannelNumber = 0
        var currentTotal = 0
        var groupIndex = 0
        var channelIndex = -1
        for (group in liveChannelGroupList) {
            val groupChannelCount = group.liveChannels?.size ?: 0
            if (currentTotal + groupChannelCount >= channelNumber) {
                channelIndex = channelNumber - currentTotal - 1
                break
            }
            currentTotal += groupChannelCount
            groupIndex++
        }
        showChannelNo = false
        channelNoText = ""
        if (channelIndex >= 0) {
            loadChannelGroupDataAndPlay(groupIndex, channelIndex)
        } else {
            playChannel(currentChannelGroupIndex, currentLiveChannelIndex, false)
        }
    }

    private val mUpdateTimeRun = object : Runnable {
        override fun run() {
            clockText = SimpleDateFormat("HH:mm").format(Date())
            handler.postDelayed(this, 1000)
        }
    }

    private val mUpdateNetSpeedRun = object : Runnable {
        override fun run() {
            val vv = mVideoView ?: return
            netSpeedText = PlayerHelper.getDisplaySpeedBps(vv.tcpSpeed, true)
            handler.postDelayed(this, 1000)
        }
    }

    private val mHideResolutionInfoRun = Runnable {
        resolutionText = ""
    }

    private val mUpdateResolutionInfoRun = object : Runnable {
        override fun run() {
            val vv = mVideoView ?: return
            if (vv.currentPlayState != VideoView.STATE_PREPARED
                && vv.currentPlayState != VideoView.STATE_BUFFERED
                && vv.currentPlayState != VideoView.STATE_PLAYING
            ) {
                retryOrHideResolutionInfo()
                return
            }
            val videoSize = vv.videoSize
            if (videoSize != null && videoSize.size >= 2 && videoSize[0] > 0 && videoSize[1] > 0) {
                updateResolutionText(videoSize[0], videoSize[1])
                return
            }
            retryOrHideResolutionInfo()
        }
    }

    // ================= EPG（拉取 / 解析 / 缓存） =================

    private fun getFirstPartBeforeSpace(str: String?): String? {
        if (str == null || str.isEmpty()) return str
        val spaceIndex = str.indexOf(' ')
        return if (spaceIndex == -1) str else str.substring(0, spaceIndex)
    }

    fun getEpg(date: Date) {
        val channel = channel_Name ?: return
        val channelName = channel.channelName ?: return
        val channelNameReal = normalizeEpgChannelName(getFirstPartBeforeSpace(channelName))
        val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd")
        dateTimeFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
        var epgTagName = channelNameReal
        val logo = logoUrl
        if (logo.isNullOrEmpty()) {
            val epgInfo = EpgUtil.getEpgInfo(channelNameReal)
            if (epgInfo != null && epgInfo.size > 1 && epgInfo[1].isNotEmpty()) {
                epgTagName = epgInfo[1]
            }
            updateChannelIcon(channelName, if (epgInfo == null) null else epgInfo[0])
        } else if (logo == "false") {
            updateChannelIcon(channelName, null)
        } else {
            updateChannelIcon(channelName, logo.replace("{name}", epgTagName))
        }
        val finalEpgTagName = epgTagName
        epgCanBack = currentLiveChannelItem?.include_back == true
        if (!hasEpgAddress()) {
            updateEpgPanelState(false)
            return
        }
        val epgQueryNames = buildEpgQueryNames(channelName, channelNameReal, finalEpgTagName)
        val url = buildEpgUrl(epgStringAddress, epgQueryNames[0], date, dateTimeFormat)
        val savedEpgKey = channelName + "_" + (epgDates.getOrNull(selectedEpgDateIndex)?.datePresented ?: "")
        val cached = hsEpg[savedEpgKey]
        if (cached != null) {
            showEpg(date, cached)
            showBottomEpg()
            return
        }
        updateEpgPanelState(false)
        requestEpg(url, date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, dateTimeFormat, 0)
    }

    private fun buildEpgUrl(address: String, epgTagName: String, date: Date, timeFormat: SimpleDateFormat): String {
        return if (address.contains("{name}") || address.contains("{date}")) {
            address.replace("{name}", encodeEpgParam(epgTagName)).replace("{date}", timeFormat.format(date))
        } else if (isXmlEpgAddress(address)) {
            address
        } else {
            address + (if (address.contains("?")) "&" else "?") + "ch=" + encodeEpgParam(epgTagName) + "&date=" + timeFormat.format(date)
        }
    }

    private fun encodeEpgParam(value: String?): String {
        return try {
            URLEncoder.encode(value ?: "", "UTF-8").replace("+", "%20")
        } catch (e: Exception) {
            value ?: ""
        }
    }

    private fun buildEpgQueryNames(channelName: String, channelNameReal: String, epgTagName: String): ArrayList<String> {
        val queryNames = ArrayList<String>()
        addEpgQueryName(queryNames, epgTagName)
        addEpgQueryName(queryNames, channelNameReal)
        addEpgQueryName(queryNames, normalizeEpgChannelName(getFirstPartBeforeSpace(channelName)))
        addEpgQueryName(queryNames, getFirstPartBeforeSpace(channelName))
        addEpgQueryName(queryNames, channelName)
        if (queryNames.isEmpty()) queryNames.add("")
        return queryNames
    }

    private fun addEpgQueryName(queryNames: ArrayList<String>, name: String?) {
        if (name == null) return
        val trimName = name.trim()
        if (trimName.isEmpty() || queryNames.contains(trimName)) return
        queryNames.add(trimName)
    }

    private fun getConfiguredEpgAddress(): String {
        val userEpgAddress: String? = Hawk.get(HawkConfig.EPG_URL, "")
        if (userEpgAddress != null && userEpgAddress.trim().length >= 5) return userEpgAddress.trim()
        return DEFAULT_EPG_ADDRESS
    }

    private fun hasEpgAddress(): Boolean {
        return epgStringAddress.trim().isNotEmpty()
    }

    private fun isTemplateEpgAddress(address: String?): Boolean {
        return address != null && (address.contains("{name}") || address.contains("{date}"))
    }

    private fun isXmlEpgAddress(address: String?): Boolean {
        if (address == null) return false
        var lowerAddress = address.toLowerCase(Locale.ROOT)
        val queryIndex = lowerAddress.indexOf('?')
        if (queryIndex >= 0) lowerAddress = lowerAddress.substring(0, queryIndex)
        return lowerAddress.endsWith(".xml")
    }

    private fun isXmlEpgResponse(response: String?): Boolean {
        if (response == null) return false
        val trimResponse = response.trim()
        return trimResponse.startsWith("<?xml") || trimResponse.startsWith("<tv") || trimResponse.contains("<programme")
    }

    private fun requestEpg(
        url: String,
        date: Date,
        channelNameReal: String,
        finalEpgTagName: String,
        savedEpgKey: String,
        epgQueryNames: ArrayList<String>,
        timeFormat: SimpleDateFormat,
        queryIndex: Int
    ) {
        val okClient: okhttp3.OkHttpClient =
            OkGoHelper.getDefaultClient() ?: com.github.catvod.net.OkHttp.client()
        epgLoading = true
        val request = okhttp3.Request.Builder().url(url).build()
        okClient.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                handler.post {
                    onEpgRequestFailure(date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, timeFormat, queryIndex)
                }
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                if (response.code() != 200) {
                    response.close()
                    handler.post {
                        onEpgRequestFailure(date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, timeFormat, queryIndex)
                    }
                    return
                }
                val body: String = try {
                    response.body()?.string() ?: ""
                } finally {
                    response.close()
                }
                handler.post {
                    onEpgRequestResponse(body, date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, timeFormat, queryIndex)
                }
            }
        })
    }

    private fun onEpgRequestFailure(
        date: Date,
        channelNameReal: String,
        finalEpgTagName: String,
        savedEpgKey: String,
        epgQueryNames: ArrayList<String>,
        timeFormat: SimpleDateFormat,
        queryIndex: Int
    ) {
        if (!isCurrentEpgRequest(savedEpgKey)) return
        if (requestNextEpgQueryName(date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, timeFormat, queryIndex)) return
        if (requestDefaultEpgOnFailure(date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, timeFormat, queryIndex)) return
        updateEpgPanelState(false)
    }

    private fun onEpgRequestResponse(
        paramString: String?,
        date: Date,
        channelNameReal: String,
        finalEpgTagName: String,
        savedEpgKey: String,
        epgQueryNames: ArrayList<String>,
        timeFormat: SimpleDateFormat,
        queryIndex: Int
    ) {
        if (!isCurrentEpgRequest(savedEpgKey)) return
        if (paramString == null || paramString.trim().isEmpty()) {
            updateEpgPanelState(false)
            return
        }
        LOG.i("echo-epgTagName:$channelNameReal")
        var arrayList = ArrayList<Epginfo>()
        try {
            if (isXmlEpgResponse(paramString)) {
                arrayList = parseXmlEpg(paramString, finalEpgTagName, date)
            } else if (paramString.contains("epg_data") || paramString.trim().startsWith("{")) {
                arrayList = parseJsonEpg(paramString, date)
            }
        } catch (jSONException: JSONException) {
            jSONException.printStackTrace()
        }
        if (arrayList.isEmpty() && requestNextEpgQueryName(date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, timeFormat, queryIndex)) {
            return
        }
        hsEpg[savedEpgKey] = arrayList
        if (!isCurrentEpgRequest(savedEpgKey)) return
        showEpg(date, arrayList)
        showBottomEpg()
    }

    private fun requestDefaultEpgOnFailure(
        date: Date,
        channelNameReal: String,
        finalEpgTagName: String,
        savedEpgKey: String,
        epgQueryNames: ArrayList<String>,
        timeFormat: SimpleDateFormat,
        queryIndex: Int
    ): Boolean {
        if (DEFAULT_EPG_ADDRESS == epgStringAddress || queryIndex >= epgQueryNames.size) return false
        val fallbackUrl = buildEpgUrl(DEFAULT_EPG_ADDRESS, epgQueryNames[0], date, timeFormat)
        LOG.i("echo-epg fallback default address")
        requestEpg(fallbackUrl, date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, timeFormat, epgQueryNames.size)
        return true
    }

    private fun requestNextEpgQueryName(
        date: Date,
        channelNameReal: String,
        finalEpgTagName: String,
        savedEpgKey: String,
        epgQueryNames: ArrayList<String>,
        timeFormat: SimpleDateFormat,
        queryIndex: Int
    ): Boolean {
        if (!isTemplateEpgAddress(epgStringAddress) || queryIndex + 1 >= epgQueryNames.size) return false
        val nextIndex = queryIndex + 1
        val nextUrl = buildEpgUrl(epgStringAddress, epgQueryNames[nextIndex], date, timeFormat)
        LOG.i("echo-epg retry query name:" + epgQueryNames[nextIndex])
        requestEpg(nextUrl, date, channelNameReal, finalEpgTagName, savedEpgKey, epgQueryNames, timeFormat, nextIndex)
        return true
    }

    private fun isCurrentEpgRequest(savedEpgKey: String): Boolean {
        val channel = channel_Name ?: return false
        if (selectedEpgDateIndex < 0) return false
        val currentEpgKey = (channel.channelName ?: "") + "_" + (epgDates.getOrNull(selectedEpgDateIndex)?.datePresented ?: "")
        return savedEpgKey == currentEpgKey
    }

    private fun hasCurrentEpgCache(): Boolean {
        val channel = channel_Name ?: return false
        if (selectedEpgDateIndex < 0) return false
        val currentEpgKey = (channel.channelName ?: "") + "_" + (epgDates.getOrNull(selectedEpgDateIndex)?.datePresented ?: "")
        return hsEpg.containsKey(currentEpgKey)
    }

    private fun parseJsonEpg(response: String, date: Date): ArrayList<Epginfo> {
        val epgList = ArrayList<Epginfo>()
        val jsonObject = JSONObject(response)
        val channelName = jsonObject.optString("channel_name", jsonObject.optString("channel", ""))
        if (isUnavailableEpgText(channelName)) return epgList
        val epgArray = findJsonEpgArray(jsonObject) ?: return epgList
        for (i in 0 until epgArray.length()) {
            val item = epgArray.optJSONObject(i) ?: continue
            val title = cleanEpgTitle(item.optString("title", item.optString("name", "")))
            if (TextUtils.isEmpty(title) || isUnavailableEpgText(title)) continue
            val startText = item.optString("start", item.optString("start_time", item.optString("starttime", "")))
            val endText = item.optString("end", item.optString("end_time", item.optString("endtime", "")))
            val startDate = parseJsonEpgDate(date, startText) ?: continue
            var endDate = parseJsonEpgDate(date, endText) ?: continue
            if (!endDate.after(startDate)) {
                endDate = Date(endDate.time + TimeUnit.DAYS.toMillis(1))
            }
            epgList.add(createXmlEpgInfo(date, title, startDate, endDate, epgList.size))
        }
        return epgList
    }

    private fun findJsonEpgArray(jsonObject: JSONObject): JSONArray? {
        jsonObject.optJSONArray("epg_data")?.let { return it }
        jsonObject.optJSONArray("data")?.let { return it }
        jsonObject.optJSONArray("list")?.let { return it }
        val dataObject = jsonObject.optJSONObject("data") ?: return null
        dataObject.optJSONArray("epg_data")?.let { return it }
        return dataObject.optJSONArray("list")
    }

    private fun parseJsonEpgDate(date: Date, timeText: String?): Date? {
        if (timeText == null || timeText.trim().isEmpty()) return null
        val trimText = timeText.trim()
        val fullPatterns = arrayOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm")
        for (pattern in fullPatterns) {
            try {
                val dateFormat = SimpleDateFormat(pattern, Locale.getDefault())
                dateFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
                return dateFormat.parse(trimText)
            } catch (ignored: ParseException) {
            }
        }
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        dayFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
        val dayText = dayFormat.format(date)
        val timePatterns = arrayOf("HH:mm:ss", "HH:mm")
        for (pattern in timePatterns) {
            try {
                val dateFormat = SimpleDateFormat("yyyy-MM-dd $pattern", Locale.getDefault())
                dateFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
                return dateFormat.parse("$dayText $trimText")
            } catch (ignored: ParseException) {
            }
        }
        return null
    }

    private fun cleanEpgTitle(title: String?): String {
        if (title == null) return ""
        return title.replace(" --免费使用", "").replace("--免费使用", "").trim()
    }

    private fun isUnavailableEpgText(text: String?): Boolean {
        return text != null && (text.contains("未提供") || text.contains("暂无"))
    }

    private fun normalizeEpgChannelName(channelName: String?): String {
        if (channelName == null) return ""
        val trimName = channelName.trim()
        val compactName = trimName.replace("-", "").replace(" ", "")
        val cctvMatcher = Pattern.compile("(?i)^(CCTV\\d+(?:\\+|K)?)(?:[\\u4e00-\\u9fa5].*|$)").matcher(compactName)
        if (cctvMatcher.matches()) return cctvMatcher.group(1).toUpperCase(Locale.ROOT)
        if (compactName.toUpperCase(Locale.ROOT).startsWith("CCTV")) return compactName.toUpperCase(Locale.ROOT)
        return trimName
    }

    private fun parseXmlEpg(xml: String, channelName: String, date: Date): ArrayList<Epginfo> {
        val epgList = ArrayList<Epginfo>()
        try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.setIgnoringComments(true)
            factory.setCoalescing(true)
            try {
                factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
                factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            } catch (ignored: Exception) {
            }
            val builder: DocumentBuilder = factory.newDocumentBuilder()
            builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            val document: Document = builder.parse(InputSource(StringReader(xml)))
            document.documentElement.normalize()

            val targetName = normalizeEpgChannelName(channelName)
            val channelIds = ArrayList<String>()
            val channelNodes: NodeList = document.getElementsByTagName("channel")
            for (i in 0 until channelNodes.length) {
                val channelNode: Node = channelNodes.item(i)
                if (channelNode.nodeType != Node.ELEMENT_NODE) continue
                val channelElement = channelNode as Element
                val channelId = channelElement.getAttribute("id")
                if (targetName == normalizeEpgChannelName(channelId)) {
                    channelIds.add(channelId)
                    continue
                }
                val displayNameNodes = channelElement.getElementsByTagName("display-name")
                for (j in 0 until displayNameNodes.length) {
                    val displayName = displayNameNodes.item(j).textContent
                    if (targetName == normalizeEpgChannelName(displayName)) {
                        channelIds.add(channelId)
                        break
                    }
                }
            }

            val dayStart = getDayStart(date) ?: return epgList
            val dayEnd = Date(dayStart.time + TimeUnit.DAYS.toMillis(1))
            val programmeNodes: NodeList = document.getElementsByTagName("programme")
            for (i in 0 until programmeNodes.length) {
                val programmeNode: Node = programmeNodes.item(i)
                if (programmeNode.nodeType != Node.ELEMENT_NODE) continue
                val programmeElement = programmeNode as Element
                val programmeChannel = programmeElement.getAttribute("channel")
                if (!channelIds.contains(programmeChannel) && targetName != normalizeEpgChannelName(programmeChannel)) continue

                val startDate = parseXmlTvDate(programmeElement.getAttribute("start")) ?: continue
                val endDate = parseXmlTvDate(programmeElement.getAttribute("stop")) ?: continue
                if (!endDate.after(startDate)) continue
                if (!startDate.before(dayEnd) || !endDate.after(dayStart)) continue

                var title = ""
                val titleNodes = programmeElement.getElementsByTagName("title")
                if (titleNodes.length > 0) title = titleNodes.item(0).textContent
                epgList.add(createXmlEpgInfo(date, title, startDate, endDate, epgList.size))
            }
        } catch (exception: Exception) {
            exception.printStackTrace()
        }
        return epgList
    }

    private fun getDayStart(date: Date): Date? {
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        dayFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
        return try {
            dayFormat.parse(dayFormat.format(date))
        } catch (e: ParseException) {
            null
        }
    }

    private fun parseXmlTvDate(dateText: String?): Date? {
        if (dateText == null || dateText.trim().isEmpty()) return null
        val trimDate = dateText.trim()
        try {
            return SimpleDateFormat("yyyyMMddHHmmss Z", Locale.getDefault()).parse(trimDate)
        } catch (ignored: ParseException) {
        }
        try {
            val dateFormat = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault())
            dateFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
            return dateFormat.parse(trimDate)
        } catch (ignored: ParseException) {
        }
        return null
    }

    private fun createXmlEpgInfo(epgDate: Date, title: String, startDate: Date, endDate: Date, index: Int): Epginfo {
        val timeFormatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        val epgInfo = Epginfo(epgDate, title, epgDate, timeFormatter.format(startDate), timeFormatter.format(endDate), index)
        epgInfo.startdateTime = startDate
        epgInfo.enddateTime = endDate
        epgInfo.start = timeFormatter.format(startDate)
        epgInfo.end = timeFormatter.format(endDate)
        epgInfo.originStart = epgInfo.start
        epgInfo.originEnd = epgInfo.end
        epgInfo.datestart = (epgInfo.start ?: "00:00").replace(":", "").toInt()
        epgInfo.dateend = (epgInfo.end ?: "00:00").replace(":", "").toInt()
        return epgInfo
    }

    private fun showEpg(date: Date, arrayList: ArrayList<Epginfo>) {
        val hasEpg = arrayList.isNotEmpty()
        updateEpgPanelState(hasEpg)
        if (hasEpg) {
            epgdata = arrayList
            epgCanBack = currentLiveChannelItem?.include_back == true
            epgList = ArrayList(arrayList)
            updateCurrentEpgSelectedIndex()
        }
    }

    private fun findCurrentEpgIndex(epgItems: List<Epginfo>): Int {
        if (epgItems.isEmpty()) return -1
        val now = Date()
        for (i in epgItems.indices.reversed()) {
            val epgInfo = epgItems[i]
            val startDateTime = epgInfo.startdateTime ?: continue
            var endDateTime = epgInfo.enddateTime ?: continue
            if (!endDateTime.after(startDateTime)) {
                val calendar = Calendar.getInstance()
                calendar.time = endDateTime
                calendar.add(Calendar.DAY_OF_MONTH, 1)
                endDateTime = calendar.time
            }
            if (!now.before(startDateTime) && now.before(endDateTime)) return i
        }
        return -1
    }

    private fun getCurrentEpgIndexOrSelected(): Int {
        var epgIndex = findCurrentEpgIndex(epgList)
        if (epgIndex >= 0) return epgIndex
        epgIndex = selectedEpgIndex
        if (epgIndex >= 0 && epgIndex < epgList.size) return epgIndex
        return 0
    }

    private fun updateCurrentEpgSelectedIndex() {
        if (epgList.isEmpty()) return
        val epgIndex = findCurrentEpgIndex(epgList)
        if (epgIndex >= 0) selectedEpgIndex = epgIndex
    }

    private fun updateEpgPanelState(hasEpg: Boolean) {
        epgLoading = false
        if (hasEpg) {
            epgdata = epgList
        } else {
            epgdata = emptyList()
            epgList = emptyList()
            selectedEpgIndex = -1
        }
    }

    private fun showBottomEpg() {
        if (isSHIYI) return
        val channel = channel_Name ?: return
        val channelName = channel.channelName ?: return
        channelNameText = channelName
        channelNumText = channel.channelNum.toString()
        setDefaultBottomEpg()
        val savedEpgKey = channelName + "_" + (epgDates.getOrNull(selectedEpgDateIndex)?.datePresented ?: "")
        val cached = hsEpg[savedEpgKey]
        if (cached != null) {
            if (cached.isNotEmpty()) {
                val date = Date()
                var size = cached.size - 1
                while (size >= 0) {
                    val epgInfo = cached[size]
                    val startTime = epgInfo.startdateTime
                    val endTime = epgInfo.enddateTime
                    if (startTime != null && endTime != null && date.after(startTime) && date.before(endTime)) {
                        curEpgTimeText = (epgInfo.start ?: "") + "-" + (epgInfo.end ?: "")
                        curEpgNameText = epgInfo.title ?: ""
                        if (size != cached.size - 1) {
                            val next = cached[size + 1]
                            nextEpgTimeText = (next.start ?: "") + "-" + (next.end ?: "")
                            nextEpgNameText = next.title ?: ""
                        } else {
                            nextEpgTimeText = (epgInfo.end ?: "") + "-23:59"
                            nextEpgNameText = "精彩节目-暂无节目预告信息"
                        }
                        break
                    } else {
                        size--
                    }
                }
            }
            epgCanBack = currentLiveChannelItem?.include_back == true
            epgList = ArrayList(cached)
            updateEpgPanelState(cached.isNotEmpty())
        } else {
            updateEpgPanelState(false)
        }

        if (curEpgTimeText != "暂无信息") {
            epgBarVisible = true
            updateTopStatusVisibility()
            scheduleEpgBarHide()
        } else {
            epgBarVisible = false
            updateTopStatusVisibility()
        }
        sourceText = if (channel.sourceNum <= 0) "1/1" else "线路" + (channel.sourceIndex + 1) + "/" + channel.sourceNum
    }

    private fun setDefaultBottomEpg() {
        val timeZone = TimeZone.getTimeZone("GMT+8:00")
        val currentStart = Calendar.getInstance(timeZone)
        currentStart.set(Calendar.MINUTE, 0)
        currentStart.set(Calendar.SECOND, 0)
        currentStart.set(Calendar.MILLISECOND, 0)
        val currentEnd = currentStart.clone() as Calendar
        currentEnd.add(Calendar.MINUTE, 59)
        val nextStart = currentEnd.clone() as Calendar
        nextStart.add(Calendar.MINUTE, 1)
        val nextEnd = nextStart.clone() as Calendar
        nextEnd.add(Calendar.MINUTE, 59)

        val timeFormatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        timeFormatter.timeZone = timeZone
        curEpgTimeText = timeFormatter.format(currentStart.time) + "-" + timeFormatter.format(currentEnd.time)
        curEpgNameText = "精彩节目"
        nextEpgTimeText = timeFormatter.format(nextStart.time) + "-" + timeFormatter.format(nextEnd.time)
        nextEpgNameText = "暂无节目预告信息"
    }

    private fun updateCurrentChannelIcon() {
        val channel = channel_Name ?: return
        val channelName = channel.channelName ?: return
        val channelNameReal = normalizeEpgChannelName(getFirstPartBeforeSpace(channelName))
        var epgTagName = channelNameReal
        var iconUrl: String? = null
        if (channel.channelLogo.isNotEmpty()) {
            iconUrl = channel.channelLogo
        } else if (logoUrl.isNullOrEmpty()) {
            val epgInfo = EpgUtil.getEpgInfo(channelNameReal)
            if (epgInfo != null) {
                iconUrl = epgInfo[0]
                if (epgInfo.size > 1 && epgInfo[1].isNotEmpty()) epgTagName = epgInfo[1]
            }
        } else if (logoUrl != "false") {
            iconUrl = logoUrl?.replace("{name}", epgTagName)
        }
        updateChannelIcon(channelName, iconUrl)
    }

    private fun updateChannelIcon(channelName: String?, logo: String?) {
        val channel = channel_Name ?: return
        if (channel.channelName == null || channel.channelName != channelName) return
        channelLogoUrl = logo ?: ""
    }

    // ================= 回看（catchup） =================

    private fun currentChannelHasCatchup(): Boolean {
        val item = currentLiveChannelItem ?: return false
        return hasCatchupSource(item.channelCatchup)
    }

    private fun currentCatchup(): JsonObject? {
        if (currentChannelHasCatchup()) return currentLiveChannelItem?.channelCatchup
        return catchup
    }

    private fun getCatchupValue(catchupObj: JsonObject?, key: String): String {
        if (catchupObj == null || !catchupObj.has(key) || catchupObj.get(key).isJsonNull) return ""
        return try {
            catchupObj.get(key).asString
        } catch (ignored: Throwable) {
            ""
        }
    }

    private fun hasCatchupSource(catchupObj: JsonObject?): Boolean {
        return getCatchupValue(catchupObj, "source").isNotEmpty()
    }

    private fun canCurrentChannelCatchup(): Boolean {
        val item = currentLiveChannelItem ?: return false
        val rawUrl: String? = try {
            item.url
        } catch (t: Throwable) {
            null
        }
        val url = rawUrl ?: return false
        val catchupObj = currentCatchup()
        if (hasCatchupSource(catchupObj)) {
            val regex = getCatchupValue(catchupObj, "regex")
            if (regex.isEmpty()) return true
            return try {
                url.contains(regex) || Pattern.compile(regex).matcher(url).find()
            } catch (ignored: Throwable) {
                false
            }
        }
        return url.contains("/PLTV/")
    }

    private fun buildCatchupUrl(url: String, epg: Epginfo?): String {
        if (url.isEmpty() || epg == null) return ""
        val startTime = epg.startdateTime ?: return ""
        val endTime = epg.enddateTime ?: return ""
        val catchupObj = currentCatchup()
        if (hasCatchupSource(catchupObj)) {
            return formatCatchupUrl(url, catchupObj, epg)
        }
        if (!url.contains("/PLTV/")) return ""
        val source = "?playseek=" + formatCatchupTime(startTime, "yyyyMMddHHmmss") +
            "-" + formatCatchupTime(endTime, "yyyyMMddHHmmss")
        return appendCatchupUrl(url, "/PLTV/,/TVOD/", source)
    }

    private fun formatCatchupUrl(url: String, catchupObj: JsonObject?, epg: Epginfo): String {
        val source = formatCatchupSource(getCatchupValue(catchupObj, "source"), epg)
        if ("default".equals(getCatchupValue(catchupObj, "type"), ignoreCase = true)) return source
        return appendCatchupUrl(url, getCatchupValue(catchupObj, "replace"), source)
    }

    private fun appendCatchupUrl(url: String, replace: String, sourceParam: String): String {
        var replayUrl = url
        var source = sourceParam
        val parts = replace.split(",", limit = 2)
        if (parts.size == 2 && parts[0].isNotEmpty()) {
            try {
                replayUrl = replayUrl.replace(Regex(parts[0]), parts[1])
            } catch (ignored: Throwable) {
            }
        }
        val queryIndex = replayUrl.indexOf('?')
        if (queryIndex >= 0 && queryIndex < replayUrl.length - 1) source = source.replace("?", "&")
        return replayUrl + source
    }

    private fun formatCatchupSource(source: String, epg: Epginfo): String {
        val matcher = CATCHUP_TOKEN_PATTERN.matcher(source)
        val result = StringBuffer()
        while (matcher.find()) {
            matcher.appendReplacement(result, Matcher.quoteReplacement(formatCatchupToken(matcher.group(1), epg)))
        }
        matcher.appendTail(result)
        return result.toString()
    }

    private fun formatCatchupToken(token: String, epg: Epginfo): String {
        val matcher = CATCHUP_TAG_PATTERN.matcher(token)
        if (!matcher.find()) return ""
        val tag = matcher.group(1) ?: return ""
        if (tag.startsWith("utcend:")) return ((epg.enddateTime?.time ?: 0L) / 1000).toString()
        if (tag.startsWith("utc:")) return ((epg.startdateTime?.time ?: 0L) / 1000).toString()
        val bracketIndex = tag.indexOf(')')
        val startTime = epg.startdateTime
        val endTime = epg.enddateTime
        if (tag.startsWith("(b") && bracketIndex >= 0 && startTime != null) {
            return formatCatchupTime(startTime, tag.substring(bracketIndex + 1))
        }
        if (tag.startsWith("(e") && bracketIndex >= 0 && endTime != null) {
            return formatCatchupTime(endTime, tag.substring(bracketIndex + 1))
        }
        return ""
    }

    private fun formatCatchupTime(time: Date, pattern: String): String {
        if (pattern == "timestamp") return (time.time / 1000).toString()
        return try {
            SimpleDateFormat(pattern, Locale.getDefault()).format(time)
        } catch (ignored: IllegalArgumentException) {
            ""
        }
    }

    private fun getCatchupDurationSeconds(epg: Epginfo?): Int {
        val startTime = epg?.startdateTime ?: return 0
        val endTime = epg.enddateTime ?: return 0
        val duration = Math.max(0L, endTime.time - startTime.time) / 1000
        return if (duration > Int.MAX_VALUE) Int.MAX_VALUE else duration.toInt()
    }

    // ================= 换台快照 =================

    private fun showSwitchChannelSnapshot() {
        var bitmap: Bitmap? = null
        val vv = mVideoView
        if (vv != null) {
            try {
                bitmap = vv.doScreenShot()
            } catch (ignored: Throwable) {
            }
        }
        snapshotBitmap = bitmap
        showSnapshot = true
    }

    private fun hideSwitchChannelSnapshot() {
        showSnapshot = false
        snapshotBitmap = null
    }

    // ================= 播放 =================

    private fun playChannel(channelGroupIndex: Int, liveChannelIndex: Int, changeSource: Boolean): Boolean {
        val currentItem = currentLiveChannelItem
        if ((channelGroupIndex == currentChannelGroupIndex && liveChannelIndex == currentLiveChannelIndex && !changeSource)
            || (changeSource && currentItem != null && currentItem.sourceNum == 1)
        ) {
            return true
        }
        val groupChannels = getLiveChannels(channelGroupIndex)
        if (groupChannels.isEmpty() || liveChannelIndex < 0 || liveChannelIndex >= groupChannels.size) return false
        val vv = mVideoView
        val showPreviousFrame = currentItem != null && vv != null && vv.isPlaying
        val previousLivePlayerType = livePlayerManager.getLivePlayerType()
        allowLiveSwitchPlayer = true
        if (!changeSource) {
            currentChannelGroupIndex = channelGroupIndex
            currentLiveChannelIndex = liveChannelIndex
            currentLiveChannelItem = safeGetChannel(currentChannelGroupIndex, currentLiveChannelIndex)
            selectedGroupIndex = currentChannelGroupIndex
            selectedChannelIndex = currentLiveChannelIndex
            Hawk.put(HawkConfig.LIVE_CHANNEL, currentLiveChannelItem?.channelName ?: "")
        }
        val item = currentLiveChannelItem ?: return false
        channel_Name = item
        currentLiveLookBackIndex = -1
        selectedEpgIndex = -1
        isSHIYI = false
        isBack = false
        shiyiActive = false
        shiyiEpgIndex = -1
        shiyiEpgDate = null
        item.include_back = canCurrentChannelCatchup()
        updateCurrentChannelIcon()
        showBottomEpg()
        showTimeshiftBar = false
        val channelUrl = item.url
        if (isWebLiveUrl(channelUrl)) {
            startWebLive(item)
            loadEpgAfterChannelStarted()
            return true
        }
        hideWebLive()
        if (vv != null) {
            val reusePlayer = canReusePlayer(previousLivePlayerType)
            val keepExoFrame = reusePlayer && previousLivePlayerType == 2
            if (showPreviousFrame && !keepExoFrame) showSwitchChannelSnapshot() else hideSwitchChannelSnapshot()
            if (reusePlayer) {
                vv.setUrl(channelUrl, liveChannelHeader())
                vv.replay(true)
            } else {
                vv.release()
                vv.setUrl(channelUrl, liveChannelHeader())
                vv.start()
            }
            showResolutionAfterChannelSwitch()
        }
        loadEpgAfterChannelStarted()
        return true
    }

    // ================= 网页直播（webview:// / video://） =================

    private fun collectWebChannels(): List<WebLiveChannel> {
        val list = ArrayList<WebLiveChannel>()
        for (group in liveChannelGroupList) {
            val channels = group.liveChannels ?: continue
            for (channel in channels) {
                val url = channel.url
                if (!isWebLiveUrl(url)) continue
                val name = channel.channelName ?: ""
                if (list.any { it.name == name && it.url == url }) continue
                list.add(WebLiveChannel(name, url))
            }
        }
        return list
    }

    private fun startWebLive(item: LiveChannelItem) {
        val channels = collectWebChannels()
        if (channels.isEmpty()) return
        var target = channels.indexOfFirst { it.name == (item.channelName ?: "") && it.url == item.url }
        if (target < 0) target = channels.indexOfFirst { it.url == item.url }
        if (target < 0) target = 0

        // 先标记为网页直播，避免 VideoView 暂停时的状态回调干扰控制条
        webLiveActive = true
        refreshPipParams()
        hideSwitchChannelSnapshot()
        handler.removeCallbacks(mConnectTimeoutChangeSourceRun)
        loadingLive = false
        emptyLive = false
        playing = true
        val vv = mVideoView
        if (vv != null && vv.isPlaying) vv.pause()

        val existing = webController
        if (existing != null && existing.channels == channels && existing.isAttached()) {
            existing.setPlaybackPaused(false)
            existing.selectIndex(target)
        } else {
            existing?.destroy()
            webController = WebViewLiveController(this, channels, target)
        }
    }

    /** 暂时离开网页直播：保留已加载的 WebView，切回网页频道时免重新加载 */
    private fun hideWebLive() {
        if (!webLiveActive) return
        webLiveActive = false
        webController?.pause()
        refreshPipParams()
    }

    /** 彻底销毁网页直播（刷新源、清空列表、页面销毁时调用） */
    private fun stopWebLive() {
        if (!webLiveActive && webController == null) return
        webLiveActive = false
        val controller = webController
        webController = null
        controller?.destroy()
    }

    private fun safeGetChannel(groupIndex: Int, liveChannelIndex: Int): LiveChannelItem? {
        return getLiveChannels(groupIndex).getOrNull(liveChannelIndex)
    }

    private fun canReusePlayer(previousLivePlayerType: Int): Boolean {
        val vv = mVideoView ?: return false
        val currentLivePlayerType = livePlayerManager.getLivePlayerType()
        return vv.currentPlayState != VideoView.STATE_IDLE && previousLivePlayerType == currentLivePlayerType
    }

    private fun loadEpgAfterChannelStarted() {
        handler.removeCallbacks(mLoadEpgRun)
        if (!hasEpgAddress()) {
            updateEpgPanelState(false)
            return
        }
        if (hasCurrentEpgCache()) {
            firstLiveEpgLoad = false
            return
        }
        if (firstLiveEpgLoad) {
            firstLiveEpgLoad = false
            handler.postDelayed(mLoadEpgRun, EPG_LOAD_DELAY)
        } else {
            getEpg(Date())
        }
    }

    private fun playNext() {
        if (!isCurrentLiveChannelValid()) return
        val groupChannelIndex = getNextChannel(1)
        playChannel(groupChannelIndex[0], groupChannelIndex[1], false)
    }

    private fun playPrevious() {
        if (!isCurrentLiveChannelValid()) return
        val groupChannelIndex = getNextChannel(-1)
        playChannel(groupChannelIndex[0], groupChannelIndex[1], false)
    }

    fun playPreSource() {
        if (!isCurrentLiveChannelValid()) return
        currentLiveChannelItem?.preSource()
        playChannel(currentChannelGroupIndex, currentLiveChannelIndex, true)
    }

    fun playNextSource() {
        if (!isCurrentLiveChannelValid()) return
        currentLiveChannelItem?.nextSource()
        playChannel(currentChannelGroupIndex, currentLiveChannelIndex, true)
    }

    // ================= 直播源信息 / 请求头 =================

    private fun initLiveObj() {
        catchup = null
        logoUrl = null
        val position = ApiConfig.getLiveGroupIndex()
        val liveGroups: JsonArray? = Hawk.get(HawkConfig.LIVE_GROUP_LIST, JsonArray())
        if (liveGroups == null || liveGroups.size() == 0 || position < 0 || position >= liveGroups.size()) return
        val livesOBJ = liveGroups.get(position).asJsonObject
        val type = if (livesOBJ.has("type")) livesOBJ.get("type").asString else "0"

        if (livesOBJ.has("catchup") && livesOBJ.get("catchup").isJsonObject) {
            val catchupObj = livesOBJ.getAsJsonObject("catchup")
            catchup = catchupObj
            LOG.i("echo-catchup :$catchupObj")
        }
        if (livesOBJ.has("logo")) {
            logoUrl = livesOBJ.get("logo").asString
        }
        if (type == "3") {
            var pyJar = ""
            if (livesOBJ.has("jar")) {
                pyJar = livesOBJ.get("jar").asString
            } else if (livesOBJ.has("api")) {
                pyJar = livesOBJ.get("api").asString
                var ext = ""
                if (livesOBJ.has("ext") && (livesOBJ.get("ext").isJsonObject || livesOBJ.get("ext").isJsonArray)) {
                    ext = livesOBJ.get("ext").toString()
                } else {
                    ext = DefaultConfig.safeJsonString(livesOBJ, "ext", "")
                }
                LOG.i("echo-ext:$ext")
                if (ext.isNotEmpty()) pyJar = "$pyJar?extend=$ext"
            }
            ApiConfig.get().setLiveJar(pyJar)
        }
    }

    private fun liveWebHeader(): HashMap<String, String>? {
        return Hawk.get(HawkConfig.LIVE_WEB_HEADER)
    }

    private fun liveChannelHeader(): HashMap<String, String>? {
        val item = currentLiveChannelItem ?: return liveWebHeader()
        val header = HashMap<String, String>()
        val liveHeader = liveWebHeader()
        if (liveHeader != null) header.putAll(liveHeader)
        val itemHeaders = item.headers
        if (itemHeaders != null) header.putAll(itemHeaders)
        if (item.channelFormat.isNotEmpty()) {
            header[ExoMediaSourceHelper.HEADER_FORMAT] = item.channelFormat
        }
        if (header.isEmpty()) return null
        return header
    }

    // ================= 频道列表 / 分组 =================

    private fun showChannelList() {
        if (panelState == PANEL_SETTING) {
            closePanel()
            return
        }
        if (liveChannelGroupList.isEmpty()) return
        if (panelState != PANEL_CHANNEL) {
            if (currentLiveLookBackIndex > -1) selectedEpgIndex = currentLiveLookBackIndex
            refreshChannelList(currentChannelGroupIndex)
            openedChannelPanel()
            schedulePanelHide()
            updateTopStatusVisibility()
        } else {
            closePanel()
        }
    }

    private fun openedChannelPanel() {
        panelState = PANEL_CHANNEL
        channelPanelZone = 1
        selectedGroupIndex = if (selectedGroupIndex >= 0) selectedGroupIndex else currentChannelGroupIndex
        focusedChannelIndex = if (currentLiveChannelIndex >= 0) currentLiveChannelIndex else 0
        if (channelList.isEmpty()) channelList = ArrayList(getLiveChannels(selectedGroupIndex))
    }

    private fun openEpgPanel() {
        panelState = PANEL_EPG
        epgPanelZone = 1
        focusedEpgIndex = if (selectedEpgIndex >= 0) selectedEpgIndex else 0
        if (epgList.isEmpty() && channel_Name != null) {
            getEpg(epgDates.getOrNull(selectedEpgDateIndex)?.dateParamVal ?: Date())
        }
        schedulePanelHide()
    }

    private fun closePanel() {
        panelState = PANEL_NONE
        handler.removeCallbacks(mHidePanelRun)
        handler.removeCallbacks(mHideSettingLayoutRun)
        selectedSettingGroupIndex = -1
        updateTopStatusVisibility()
    }

    private fun refreshChannelList(groupIndex: Int) {
        val newChannels = getLiveChannels(groupIndex)
        if (groupIndex == mLastChannelGroupIndex && isSameData(newChannels, mLastChannelList)) {
            focusedChannelIndex = if (currentLiveChannelIndex > -1) currentLiveChannelIndex else 0
            return
        }
        channelList = ArrayList(newChannels)
        mLastChannelGroupIndex = groupIndex
        mLastChannelList = ArrayList(newChannels)
        focusedChannelIndex = if (currentLiveChannelIndex > -1) currentLiveChannelIndex else 0
        selectedChannelIndex = if (groupIndex == currentChannelGroupIndex) currentLiveChannelIndex else -1
    }

    private fun isSameData(list1: List<LiveChannelItem>, list2: List<LiveChannelItem>): Boolean {
        if (list1.size != list2.size) return false
        for (i in list1.indices) {
            if (list1[i] !== list2[i]) return false
        }
        return true
    }

    private fun selectChannelGroup(groupIndex: Int, focus: Boolean, liveChannelIndex: Int) {
        if (focus && panelState != PANEL_CHANNEL) return
        mLastChannelGroupIndex = groupIndex
        if (focus) {
            focusedGroupIndex = groupIndex
            clearFocusedChannelInMenu()
        }
        if ((groupIndex > -1 && groupIndex != selectedGroupIndex) || isNeedInputPassword(groupIndex)) {
            selectedGroupIndex = groupIndex
            if (isNeedInputPassword(groupIndex)) {
                showPasswordDialog(groupIndex, liveChannelIndex)
                return
            }
            if (focus && liveChannelIndex < 0) {
                loadChannelGroupData(groupIndex)
            } else {
                loadChannelGroupDataAndPlay(groupIndex, liveChannelIndex)
            }
        }
        if (panelState == PANEL_CHANNEL) schedulePanelHide()
    }

    private fun clearFocusedChannelInMenu() {
        focusedChannelIndex = -1
    }

    private fun clickLiveChannel(position: Int) {
        if (panelState == PANEL_CHANNEL) schedulePanelHide()
        playChannel(selectedGroupIndex, position, false)
    }

    private fun loadChannelGroupDataAndPlay(groupIndex: Int, liveChannelIndex: Int) {
        selectedGroupIndex = groupIndex
        loadChannelGroupData(groupIndex)
        if (liveChannelIndex > -1) clickLiveChannel(liveChannelIndex)
    }

    private fun loadChannelGroupData(groupIndex: Int) {
        channelList = ArrayList(getLiveChannels(groupIndex))
        mLastChannelGroupIndex = groupIndex
        mLastChannelList = ArrayList(channelList)
        if (groupIndex == currentChannelGroupIndex) {
            focusedChannelIndex = if (currentLiveChannelIndex > -1) currentLiveChannelIndex else 0
            selectedChannelIndex = currentLiveChannelIndex
        } else {
            focusedChannelIndex = 0
            selectedChannelIndex = -1
        }
    }

    private fun isNeedInputPassword(groupIndex: Int): Boolean {
        val group = liveChannelGroupList.getOrNull(groupIndex) ?: return false
        val password = group.groupPassword ?: ""
        return password.isNotEmpty() && !isPasswordConfirmed(groupIndex)
    }

    private fun isPasswordConfirmed(groupIndex: Int): Boolean {
        for (confirmedNum in channelGroupPasswordConfirmed) {
            if (confirmedNum == groupIndex) return true
        }
        return false
    }

    private fun hasGroupPassword(groupIndex: Int): Boolean {
        val password = liveChannelGroupList.getOrNull(groupIndex)?.groupPassword
        return password != null && password.isNotEmpty()
    }

    private fun getLiveChannels(groupIndex: Int): ArrayList<LiveChannelItem> {
        val group = liveChannelGroupList.getOrNull(groupIndex) ?: return ArrayList()
        if (!isNeedInputPassword(groupIndex)) {
            return group.liveChannels ?: ArrayList()
        }
        return ArrayList()
    }

    private fun showPasswordDialog(groupIndex: Int, liveChannelIndex: Int) {
        if (panelState == PANEL_CHANNEL) handler.removeCallbacks(mHidePanelRun)

        val dialog = LivePasswordDialog(this)
        dialog.setOnListener(object : LivePasswordDialog.OnListener {
            override fun onChange(password: String) {
                val groupPassword = liveChannelGroupList.getOrNull(groupIndex)?.groupPassword ?: ""
                if (password == groupPassword) {
                    channelGroupPasswordConfirmed.add(groupIndex)
                    loadChannelGroupDataAndPlay(groupIndex, liveChannelIndex)
                } else {
                    Toast.makeText(App.getInstance(), "密码错误", Toast.LENGTH_SHORT).show()
                }
                if (panelState == PANEL_CHANNEL) handler.postDelayed(mHidePanelRun, POST_TIMEOUT)
            }

            override fun onCancel() {
                if (panelState == PANEL_CHANNEL) {
                    channelList = ArrayList(getLiveChannels(selectedGroupIndex))
                }
            }
        })
        dialog.show()
    }

    private fun getFirstChannelByName(keyword: String?): IntArray? {
        if (keyword.isNullOrEmpty()) return null
        val upperKeyword = keyword.toUpperCase(Locale.US)
        for (liveChannelGroup in liveChannelGroupList) {
            if (isNeedInputPassword(liveChannelGroup.groupIndex)) continue
            val groupChannels = liveChannelGroup.liveChannels ?: continue
            if (groupChannels.isEmpty()) continue
            for (item in groupChannels) {
                val itemName = item.channelName
                if (itemName == null || itemName.isEmpty()) continue
                if (itemName.toUpperCase(Locale.US).contains(upperKeyword)) {
                    return intArrayOf(liveChannelGroup.groupIndex, item.channelIndex)
                }
            }
        }
        return null
    }

    private fun getNextChannel(direction: Int): IntArray {
        var channelGroupIndex = currentChannelGroupIndex
        var liveChannelIndex = currentLiveChannelIndex

        if (direction > 0) {
            liveChannelIndex++
            if (liveChannelIndex >= getLiveChannels(channelGroupIndex).size) {
                liveChannelIndex = 0
                if (Hawk.get(HawkConfig.LIVE_CROSS_GROUP, false)) {
                    do {
                        channelGroupIndex++
                        if (channelGroupIndex >= liveChannelGroupList.size) channelGroupIndex = 0
                    } while (hasGroupPassword(channelGroupIndex) || channelGroupIndex == currentChannelGroupIndex)
                }
            }
        } else {
            liveChannelIndex--
            if (liveChannelIndex < 0) {
                if (Hawk.get(HawkConfig.LIVE_CROSS_GROUP, false)) {
                    do {
                        channelGroupIndex--
                        if (channelGroupIndex < 0) channelGroupIndex = liveChannelGroupList.size - 1
                    } while (hasGroupPassword(channelGroupIndex) || channelGroupIndex == currentChannelGroupIndex)
                }
                liveChannelIndex = getLiveChannels(channelGroupIndex).size - 1
            }
        }
        return intArrayOf(channelGroupIndex, liveChannelIndex)
    }

    private fun getFirstNoPasswordChannelGroup(): Int {
        for (liveChannelGroup in liveChannelGroupList) {
            if ((liveChannelGroup.groupPassword ?: "").isEmpty()) return liveChannelGroup.groupIndex
        }
        return -1
    }

    private fun isCurrentLiveChannelValid(): Boolean {
        if (currentLiveChannelItem == null) {
            Toast.makeText(App.getInstance(), "请先选择频道", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    private fun numericKeyDown(digit: Int) {
        selectedChannelNumber = selectedChannelNumber * 10 + digit
        channelNoText = selectedChannelNumber.toString()
        showChannelNo = true
        epgBarVisible = false
        updateTopStatusVisibility()
        handler.removeCallbacks(mHideEpgBarRun)
        handler.removeCallbacks(mPlaySelectedChannel)
        handler.postDelayed(mPlaySelectedChannel, 2500)
    }

    // ================= 设置面板 =================

    private fun showSettingGroup() {
        if (panelState == PANEL_CHANNEL || panelState == PANEL_EPG) closePanel()
        if (panelState != PANEL_SETTING) {
            prepareSettingPanel()
            panelState = PANEL_SETTING
            updateTopStatusVisibility()
            scheduleSettingHide()
        } else {
            closePanel()
        }
    }

    /** 初始化设置分组与选项（竖屏设置面板和横屏右侧抽屉共用） */
    private fun prepareSettingPanel() {
        ApiConfig.get().refreshLiveApiHistoryItems()
        loadCurrentSourceList()
        settingGroups = ArrayList(getVisibleLiveSettingGroupList())
        settingItems = emptyList()
        selectedSettingGroupIndex = -1
        val settingGroupIndex = getDefaultSettingGroupIndex()
        selectSettingGroup(settingGroupIndex, false)
        settingPanelZone = 0
        focusedSettingGroupIndex = settingGroupIndex
        var settingItemIndex = currentLiveChannelItem?.sourceIndex ?: 0
        if (settingItems.isEmpty() || settingItemIndex < 0 || settingItemIndex >= settingItems.size) settingItemIndex = 0
        focusedSettingItemIndex = settingItemIndex
    }

    /** 横屏全屏时打开/关闭右侧设置抽屉 */
    private fun toggleFullscreenSettings() {
        if (!liveFullscreen) return
        if (fullscreenSettingsOpen) {
            fullscreenSettingsOpen = false
            showPlayerControls()
        } else {
            fullscreenChannelsOpen = false
            prepareSettingPanel()
            fullscreenSettingsOpen = true
            controlsVisible = true
            handler.removeCallbacks(mHideControlsRun)
        }
    }

    /** 横屏全屏时打开/关闭左侧频道列表抽屉 */
    private fun toggleFullscreenChannels() {
        if (!liveFullscreen) return
        if (fullscreenChannelsOpen) {
            fullscreenChannelsOpen = false
            showPlayerControls()
        } else {
            fullscreenSettingsOpen = false
            fullscreenChannelsOpen = true
            controlsVisible = true
            handler.removeCallbacks(mHideControlsRun)
        }
    }

    private fun selectVisibleSettingGroup(position: Int, focus: Boolean) {
        val group = settingGroups.getOrNull(position) ?: return
        selectSettingGroup(group.groupIndex, focus)
    }

    private fun selectSettingGroup(position: Int, focus: Boolean) {
        if (focus) {
            focusedSettingGroupIndex = position
            focusedSettingItemIndex = -1
        }
        if (position == selectedSettingGroupIndex || position < 0 || position >= liveSettingGroupList.size) return

        selectedSettingGroupIndex = position
        settingItems = ArrayList(liveSettingGroupList[position].liveSettingItems ?: ArrayList())
        selectedSettingItemIndex = findSelectedSettingItemIndex()

        when (position) {
            0 -> {
                val sourceIndex = currentLiveChannelItem?.sourceIndex ?: -1
                if (sourceIndex >= 0 && sourceIndex < settingItems.size) {
                    markSettingItemSelected(sourceIndex, true, false)
                }
            }
            1 -> markSettingItemSelected(livePlayerManager.getLivePlayerScale(), true, true)
            2 -> markSettingItemSelected(livePlayerManager.getLivePlayerType(), true, true)
            6 -> markSettingItemSelected(getCurrentLiveApiHistoryIndex(), true, true)
        }
        if (selectedSettingItemIndex < 0) selectedSettingItemIndex = 0
        scheduleSettingHide()
    }

    private fun findSelectedSettingItemIndex(): Int {
        for (index in settingItems.indices) {
            if (settingItems[index].isItemSelected) return index
        }
        return -1
    }

    private fun resolveSelectedSettingItemIndex(): Int {
        if (selectedSettingItemIndex >= 0) return selectedSettingItemIndex
        return findSelectedSettingItemIndex()
    }

    private fun markSettingItemSelected(position: Int, select: Boolean, unselectPreItemIndex: Boolean) {
        if (unselectPreItemIndex) {
            val preSelected = resolveSelectedSettingItemIndex()
            if (preSelected != -1) settingItems.getOrNull(preSelected)?.isItemSelected = false
            selectedSettingItemIndex = -1
        }
        if (position != -1) {
            settingItems.getOrNull(position)?.isItemSelected = select
            if (select) selectedSettingItemIndex = position else if (selectedSettingItemIndex == position) selectedSettingItemIndex = -1
        }
    }

    private fun clickSettingItem(position: Int) {
        val settingGroupIndex = selectedSettingGroupIndex
        if (settingGroupIndex in 0..2 && !isCurrentLiveChannelValid()) return
        if (settingGroupIndex < 4) {
            if (position == resolveSelectedSettingItemIndex()) return
            markSettingItemSelected(position, true, true)
        }
        when (settingGroupIndex) {
            0 -> switchLiveSource(position)
            1 -> applyLivePlayerScale(position)
            2 -> applyLivePlayerType(position)
            3 -> Hawk.put(HawkConfig.LIVE_CONNECT_TIMEOUT, position)
            4 -> toggleLivePreference(position)
            5 -> changeLiveApiGroup(position)
            6 -> changeLiveConfig(position)
        }
        scheduleSettingHide()
    }

    private fun switchLiveSource(position: Int) {
        val item = currentLiveChannelItem ?: return
        if (position < 0 || position >= item.sourceNum) return
        item.sourceIndex = position
        playChannel(currentChannelGroupIndex, currentLiveChannelIndex, true)
    }

    private fun applyLivePlayerScale(position: Int) {
        val vv = mVideoView ?: return
        livePlayerManager.changeLivePlayerScale(vv, position)
    }

    private fun applyLivePlayerType(position: Int) {
        val vv = mVideoView ?: return
        val item = currentLiveChannelItem ?: return
        vv.release()
        livePlayerManager.changeLivePlayerType(vv, position)
        vv.setUrl(item.url, liveChannelHeader())
        vv.start()
    }

    private fun toggleLivePreference(position: Int) {
        var select = false
        when (position) {
            0 -> {
                select = !Hawk.get(HawkConfig.LIVE_SHOW_TIME, false)
                Hawk.put(HawkConfig.LIVE_SHOW_TIME, select)
                showTime()
            }
            1 -> {
                select = !Hawk.get(HawkConfig.LIVE_SHOW_NET_SPEED, false)
                Hawk.put(HawkConfig.LIVE_SHOW_NET_SPEED, select)
                showNetSpeed()
            }
            2 -> {
                select = !Hawk.get(HawkConfig.LIVE_CHANNEL_REVERSE, false)
                Hawk.put(HawkConfig.LIVE_CHANNEL_REVERSE, select)
            }
            3 -> {
                select = !Hawk.get(HawkConfig.LIVE_CROSS_GROUP, false)
                Hawk.put(HawkConfig.LIVE_CROSS_GROUP, select)
            }
        }
        markSettingItemSelected(position, select, false)
        updateTopStatusVisibility()
    }

    private fun changeLiveApiGroup(position: Int) {
        if (position == ApiConfig.getLiveGroupIndex()) return
        val currentChannelName = getPreferredLiveRefreshChannelName()
        val currentSourceIndex = getPreferredLiveRefreshSourceIndex()
        val liveGroups: JsonArray? = Hawk.get(HawkConfig.LIVE_GROUP_LIST, JsonArray())
        if (liveGroups == null || position >= liveGroups.size()) return
        liveConfigRequestId++
        val livesOBJ = liveGroups.get(position).asJsonObject
        markSettingItemSelected(position, true, true)
        ApiConfig.setLiveGroupIndex(position)
        ApiConfig.get().loadLiveApi(livesOBJ)
        if (ApiConfig.get().channelGroupList.isEmpty()) {
            mVideoView?.release()
            setEmptyLiveChannelList(false)
            return
        }
        refreshLiveChannelListAndPlay(currentChannelName, currentSourceIndex)
    }

    private fun changeLiveConfig(position: Int) {
        val history: ArrayList<String> = Hawk.get(HawkConfig.LIVE_API_HISTORY, ArrayList())
        if (history.isEmpty() || position < 0 || position >= history.size) return
        val value = history[position]
        val oldLiveApi: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
        val configChannelName = getPreferredLiveRefreshChannelName()
        val configSourceIndex = getPreferredLiveRefreshSourceIndex()
        markSettingItemSelected(position, true, true)
        if (value == oldLiveApi) return
        liveConfigRequestId++
        val requestId = liveConfigRequestId
        Hawk.put(HawkConfig.LIVE_API_URL, value)
        HistoryHelper.setLiveApiHistory(value)
        ApiConfig.get().refreshLiveApiHistoryItems()
        ApiConfig.get().loadLiveConfig(false, object : ApiConfig.LoadConfigCallback {
            override fun success() {
                handler.post {
                    if (requestId != liveConfigRequestId || isFinishing) return@post
                    refreshLiveChannelListAndPlay(configChannelName, configSourceIndex)
                }
            }

            override fun error(msg: String) {
                handler.post {
                    if (requestId != liveConfigRequestId || isFinishing) return@post
                    mVideoView?.release()
                    ApiConfig.get().refreshLiveApiHistoryItems()
                    setEmptyLiveChannelList(false)
                    Toast.makeText(this@LivePlayActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }

            override fun notice(msg: String) {
                handler.post {
                    if (requestId != liveConfigRequestId || isFinishing) return@post
                    Toast.makeText(this@LivePlayActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    private fun getPreferredLiveRefreshChannelName(): String {
        val item = currentLiveChannelItem
        if (item != null) return item.channelName ?: ""
        return Hawk.get(HawkConfig.LIVE_CHANNEL, "")
    }

    private fun getPreferredLiveRefreshSourceIndex(): Int {
        return currentLiveChannelItem?.sourceIndex ?: -1
    }

    private fun refreshLiveChannelListAndPlay(channelName: String?, sourceIndex: Int) {
        stopWebLive()
        refreshingLiveChannelList = true
        pendingLiveRefreshChannelName = channelName
        pendingLiveRefreshSourceIndex = sourceIndex
        currentLiveLookBackIndex = -1
        currentLiveChangeSourceTimes = 0
        allowLiveSwitchPlayer = true
        channelGroupPasswordConfirmed.clear()
        handler.removeCallbacks(mConnectTimeoutChangeSourceRun)
        handler.removeCallbacks(mLoadEpgRun)
        hideSwitchChannelSnapshot()
        panelState = PANEL_NONE
        selectedGroupIndex = -1
        focusedGroupIndex = -1
        selectedChannelIndex = -1
        focusedChannelIndex = -1
        channelList = emptyList()
        initLiveChannelList()
        initLiveSettingGroupList()
    }

    private fun getCurrentLiveApiHistoryIndex(): Int {
        val history: ArrayList<String> = Hawk.get(HawkConfig.LIVE_API_HISTORY, ArrayList())
        if (history.isEmpty()) return -1
        val current: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
        val idx = history.indexOf(current)
        return if (idx >= 0) idx else -1
    }

    private fun hasCurrentLiveChannelSource(): Boolean {
        val item = currentLiveChannelItem ?: return false
        val urls = item.channelUrls ?: return false
        return item.sourceNum > 0 && item.sourceIndex >= 0 && item.sourceIndex < urls.size
    }

    private fun getDefaultSettingGroupIndex(): Int {
        if (hasCurrentLiveChannelSource()) return 0
        return if (liveSettingGroupList.size > 6) 6 else 0
    }

    private fun getVisibleLiveSettingGroupList(): ArrayList<LiveSettingGroup> {
        val visibleGroups = ArrayList<LiveSettingGroup>()
        val showChannelOptions = hasCurrentLiveChannelSource()
        for (group in liveSettingGroupList) {
            val groupIndex = group.groupIndex
            if (!showChannelOptions && groupIndex in 0..2) continue
            visibleGroups.add(group)
        }
        return visibleGroups
    }

    private fun initLiveSettingGroupList() {
        liveSettingGroupList = ApiConfig.get().liveSettingGroupList
        if (liveSettingGroupList.size < 7) return
        liveSettingGroupList[3].liveSettingItems
            ?.getOrNull(HawkConfig.liveConnectTimeoutLevel())?.isItemSelected = true
        liveSettingGroupList[4].liveSettingItems?.getOrNull(0)
            ?.isItemSelected = Hawk.get(HawkConfig.LIVE_SHOW_TIME, false)
        liveSettingGroupList[4].liveSettingItems?.getOrNull(1)
            ?.isItemSelected = Hawk.get(HawkConfig.LIVE_SHOW_NET_SPEED, false)
        liveSettingGroupList[4].liveSettingItems?.getOrNull(2)
            ?.isItemSelected = Hawk.get(HawkConfig.LIVE_CHANNEL_REVERSE, false)
        liveSettingGroupList[4].liveSettingItems?.getOrNull(3)
            ?.isItemSelected = Hawk.get(HawkConfig.LIVE_CROSS_GROUP, false)
        val liveGroupIndex = ApiConfig.getLiveGroupIndex()
        val apiItems = liveSettingGroupList[5].liveSettingItems
        if (apiItems != null && liveGroupIndex >= 0 && liveGroupIndex < apiItems.size) {
            apiItems[liveGroupIndex].isItemSelected = true
        }
    }

    private fun loadCurrentSourceList() {
        val liveSettingItemList = ArrayList<LiveSettingItem>()
        val item = currentLiveChannelItem
        val currentSourceNames = item?.channelSourceNames
        if (item != null && currentSourceNames != null) {
            for (j in currentSourceNames.indices) {
                val liveSettingItem = LiveSettingItem()
                liveSettingItem.itemIndex = j
                liveSettingItem.itemName = currentSourceNames[j]
                liveSettingItemList.add(liveSettingItem)
            }
        }
        liveSettingGroupList.getOrNull(0)?.let { sourceGroup ->
            sourceGroup.liveSettingItems = liveSettingItemList
        }
    }

    // ================= 直播源加载 =================

    private fun initLiveChannelList() {
        if (ApiConfig.get().shouldReloadLiveConfig()) {
            loadLiveConfigOnEnter()
            return
        }
        val list = ApiConfig.get().channelGroupList
        if (list.isEmpty()) {
            loadLiveConfigOnEnter()
            return
        }
        initLiveObj()
        if (list.size == 1 && list[0].groupName?.startsWith("http://127.0.0.1") == true) {
            loadProxyLives(list[0].groupName ?: "")
        } else {
            applyLiveChannelGroups(list)
        }
    }

    /** 直播源切换/删除后即时重建频道列表：当前频道仍在则保留，否则回第一组第一个 */
    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onLiveSourceChange(event: RefreshEvent) {
        if (event.type != RefreshEvent.TYPE_LIVE_SOURCE_CHANGE) return
        val keepName = currentLiveChannelItem?.channelName
        if (!keepName.isNullOrEmpty()) {
            Hawk.put(HawkConfig.LIVE_CHANNEL, keepName)
        }
        loadingLive = true
        ApiConfig.get().loadLiveConfig(true, object : ApiConfig.LoadConfigCallback {
            override fun success() {
                handler.post {
                    val groups = ApiConfig.get().channelGroupList
                    if (groups.isEmpty()) {
                        setEmptyLiveChannelList()
                    } else {
                        applyLiveChannelGroups(groups)
                    }
                }
            }

            override fun error(msg: String) {
                handler.post { setEmptyLiveChannelList() }
            }

            override fun notice(msg: String) {
                handler.post {
                    Toast.makeText(this@LivePlayActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    private fun loadLiveConfigOnEnter() {        if (loadingLiveConfigOnEnter) return
        loadingLiveConfigOnEnter = true
        loadingLive = true
        emptyLive = false
        ApiConfig.get().loadLiveConfig(true, object : ApiConfig.LoadConfigCallback {
            override fun success() {
                handler.post {
                    loadingLiveConfigOnEnter = false
                    initLiveChannelList()
                    initLiveSettingGroupList()
                }
            }

            override fun error(msg: String) {
                handler.post {
                    loadingLiveConfigOnEnter = false
                    setEmptyLiveChannelList()
                }
            }

            override fun notice(msg: String) {
                handler.post {
                    Toast.makeText(this@LivePlayActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    fun loadProxyLives(url: String) {
        var loadUrl = url
        try {
            val parsedUrl = Uri.parse(url)
            loadUrl = String(
                Base64.decode(parsedUrl.getQueryParameter("ext"), Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP),
                Charsets.UTF_8
            )
        } catch (th: Throwable) {
            if (!url.startsWith("http://127.0.0.1")) {
                setEmptyLiveChannelList()
                return
            }
        }
        if (!isValidLiveProxyUrl(loadUrl)) {
            setEmptyLiveChannelList()
            return
        }
        if (!refreshingLiveChannelList) {
            loadingLive = true
            emptyLive = false
        }

        LOG.i("echo-live-url:$loadUrl")

        if (loadUrl.contains(".py") || loadUrl.contains(".js")) {
            val finalUrl = loadUrl
            val waitResponse = Runnable {
                val executor = Executors.newSingleThreadExecutor()
                var sortJson: String? = null
                try {
                    val future: Future<String> = executor.submit(Callable<String> {
                        val sp: Spider = ApiConfig.get().getLiveCSP(finalUrl)
                        sp.liveContent(finalUrl)
                    })
                    sortJson = try {
                        future.get(ApiConfig.get().liveConnectTimeoutSeconds.toLong(), TimeUnit.SECONDS)
                    } catch (e: TimeoutException) {
                        e.printStackTrace()
                        future.cancel(true)
                        null
                    } catch (e: Exception) {
                        e.printStackTrace()
                        null
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                if (sortJson.isNullOrEmpty()) {
                    // 频道列表为空时，使用默认播放列表
                    handler.post { setEmptyLiveChannelList() }
                    try {
                        executor.shutdown()
                    } catch (th: Throwable) {
                        th.printStackTrace()
                    }
                    return@Runnable
                }
                val livesArray = TxtSubscribe.parseToJsonArray(sortJson)
                ApiConfig.get().loadLives(livesArray)
                val list = ApiConfig.get().channelGroupList
                if (list.isEmpty()) {
                    handler.post { setEmptyLiveChannelList() }
                    try {
                        executor.shutdown()
                    } catch (th: Throwable) {
                        th.printStackTrace()
                    }
                    return@Runnable
                }
                val loadedGroups = ArrayList(list)
                handler.post { applyLiveChannelGroups(loadedGroups) }
                try {
                    executor.shutdown()
                } catch (th: Throwable) {
                    th.printStackTrace()
                }
            }
            Executors.newSingleThreadExecutor().execute(waitResponse)
        } else {
            OkGo.get<String>(loadUrl).execute(object : AbsCallback<String>() {
                override fun convertResponse(response: okhttp3.Response): String? {
                    return response.body()?.string()
                }

                override fun onSuccess(response: Response<String>) {
                    val livesArray = TxtSubscribe.parseToJsonArray(response.body())
                    ApiConfig.get().loadLives(livesArray)
                    val list = ApiConfig.get().channelGroupList
                    if (list.isEmpty()) {
                        handler.post { setEmptyLiveChannelList() }
                        return
                    }
                    val loadedGroups = ArrayList(list)
                    handler.post { applyLiveChannelGroups(loadedGroups) }
                }

                override fun onError(response: Response<String>) {
                    handler.post { setEmptyLiveChannelList() }
                }
            })
        }
    }

    private fun isValidLiveProxyUrl(url: String?): Boolean {
        if (url.isNullOrEmpty()) return false
        val lowerUrl = url.trim().lowercase(Locale.US)
        return lowerUrl.startsWith("http://")
            || lowerUrl.startsWith("https://")
            || lowerUrl.startsWith("rtsp://")
            || lowerUrl.startsWith("rtmp://")
            || lowerUrl.startsWith("rtp://")
    }

    private fun applyLiveChannelGroups(groups: List<LiveChannelGroup>) {
        liveChannelGroupList.clear()
        liveChannelGroupList.addAll(groups)
        loadingLive = false
        emptyLive = false
        publishChannelGroups()
        initLiveState()
    }

    private fun publishChannelGroups() {
        channelGroups = ArrayList(liveChannelGroupList)
    }

    private fun initLiveState() {
        refreshingLiveChannelList = false
        val lastChannelName: String = pendingLiveRefreshChannelName ?: Hawk.get(HawkConfig.LIVE_CHANNEL, "")
        val sourceIndex = pendingLiveRefreshSourceIndex
        pendingLiveRefreshChannelName = null
        pendingLiveRefreshSourceIndex = -1

        var lastChannelGroupIndex = -1
        var lastLiveChannelIndex = -1
        var lastLiveChannelItem: LiveChannelItem? = null
        for (liveChannelGroup in liveChannelGroupList) {
            val groupChannels = liveChannelGroup.liveChannels ?: continue
            if (groupChannels.isEmpty()) continue
            for (liveChannelItem in groupChannels) {
                if (liveChannelItem.channelName == lastChannelName) {
                    lastChannelGroupIndex = liveChannelGroup.groupIndex
                    lastLiveChannelIndex = liveChannelItem.channelIndex
                    lastLiveChannelItem = liveChannelItem
                    break
                }
            }
            if (lastChannelGroupIndex != -1) break
        }
        if (lastChannelGroupIndex == -1) {
            val cctv1Channel = getFirstChannelByName("CCTV1")
            if (cctv1Channel != null) {
                lastChannelGroupIndex = cctv1Channel[0]
                lastLiveChannelIndex = cctv1Channel[1]
            } else {
                lastChannelGroupIndex = getFirstNoPasswordChannelGroup()
                if (lastChannelGroupIndex == -1) lastChannelGroupIndex = 0
                lastLiveChannelIndex = 0
            }
        }
        if (lastLiveChannelItem != null && sourceIndex >= 0 && lastLiveChannelItem.sourceNum > 0) {
            lastLiveChannelItem.sourceIndex = Math.min(sourceIndex, lastLiveChannelItem.sourceNum - 1)
        }

        mVideoView?.let { livePlayerManager.init(it) }
        showTime()
        showNetSpeed()
        updateTopStatusVisibility()

        selectedGroupIndex = -1
        focusedGroupIndex = -1
        currentLiveChannelIndex = -1
        selectChannelGroup(lastChannelGroupIndex, false, lastLiveChannelIndex)
    }

    private fun isListOrSettingLayoutVisible(): Boolean = panelState != PANEL_NONE

    /**
     * 当播放列表为空或加载失败时，设置一个默认的播放列表，保证播放界面不会崩溃
     */
    private fun clearLiveChannelList(releasePlayer: Boolean) {
        stopWebLive()
        refreshingLiveChannelList = false
        pendingLiveRefreshChannelName = null
        pendingLiveRefreshSourceIndex = -1
        currentLiveChannelItem = null
        channel_Name = null
        currentLiveChannelIndex = -1
        currentLiveLookBackIndex = -1
        currentLiveChangeSourceTimes = 0
        liveChannelGroupList.clear()
        ApiConfig.get().channelGroupList.clear()
        handler.removeCallbacks(mConnectTimeoutChangeSourceRun)
        handler.removeCallbacks(mLoadEpgRun)
        hideSwitchChannelSnapshot()
        if (releasePlayer) mVideoView?.release()
        loadingLive = false
        emptyLive = true
        publishChannelGroups()
        channelList = emptyList()
        selectedGroupIndex = -1
        focusedGroupIndex = -1
        selectedChannelIndex = -1
        focusedChannelIndex = -1
        panelState = PANEL_NONE
        epgList = emptyList()
        epgCanBack = false
    }

    private fun setEmptyLiveChannelList() {
        setEmptyLiveChannelList(true)
    }

    private fun setEmptyLiveChannelList(releasePlayer: Boolean) {
        clearLiveChannelList(releasePlayer)
    }

    // ================= 状态栏（时间 / 网速 / 分辨率） =================

    private fun showResolutionAfterChannelSwitch() {
        resolutionInfoPending = true
        resolutionInfoRetryCount = 0
        resolutionText = ""
        handler.removeCallbacks(mHideResolutionInfoRun)
        handler.removeCallbacks(mUpdateResolutionInfoRun)
        handler.postDelayed(mUpdateResolutionInfoRun, RESOLUTION_INFO_RETRY_DELAY)
    }

    private fun showResolutionSetting() {
        handler.removeCallbacks(mHideResolutionInfoRun)
        handler.removeCallbacks(mUpdateResolutionInfoRun)
        if (Hawk.get(HawkConfig.LIVE_SHOW_RESOLUTION, false)) {
            resolutionInfoPending = true
            resolutionInfoRetryCount = 0
            resolutionText = ""
            handler.postDelayed(mUpdateResolutionInfoRun, RESOLUTION_INFO_RETRY_DELAY)
        } else {
            showResolutionAfterChannelSwitch()
        }
    }

    private fun updateResolutionText(width: Int, height: Int) {
        resolutionInfoPending = false
        resolutionText = "$width x $height"
        handler.removeCallbacks(mHideResolutionInfoRun)
        refreshPipParams()
    }

    private fun retryOrHideResolutionInfo() {
        if (resolutionInfoPending && resolutionInfoRetryCount++ < RESOLUTION_INFO_MAX_RETRY) {
            handler.postDelayed(mUpdateResolutionInfoRun, RESOLUTION_INFO_RETRY_DELAY)
        } else {
            resolutionText = ""
        }
    }

    fun showTime() {
        // 时间常驻显示，不再受设置开关控制
        handler.removeCallbacks(mUpdateTimeRun)
        handler.post(mUpdateTimeRun)
    }

    private fun showNetSpeed() {
        handler.removeCallbacks(mUpdateNetSpeedRun)
        if (Hawk.get(HawkConfig.LIVE_SHOW_NET_SPEED, false) && !isTopStatusObstructed()) {
            handler.post(mUpdateNetSpeedRun)
        } else {
            netSpeedText = ""
        }
    }

    private fun isTopStatusObstructed(): Boolean {
        return panelState == PANEL_SETTING || epgBarVisible || showTimeshiftBar
    }

    private fun updateTopStatusVisibility() {
        if (isTopStatusObstructed()) {
            topStatusVisible = false
            handler.removeCallbacks(mUpdateNetSpeedRun)
            return
        }
        showTime()
        showNetSpeed()
        topStatusVisible = Hawk.get(HawkConfig.LIVE_SHOW_TIME, false) || Hawk.get(HawkConfig.LIVE_SHOW_NET_SPEED, false)
    }

    // ================= 时移控制条 =================

    private fun showProgressBars(show: Boolean) {
        if (show) {
            showTimeshiftBar = true
            epgBarVisible = false
            updateTopStatusVisibility()
        } else {
            showTimeshiftBar = false
            updateTopStatusVisibility()
            if (curEpgTimeText != "暂无信息") {
                epgBarVisible = true
                scheduleEpgBarHide()
            }
            showPlayerControls()
        }
        playing = mVideoView?.isPlaying == true
        if (show) {
            handler.removeCallbacks(mTimeshiftTickRun)
            handler.post(mTimeshiftTickRun)
            scheduleTimeshiftHide()
        } else {
            handler.removeCallbacks(mTimeshiftTickRun)
            handler.removeCallbacks(mHideTimeshiftRun)
        }
    }

    /** 单击画面：普通流与网页直播共用。横屏全屏时支持抽屉开合与左右分屏唤起 */
    private fun handlePlayerTap(xFraction: Float? = null) {
        if (liveFullscreen) {
            // 抽屉打开时，点画面其它位置收回
            if (fullscreenChannelsOpen) {
                fullscreenChannelsOpen = false
                showPlayerControls()
                return
            }
            if (fullscreenSettingsOpen) {
                fullscreenSettingsOpen = false
                showPlayerControls()
                return
            }
            // 抽屉未打开时：点左面显示左侧频道，点右面显示右侧设置
            if (xFraction != null) {
                if (xFraction < 0.32f) {
                    toggleFullscreenChannels()
                    return
                }
                if (xFraction > 0.68f) {
                    toggleFullscreenSettings()
                    return
                }
            }
        }
        if (controlsVisible) {
            controlsVisible = false
            handler.removeCallbacks(mHideControlsRun)
        } else {
            showPlayerControls()
        }
    }

    private fun togglePlayPause() {
        if (webLiveActive) {
            val controller = webController ?: return
            if (playing) {
                controller.setPlaybackPaused(true)
                playing = false
                handler.removeCallbacks(mHideEpgBarRun)
            } else {
                controller.setPlaybackPaused(false)
                playing = true
                scheduleEpgBarHide()
            }
            scheduleTimeshiftHide()
            showPlayerControls()
            return
        }
        val vv = mVideoView ?: return
        if (vv.isPlaying) {
            vv.pause()
            playing = false
            // 原逻辑：暂停时取消底部 EPG 信息条的倒计时
            handler.removeCallbacks(mHideEpgBarRun)
        } else {
            vv.start()
            playing = true
            scheduleEpgBarHide()
        }
        scheduleTimeshiftHide()
        showPlayerControls()
    }

    private val mHideControlsRun = Runnable {
        if (playing && !showTimeshiftBar && !fullscreenSettingsOpen && !fullscreenChannelsOpen) {
            controlsVisible = false
        }
    }

    /** 显示悬浮控制条，并在播放中延时自动隐藏 */
    private fun showPlayerControls() {
        controlsVisible = true
        handler.removeCallbacks(mHideControlsRun)
        if (playing) handler.postDelayed(mHideControlsRun, CONTROLS_HIDE_DELAY)
    }

    /** 切换直播全屏：进入横屏全屏，退出回到竖屏 */
    private fun toggleLiveFullscreen() {
        liveFullscreen = !liveFullscreen
        if (liveFullscreen) {
            PlayerOrientation.enterFullscreen(this, false)
        } else {
            fullscreenSettingsOpen = false
            fullscreenChannelsOpen = false
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        refreshSystemBars()
        showPlayerControls()
        refreshPipParams()
    }

    private fun seekTimeshiftTo(positionMs: Int) {
        mVideoView?.seekTo(positionMs.toLong())
        timeshiftPosition = positionMs
        scheduleTimeshiftHide()
    }

    private fun durationToString(duration: Int): String {
        var value = duration
        if (value < 0) value = 0
        val dur = value / 1000
        val hour = dur / 3600
        val min = (dur / 60) % 60
        val sec = dur % 60
        return if (hour > 0) {
            val minText = if (min > 9) "$min" else "0$min"
            val secText = if (sec > 9) "$sec" else "0$sec"
            "$hour:$minText:$secText"
        } else {
            val minText = if (min > 9) "$min" else "0$min"
            val secText = if (sec > 9) "$sec" else "0$sec"
            "$minText:$secText"
        }
    }

    // ================= 播放器初始化 / 换源重试 =================

    private fun initVideoView() {
        val vv = mVideoView ?: return
        val controller = LiveController(this)
        controller.setListener(object : LiveController.LiveControlListener {
            override fun singleTap(xFraction: Float, yFraction: Float): Boolean {
                handlePlayerTap(xFraction)
                return true
            }

            override fun longPress() {
                if (isBack) {
                    // 手机换源和显示时移控制栏
                    showProgressBars(true)
                } else {
                    showSettingGroup()
                }
            }

            override fun playStateChanged(playState: Int) {
                if (webLiveActive) return
                handler.removeCallbacks(mConnectTimeoutChangeSourceRun)
                when (playState) {
                    VideoView.STATE_IDLE, VideoView.STATE_PAUSED -> {
                        // 空闲 / 暂停：不触发自动换源
                    }
                    VideoView.STATE_PREPARED, VideoView.STATE_BUFFERED, VideoView.STATE_PLAYING -> {
                        hideSwitchChannelSnapshot()
                        if (resolutionInfoPending) {
                            resolutionInfoRetryCount = 0
                            handler.removeCallbacks(mUpdateResolutionInfoRun)
                            handler.post(mUpdateResolutionInfoRun)
                        }
                        currentLiveChangeSourceTimes = 0
                        allowLiveSwitchPlayer = true
                    }
                    VideoView.STATE_ERROR, VideoView.STATE_PLAYBACK_COMPLETED -> {
                        hideSwitchChannelSnapshot()
                        handler.postDelayed(mConnectTimeoutChangeSourceRun, 3500)
                    }
                    VideoView.STATE_PREPARING, VideoView.STATE_BUFFERING -> {
                        handler.postDelayed(
                            mConnectTimeoutChangeSourceRun,
                            (HawkConfig.liveConnectTimeoutLevel() + 1) * 5000L
                        )
                    }
                    else -> LOG.i("echo-Unexpected live_play state: $playState")
                }
                playing = mVideoView?.isPlaying == true
                refreshPipParams()
                if (playing) {
                    showPlayerControls()
                } else {
                    handler.removeCallbacks(mHideControlsRun)
                    controlsVisible = true
                }
            }

            override fun changeSource(direction: Int) {
                if (direction > 0) {
                    if (isBack) {
                        showProgressBars(true)
                    } else {
                        playNextSource()
                    }
                } else {
                    playPreSource()
                }
            }
        })
        controller.setCanChangePosition(false)
        controller.setEnableInNormal(true)
        controller.setGestureEnabled(true)
        controller.setDoubleTapTogglePlayEnabled(false)
        vv.setVideoController(controller)
        vv.setProgressManager(null)
    }

    private fun switchLivePlayerAndReplay(): Boolean {
        val vv = mVideoView
        val item = currentLiveChannelItem
        if (webLiveActive || !allowLiveSwitchPlayer || item == null || vv == null) return false
        handler.removeCallbacks(mConnectTimeoutChangeSourceRun)
        vv.release()
        if (!livePlayerManager.switchLivePlayer(vv)) {
            allowLiveSwitchPlayer = false
            return false
        }
        allowLiveSwitchPlayer = false
        val retryUrl = if (isSHIYI && !TextUtils.isEmpty(playUrl)) playUrl else item.url
        vv.setUrl(retryUrl, liveChannelHeader())
        vv.start()
        return true
    }

    private val mConnectTimeoutChangeSourceRun = Runnable {
        if (webLiveActive) return@Runnable
        if (switchLivePlayerAndReplay()) return@Runnable
        currentLiveChangeSourceTimes++
        val item = currentLiveChannelItem
        if (item == null) {
            currentLiveChangeSourceTimes = 0
            return@Runnable
        }
        if (item.sourceNum == currentLiveChangeSourceTimes) {
            currentLiveChangeSourceTimes = 0
            val groupChannelIndex = getNextChannel(if (Hawk.get(HawkConfig.LIVE_CHANNEL_REVERSE, false)) -1 else 1)
            playChannel(groupChannelIndex[0], groupChannelIndex[1], false)
        } else {
            playNextSource()
        }
    }

    // ================= 日期列表（EPG 面板） =================

    private fun initEpgDateView() {
        val dates = ArrayList<LiveEpgDate>()
        val calendar = Calendar.getInstance()
        calendar.time = Date()
        val datePresentFormat = SimpleDateFormat("MM-dd")
        calendar.add(Calendar.DAY_OF_MONTH, 0)
        for (i in 0 until 1) {
            val dateIns = calendar.time
            val epgDate = LiveEpgDate()
            epgDate.index = i
            epgDate.datePresented = datePresentFormat.format(dateIns)
            epgDate.dateParamVal = dateIns
            dates.add(epgDate)
        }
        epgDates = dates
        selectedEpgDateIndex = 0
    }

    private fun initDayList() {
        liveDayList.clear()
        val daylist = LiveDayListGroup()
        val newday = Date(nowday.time)
        val dayName = formatDate1.format(newday)
        LOG.i("echo-date$dayName")
        daylist.groupIndex = 0
        daylist.groupName = dayName
        liveDayList.add(daylist)
    }

    // ================= 遥控器按键 =================

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (panelState) {
                PANEL_CHANNEL -> if (handleChannelPanelKeyDown(keyCode)) return true
                PANEL_EPG -> if (handleEpgPanelKeyDown(keyCode)) return true
                PANEL_SETTING -> if (handleSettingPanelKeyDown(keyCode)) return true
            }
            if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_INFO || keyCode == KeyEvent.KEYCODE_HELP) {
                showSettingGroup()
            } else if (!isListOrSettingLayoutVisible()) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (Hawk.get(HawkConfig.LIVE_CHANNEL_REVERSE, false)) playNext() else playPrevious()
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (Hawk.get(HawkConfig.LIVE_CHANNEL_REVERSE, false)) playPrevious() else playNext()
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (isBack) seekByStep(-1) else playPreSource()
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (isBack) seekByStep(1) else playNextSource()
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (isBack && showTimeshiftBar) togglePlayPause()
                    }
                    else -> {
                        var digit = -1
                        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
                            digit = keyCode - KeyEvent.KEYCODE_0
                        } else if (keyCode >= KeyEvent.KEYCODE_NUMPAD_0 && keyCode <= KeyEvent.KEYCODE_NUMPAD_9) {
                            digit = keyCode - KeyEvent.KEYCODE_NUMPAD_0
                        }
                        if (digit >= 0) numericKeyDown(digit)
                    }
                }
            }
        } else if (event.action == KeyEvent.ACTION_UP) {
            if (!isListOrSettingLayoutVisible()) {
                if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == KeyEvent.KEYCODE_ENTER
                        || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) && event.repeatCount == 0
                ) {
                    showChannelList()
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) && event.repeatCount == 0
        ) {
            val runnable = Runnable { showSettingGroup() }
            mLongPressRunnable = runnable
            mmHandler.postDelayed(runnable, LONG_PRESS_DELAY)
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
            || keyCode == KeyEvent.KEYCODE_ENTER
            || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        ) {
            removeLongPressCallback()
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun removeLongPressCallback() {
        mLongPressRunnable?.let {
            mmHandler.removeCallbacks(it)
            mLongPressRunnable = null
        }
    }

    private fun seekByStep(direction: Int) {
        if (!showTimeshiftBar) {
            showProgressBars(true)
            return
        }
        val step = 10 * 1000
        var target = timeshiftPosition + direction * step
        if (target < 0) target = 0
        if (timeshiftDuration > 0 && target > timeshiftDuration) target = timeshiftDuration
        timeshiftSliderValue = if (timeshiftDuration > 0) target.toFloat() / timeshiftDuration.toFloat() else 0f
        seekTimeshiftTo(target)
        showTimeshiftBar = true
    }

    private fun handleChannelPanelKeyDown(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                schedulePanelHide()
                if (channelPanelZone == 1) {
                    channelPanelZone = 0
                    focusedGroupIndex = selectedGroupIndex
                } else {
                    moveChannelGroup(-1)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                schedulePanelHide()
                if (channelPanelZone == 0) {
                    focusChannelFromSelectedGroup()
                } else {
                    moveChannelFocus(1)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                schedulePanelHide()
                if (channelPanelZone == 0) moveChannelGroup(-1) else moveChannelFocus(-3)
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                schedulePanelHide()
                if (channelPanelZone == 0) moveChannelGroup(1) else moveChannelFocus(3)
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (channelPanelZone == 0) {
                    val groupIndex = if (focusedGroupIndex >= 0) focusedGroupIndex else selectedGroupIndex
                    if (groupIndex >= 0) selectChannelGroup(groupIndex, true, -1)
                } else {
                    clickLiveChannel(if (focusedChannelIndex >= 0) focusedChannelIndex else 0)
                }
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                showSettingGroup()
                return true
            }
        }
        return false
    }

    private fun moveChannelGroup(delta: Int) {
        if (liveChannelGroupList.isEmpty()) return
        var index = if (focusedGroupIndex >= 0) focusedGroupIndex else selectedGroupIndex
        if (index < 0) index = currentChannelGroupIndex
        index = (index + delta).coerceIn(0, liveChannelGroupList.size - 1)
        selectChannelGroup(index, true, -1)
    }

    private fun moveChannelFocus(delta: Int) {
        if (channelList.isEmpty()) return
        var index = if (focusedChannelIndex >= 0) focusedChannelIndex else 0
        index = (index + delta).coerceIn(0, channelList.size - 1)
        focusedChannelIndex = index
    }

    private fun focusChannelFromSelectedGroup() {
        var groupIndex = selectedGroupIndex
        if (groupIndex < 0) groupIndex = currentChannelGroupIndex
        if (groupIndex < 0 || groupIndex >= liveChannelGroupList.size) return
        if (isNeedInputPassword(groupIndex)) {
            showPasswordDialog(groupIndex, -1)
            return
        }
        channelPanelZone = 1
        selectedGroupIndex = groupIndex
        channelList = ArrayList(getLiveChannels(groupIndex))
        mLastChannelGroupIndex = groupIndex
        mLastChannelList = ArrayList(channelList)
        focusedGroupIndex = -1
        selectedChannelIndex = if (groupIndex == currentChannelGroupIndex) currentLiveChannelIndex else -1
        focusedChannelIndex = if (groupIndex == currentChannelGroupIndex && currentLiveChannelIndex >= 0) currentLiveChannelIndex else 0
    }

    private fun handleEpgPanelKeyDown(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                epgPanelZone = 0
                schedulePanelHide()
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                epgPanelZone = 1
                schedulePanelHide()
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                moveEpgFocus(-1)
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                moveEpgFocus(1)
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val position = if (focusedEpgIndex >= 0) focusedEpgIndex else selectedEpgIndex
                if (position >= 0) onEpgItemClick(position)
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                showSettingGroup()
                return true
            }
        }
        return false
    }

    private fun moveEpgFocus(delta: Int) {
        if (epgList.isEmpty()) return
        if (epgPanelZone == 0) {
            if (epgDates.isEmpty()) return
            selectedEpgDateIndex = (selectedEpgDateIndex + delta).coerceIn(0, epgDates.size - 1)
            getEpg(epgDates[selectedEpgDateIndex].dateParamVal ?: Date())
            schedulePanelHide()
            return
        }
        var index = if (focusedEpgIndex >= 0) focusedEpgIndex else selectedEpgIndex
        if (index < 0) index = 0
        index = (index + delta).coerceIn(0, epgList.size - 1)
        focusedEpgIndex = index
        schedulePanelHide()
    }

    private fun handleSettingPanelKeyDown(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (settingPanelZone == 1) {
                    settingPanelZone = 0
                    focusedSettingGroupIndex = selectedSettingGroupIndex
                } else {
                    moveSettingGroup(-1)
                }
                scheduleSettingHide()
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (settingPanelZone == 0) {
                    settingPanelZone = 1
                    focusedSettingItemIndex = if (resolveSelectedSettingItemIndex() >= 0) resolveSelectedSettingItemIndex() else 0
                } else {
                    moveSettingItem(1)
                }
                scheduleSettingHide()
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (settingPanelZone == 0) moveSettingGroup(-1) else moveSettingItem(-1)
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (settingPanelZone == 0) moveSettingGroup(1) else moveSettingItem(1)
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (settingPanelZone == 0) {
                    val groupIndex = if (focusedSettingGroupIndex >= 0) focusedSettingGroupIndex else selectedSettingGroupIndex
                    if (groupIndex >= 0) selectSettingGroup(groupIndex, false)
                } else {
                    clickSettingItem(if (focusedSettingItemIndex >= 0) focusedSettingItemIndex else 0)
                }
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                closePanel()
                return true
            }
        }
        return false
    }

    private fun moveSettingGroup(delta: Int) {
        if (settingGroups.isEmpty()) return
        var position = settingGroups.indexOfFirst { it.groupIndex == selectedSettingGroupIndex }
        if (position < 0) position = 0 else position = (position + delta).coerceIn(0, settingGroups.size - 1)
        val group = settingGroups[position]
        focusedSettingGroupIndex = group.groupIndex
        selectSettingGroup(group.groupIndex, true)
    }

    private fun moveSettingItem(delta: Int) {
        if (settingItems.isEmpty()) return
        var index = if (focusedSettingItemIndex >= 0) focusedSettingItemIndex else 0
        index = (index + delta).coerceIn(0, settingItems.size - 1)
        focusedSettingItemIndex = index
        scheduleSettingHide()
    }

    // ================= EPG 条目点击（直播 / 回看） =================

    private fun onEpgItemClick(position: Int) {
        if (position == currentLiveLookBackIndex) return
        val date = epgDates.getOrNull(selectedEpgDateIndex)?.dateParamVal ?: Date()
        val selectedData = epgList.getOrNull(position) ?: return
        val startTime = selectedData.startdateTime ?: return
        val endTime = selectedData.enddateTime ?: return
        val now = Date()
        if (now.before(startTime)) return
        if (now.after(endTime) && !canCurrentChannelCatchup()) return
        currentLiveLookBackIndex = position
        selectedEpgIndex = position
        val vv = mVideoView ?: return
        val item = currentLiveChannelItem ?: return
        if (!now.before(startTime) && !now.after(endTime)) {
            // 正在直播：回到直播流
            vv.release()
            isSHIYI = false
            vv.setUrl(item.url, liveChannelHeader())
            vv.start()
            shiyiEpgIndex = -1
            shiyiEpgDate = null
            shiyiActive = false
            showProgressBars(false)
            return
        }
        var shiyiUrl = item.url
        if (now.before(startTime)) {
            // 未开始，保持原逻辑（不处理）
        } else if (canCurrentChannelCatchup()) {
            if (panelState == PANEL_CHANNEL || panelState == PANEL_EPG) {
                handler.removeCallbacks(mHidePanelRun)
                handler.postDelayed(mHidePanelRun, 100)
            }
            vv.release()
            isSHIYI = true
            shiyiUrl = buildCatchupUrl(shiyiUrl, selectedData)
            if (TextUtils.isEmpty(shiyiUrl)) return
            LOG.i("echo-回看地址playUrl :$shiyiUrl")
            playUrl = shiyiUrl
            vv.setUrl(playUrl, liveChannelHeader())
            vv.start()
            shiyiEpgIndex = position
            shiyiEpgDate = timeFormat.format(date)
            shiyiActive = true
            shiyi_time_c = getCatchupDurationSeconds(selectedData)
            timeshiftDuration = shiyi_time_c * 1000
            timeshiftPosition = PlayerUtils.safeTimeMs(vv.currentPosition)
            timeshiftSliderValue = if (timeshiftDuration > 0) timeshiftPosition.toFloat() / timeshiftDuration.toFloat() else 0f
            showProgressBars(true)
            isBack = true
        }
    }

    // ================= Compose UI =================

    @Composable
    override fun Content() {
        val typography = LocalBlinkTypography.current
        val screenWidth = LocalConfiguration.current.screenWidthDp.dp
        // 横屏全屏设置抽屉：从右侧滑出，视频区同步缩到左侧（分屏效果）
        val drawerWidth by animateDpAsState(
            targetValue = if (!pipMode && liveFullscreen && fullscreenSettingsOpen) screenWidth * 0.42f else 0.dp,
            animationSpec = tween(240),
            label = "live-settings-drawer"
        )
        // 横屏全屏频道列表抽屉：从左侧滑出，视频区同步缩到右侧（分屏效果）
        val channelDrawerWidth by animateDpAsState(
            targetValue = if (!pipMode && liveFullscreen && fullscreenChannelsOpen) screenWidth * 0.42f else 0.dp,
            animationSpec = tween(240),
            label = "live-channels-drawer"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 播放器区（黑底）：竖屏 16:9，全屏时铺满；控制按钮悬浮在画面上
                Box(
                    modifier = if (pipMode || liveFullscreen) {
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .padding(
                                start = if (pipMode) 0.dp else channelDrawerWidth,
                                end = if (pipMode) 0.dp else drawerWidth
                            )
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(Color.Black)
                    }
                ) {
                    VideoStage(modifier = Modifier.fillMaxSize())
                    // 画中画模式仅保留视频画面，隐藏全部控制与覆盖层
                    if (!pipMode) {
                    if (webLiveActive) {
                        val controller = webController
                        if (controller != null) {
                            WebLiveStage(
                                controller = controller,
                                modifier = Modifier.fillMaxSize(),
                                onTap = { fx -> handlePlayerTap(fx) },
                                onLongPress = { showSettingGroup() }
                            )
                        }
                    }
                    if (emptyLive) EmptyLiveOverlay(modifier = Modifier.fillMaxSize())
                    if (showSnapshot) SnapshotOverlay(modifier = Modifier.fillMaxSize())
                    if (loadingLive) LoadingOverlay(modifier = Modifier.fillMaxSize())
                    if (showChannelNo) ChannelNumberOverlay(modifier = Modifier.fillMaxSize())
                    if (showTimeshiftBar && !playing) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "▶",
                                color = BlinkColors.TextPrimary,
                                style = typography.display
                            )
                        }
                    }
                    if (showTimeshiftBar) {
                        TimeShiftBar(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        )
                    }
                    if (epgBarVisible && !showTimeshiftBar) {
                        BottomEpgBar(
                            controlsShown = controlsVisible,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        )
                    }
                    if (controlsVisible) {
                        PlayerTopBar(
                            fullscreen = liveFullscreen,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                        if (!showTimeshiftBar) {
                            PlayerControlBar(
                                fullscreen = liveFullscreen,
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }
                    }
                    }
                }
                if (!liveFullscreen && !pipMode) {
                    // 频道信息卡：节目 + 线路切换 + 设置入口
                    ChannelInfoCard()
                    // 频道 / 节目单 / 设置 切换
                    PanelTabs()
                    // 列表区：始终显示在播放器下方
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        when (panelState) {
                            PANEL_EPG -> EpgPanel(modifier = Modifier.fillMaxSize())
                            PANEL_SETTING -> SettingPanel(modifier = Modifier.fillMaxSize())
                            else -> ChannelPanel(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
            // 横屏频道列表抽屉（左侧分屏）
            if (!pipMode && liveFullscreen && channelDrawerWidth > 0.dp) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(channelDrawerWidth)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .border(BlinkDimens.Stroke, BlinkColors.Divider)
                ) {
                    // 抽屉底色跟随软件主题包（渐变 + 光斑）
                    ThemeBackdrop(modifier = Modifier.matchParentSize())
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = BlinkDimens.Space16,
                                    end = BlinkDimens.Space8,
                                    top = BlinkDimens.Space8,
                                    bottom = BlinkDimens.Space4
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "频道",
                                color = BlinkColors.TextPrimary,
                                style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "✕",
                                color = BlinkColors.TextSecondary,
                                style = typography.sub,
                                modifier = Modifier
                                    .clip(BlinkShapes.Capsule)
                                    .clickable {
                                        fullscreenChannelsOpen = false
                                        showPlayerControls()
                                    }
                                    .padding(
                                        horizontal = BlinkDimens.Space8,
                                        vertical = BlinkDimens.Space4
                                    )
                            )
                        }
                        ChannelPanel(modifier = Modifier.weight(1f))
                    }
                }
            }
            // 横屏设置抽屉（右侧分屏）
            if (!pipMode && liveFullscreen && drawerWidth > 0.dp) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(drawerWidth)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .border(BlinkDimens.Stroke, BlinkColors.Divider)
                ) {
                    // 抽屉底色跟随软件主题包（渐变 + 光斑）
                    ThemeBackdrop(modifier = Modifier.matchParentSize())
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = BlinkDimens.Space16,
                                    end = BlinkDimens.Space8,
                                    top = BlinkDimens.Space8,
                                    bottom = BlinkDimens.Space4
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "设置",
                                color = BlinkColors.TextPrimary,
                                style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "✕",
                                color = BlinkColors.TextSecondary,
                                style = typography.sub,
                                modifier = Modifier
                                    .clip(BlinkShapes.Capsule)
                                    .clickable {
                                        fullscreenSettingsOpen = false
                                        showPlayerControls()
                                    }
                                    .padding(
                                        horizontal = BlinkDimens.Space8,
                                        vertical = BlinkDimens.Space4
                                    )
                            )
                        }
                        SettingPanel(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    /** 底部内容切换：频道 / 节目单 / 设置 */
    @Composable
    private fun PanelTabs() {
        val active = when (panelState) {
            PANEL_EPG -> PANEL_EPG
            PANEL_SETTING -> PANEL_SETTING
            else -> PANEL_CHANNEL
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space4),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
        ) {
            BlinkChip(
                text = "频道",
                selected = active == PANEL_CHANNEL,
                onClick = {
                    if (panelState == PANEL_EPG || panelState == PANEL_SETTING) {
                        closePanel()
                        openedChannelPanel()
                        refreshChannelList(selectedGroupIndex)
                    }
                }
            )
            BlinkChip(
                text = "节目单",
                selected = active == PANEL_EPG,
                onClick = {
                    if (panelState == PANEL_EPG) closePanel() else openEpgPanel()
                }
            )
            BlinkChip(
                text = "设置",
                selected = active == PANEL_SETTING,
                onClick = { showSettingGroup() }
            )
        }
    }

    @Composable
    private fun VideoStage(modifier: Modifier = Modifier) {
        AndroidView(
            factory = { ctx ->
                val videoView = VideoView<AbstractPlayer>(ctx)
                videoView.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                videoView.setBackgroundColor(android.graphics.Color.BLACK)
                mVideoView = videoView
                initVideoView()
                videoView
            },
            modifier = modifier
        )
    }

    /** 播放器顶部栏（悬浮在画面上）：返回 + 频道名 / 线路 + 时间 / 电量 */
    @Composable
    private fun PlayerTopBar(fullscreen: Boolean = false, modifier: Modifier = Modifier) {
        val typography = LocalBlinkTypography.current
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to BlinkColors.Scrim.copy(alpha = 0.55f),
                        1f to Color.Transparent
                    )
                )
                .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "‹",
                color = BlinkColors.TextPrimary,
                fontSize = 22.sp,
                modifier = Modifier
                    .clickable { if (fullscreen) toggleLiveFullscreen() else onBackPressed() }
                    .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space2)
            )
            Spacer(modifier = Modifier.width(BlinkDimens.Space4))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channelNameText.ifEmpty { "未选择频道" },
                    color = BlinkColors.TextPrimary,
                    style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (sourceText.isNotEmpty()) {
                    Text(
                        text = sourceText,
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        maxLines = 1
                    )
                }
            }
            if (topStatusVisible) {
                if (netSpeedText.isNotEmpty()) {
                    StatusText(netSpeedText)
                    Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                }
                if (resolutionText.isNotEmpty()) {
                    StatusText(resolutionText)
                    Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                }
            }
            if (clockText.isNotEmpty()) {
                Text(
                    text = clockText,
                    color = BlinkColors.TextPrimary,
                    style = typography.caption
                )
            }
            if (batteryLevel >= 0) {
                Spacer(modifier = Modifier.width(BlinkDimens.Space4))
                BatteryIndicator(level = batteryLevel)
            }
            if (fullscreen) {
                Spacer(modifier = Modifier.width(BlinkDimens.Space4))
                PlayerIconButton(
                    content = {
                        Text(
                            text = "☰",
                            color = if (fullscreenChannelsOpen) LocalBlinkTheme.current.accent
                            else BlinkColors.TextPrimary,
                            fontSize = 16.sp
                        )
                    }
                ) { toggleFullscreenChannels() }
                Spacer(modifier = Modifier.width(BlinkDimens.Space4))
                PlayerIconButton(
                    content = {
                        Text(
                            text = "⚙",
                            color = if (fullscreenSettingsOpen) LocalBlinkTheme.current.accent
                            else BlinkColors.TextPrimary,
                            fontSize = 16.sp
                        )
                    }
                ) { toggleFullscreenSettings() }
            }
        }
    }

    /** 播放器底部控制条（悬浮在画面上）：暂停/播放 + 刷新 + 时移 + 全屏 */
    @Composable
    private fun PlayerControlBar(fullscreen: Boolean = false, modifier: Modifier = Modifier) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to BlinkColors.Scrim.copy(alpha = 0.55f)
                    )
                )
                .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerIconButton(text = if (playing) "❚❚" else "▶") {
                togglePlayPause()
                showPlayerControls()
            }
            Spacer(modifier = Modifier.width(BlinkDimens.Space4))
            PlayerIconButton(text = "⟳") {
                if (webLiveActive) {
                    webController?.retry()
                } else {
                    refreshLiveChannelListAndPlay(
                        getPreferredLiveRefreshChannelName(),
                        getPreferredLiveRefreshSourceIndex()
                    )
                }
                showPlayerControls()
            }
            Spacer(modifier = Modifier.weight(1f))
            if (isBack) {
                BlinkChip(
                    text = "时移",
                    selected = showTimeshiftBar,
                    onClick = { showProgressBars(!showTimeshiftBar) }
                )
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            }
            if (!webLiveActive && PipController.isSupported(this@LivePlayActivity)) {
                PlayerIconButton(
                    content = {
                        PipIcon(modifier = Modifier.size(16.dp))
                    }
                ) { enterPipMode() }
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            }
            PlayerIconButton(
                content = {
                    FullscreenIcon(
                        exit = fullscreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
            ) { toggleLiveFullscreen() }
        }
    }

    /** 画中画图标：大窗内右下角小窗 */
    @Composable
    private fun PipIcon(modifier: Modifier = Modifier) {
        val color = BlinkColors.TextPrimary
        Canvas(modifier = modifier) {
            val s = size.minDimension
            val stroke = s * 0.10f
            val inset = s * 0.12f
            drawRoundRect(
                color = color,
                topLeft = Offset(inset, inset),
                size = Size(s - inset * 2, s - inset * 2),
                cornerRadius = CornerRadius(s * 0.14f),
                style = Stroke(width = stroke)
            )
            val innerW = (s - inset * 2) * 0.44f
            val innerH = innerW * 0.62f
            val innerLeft = s - inset - stroke * 1.4f - innerW
            val innerTop = s - inset - stroke * 1.4f - innerH
            drawRoundRect(
                color = color,
                topLeft = Offset(innerLeft, innerTop),
                size = Size(innerW, innerH),
                cornerRadius = CornerRadius(s * 0.05f)
            )
        }
    }

    @Composable
    private fun PlayerIconButton(
        text: String? = null,
        content: (@Composable () -> Unit)? = null,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Box(
            modifier = modifier
                .size(38.dp)
                .clip(BlinkShapes.Capsule)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (content != null) {
                content()
            } else {
                Text(
                    text = text.orEmpty(),
                    color = BlinkColors.TextPrimary,
                    fontSize = 15.sp
                )
            }
        }
    }

    /** 电量图标：外框 + 正极 + 按电量填充 */
    @Composable
    private fun BatteryIndicator(level: Int, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.size(width = 24.dp, height = 12.dp)) {
            val w = size.width
            val h = size.height
            val stroke = 1.5.dp.toPx()
            val bodyW = w - stroke * 2.2f
            drawRoundRect(
                color = BlinkColors.TextPrimary,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(bodyW - stroke, h - stroke),
                cornerRadius = CornerRadius(2.dp.toPx()),
                style = Stroke(width = stroke)
            )
            // 正极
            drawRoundRect(
                color = BlinkColors.TextPrimary,
                topLeft = Offset(bodyW, h * 0.32f),
                size = Size(stroke * 1.4f, h * 0.36f),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
            // 电量填充
            val innerPad = stroke * 1.6f
            val fillMax = bodyW - stroke - innerPad * 2
            val fillW = fillMax * (level.coerceIn(0, 100) / 100f)
            if (fillW > 0f) {
                drawRoundRect(
                    color = if (level <= 20) BlinkColors.Warning else BlinkColors.TextPrimary,
                    topLeft = Offset(stroke / 2f + innerPad, innerPad + stroke / 2f),
                    size = Size(fillW, h - innerPad * 2 - stroke),
                    cornerRadius = CornerRadius(1.dp.toPx())
                )
            }
        }
    }

    /** 全屏 / 退出全屏图标 */
    @Composable
    private fun FullscreenIcon(exit: Boolean, modifier: Modifier = Modifier) {
        val color = BlinkColors.TextPrimary
        Canvas(modifier = modifier) {
            val s = size.minDimension
            val stroke = s * 0.10f
            if (!exit) {
                // 四角括号：进入全屏
                val inset = s * 0.14f
                val arm = s * 0.30f
                val l = inset
                val t = inset
                val r = s - inset
                val b = s - inset
                drawLine(color, Offset(l, t), Offset(l + arm, t), stroke, StrokeCap.Round)
                drawLine(color, Offset(l, t), Offset(l, t + arm), stroke, StrokeCap.Round)
                drawLine(color, Offset(r, t), Offset(r - arm, t), stroke, StrokeCap.Round)
                drawLine(color, Offset(r, t), Offset(r, t + arm), stroke, StrokeCap.Round)
                drawLine(color, Offset(l, b), Offset(l + arm, b), stroke, StrokeCap.Round)
                drawLine(color, Offset(l, b), Offset(l, b - arm), stroke, StrokeCap.Round)
                drawLine(color, Offset(r, b), Offset(r - arm, b), stroke, StrokeCap.Round)
                drawLine(color, Offset(r, b), Offset(r, b - arm), stroke, StrokeCap.Round)
            } else {
                // 四角向内箭头：退出全屏
                val start = s * 0.14f
                val end = s * 0.46f
                val head = s * 0.18f
                val corners = listOf(
                    Pair(Offset(start, start), Offset(end, end)),
                    Pair(Offset(s - start, start), Offset(s - end, end)),
                    Pair(Offset(start, s - start), Offset(end, s - end)),
                    Pair(Offset(s - start, s - start), Offset(s - end, s - end))
                )
                for ((from, to) in corners) {
                    val dx = if (to.x > from.x) 1f else -1f
                    val dy = if (to.y > from.y) 1f else -1f
                    drawLine(color, from, to, stroke, StrokeCap.Round)
                    drawLine(color, to, Offset(to.x - dx * head, to.y), stroke, StrokeCap.Round)
                    drawLine(color, to, Offset(to.x, to.y - dy * head), stroke, StrokeCap.Round)
                }
            }
        }
    }

    /** 频道信息卡：频道名 + 当前节目 + 进度 + 线路切换 + 设置入口 */
    @Composable
    private fun ChannelInfoCard() {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        Column(
            modifier = Modifier.padding(
                horizontal = BlinkDimens.PageHorizontal,
                vertical = BlinkDimens.Space8
            )
        ) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = BlinkShapes.Card
            ) {
                Column(modifier = Modifier.padding(BlinkDimens.Space12)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = channelNameText.ifEmpty { "未选择频道" },
                                    color = BlinkColors.TextPrimary,
                                    style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (channelNumText.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                                    Tag(text = "#$channelNumText")
                                }
                            }
                            Text(
                                text = "$curEpgTimeText  $curEpgNameText",
                                color = BlinkColors.TextSecondary,
                                style = typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // 线路切换
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(BlinkShapes.Capsule)
                                .background(BlinkColors.GhostFill)
                                .border(BlinkDimens.Stroke, BlinkColors.Stroke, BlinkShapes.Capsule)
                        ) {
                            Text(
                                text = "‹",
                                color = BlinkColors.TextPrimary,
                                style = typography.sub,
                                modifier = Modifier
                                    .clip(BlinkShapes.Capsule)
                                    .clickable { playPreSource() }
                                    .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4)
                            )
                            Text(
                                text = sourceText.ifEmpty { "线路1/1" },
                                color = BlinkColors.TextPrimary,
                                style = typography.caption,
                                maxLines = 1
                            )
                            Text(
                                text = "›",
                                color = BlinkColors.TextPrimary,
                                style = typography.sub,
                                modifier = Modifier
                                    .clip(BlinkShapes.Capsule)
                                    .clickable { playNextSource() }
                                    .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4)
                            )
                        }
                        Spacer(modifier = Modifier.width(BlinkDimens.Space4))
                        // 设置入口（无外圈，简洁图标）
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(BlinkShapes.Capsule)
                                .clickable { showSettingGroup() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "⚙",
                                color = theme.accent,
                                fontSize = 16.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(BlinkDimens.Space8))
                    BlinkProgressBar(progress = currentEpgProgress())
                    Spacer(modifier = Modifier.height(BlinkDimens.Space8))
                    Text(
                        text = "接下播出 $nextEpgTimeText  $nextEpgNameText",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    @Composable
    private fun StatusText(text: String) {
        Text(
            text = text,
            color = BlinkColors.TextTertiary,
            style = LocalBlinkTypography.current.caption
        )
    }

    /** 当前节目已播进度，取不到 EPG 时为 0 */
    private fun currentEpgProgress(): Float {
        val now = Date()
        val current = epgList.firstOrNull {
            val start = it.startdateTime
            val end = it.enddateTime
            start != null && end != null && !now.before(start) && !now.after(end)
        } ?: return 0f
        val start = current.startdateTime ?: return 0f
        val end = current.enddateTime ?: return 0f
        val total = (end.time - start.time).toFloat()
        if (total <= 0f) return 0f
        return ((now.time - start.time) / total).coerceIn(0f, 1f)
    }

    @Composable
    private fun BottomEpgBar(controlsShown: Boolean = true, modifier: Modifier = Modifier) {
        val typography = LocalBlinkTypography.current
        val epgName = curEpgNameText.takeIf { it.isNotEmpty() && it != "暂无信息" }
        Box(
            modifier = modifier.padding(
                start = BlinkDimens.Space16,
                end = BlinkDimens.Space16,
                bottom = if (controlsShown) 54.dp else 12.dp
            ),
            contentAlignment = Alignment.Center
        ) {
            if (epgName != null) {
                Text(
                    text = epgName,
                    color = BlinkColors.TextPrimary,
                    style = typography.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    @Composable
    private fun ChannelLogo(modifier: Modifier = Modifier) {
        AndroidView(
            factory = { ctx ->
                ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE }
            },
            update = { imageView ->
                if (channelLogoUrl.isNotEmpty()) {
                    ImgUtil.load(
                        DefaultConfig.checkReplaceProxy(channelLogoUrl),
                        imageView,
                        1,
                        0,
                        0,
                        channelNameText,
                        ImageView.ScaleType.CENTER_INSIDE
                    )
                } else {
                    imageView.setImageDrawable(null)
                }
            },
            modifier = modifier
        )
    }

    @Composable
    private fun SnapshotOverlay(modifier: Modifier = Modifier) {
        Box(
            modifier = modifier.background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val bitmap = snapshotBitmap
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            CircularProgressIndicator(
                color = LocalBlinkTheme.current.accent,
                strokeWidth = BlinkDimens.Stroke,
                modifier = Modifier.size(BlinkComponent.TouchTarget)
            )
        }
    }

    @Composable
    private fun LoadingOverlay(modifier: Modifier = Modifier) {
        Box(
            modifier = modifier.background(BlinkColors.Scrim),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                color = LocalBlinkTheme.current.accent,
                strokeWidth = BlinkDimens.Stroke,
                modifier = Modifier.size(BlinkComponent.TouchTarget)
            )
        }
    }

    @Composable
    private fun ChannelNumberOverlay(modifier: Modifier = Modifier) {
        val typography = LocalBlinkTypography.current
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = channelNoText,
                color = BlinkColors.TextPrimary,
                style = typography.display,
                modifier = Modifier
                    .background(BlinkColors.Scrim, BlinkShapes.Radius12)
                    .padding(
                        horizontal = BlinkDimens.Space24,
                        vertical = BlinkDimens.Space8
                    )
            )
        }
    }

    @Composable
    private fun EmptyLiveOverlay(modifier: Modifier = Modifier) {
        val typography = LocalBlinkTypography.current
        Box(
            modifier = modifier.background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
            ) {
                Text(
                    text = "直播源加载失败",
                    color = BlinkColors.TextPrimary,
                    style = typography.sub.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "可在下方「设置」里切换直播源",
                    color = BlinkColors.TextSecondary,
                    style = typography.caption
                )
                BlinkButton(
                    text = "重试",
                    onClick = {
                        loadingLiveConfigOnEnter = false
                        initLiveChannelList()
                    }
                )
            }
        }
    }

    /** 直播频道列表：顶部分组胶囊 + 下方频道网格 */
    /** 频道列表：左侧竖排分组 + 右侧频道列表 */
    @Composable
    private fun ChannelPanel(modifier: Modifier = Modifier) {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        Row(modifier = modifier.fillMaxSize()) {
            // 左侧分组：选中项带高亮底色与左侧指示条
            LazyColumn(
                modifier = Modifier
                    .width(104.dp)
                    .fillMaxHeight()
                    .padding(start = BlinkDimens.Space8, bottom = BlinkDimens.Space16),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space4)
            ) {
                items(count = channelGroups.size) { index ->
                    val group = channelGroups[index]
                    val selected = group.groupIndex == selectedGroupIndex
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(BlinkShapes.Radius8)
                            .background(
                                if (selected) theme.accent.copy(alpha = 0.16f) else Color.Transparent
                            )
                            .clickable {
                                if (panelState != PANEL_CHANNEL) openedChannelPanel()
                                selectChannelGroup(group.groupIndex, true, -1)
                            }
                            .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space8)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(14.dp)
                                .clip(BlinkShapes.Capsule)
                                .background(if (selected) theme.accent else Color.Transparent)
                        )
                        Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                        Text(
                            text = group.groupName ?: "",
                            color = if (selected) theme.accent else BlinkColors.TextSecondary,
                            style = typography.sub.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(BlinkDimens.Space4))
            // 分组与频道之间的分隔线
            Box(
                modifier = Modifier
                    .padding(vertical = BlinkDimens.Space8)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(BlinkColors.Divider)
            )
            Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            // 右侧频道列表
            if (channelList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    EmptyState(
                        title = "暂无频道",
                        description = "直播源可能已失效，可在「设置」里切换直播源",
                        actionText = "重试",
                        onAction = {
                            loadingLiveConfigOnEnter = false
                            initLiveChannelList()
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(
                        top = BlinkDimens.Space4,
                        end = BlinkDimens.PageHorizontal,
                        bottom = BlinkDimens.Space24
                    ),
                    verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                ) {
                    items(count = channelList.size) { index ->
                        ChannelRow(index = index)
                    }
                }
            }
        }
    }

    @Composable
    private fun ChannelRow(index: Int) {
        val item = channelList.getOrNull(index) ?: return
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        val selected = index == selectedChannelIndex
        val focused = index == focusedChannelIndex
        val shape = BlinkShapes.Radius12
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    if (selected) {
                        theme.accent.copy(alpha = 0.16f)
                    } else {
                        BlinkColors.GhostFill
                    }
                )
                .border(
                    BlinkDimens.Stroke,
                    if (selected) theme.accent.copy(alpha = 0.7f)
                    else if (focused) theme.accent else BlinkColors.Stroke,
                    shape
                )
                .clickable { clickLiveChannel(index) }
                .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space8)
        ) {
            // 频道号徽标
            Box(
                modifier = Modifier
                    .clip(BlinkShapes.Radius8)
                    .background(
                        if (selected) theme.accent.copy(alpha = 0.24f) else BlinkColors.OverlayElevated
                    )
                    .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space4),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.channelNum.toString(),
                    color = if (selected) theme.accent else BlinkColors.TextTertiary,
                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold)
                )
            }
            Spacer(modifier = Modifier.width(BlinkDimens.Space12))
            Text(
                text = item.channelName ?: "",
                color = if (selected) theme.accent else BlinkColors.TextPrimary,
                style = typography.sub.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                Tag(text = "播放中")
            }
        }
    }

    @Composable
    private fun EpgPanel(modifier: Modifier = Modifier) {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        Column(modifier = modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BlinkDimens.PageHorizontal, vertical = BlinkDimens.Space4),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "节目单",
                    color = BlinkColors.TextPrimary,
                    style = typography.body.copy(fontWeight = FontWeight.SemiBold)
                )
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                Text(
                    text = (channelNameText + " " +
                        (epgDates.getOrNull(selectedEpgDateIndex)?.datePresented ?: "")).trim(),
                    color = BlinkColors.TextSecondary,
                    style = typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (epgDates.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = BlinkDimens.Space4),
                    contentPadding = PaddingValues(horizontal = BlinkDimens.PageHorizontal),
                    horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
                ) {
                    items(count = epgDates.size) { index ->
                        val date = epgDates[index]
                        BlinkChip(
                            text = date.datePresented ?: "",
                            selected = index == selectedEpgDateIndex,
                            onClick = {
                                selectedEpgDateIndex = index
                                getEpg(date.dateParamVal ?: Date())
                            }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    epgLoading -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            CircularProgressIndicator(
                                color = theme.accent,
                                strokeWidth = BlinkDimens.Stroke,
                                modifier = Modifier.size(BlinkComponent.TouchTarget)
                            )
                            Text(
                                text = "节目单加载中…",
                                color = BlinkColors.TextSecondary,
                                style = typography.caption
                            )
                        }
                    }
                    epgList.isEmpty() -> {
                        EmptyState(
                            title = "暂无节目信息",
                            description = "该频道暂无节目单数据",
                            actionText = "刷新",
                            onAction = {
                                getEpg(
                                    epgDates.getOrNull(selectedEpgDateIndex)?.dateParamVal
                                        ?: Date()
                                )
                            }
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = BlinkDimens.PageHorizontal,
                                end = BlinkDimens.PageHorizontal,
                                top = BlinkDimens.Space8,
                                bottom = BlinkDimens.Space24
                            ),
                            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space4)
                        ) {
                            items(count = epgList.size) { index ->
                                EpgRow(index = index)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun EpgRow(index: Int) {
        val epg = epgList[index]
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        val startTime = epg.startdateTime
        val endTime = epg.enddateTime
        val now = Date()
        var badge = ""
        var highlighted = false
        if (shiyiActive && shiyiEpgIndex == index && epg.currentEpgDate == shiyiEpgDate) {
            badge = "回看中"
        }
        if (startTime != null && endTime != null && !now.before(startTime) && !now.after(endTime)) {
            badge = "直播中"
            highlighted = true
        } else if (startTime != null && endTime != null && now.after(endTime) &&
            epgCanBack && badge.isEmpty()
        ) {
            badge = "回看"
        }
        val focused = index == focusedEpgIndex
        val selected = index == selectedEpgIndex
        val shape = BlinkShapes.Radius12
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    if (focused) {
                        theme.accent.copy(alpha = BlinkDimens.TagAlpha)
                    } else {
                        BlinkColors.GhostFill
                    }
                )
                .border(
                    BlinkDimens.Stroke,
                    if (focused) theme.accent else BlinkColors.Stroke,
                    shape
                )
                .clickable { onEpgItemClick(index) }
                .padding(
                    horizontal = BlinkDimens.Space12,
                    vertical = BlinkDimens.Space8
                )
        ) {
            Text(
                text = (epg.start ?: "") + "--" + (epg.end ?: ""),
                color = if (selected) theme.accent else BlinkColors.TextSecondary,
                style = typography.caption
            )
            Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            Text(
                text = epg.title ?: "",
                color = BlinkColors.TextPrimary,
                style = typography.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (badge.isNotEmpty()) {
                Tag(text = badge, highlighted = highlighted)
            }
        }
    }

    @Composable
    private fun SettingPanel(modifier: Modifier = Modifier) {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        if (settingGroups.isEmpty() && settingItems.isEmpty()) {
            EmptyState(
                title = "直播源未加载",
                description = "直播源失效或无配置，可前往配置管理切换直播源",
                actionText = "配置管理",
                onAction = { jumpActivity(ConfigManagerActivity::class.java) }
            )
            return
        }
        Row(modifier = modifier.fillMaxSize()) {
            // 左侧竖排分组导航
            LazyColumn(
                modifier = Modifier
                    .width(92.dp)
                    .fillMaxHeight()
                    .padding(start = BlinkDimens.Space8, bottom = BlinkDimens.Space16),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space4)
            ) {
                items(count = settingGroups.size) { index ->
                    val group = settingGroups[index]
                    val selected = group.groupIndex == selectedSettingGroupIndex
                    Text(
                        text = group.groupName ?: "",
                        color = if (selected) theme.accent else BlinkColors.TextSecondary,
                        style = typography.sub.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(BlinkShapes.Radius8)
                            .background(if (selected) BlinkColors.GhostFill else Color.Transparent)
                            .clickable {
                                settingPanelZone = 0
                                selectSettingGroup(group.groupIndex, false)
                            }
                            .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space8)
                    )
                }
            }
            Spacer(modifier = Modifier.width(BlinkDimens.Space8))
            // 右侧选择项
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(
                    end = BlinkDimens.PageHorizontal,
                    top = BlinkDimens.Space4,
                    bottom = BlinkDimens.Space24
                ),
                verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8)
            ) {
                items(count = settingItems.size) { index ->
                    val item = settingItems[index]
                    val selected = index == resolveSelectedSettingItemIndex()
                    val focused = index == focusedSettingItemIndex
                    val shape = BlinkShapes.Radius12
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(
                                if (selected) {
                                    theme.accent.copy(alpha = BlinkDimens.TagAlpha)
                                } else {
                                    BlinkColors.GhostFill
                                }
                            )
                            .border(
                                BlinkDimens.Stroke,
                                if (focused) theme.accent else BlinkColors.Stroke,
                                shape
                            )
                            .clickable { clickSettingItem(index) }
                            .padding(
                                horizontal = BlinkDimens.Space12,
                                vertical = BlinkDimens.Space12
                            )
                    ) {
                        Text(
                            text = item.itemName ?: "",
                            color = if (selected) theme.accent else BlinkColors.TextPrimary,
                            style = typography.sub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Text(
                                text = "已选",
                                color = theme.accent,
                                style = typography.caption
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun TimeShiftBar(modifier: Modifier = Modifier) {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        Box(modifier = modifier.padding(BlinkDimens.Space12)) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = BlinkShapes.Card
            ) {
                Column(modifier = Modifier.padding(BlinkDimens.Space12)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = durationToString(timeshiftPosition),
                            color = BlinkColors.TextSecondary,
                            style = typography.caption,
                            modifier = Modifier.width(BlinkComponent.OsdPlaySize)
                        )
                        Slider(
                            value = timeshiftSliderValue,
                            onValueChange = { value ->
                                sliderDragging = true
                                timeshiftSliderValue = value
                            },
                            onValueChangeFinished = {
                                sliderDragging = false
                                seekTimeshiftTo((timeshiftSliderValue * timeshiftDuration).toInt())
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = theme.accent,
                                activeTrackColor = theme.accent,
                                inactiveTrackColor = BlinkColors.OverlayElevated
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = durationToString(timeshiftDuration),
                            color = BlinkColors.TextSecondary,
                            style = typography.caption,
                            modifier = Modifier.width(BlinkComponent.OsdPlaySize)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BlinkChip(
                            text = if (playing) "暂停" else "播放",
                            selected = false,
                            onClick = { togglePlayPause() }
                        )
                        Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                        Tag(text = "回看中", highlighted = true)
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "关闭",
                            color = BlinkColors.TextSecondary,
                            style = typography.caption,
                            modifier = Modifier
                                .clickable { showProgressBars(false) }
                                .padding(BlinkDimens.Space8)
                        )
                    }
                }
            }
        }
    }
}
