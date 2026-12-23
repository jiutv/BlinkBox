package com.github.tvbox.osc.player.controller

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Message
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.WebView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.DiffUtil
import com.chad.library.adapter.base.BaseQuickAdapter
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.bean.IJKCode
import com.github.tvbox.osc.bean.ParseBean
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.server.RemoteServer
import com.github.tvbox.osc.subtitle.widget.SimpleSubtitleView
import com.github.tvbox.osc.ui.adapter.ParseAdapter
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter
import com.github.tvbox.osc.ui.dialog.SelectDialog
import com.github.tvbox.osc.util.DanmuHelper
import com.github.tvbox.osc.util.FastClickCheckUtil
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.M3u8
import com.github.tvbox.osc.util.PlayerHelper
import com.github.tvbox.osc.util.ScreenUtils
import com.github.tvbox.osc.util.SubtitleHelper
import com.github.tvbox.osc.util.VideoParseRuler
import com.github.tvbox.osc.util.thunder.Jianpian
import com.github.tvbox.osc.util.thunder.Thunder
import com.google.android.exoplayer2.ui.SubtitleView
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.AbsCallback
import com.lzy.okgo.model.HttpHeaders
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import com.owen.tvrecyclerview.widget.TvRecyclerView
import com.owen.tvrecyclerview.widget.V7LinearLayoutManager
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.xwalk.core.XWalkView
import xyz.doikki.videoplayer.player.VideoView
import xyz.doikki.videoplayer.util.PlayerUtils
import java.io.UnsupportedEncodingException
import java.net.MalformedURLException
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

open class VodController @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : BaseController(context, attrs, defStyleAttr) {

    private var portraitEpisodeSwipeTriggered = false

    /** 由 Compose 控制层接管界面时，隐藏原生电视风格控制面板 */
    private var composeOsd = false
    private val portraitEpisodeTitleRunnable: Runnable = Runnable {
        if (!isBottomVisible()) mTopRoot1.visibility = View.GONE
    }

    init {
        mHandlerCallback = HandlerCallback { msg ->
            when (msg.what) {
                1000 -> { // seek 刷新
                    mProgressRoot.visibility = View.VISIBLE
                }
                1001 -> { // seek 关闭
                    mProgressRoot.visibility = View.GONE
                }
                1002 -> { // 显示底部菜单
                    updateDanmuSearchUiBtn()
                    hidePauseRoot()
                    if (composeOsd) {
                        hideNativeControls()
                    } else {
                        mPlayTitle.visibility = View.GONE
                        mBottomRoot.visibility = View.VISIBLE
                        mTopRoot1.visibility = View.VISIBLE
                        mTopRoot2.visibility = View.VISIBLE
                        mPlayLoadNetSpeedRightTop.visibility = View.VISIBLE
                        if (Hawk.get(HawkConfig.SCREEN_DISPLAY, View.GONE) == View.GONE) {
                            tv_screen_display.visibility = View.VISIBLE
                            seekTime.visibility = View.VISIBLE
                            mPlayPauseTime.visibility = View.VISIBLE
                        } else {
                            net_play_speed.visibility = View.GONE
                        }
                        val isPortrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT
                        backBtn.visibility = if (ScreenUtils.isTv(context) || isPortrait) View.INVISIBLE else View.VISIBLE
                        showLockView()
                    }
                }
                1003 -> { // 隐藏底部菜单
                    if (composeOsd) {
                        hideNativeControls()
                    } else {
                        mBottomRoot.visibility = View.GONE
                        mTopRoot1.visibility = View.GONE
                        mPlayLoadNetSpeedRightTop.visibility = View.GONE
                        if (videoPlayState == VideoView.STATE_PAUSED) {
                            showPauseRoot()
                            mPlayTitle.visibility = View.VISIBLE
                        } else {
                            hidePauseRoot()
                            mPlayTitle.visibility = View.GONE
                        }
                        if (Hawk.get(HawkConfig.SCREEN_DISPLAY, View.GONE) == View.GONE) {
                            tv_screen_display.visibility = View.GONE
                            seekTime.visibility = View.GONE
                            mPlayPauseTime.visibility = View.GONE
                        } else {
                            net_play_speed.visibility = View.VISIBLE
                        }
                        backBtn.visibility = View.INVISIBLE
                        mHandler.removeCallbacks(lockRunnable)
                        if (::mLockView.isInitialized) {
                            mLockView.visibility = View.INVISIBLE
                        }
                    }
                }
                1004 -> { // 设置速度
                    if (isInPlaybackState()) {
                        try {
                            val speed = playerConfig.getDouble("sp").toFloat()
                            mControlWrapper.setSpeed(speed)
                        } catch (e: JSONException) {
                            e.printStackTrace()
                        }
                    } else {
                        mHandler.sendEmptyMessageDelayed(1004, 100)
                    }
                }
            }
        }
    }

    override fun onDown(e: MotionEvent): Boolean {
        portraitEpisodeSwipeTriggered = false
        return super.onDown(e)
    }

    override fun onScroll(e1: MotionEvent, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
        if (isPortraitEpisodeSwipe(e1, e2)) {
            if (!portraitEpisodeSwipeTriggered && Math.abs(e2.getY() - e1.getY()) >= portraitEpisodeSwipeThreshold()) {
                portraitEpisodeSwipeTriggered = true
                if (listener != null) {
                    if (e2.getY() < e1.getY()) listener!!.playNext(false)
                    else listener!!.playPre()
                    showPortraitEpisodeTitle()
                }
            }
            return true
        }
        return super.onScroll(e1, e2, distanceX, distanceY)
    }

    private fun isPortraitEpisodeSwipe(e1: MotionEvent?, e2: MotionEvent?): Boolean {
        if (e1 == null || e2 == null || !canHandleGesture(e1)) return false
        if (getResources().getConfiguration().orientation != Configuration.ORIENTATION_PORTRAIT) return false
        return Math.abs(e2.getY() - e1.getY()) > Math.abs(e2.getX() - e1.getX())
    }

    private fun portraitEpisodeSwipeThreshold(): Float {
        return getResources().getDisplayMetrics().density * PORTRAIT_EPISODE_SWIPE_DP
    }

    private fun showPortraitEpisodeTitle() {
        if (isBottomVisible()) return
        mHandler.removeCallbacks(portraitEpisodeTitleRunnable)
        mTopRoot1.visibility = View.VISIBLE
        mHandler.postDelayed(portraitEpisodeTitleRunnable, PORTRAIT_EPISODE_TITLE_SHOW_MS)
    }

    lateinit var mSeekBar: SeekBar
    lateinit var mCurrentTime: TextView
    lateinit var mTotalTime: TextView
    var mIsDragging = false
    private var mSeekBarKeyTracking = false
    lateinit var mProgressRoot: LinearLayout
    lateinit var mProgressText: TextView
    lateinit var mProgressIcon: ImageView
    lateinit var mLockView: ImageView
    lateinit var mBottomRoot: LinearLayout
    lateinit var mPlayBtnGroup: LinearLayout
    lateinit var mTopRoot1: LinearLayout
    lateinit var mTopRoot2: LinearLayout
    lateinit var mParseRoot: LinearLayout
    lateinit var mGridParseView: TvRecyclerView
    lateinit var mPlayTitle: TextView
    lateinit var mPlayTitle1: TextView
    lateinit var mPlayLabel: TextView
    lateinit var mPlayLoadNetSpeedRightTop: TextView
    lateinit var mNextBtn: TextView
    lateinit var mPreBtn: TextView
    lateinit var mPlayerScaleBtn: TextView
    lateinit var mPlayerSpeedBtn: TextView
    lateinit var mPlayerBtn: TextView
    lateinit var mPlayerIJKBtn: TextView
    lateinit var mPlayerRetry: TextView
    lateinit var mPlayrefresh: TextView
    lateinit var mPlayerTimeStartEndText: TextView
    lateinit var mPlayerTimeStartBtn: TextView
    lateinit var mPlayerTimeSkipBtn: TextView
    lateinit var mPlayerTimeResetBtn: TextView
    lateinit var mPlayPauseTime: TextView
    lateinit var mPlayLoadNetSpeed: TextView
    lateinit var mVideoSize: TextView
    lateinit var mSubtitleView: SimpleSubtitleView
    lateinit var mLyricView: SimpleSubtitleView
    lateinit var mExoSubtitleView: SubtitleView
    lateinit var mZimuBtn: TextView
    lateinit var mAudioTrackBtn: TextView
    lateinit var mVideoTrackBtn: TextView
    lateinit var mDanmuSettingBtn: TextView
    lateinit var mDanmuSearchUiBtn: TextView
    lateinit var mLandscapePortraitBtn: TextView
    private lateinit var backBtn: View//返回键
    private var isClickBackBtn = false
    lateinit var seekTime: TextView //右上角进度时间显示
    lateinit var mScreenDisplay: TextView //增加屏显开关
    lateinit var tv_screen_display: LinearLayout //增加屏显布局
    lateinit var mCastBtn: TextView
    lateinit var net_play_speed: TextView
    private var hasDanmu = false
    private var showParse = false

    private var lockRunnable: LockRunnable = LockRunnable()
    private var isLock = false
    private var previewMode = false
    lateinit var myHandle: Handler
    lateinit var myRunnable: Runnable
    var myHandleSeconds = 10000//闲置多少毫秒秒关闭底栏  默认6秒

    var videoPlayState = 0

    private val myRunnable2: Runnable = object : Runnable {
        @SuppressLint("SetTextI18n")
        override fun run() {
            val date = Date()
            @SuppressLint("SimpleDateFormat")
            val timeFormat = SimpleDateFormat("HH:mm")
            mPlayPauseTime.text = timeFormat.format(date)
            val mSpeed = mControlWrapper.getTcpSpeed()
            val speed = PlayerHelper.getDisplaySpeed(mSpeed, false)
            val speedBps = PlayerHelper.getDisplaySpeedBps(mSpeed, true)
            mPlayLoadNetSpeedRightTop.text = speedBps
            mPlayLoadNetSpeed.text = speed
            net_play_speed.text = speedBps
            val mVideoSizes = mControlWrapper.getVideoSize()
            val width = mVideoSizes[0].toString()
            val height = mVideoSizes[1].toString()
            mVideoSize.text = "$width X $height"

            mHandler.postDelayed(this, 1000)
        }
    }

    private fun showLockView() {
        if (previewMode || getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) isLock = false
            mHandler.removeCallbacks(lockRunnable)
            if (::mLockView.isInitialized) {
                mLockView.visibility = View.INVISIBLE
            }
            return
        }
        mLockView.visibility = if (ScreenUtils.isTv(getContext())) View.INVISIBLE else View.VISIBLE
        mHandler.removeCallbacks(lockRunnable)
        if (isLock) {
            mHandler.postDelayed(lockRunnable, 3000)
        }
    }

    open fun setPreviewMode(previewMode: Boolean) {
        this.previewMode = previewMode
        mHandler.removeCallbacks(lockRunnable)
        if (::mLockView.isInitialized) {
            mLockView.visibility = View.INVISIBLE
        }
    }

    open fun setComposeOsd(composeOsd: Boolean) {
        this.composeOsd = composeOsd
    }

    /** Compose 控制层自带暂停态，原生暂停浮层不再显示 */
    override fun showPauseRoot() {
        if (composeOsd) {
            hidePauseRoot()
            return
        }
        super.showPauseRoot()
    }

    private fun hideNativeControls() {
        mPlayTitle.visibility = View.GONE
        mBottomRoot.visibility = View.GONE
        mTopRoot1.visibility = View.GONE
        mTopRoot2.visibility = View.GONE
        mPlayLoadNetSpeedRightTop.visibility = View.GONE
        tv_screen_display.visibility = View.GONE
        seekTime.visibility = View.GONE
        mPlayPauseTime.visibility = View.GONE
        net_play_speed.visibility = View.GONE
        backBtn.visibility = View.INVISIBLE
        hidePauseRoot()
        if (::mLockView.isInitialized) {
            mLockView.visibility = View.INVISIBLE
        }
    }

    protected override fun initView() {
        super.initView()
        mCurrentTime = findViewById(R.id.curr_time)
        mTotalTime = findViewById(R.id.total_time)
        mPlayTitle = findViewById(R.id.tv_info_name)
        mPlayTitle1 = findViewById(R.id.tv_info_name1)
        mPlayLabel = findViewById(R.id.play_label)
        mPlayLoadNetSpeedRightTop = findViewById(R.id.tv_play_load_net_speed_right_top)
        mSeekBar = findViewById(R.id.seekBar)
        val seekThumb = CircleThumbDrawable(getContext())
        mSeekBar.setThumb(seekThumb)
        mSeekBar.setThumbOffset(seekThumb.getIntrinsicWidth() / 2)
        mProgressRoot = findViewById(R.id.tv_progress_container)
        mProgressIcon = findViewById(R.id.tv_progress_icon)
        mProgressText = findViewById(R.id.tv_progress_text)
        mBottomRoot = findViewById(R.id.bottom_container)
        mTopRoot1 = findViewById(R.id.tv_top_l_container)
        mTopRoot2 = findViewById(R.id.tv_top_r_container)
        mPlayBtnGroup = findViewById(R.id.play_btn_group)
        tv_screen_display = findViewById(R.id.tv_screen_display)
        net_play_speed = findViewById(R.id.net_play_speed)
        mParseRoot = findViewById(R.id.parse_root)
        mGridParseView = findViewById(R.id.mGridParseView)
        mPlayerRetry = findViewById(R.id.play_retry)
        mPlayrefresh = findViewById(R.id.play_refresh)
        mNextBtn = findViewById(R.id.play_next)
        mPreBtn = findViewById(R.id.play_pre)
        mPlayerScaleBtn = findViewById(R.id.play_scale)
        mPlayerSpeedBtn = findViewById(R.id.play_speed)
        mPlayerBtn = findViewById(R.id.play_player)
        mPlayerIJKBtn = findViewById(R.id.play_ijk)
        mPlayerTimeStartEndText = findViewById(R.id.play_time_start_end_text)
        mPlayerTimeStartBtn = findViewById(R.id.play_time_start)
        mPlayerTimeSkipBtn = findViewById(R.id.play_time_end)
        mPlayerTimeResetBtn = findViewById(R.id.play_time_reset)
        mPlayPauseTime = findViewById(R.id.tv_sys_time)
        mPlayLoadNetSpeed = findViewById(R.id.tv_play_load_net_speed)
        mVideoSize = findViewById(R.id.tv_videosize)
        mSubtitleView = findViewById(R.id.subtitle_view)
        mLyricView = findViewById(R.id.lyric_view)
        mExoSubtitleView = findViewById(R.id.exo_subtitle_view)
        mZimuBtn = findViewById(R.id.zimu_select)
        mAudioTrackBtn = findViewById(R.id.audio_track_select)
        mVideoTrackBtn = findViewById(R.id.video_track_select)
        mDanmuSettingBtn = findViewById(R.id.danmu_setting)
        mDanmuSearchUiBtn = findViewById(R.id.danmu_search_ui)
        mLandscapePortraitBtn = findViewById(R.id.landscape_portrait)
        backBtn = findViewById(R.id.tv_back)
        seekTime = findViewById(R.id.tv_seek_time)
        mScreenDisplay = findViewById(R.id.screen_display)
        mCastBtn = findViewById(R.id.play_cast)
        updateDanmuBtn()
        updateDanmuSearchUiBtn()
        backBtn.setOnClickListener {
            if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
                setLandscapePortrait()
                hideBottom()
                return@setOnClickListener
            }
            val ctx = getContext()
            if (ctx is Activity) {
                isClickBackBtn = true
                ctx.onBackPressed()
            }
        }
        mLockView = findViewById(R.id.tv_lock)
        mLockView.setOnClickListener {
            isLock = !isLock
            mLockView.setImageResource(if (isLock) R.drawable.icon_lock else R.drawable.icon_unlock)
            if (isLock) {
                val obtain = Message.obtain()
                obtain.what = 1003//隐藏底部菜单
                mHandler.sendMessage(obtain)
            }
            showLockView()
        }
        val rootView = findViewById<View>(R.id.rootView)
        rootView.setOnTouchListener { _, event ->
            if (previewMode) {
                return@setOnTouchListener false
            }
            if (isLock) {
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    showLockView()
                }
            }
            isLock
        }

        initSubtitleInfo()

        myHandle = Handler()
        myRunnable = Runnable {
            hideBottom()
        }

        mPlayPauseTime.post {
            mHandler.post(myRunnable2)
        }

        mGridParseView.setLayoutManager(V7LinearLayoutManager(getContext(), 0, false))
        val parseAdapter = ParseAdapter()
        parseAdapter.setOnItemClickListener { _, _, position ->
            val parseBean = parseAdapter.getItem(position)!!
            // 当前默认解析需要刷新
            val currentDefault = parseAdapter.getData()?.indexOf(ApiConfig.get().getDefaultParse()) ?: -1
            parseAdapter.notifyItemChanged(currentDefault)
            ApiConfig.get().setDefaultParse(parseBean)
            parseAdapter.notifyItemChanged(position)
            listener!!.changeParse(parseBean)
            hideBottom()
        }
        mGridParseView.setAdapter(parseAdapter)
        parseAdapter.setNewData(ApiConfig.get().getParseBeanList())

        mSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) {
                    return
                }

                updateSeekBarTime(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                beginSeekBarTracking()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                finishSeekBarTracking()
            }
        })
        mSeekBar.setOnHoverListener { v, event ->
            when (event.getAction()) {
                MotionEvent.ACTION_HOVER_ENTER -> {
                    keepSeekBarActive()
                    v.setSelected(true)
                    v.refreshDrawableState()
                    v.jumpDrawablesToCurrentState()
                    v.invalidate()
                }
                MotionEvent.ACTION_HOVER_MOVE -> {
                    keepSeekBarActive()
                }
                MotionEvent.ACTION_HOVER_EXIT -> {
                    v.setSelected(false)
                    v.refreshDrawableState()
                    v.jumpDrawablesToCurrentState()
                    v.invalidate()
                }
            }
            false
        }
        mSeekBar.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                val adapter = mGridParseView.getAdapter()
                val hasParse = mParseRoot.visibility == View.VISIBLE && adapter != null && adapter.getItemCount() > 0
                mSeekBar.setNextFocusUpId(if (hasParse) R.id.mGridParseView else R.id.play_next)
                keepSeekBarActive()
                v.setSelected(true)
                v.refreshDrawableState()
                v.jumpDrawablesToCurrentState()
                v.invalidate()
            } else {
                v.setSelected(false)
                v.refreshDrawableState()
                v.jumpDrawablesToCurrentState()
                v.invalidate()
                if (mSeekBarKeyTracking) {
                    finishSeekBarTracking()
                }
            }
        }
        mSeekBar.setOnKeyListener { v, keyCode, event ->
            if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
                return@setOnKeyListener false
            }
            if (!isInPlaybackState()) {
                return@setOnKeyListener true
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                beginSeekBarTracking()
                mSeekBarKeyTracking = true
                v.setSelected(true)
                v.jumpDrawablesToCurrentState()
                v.invalidate()
                moveSeekBarByKey(if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
                return@setOnKeyListener true
            } else if (event.getAction() == KeyEvent.ACTION_UP) {
                v.setSelected(v.hasFocus())
                v.jumpDrawablesToCurrentState()
                v.invalidate()
                if (mSeekBarKeyTracking) {
                    finishSeekBarTracking()
                }
                return@setOnKeyListener true
            }
            true
        }
        mSeekBar.setOnGenericMotionListener { _, event ->
            if (event.getAction() != MotionEvent.ACTION_SCROLL || !isInPlaybackState()) {
                return@setOnGenericMotionListener false
            }
            var scroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
            if (scroll == 0f) {
                scroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
            }
            if (scroll == 0f) {
                return@setOnGenericMotionListener false
            }
            beginSeekBarTracking()
            moveSeekBarByKey(if (scroll > 0f) 1 else -1)
            finishSeekBarTracking()
            true
        }
        mPlayerRetry.setOnClickListener {
            listener!!.replay(true)
            hideBottom()
        }
        mPlayrefresh.setOnClickListener {
            listener!!.replay(false)
            hideBottom()
        }
        mNextBtn.setOnClickListener {
            listener!!.playNext(false)
            hideBottom()
        }
        setOnTvLongClickListener(mNextBtn, View.OnLongClickListener { view ->
            FastClickCheckUtil.check(view)
            listener!!.showEpisodeDialog()
            hideBottom()
            true
        })
        mPreBtn.setOnClickListener {
            listener!!.playPre()
            hideBottom()
        }
        setOnTvLongClickListener(mPreBtn, View.OnLongClickListener { view ->
            FastClickCheckUtil.check(view)
            listener!!.showEpisodeDialog()
            hideBottom()
            true
        })
        mPlayerScaleBtn.setOnClickListener {
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            showScaleDialog()
        }
        setOnTvLongClickListener(mPlayerScaleBtn, View.OnLongClickListener { view ->
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            FastClickCheckUtil.check(view)
            try {
                playerConfig.put("sc", 0)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
                mControlWrapper.setScreenScaleType(0)
            } catch (e: JSONException) {
                e.printStackTrace()
            }
            true
        })
        mPlayerSpeedBtn.setOnClickListener {
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            showSpeedDialog()
        }

        setOnTvLongClickListener(mPlayerSpeedBtn, View.OnLongClickListener { view ->
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            FastClickCheckUtil.check(view)
            try {
                playerConfig.put("sp", 1.0f)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
                speed_old = 1.0f
                mControlWrapper.setSpeed(1.0f)
            } catch (e: JSONException) {
                e.printStackTrace()
            }
            true
        })
        mPlayerBtn.setOnClickListener {
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            try {
                var playerType = playerConfig.getInt("pl")
                val exsitPlayerTypes = PlayerHelper.getExistPlayerTypes()
                var playerTypeIdx = 0
                val playerTypeSize = exsitPlayerTypes.size
                for (i in 0 until playerTypeSize) {
                    if (playerType == exsitPlayerTypes[i]) {
                        if (i == playerTypeSize - 1) {
                            playerTypeIdx = 0
                        } else {
                            playerTypeIdx = i + 1
                        }
                    }
                }
                playerType = exsitPlayerTypes[playerTypeIdx]
                playerConfig.put("pl", playerType)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
                listener!!.replay(false)
                listener!!.setAllowSwitchPlayer(false)
                hideBottom()
            } catch (e: JSONException) {
                e.printStackTrace()
            }
        }

        setOnTvLongClickListener(mPlayerBtn, View.OnLongClickListener { view ->
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            FastClickCheckUtil.check(view)
            try {
                val playerType = playerConfig.getInt("pl")
                var defaultPos = 0
                val players = PlayerHelper.getExistPlayerTypes()
                val renders = ArrayList<Int>()
                for (p in players.indices) {
                    renders.add(p)
                    if (players[p] == playerType) {
                        defaultPos = p
                    }
                }
                val dialog = SelectDialog<Int>(mActivity!!)
                dialog.setTip("请选择播放器")
                dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
                    override fun click(value: Int, pos: Int) {
                        try {
                            dialog.cancel()
                            val thisPlayType = players[pos]
                            if (thisPlayType != playerType) {
                                playerConfig.put("pl", thisPlayType)
                                updatePlayerCfgView()
                                listener!!.updatePlayerCfg()
                                listener!!.replay(false)
                                listener!!.setAllowSwitchPlayer(false)
                                hideBottom()
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }

                    override fun getDisplay(value: Int): String {
                        val playType = players[value]
                        return PlayerHelper.getPlayerName(playType)
                    }
                }, object : DiffUtil.ItemCallback<Int>() {
                    override fun areItemsTheSame(oldItem: Int, newItem: Int): Boolean {
                        return oldItem == newItem
                    }

                    override fun areContentsTheSame(oldItem: Int, newItem: Int): Boolean {
                        return oldItem == newItem
                    }
                }, renders, defaultPos)
                dialog.show()
            } catch (e: JSONException) {
                e.printStackTrace()
            }
            true
        })
        mPlayerIJKBtn.setOnClickListener {
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            try {
                var ijk: String? = playerConfig.getString("ijk")
                val codecs = ApiConfig.get().ijkCodes
                for (i in codecs.indices) {
                    if (ijk == codecs[i].name) {
                        if (i >= codecs.size - 1)
                            ijk = codecs[0].name
                        else {
                            ijk = codecs[i + 1].name
                        }
                        break
                    }
                }
                playerConfig.put("ijk", ijk)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
                listener!!.replay(false)
                hideBottom()
            } catch (e: JSONException) {
                e.printStackTrace()
            }
        }
//        增加播放页面片头片尾时间重置
        mPlayerTimeResetBtn.setOnClickListener {
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            try {
                playerConfig.put("et", 0)
                playerConfig.put("st", 0)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
            } catch (e: JSONException) {
                e.printStackTrace()
            }
        }
        mPlayerTimeStartBtn.setOnClickListener {
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            try {
                val current = PlayerUtils.safeTimeMs(mControlWrapper.getCurrentPosition())
                val duration = PlayerUtils.safeTimeMs(mControlWrapper.getDuration())
                if (current > duration / 2) return@setOnClickListener
                playerConfig.put("st", current / 1000)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
            } catch (e: JSONException) {
                e.printStackTrace()
            }
        }
        setOnTvLongClickListener(mPlayerTimeStartBtn, View.OnLongClickListener {
            try {
                playerConfig.put("st", 0)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
            } catch (e: JSONException) {
                e.printStackTrace()
            }
            true
        })
        mPlayerTimeSkipBtn.setOnClickListener {
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            try {
                val current = PlayerUtils.safeTimeMs(mControlWrapper.getCurrentPosition())
                val duration = PlayerUtils.safeTimeMs(mControlWrapper.getDuration())
                if (current < duration / 2) return@setOnClickListener
                playerConfig.put("et", (duration - current) / 1000)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
            } catch (e: JSONException) {
                e.printStackTrace()
            }
        }
        setOnTvLongClickListener(mPlayerTimeSkipBtn, View.OnLongClickListener {
            try {
                playerConfig.put("et", 0)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
            } catch (e: JSONException) {
                e.printStackTrace()
            }
            true
        })
        mZimuBtn.setOnClickListener { view ->
            FastClickCheckUtil.check(view)
            listener!!.selectSubtitle()
            hideBottom()
        }
        setOnTvLongClickListener(mZimuBtn, View.OnLongClickListener {
            mSubtitleView.visibility = View.GONE
            mSubtitleView.destroy()
            mSubtitleView.clearSubtitleCache()
            mSubtitleView.isInternal = false
            mLyricView.visibility = View.GONE
            mLyricView.destroy()
            mLyricView.clearSubtitleCache()
            mExoSubtitleView.visibility = View.GONE
            hideBottom()
            Toast.makeText(getContext(), "字幕已关闭", Toast.LENGTH_SHORT).show()
            true
        })
        mAudioTrackBtn.setOnClickListener { view ->
            FastClickCheckUtil.check(view)
            listener!!.selectAudioTrack()
            hideBottom()
        }
        mVideoTrackBtn.setOnClickListener { view ->
            FastClickCheckUtil.check(view)
            listener!!.selectVideoTrack()
            hideBottom()
        }
        mDanmuSettingBtn.setOnClickListener { view ->
            FastClickCheckUtil.check(view)
            listener!!.showDanmuSetting()
        }
        setOnTvLongClickListener(mDanmuSettingBtn, View.OnLongClickListener { view ->
            FastClickCheckUtil.check(view)
            val opened = listener!!.toggleDanmu()
            hideBottom()
            Toast.makeText(getContext(), if (opened) "弹幕已开启" else "弹幕已临时关闭", Toast.LENGTH_SHORT).show()
            true
        })
        mDanmuSearchUiBtn.setOnClickListener {
            listener!!.searchDanmuUi(false)
            hideBottom()
        }
        setOnTvLongClickListener(mDanmuSearchUiBtn, View.OnLongClickListener {
            listener!!.searchDanmuUi(true)
            hideBottom()
            true
        })
        mLandscapePortraitBtn.setOnClickListener { view ->
            FastClickCheckUtil.check(view)
            setLandscapePortrait()
            hideBottom()
        }
        //屏显
        val disPlay: Int = Hawk.get(HawkConfig.SCREEN_DISPLAY, View.GONE)
        mTopRoot2.visibility = disPlay
        tv_screen_display.visibility = disPlay
        seekTime.visibility = disPlay
        net_play_speed.visibility = disPlay
        mPlayPauseTime.visibility = disPlay
        mScreenDisplay.setTextColor(
            if (disPlay == View.VISIBLE) getResources().getColor(R.color.color_02F8E1) else Color.WHITE
        )
        mScreenDisplay.setOnClickListener {
            val currentDisplay: Int = Hawk.get(HawkConfig.SCREEN_DISPLAY, View.GONE)
            val newDisplay = if (currentDisplay == View.VISIBLE) View.GONE else View.VISIBLE
            tv_screen_display.visibility = newDisplay
            seekTime.visibility = newDisplay
            net_play_speed.visibility = newDisplay
            if (newDisplay == View.VISIBLE) mPlayPauseTime.visibility = newDisplay
            Hawk.put(HawkConfig.SCREEN_DISPLAY, newDisplay)
            mScreenDisplay.setTextColor(
                if (newDisplay == View.VISIBLE) getResources().getColor(R.color.color_02F8E1) else Color.WHITE
            )
            hideBottom()
        }
        mCastBtn.setOnClickListener {
            if (listener != null) listener!!.clickCast()
        }
        if (Build.VERSION.SDK_INT < 30) {
            mCastBtn.visibility = View.GONE
        } else {
            mCastBtn.visibility = View.VISIBLE
        }
        mScreenDisplay.setNextFocusRightId(R.id.play_next)
        mNextBtn.setNextFocusLeftId(R.id.screen_display)
    }

    private fun showScaleDialog() {
        try {
            val scaleType = playerConfig.getInt("sc")
            val scales = ArrayList<Int>()
            for (i in 0..5) scales.add(i)
            val dialog = SelectDialog<Int>(mActivity!!)
            dialog.setTip("请选择画面尺寸")
            dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
                override fun click(value: Int, pos: Int) {
                    try {
                        dialog.cancel()
                        playerConfig.put("sc", value)
                        updatePlayerCfgView()
                        listener!!.updatePlayerCfg()
                        mControlWrapper.setScreenScaleType(value)
                    } catch (e: JSONException) {
                        e.printStackTrace()
                    }
                }

                override fun getDisplay(value: Int): String {
                    return PlayerHelper.getScaleName(value)
                }
            }, object : DiffUtil.ItemCallback<Int>() {
                override fun areItemsTheSame(oldItem: Int, newItem: Int): Boolean {
                    return oldItem == newItem
                }

                override fun areContentsTheSame(oldItem: Int, newItem: Int): Boolean {
                    return oldItem == newItem
                }
            }, scales, scaleType)
            dialog.show()
        } catch (e: JSONException) {
            e.printStackTrace()
        }
    }

    private fun showSpeedDialog() {
        try {
            val speed = playerConfig.getDouble("sp").toFloat()
            val speeds = ArrayList<Float>()
            val speedOptions = floatArrayOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.25f, 2.5f, 3.0f)
            for (value in speedOptions) speeds.add(value)
            val defaultPos = speeds.indexOf(speed)
            val dialog = SelectDialog<Float>(mActivity!!)
            dialog.setTip("请选择播放倍速")
            dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Float> {
                override fun click(value: Float, pos: Int) {
                    try {
                        dialog.cancel()
                        playerConfig.put("sp", value)
                        updatePlayerCfgView()
                        listener!!.updatePlayerCfg()
                        speed_old = value
                        mControlWrapper.setSpeed(value)
                    } catch (e: JSONException) {
                        e.printStackTrace()
                    }
                }

                override fun getDisplay(value: Float): String {
                    return "$value" + "x"
                }
            }, object : DiffUtil.ItemCallback<Float>() {
                override fun areItemsTheSame(oldItem: Float, newItem: Float): Boolean {
                    return oldItem == newItem
                }

                override fun areContentsTheSame(oldItem: Float, newItem: Float): Boolean {
                    return oldItem == newItem
                }
            }, speeds, if (defaultPos < 0) 1 else defaultPos)
            dialog.show()
        } catch (e: JSONException) {
            e.printStackTrace()
        }
    }

    private fun hideLiveAboutBtn() {
        if (mControlWrapper != null && mControlWrapper.getDuration() == 0L) {
            mPlayerSpeedBtn.visibility = View.GONE
            mPlayerTimeStartEndText.visibility = View.GONE
            mPlayerTimeStartBtn.visibility = View.GONE
            mPlayerTimeSkipBtn.visibility = View.GONE
            mPlayerTimeResetBtn.visibility = View.GONE
        } else {
            mPlayerSpeedBtn.visibility = View.VISIBLE
            mPlayerTimeStartEndText.visibility = View.GONE
            mPlayerTimeStartBtn.visibility = View.VISIBLE
            mPlayerTimeSkipBtn.visibility = View.VISIBLE
            mPlayerTimeResetBtn.visibility = View.VISIBLE
        }
    }

    open fun initLandscapePortraitBtnInfo() {
        val isPortrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT
        if (::mCurrentTime.isInitialized) mCurrentTime.visibility = if (isPortrait) View.GONE else View.VISIBLE
        if (::mTotalTime.isInitialized) mTotalTime.visibility = if (isPortrait) View.GONE else View.VISIBLE
        if (isPortrait) {
            if (::backBtn.isInitialized) backBtn.visibility = View.INVISIBLE
            if (::mLockView.isInitialized) mLockView.visibility = View.INVISIBLE
        }
        updatePortraitMenu(isPortrait)

        if (!::mLandscapePortraitBtn.isInitialized) return
        var showButton = false
        val activity = mActivity
        if (mControlWrapper != null && activity != null && !ScreenUtils.isTv(activity)) {
            val videoSize = mControlWrapper.getVideoSize()
            val width = videoSize[0]
            val height = videoSize[1]
            val duration = PlayerUtils.safeTimeMs(mControlWrapper.getDuration()).toLong()
            val shortVideo = duration > 0 && duration < 12 * 60 * 1000L
            showButton = width > 0 && height > 0 && (width <= height || shortVideo) && ScreenUtils.getSqrt(activity) < 10.0
        }
        mLandscapePortraitBtn.visibility = if (showButton) View.VISIBLE else View.GONE
        if (showButton) mLandscapePortraitBtn.setText(if (isPortrait) "横屏" else "竖屏")
    }

    private fun updatePortraitMenu(isPortrait: Boolean) {
        if (isPortrait) {
            mParseRoot.visibility = View.GONE
            mPlayLabel.visibility = View.GONE
            mPlayrefresh.visibility = View.GONE
            mPlayerScaleBtn.visibility = View.GONE
            mPlayerIJKBtn.visibility = View.GONE
            mPlayerTimeStartEndText.visibility = View.GONE
            mPlayerTimeStartBtn.visibility = View.GONE
            mPlayerTimeSkipBtn.visibility = View.GONE
            mPlayerTimeResetBtn.visibility = View.GONE
            mCastBtn.visibility = View.GONE
            mZimuBtn.visibility = View.GONE
            mAudioTrackBtn.visibility = View.GONE
            mVideoTrackBtn.visibility = View.GONE
            mDanmuSettingBtn.visibility = View.GONE
            mDanmuSearchUiBtn.visibility = View.GONE
            mScreenDisplay.visibility = View.GONE
            return
        }

        mParseRoot.visibility = if (showParse) View.VISIBLE else View.GONE
        mPlayrefresh.visibility = View.VISIBLE
        mPlayerScaleBtn.visibility = View.VISIBLE
        mPlayerTimeStartEndText.visibility = View.GONE
        mPlayerTimeStartBtn.visibility = View.VISIBLE
        mPlayerTimeSkipBtn.visibility = View.VISIBLE
        mPlayerTimeResetBtn.visibility = View.VISIBLE
        mZimuBtn.visibility = View.VISIBLE
        mScreenDisplay.visibility = View.VISIBLE
        mCastBtn.visibility = if (Build.VERSION.SDK_INT < 30) View.GONE else View.VISIBLE
        if (mPlayerConfig != null) updatePlayerCfgView()
        updateDanmuBtn()
        updateDanmuSearchUiBtn()
    }

    open fun setLandscapePortrait() {
        val activity = mActivity ?: return
        if (activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            mLandscapePortraitBtn.setText("竖屏")
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
        } else {
            mLandscapePortraitBtn.setText("横屏")
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT)
        }
    }

    protected override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        initLandscapePortraitBtnInfo()
    }

    open fun initSubtitleInfo() {
        val subtitleTextSize = SubtitleHelper.getTextSize(mActivity)
        mSubtitleView.setTextSize(subtitleTextSize.toFloat())
    }

    protected override fun getLayoutId(): Int {
        return R.layout.player_vod_control_view
    }

    open fun showParse(userJxList: Boolean) {
        showParse = userJxList
        val isPortrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT
        mParseRoot.visibility = if (showParse && !isPortrait) View.VISIBLE else View.GONE
    }

    private var mPlayerConfig: JSONObject? = null

    private val playerConfig: JSONObject
        get() = mPlayerConfig!!

    open fun setPlayerConfig(playerCfg: JSONObject?) {
        this.mPlayerConfig = playerCfg
        updatePlayerCfgView()
    }

    open fun updatePlayerCfgView() {
        try {
            val config = playerConfig
            val playerType = config.getInt("pl")
            mPlayerBtn.setText(getPlayerShortName(playerType))
            mPlayerScaleBtn.setText(PlayerHelper.getScaleName(config.getInt("sc")))
            mPlayerIJKBtn.setText(getCodecShortName(config.getString("ijk")))
            mPlayerIJKBtn.visibility = if (playerType == 1) View.VISIBLE else View.GONE
            mPlayerScaleBtn.setText(PlayerHelper.getScaleName(config.getInt("sc")))
            mPlayerSpeedBtn.setText(config.getDouble("sp").toString() + "x")
            val start = config.getInt("st")
            val end = config.getInt("et")
            mPlayerTimeStartBtn.setText(if (start == 0) "片头" else PlayerUtils.stringForTime(start * 1000))
            mPlayerTimeSkipBtn.setText(if (end == 0) "片尾" else PlayerUtils.stringForTime(end * 1000))
            mAudioTrackBtn.visibility = if (playerType == 1 || playerType == 2) View.VISIBLE else View.GONE
            mVideoTrackBtn.visibility = if (playerType == 1 || playerType == 2) View.VISIBLE else View.GONE
        } catch (e: JSONException) {
            e.printStackTrace()
        }
    }

    private fun getPlayerShortName(playerType: Int): String {
        val playerName = PlayerHelper.getPlayerName(playerType)
        return playerName
    }

    private fun getCodecShortName(codecName: String?): String? {
        if ("硬解码" == codecName) {
            return "硬解"
        }
        if ("软解码" == codecName) {
            return "软解"
        }
        return codecName
    }

    open fun setTitle(playTitleInfo: String?) {
        mPlayTitle.setText(playTitleInfo)
        mPlayTitle1.setText(playTitleInfo)
    }

    open fun setUrlTitle(playTitleInfo: String?) {
        mPlayTitle.setText(playTitleInfo)
    }

    open fun resetSpeed() {
        skipEnd = true
        mHandler.removeMessages(1004)
        mHandler.sendEmptyMessageDelayed(1004, 100)
    }

    open fun setHasDanmu(hasDanmu: Boolean) {
        this.hasDanmu = hasDanmu
        updateDanmuBtn()
    }

    open fun updateDanmuBtn() {
        if (!::mDanmuSettingBtn.isInitialized) return
        mDanmuSettingBtn.visibility = if (DanmuHelper.isOpen()) View.VISIBLE else View.GONE
        updatePlayLabelVisibility()
    }

    open fun updateDanmuSearchUiBtn() {
        if (!::mDanmuSearchUiBtn.isInitialized) return
        val hasDanmuSearchUi = ApiConfig.get().hasDanmuSearchUi()
        mDanmuSearchUiBtn.visibility = if (hasDanmuSearchUi) View.VISIBLE else View.GONE
        updatePlayLabelVisibility()
    }

    private fun updatePlayLabelVisibility() {
        if (!::mPlayLabel.isInitialized || !::mPlayBtnGroup.isInitialized) return
        var isDanmuMenuVisible = false
        var isScreenDisplayNext = false
        for (i in 0 until mPlayBtnGroup.getChildCount()) {
            val child = mPlayBtnGroup.getChildAt(i)
            if (child.getVisibility() != View.VISIBLE) continue
            if (child === mDanmuSettingBtn) {
                isDanmuMenuVisible = true
                continue
            }
            if (isDanmuMenuVisible) {
                isScreenDisplayNext = child === mScreenDisplay
                break
            }
        }
        mPlayLabel.visibility = if (isDanmuMenuVisible && !isScreenDisplayNext) View.GONE else View.VISIBLE
    }

    interface VodControlListener {
        fun playNext(rmProgress: Boolean)

        fun playPre()

        fun showEpisodeDialog()

        fun prepared()

        fun changeParse(pb: ParseBean)

        fun updatePlayerCfg()

        fun replay(replay: Boolean)

        fun errReplay()

        fun selectSubtitle()

        fun selectAudioTrack()

        fun selectVideoTrack()

        fun showDanmuSetting()

        fun toggleDanmu(): Boolean

        fun searchDanmuUi(longClick: Boolean)

        fun startPlayUrl(url: String, headers: HashMap<String, String>?)

        fun onM3u8ProxyUrl(proxyUrl: String, sourceUrl: String)

        fun clickCast()

        fun setAllowSwitchPlayer(isAllow: Boolean)
    }

    open fun setListener(listener: VodControlListener?) {
        this.listener = listener
    }

    private var listener: VodControlListener? = null

    private var skipEnd = true
    private var introOutroEnabled = true

    /** 设置里「片头片尾」开关：关闭后不再自动跳过片头/片尾 */
    open fun setIntroOutroEnabled(enabled: Boolean) {
        this.introOutroEnabled = enabled
    }

    open fun resetSkipEnd() {
        this.skipEnd = true
    }

    private fun keepSeekBarActive() {
        if (::myHandle.isInitialized && ::myRunnable.isInitialized) {
            myHandle.removeCallbacks(myRunnable)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
        }
        mHandler.removeMessages(1002)
        mHandler.removeMessages(1003)
        if (::mBottomRoot.isInitialized && mBottomRoot.visibility != View.VISIBLE) {
            mHandler.sendEmptyMessage(1002)
        }
    }

    private fun beginSeekBarTracking() {
        keepSeekBarActive()
        if (mIsDragging) {
            return
        }
        mIsDragging = true
        mControlWrapper.stopProgress()
        mControlWrapper.stopFadeOut()
    }

    private fun finishSeekBarTracking() {
        keepSeekBarActive()
        val newPosition = getSeekBarPosition(mSeekBar.getProgress())
        mControlWrapper.seekTo(newPosition)
        mIsDragging = false
        mSeekBarKeyTracking = false
        mControlWrapper.startProgress()
        mControlWrapper.startFadeOut()
    }

    private fun getSeekBarPosition(progress: Int): Long {
        val duration = PlayerUtils.safeTimeMs(mControlWrapper.getDuration()).toLong()
        val max = if (::mSeekBar.isInitialized) mSeekBar.getMax() else 0
        if (duration <= 0 || max <= 0) {
            return 0
        }
        return duration * progress / max
    }

    private fun updateSeekBarTime(progress: Int) {
        val newPosition = getSeekBarPosition(progress)
        if (::mCurrentTime.isInitialized) {
            mCurrentTime.setText(PlayerUtils.stringForTime(PlayerUtils.safeTimeMs(newPosition)))
        }
    }

    private fun moveSeekBarByKey(dir: Int) {
        val duration = PlayerUtils.safeTimeMs(mControlWrapper.getDuration())
        if (duration <= 0 || mSeekBar.getMax() <= 0) {
            return
        }
        var progress = mSeekBar.getProgress() + getSeekBarKeyProgress(duration) * dir
        if (progress < 0) {
            progress = 0
        } else if (progress > mSeekBar.getMax()) {
            progress = mSeekBar.getMax()
        }
        mSeekBar.setProgress(progress)
        updateSeekBarTime(progress)
        updateSeekUI(
            PlayerUtils.safeTimeMs(mControlWrapper.getCurrentPosition()),
            PlayerUtils.safeTimeMs(getSeekBarPosition(progress)),
            duration
        )
    }

    private fun getSeekBarKeyProgress(duration: Int): Int {
        val increment: Long
        if (duration > 3 * 60 * 60 * 1000) {
            increment = 5 * 60 * 1000L
        } else if (duration > 30 * 60 * 1000) {
            increment = 60 * 1000L
        } else if (duration > 15 * 60 * 1000) {
            increment = 30 * 1000L
        } else if (duration > 10 * 60 * 1000) {
            increment = 15 * 1000L
        } else {
            increment = 10 * 1000L
        }
        return Math.max(1, (increment * mSeekBar.getMax() / duration).toInt())
    }

    @SuppressLint("SetTextI18n")
    protected override fun setProgress(duration: Int, position: Int) {
        if (mIsDragging) {
            return
        }
        super.setProgress(duration, position)
        if (skipEnd && introOutroEnabled && position != 0 && duration != 0) {
            var et = 0
            try {
                et = playerConfig.getInt("et")
            } catch (e: JSONException) {
                e.printStackTrace()
            }
            if (et > 0 && position + (et * 1000) >= duration) {
                skipEnd = false
                listener!!.playNext(true)
            }
        }
        mCurrentTime.setText(PlayerUtils.stringForTime(position))
        mTotalTime.setText(PlayerUtils.stringForTime(duration))
        seekTime.setText(formatSeekTime(position) + " | " + formatSeekTime(duration)) //右上角进度条时间显示
        if (duration > 0) {
            mSeekBar.setEnabled(true)
            val pos = (position * 1.0 / duration * mSeekBar.getMax()).toInt()
            mSeekBar.setProgress(pos)
        } else {
            mSeekBar.setEnabled(false)
        }
        val percent = mControlWrapper.getBufferedPercentage()
        if (percent >= 95) {
            mSeekBar.setSecondaryProgress(mSeekBar.getMax())
        } else {
            mSeekBar.setSecondaryProgress(percent * 10)
        }
    }

    private var simSlideStart = false
    private var simSeekPosition = 0
    private var simSlideOffset = 0L
    private var lastSlideTime = 0L

    open fun tvSlideStop() {
        if (!simSlideStart)
            return
        mControlWrapper.seekTo(simSeekPosition.toLong())
        if (!mControlWrapper.isPlaying()) {
            mControlWrapper.start()
        }
        simSlideStart = false
        simSeekPosition = 0
        simSlideOffset = 0
    }

    open fun tvSlideStart(dir: Int) {
        val duration = PlayerUtils.safeTimeMs(mControlWrapper.getDuration())
        if (duration <= 0)
            return

        val currentTime = System.currentTimeMillis()
        val baseSkip = 10000 // 基础跳转10秒
        val accelerationFactor = 2.0f // 连续操作时的加速因子
        val threshold = 800L // 操作间隔阈值500ms

        if (!simSlideStart) {
            simSlideStart = true
            simSlideOffset = baseSkip.toLong() * dir
        } else {
            if (currentTime - lastSlideTime <= threshold) {
                simSlideOffset += (baseSkip * accelerationFactor * dir).toLong()
            } else {
                simSlideOffset = baseSkip.toLong() * dir
            }
        }
        lastSlideTime = currentTime
        val currentPosition = PlayerUtils.safeTimeMs(mControlWrapper.getCurrentPosition())
        var position = (currentPosition + simSlideOffset).toInt()
        if (position > duration) position = duration
        if (position < 0) position = 0
        updateSeekUI(currentPosition, position, duration)
        simSeekPosition = position
    }

    protected override fun updateSeekUI(curr: Int, seekTo: Int, duration: Int) {
        super.updateSeekUI(curr, seekTo, duration)
        if (seekTo > curr) {
            mProgressIcon.setImageResource(R.drawable.exo_icon_fastforward)
        } else {
            mProgressIcon.setImageResource(R.drawable.exo_icon_rewind)
        }
        mProgressText.setText(PlayerUtils.stringForTime(seekTo) + " / " + PlayerUtils.stringForTime(duration))
        mHandler.sendEmptyMessage(1000)
        mHandler.removeMessages(1001)
        mHandler.sendEmptyMessageDelayed(1001, 1000)
    }

    protected override fun onPlayStateChanged(playState: Int) {
        super.onPlayStateChanged(playState)
        videoPlayState = playState
        when (playState) {
            VideoView.STATE_IDLE -> {
            }
            VideoView.STATE_PLAYING -> {
                initLandscapePortraitBtnInfo()
                startProgress()
            }
            VideoView.STATE_PAUSED -> {
                mTopRoot1.visibility = View.GONE
//                mTopRoot2.setVisibility(GONE);
                mPlayLoadNetSpeedRightTop.visibility = View.GONE
                if (isBottomVisible()) {
                    hideBottom()
                }
                showPauseRoot()
                mPlayTitle.visibility = View.VISIBLE
            }
            VideoView.STATE_ERROR -> {
                listener!!.errReplay()
            }
            VideoView.STATE_PREPARED -> {
                mPlayLoadNetSpeed.visibility = View.GONE
                hideLiveAboutBtn()
                listener!!.prepared()
            }
            VideoView.STATE_BUFFERED,
            VideoView.STATE_PREPARING,
            VideoView.STATE_BUFFERING -> {
                mPlayLoadNetSpeed.visibility = View.GONE
            }
            VideoView.STATE_PLAYBACK_COMPLETED -> {
                listener!!.playNext(true)
            }
        }
    }

    open fun isBottomVisible(): Boolean {
        return mBottomRoot.visibility == View.VISIBLE
    }

    open fun showBottom() {
        mHandler.removeMessages(1003)
        mHandler.sendEmptyMessage(1002)
        mNextBtn.requestFocus()
    }

    open fun showUpBottom() {
        mHandler.removeMessages(1003)
        mHandler.sendEmptyMessage(1002)
        mPlayerTimeStartBtn.requestFocus()
    }

    open fun hideBottom() {
        mHandler.removeMessages(1002)
        mHandler.sendEmptyMessage(1003)
    }

    open override fun onKeyEvent(event: KeyEvent): Boolean {
        myHandle.removeCallbacks(myRunnable)
        if (super.onKeyEvent(event)) {
            return true
        }
        val keyCode = event.getKeyCode()
        val action = event.getAction()
        if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && keyCode == KeyEvent.KEYCODE_MENU) {
            listener!!.showEpisodeDialog()
            hideBottom()
            return true
        }
        if (isBottomVisible()) {
            mHandler.removeMessages(1002)
            mHandler.removeMessages(1003)
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            return super.dispatchKeyEvent(event)
        }
        if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
            && videoPlayState == VideoView.STATE_ERROR
            && (keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        ) {
            showBottom()
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
            return true
        }
        val isInPlayback = isInPlaybackState()
        if (action == KeyEvent.ACTION_DOWN) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (isInPlayback) {
                    tvSlideStart(if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
                    return true
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                if (isInPlayback) {
                    if (event.getRepeatCount() == 0) togglePlay()
                    return true
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (!isBottomVisible()) {
                    showBottom()
                    myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
                    return true
                }
            }
        } else if (action == KeyEvent.ACTION_UP) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (isInPlayback) {
                    tvSlideStop()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private var fromLongPress = false
    private var speed_old = 1.0f

    private fun speedPlayStart() {
        fromLongPress = true
        try {
            speed_old = playerConfig.getDouble("sp").toFloat()
            val speed = 3.0f
            playerConfig.put("sp", speed)
            updatePlayerCfgView()
            listener!!.updatePlayerCfg()
            mControlWrapper.setSpeed(speed)
            findViewById<View>(R.id.play_speed_3_container).visibility = View.VISIBLE
        } catch (f: JSONException) {
            f.printStackTrace()
        }
    }

    private fun speedPlayEnd() {
        if (fromLongPress) {
            fromLongPress = false
            try {
                val speed = speed_old
                playerConfig.put("sp", speed)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
                mControlWrapper.setSpeed(speed)
            } catch (f: JSONException) {
                f.printStackTrace()
            }
            findViewById<View>(R.id.play_speed_3_container).visibility = View.GONE
        }
    }

    override fun onLongPress(e: MotionEvent) {
        if (videoPlayState != VideoView.STATE_PAUSED) {
            speedPlayStart()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.getAction() == MotionEvent.ACTION_UP) {
            speedPlayEnd()
        }
        return super.onTouchEvent(e)
    }

    /**
     * 为播放菜单按钮补充遥控器确认键的长按处理。
     * 部分电视盒子不会把确认键长按分发为 View.OnLongClickListener。
     */
    private fun setOnTvLongClickListener(view: View, listener: View.OnLongClickListener) {
        view.setOnLongClickListener(listener)
        view.setOnKeyListener(object : View.OnKeyListener {
            private var longPressTriggered = false
            private val longPressRunnable = Runnable {
                if (view.hasFocus() && view.isShown) {
                    longPressTriggered = true
                    view.performLongClick()
                }
            }

            private fun isConfirmKey(keyCode: Int): Boolean {
                return keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || keyCode == KeyEvent.KEYCODE_BUTTON_A
            }

            override fun onKey(v: View, keyCode: Int, event: KeyEvent): Boolean {
                if (!isConfirmKey(keyCode)) {
                    return false
                }
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        longPressTriggered = false
                        view.removeCallbacks(longPressRunnable)
                        view.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                    }
                    return true
                }
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    view.removeCallbacks(longPressRunnable)
                    if (!longPressTriggered) {
                        view.performClick()
                    }
                    return true
                }
                return true
            }
        })
    }

    private val mmHandler = Handler()
    private var mLongPressRunnable: Runnable? = null
    private var isLongPressTriggered = false

    private fun setMinPlayTimeChange(typeEt: String, increase: Boolean): Boolean {
        myHandle.removeCallbacks(myRunnable)
        myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
        try {
            val currentValue = playerConfig.optInt(typeEt, 0)
            if (currentValue != 0) {
                var newValue = if (increase) currentValue + 1 else currentValue - 1
                if (newValue < 0) {
                    newValue = 0
                }
                playerConfig.put(typeEt, newValue)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
                return true
            }
        } catch (e: JSONException) {
            e.printStackTrace()
        }
        return false
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isBottomVisible()) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (mPlayerTimeStartBtn.hasFocus()) {
                    if (setMinPlayTimeChange("st", true)) {
                        return true
                    }
                }
                val focusedView = mPlayBtnGroup.findFocus()
                if (focusedView is TextView) {
                    return true
                }
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (mPlayerTimeStartBtn.hasFocus()) {
                    if (setMinPlayTimeChange("st", false)) return true
                }
            }
            return super.onKeyDown(keyCode, event)
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP && event.getRepeatCount() == 0) {
            isLongPressTriggered = false
            val runnable = Runnable {
                speedPlayStart()
                isLongPressTriggered = true
            }
            mLongPressRunnable = runnable
            mmHandler.postDelayed(runnable, LONG_PRESS_DELAY)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            // 移除长按回调
            val runnable = mLongPressRunnable
            if (runnable != null) {
                mmHandler.removeCallbacks(runnable)
                mLongPressRunnable = null
            }
            if (isLongPressTriggered) {
                speedPlayEnd()
            } else {
                if (!isBottomVisible()) {
                    showUpBottom()
                    myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
                } else {
                    return super.onKeyUp(keyCode, event)
                }
            }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
        myHandle.removeCallbacks(myRunnable)
        if (!isBottomVisible()) {
            showBottom()
            // 闲置计时关闭
            myHandle.postDelayed(myRunnable, myHandleSeconds.toLong())
        } else {
            hideBottom()
        }
        return true
    }

    private inner class LockRunnable : Runnable {
        override fun run() {
            mLockView.visibility = View.INVISIBLE
        }
    }

    override fun onBackPressed(): Boolean {
        if (isClickBackBtn) {
            isClickBackBtn = false
            if (isBottomVisible()) {
                hideBottom()
            }
            return false
        }
        if (super.onBackPressed()) {
            return true
        }
        if (isBottomVisible()) {
            hideBottom()
            return true
        }
        return false
    }

    protected override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mHandler.removeCallbacks(myRunnable2)
    }

    //尝试去bom
    open fun getWebPlayUrlIfNeeded(webPlayUrl: String?): String? {
        if (webPlayUrl != null && !webPlayUrl.contains("127.0.0.1:9978") && webPlayUrl.contains(".m3u8")) {
            try {
                val urlEncode = URLEncoder.encode(webPlayUrl, "UTF-8")
                LOG.i("echo-BOM-------")
                return ControlManager.get().getAddress(true) + "proxy?go=bom&url=" + urlEncode
            } catch (e: UnsupportedEncodingException) {
                e.printStackTrace()
            }
        }
        return webPlayUrl
    }

    open fun encodeUrl(url: String?): String? {
        return try {
            URLEncoder.encode(url, "UTF-8")
        } catch (e: Exception) {
            url
        }
    }

    open fun switchPlayer(): Boolean {
        try {
            val playerType = playerConfig.getInt("pl")
            val p_type = if (playerType == 1) playerType + 1 else if (playerType == 2) playerType - 1 else playerType
            if (p_type != playerType) {
                LOG.i("echo-switchPlayer: $playerType -> $p_type")
//                Toast.makeText(getContext(), "切换到"+(p_type==1?"IJK":"EXO"), Toast.LENGTH_SHORT).show();
                playerConfig.put("pl", p_type)
                updatePlayerCfgView()
                listener!!.updatePlayerCfg()
            } else {
                LOG.i("echo-switchPlayer: skip unsupported playerType=$playerType")
                return true
            }
        } catch (e: Exception) {
            LOG.i("echo-switchPlayer error: " + e.message)
            return true
        }
        return false
    }

    open fun playM3u8(url: String, headers: HashMap<String, String>?) {
        if (url.contains("url=")) {
            listener!!.startPlayUrl(url, headers)
            return
        }
        OkGo.getInstance().cancelTag("m3u8-1")
        OkGo.getInstance().cancelTag("m3u8-2")
        val okGoHeaders = HttpHeaders()
        if (headers != null) {
            for (entry in headers.entries) {
                okGoHeaders.put(entry.key, entry.value)
            }
        }
        OkGo.get<String>(url)
            .tag("m3u8-1")
            .headers(okGoHeaders)
            .execute(object : AbsCallback<String>() {
                override fun onSuccess(response: Response<String>) {
                    var content = response.body()
                    if (content == null) {
                        listener!!.startPlayUrl(url, headers)
                        return
                    }
                    if (content.startsWith("\ufeff")) {
                        content = content.substring(1)
                    }
                    if (!content.trim().startsWith("#EXTM3U")) {
                        listener!!.startPlayUrl(url, headers)
                        return
                    }
                    val forwardUrl = extractForwardUrl(url, content)
                    if (forwardUrl.isEmpty()) {
                        LOG.i("echo-m3u81-to-play")
                        processM3u8Content(url, content, headers)
                    } else {
                        fetchAndProcessForwardUrl(forwardUrl, headers, okGoHeaders, url)
                    }
                }

                override fun convertResponse(response: okhttp3.Response): String? {
                    return response.body()?.string()
                }

                override fun onError(response: Response<String>) {
                    super.onError(response)
                    LOG.e("echo-m3u8请求错误1: " + response.getException())
                    listener!!.startPlayUrl(url, headers)
                }
            })
    }

    private fun extractForwardUrl(baseUrl: String, content: String): String {
        val lines = content.split(Regex("\\r?\\n"), limit = 200)
        var bestUrl = ""
        var bestBandwidth = -1L
        for (i in lines.indices) {
            val line = lines[i].trim()
            if (!line.startsWith("#EXT-X-STREAM-INF")) continue
            val bandwidth = parseBandwidth(line)
            // 子播放列表不一定是 .m3u8 结尾（常见如 /hls/xxx/），取下一行非标签内容
            for (j in i + 1 until lines.size) {
                val targetLine = lines[j].trim()
                if (targetLine.isEmpty()) continue
                if (targetLine.startsWith("#")) break
                val resolved = resolveForwardUrl(baseUrl, targetLine)
                if (bestUrl.isEmpty() || bandwidth > bestBandwidth) {
                    bestUrl = resolved
                    bestBandwidth = bandwidth
                }
                break
            }
        }
        return bestUrl
    }

    private fun parseBandwidth(line: String): Long {
        val key = "BANDWIDTH="
        val idx = line.indexOf(key)
        if (idx < 0) return -1
        val start = idx + key.length
        var end = start
        while (end < line.length && Character.isDigit(line[end])) end++
        if (end == start) return -1
        return try {
            line.substring(start, end).toLong()
        } catch (e: Exception) {
            -1
        }
    }

    private fun processM3u8Content(url: String, content: String?, headers: HashMap<String, String>?) {
        val basePath = getBasePath(url)
        RemoteServer.m3u8Content = M3u8.purify(basePath, content)
        if (RemoteServer.m3u8Content == null || M3u8.currentAdCount == 0) {
            LOG.i("echo-m3u8内容解析：未检测到广告")
            listener!!.startPlayUrl(url, headers)
        } else {
            val proxyUrl = ControlManager.get().getAddress(true) + "proxyM3u8"
            listener!!.onM3u8ProxyUrl(proxyUrl, url)
            listener!!.startPlayUrl(proxyUrl, headers)
            Toast.makeText(getContext(), "已移除视频广告 " + M3u8.currentAdCount + " 条", Toast.LENGTH_SHORT).show()
        }
    }

    private fun fetchAndProcessForwardUrl(
        forwardUrl: String,
        headers: HashMap<String, String>?,
        okGoHeaders: HttpHeaders,
        fallbackUrl: String
    ) {
        OkGo.get<String>(forwardUrl)
            .tag("m3u8-2")
            .headers(okGoHeaders)
            .execute(object : AbsCallback<String>() {
                override fun onSuccess(response: Response<String>) {
                    val content = response.body()
                    LOG.i("echo-m3u82-to-play")
                    processM3u8Content(forwardUrl, content, headers)
                }

                override fun convertResponse(response: okhttp3.Response): String? {
                    return response.body()?.string()
                }

                override fun onError(response: Response<String>) {
                    super.onError(response)
                    LOG.e("echo-重定向 m3u8 请求错误: " + response.getException())
                    listener!!.startPlayUrl(fallbackUrl, headers)
                }
            })
    }

    private fun getBasePath(url: String): String {
        val ilast = url.lastIndexOf('/')
        return url.substring(0, ilast + 1)
    }

    private fun resolveForwardUrl(baseUrl: String, line: String): String {
        return try {
            // 使用 URL 构造器自动解析相对路径
            val base = URL(baseUrl)
            val resolved = URL(base, line)
            resolved.toString()
        } catch (e: MalformedURLException) {
            // 出现异常时可以记录日志，并返回原始 line
            LOG.e("echo-resolveForwardUrl异常: " + e.message)
            line
        }
    }

    open fun firstUrlByArray(url: String): String {
        var result = url
        try {
            val urlArray = JSONArray(url)
            for (i in 0 until urlArray.length()) {
                val item = urlArray.getString(i)
                if (item.contains("http")) {
                    result = item
                    break // 找到第一个立即终止循环
                }
            }
        } catch (e: JSONException) {
        }
        return result
    }

    open fun evaluateScript(sourceBean: SourceBean, url: String, web_view: WebView?, xWalk_view: XWalkView?) {
        var clickSelector = sourceBean.clickSelector.trim()
        clickSelector = if (clickSelector.isEmpty()) VideoParseRuler.getHostScript(url) else clickSelector
        if (clickSelector.isNotEmpty()) {
            val selector: String
            if (clickSelector.contains(";") && !clickSelector.endsWith(";")) {
                val parts = clickSelector.split(";", limit = 2)
                if (!url.contains(parts[0])) {
                    return
                }
                selector = parts[1].trim()
            } else {
                selector = clickSelector.trim()
            }
            // 构造点击的 JS 代码
            val js = selector
//            if(!selector.contains("click()"))js+=".click();";
            LOG.i("echo-javascript:$js")
            if (web_view != null) {
                //4.4以上才支持这种写法
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    web_view.evaluateJavascript(js, null)
                } else {
                    web_view.loadUrl("javascript:$js")
                }
            }
            if (xWalk_view != null) {
                //4.0+开始全部支持这种写法
                xWalk_view.evaluateJavascript(js, null)
            }
        }
    }

    open fun stopOther() {
        Thunder.stop(false)//停止磁力下载
        Jianpian.finish()//停止p2p下载
        App.getInstance().setDashData(null)
    }

    private class CircleThumbDrawable(context: Context) : Drawable() {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val normalSize: Int = dp(context, 12f)
        private val activeSize: Int = dp(context, 16f)
        private val strokeWidth: Float = dp(context, 2f).toFloat()
        private var active = false

        init {
            fillPaint.setStyle(Paint.Style.FILL)
            fillPaint.setColor(Color.WHITE)
            strokePaint.setStyle(Paint.Style.STROKE)
            strokePaint.setStrokeWidth(strokeWidth)
            strokePaint.setColor(Color.parseColor("#FF4081"))
        }

        override fun draw(canvas: Canvas) {
            val bounds = getBounds()
            val cx = bounds.exactCenterX()
            val cy = bounds.exactCenterY()
            val size = if (active) activeSize else normalSize
            val radius = Math.max(0f, size / 2f - strokeWidth / 2f)
            canvas.drawCircle(cx, cy, radius, fillPaint)
            canvas.drawCircle(cx, cy, radius, strokePaint)
        }

        override fun isStateful(): Boolean {
            return true
        }

        protected override fun onStateChange(stateSet: IntArray): Boolean {
            var newActive = false
            if (stateSet != null) {
                for (state in stateSet) {
                    if (state == android.R.attr.state_pressed
                        || state == android.R.attr.state_focused
                        || state == android.R.attr.state_selected
                    ) {
                        newActive = true
                        break
                    }
                }
            }
            if (active == newActive) {
                return false
            }
            active = newActive
            invalidateSelf()
            return true
        }

        override fun setAlpha(alpha: Int) {
            fillPaint.setAlpha(alpha)
            strokePaint.setAlpha(alpha)
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.setColorFilter(colorFilter)
            strokePaint.setColorFilter(colorFilter)
            invalidateSelf()
        }

        override fun getOpacity(): Int {
            return PixelFormat.TRANSLUCENT
        }

        override fun getIntrinsicWidth(): Int {
            return activeSize
        }

        override fun getIntrinsicHeight(): Int {
            return activeSize
        }

        companion object {
            private fun dp(context: Context, value: Float): Int {
                return (value * context.getResources().getDisplayMetrics().density + 0.5f).toInt()
            }
        }
    }

    companion object {
        private const val PORTRAIT_EPISODE_SWIPE_DP = 80f
        private const val PORTRAIT_EPISODE_TITLE_SHOW_MS = 3000L
        private val LONG_PRESS_DELAY: Long = ViewConfiguration.getLongPressTimeout().toLong()

        private fun formatSeekTime(timeMs: Int): String {
            val totalSeconds = Math.max(0, timeMs) / 1000
            val seconds = totalSeconds % 60
            val minutes = (totalSeconds / 60) % 60
            val hours = totalSeconds / 3600
            return if (hours > 0) {
                String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
            }
        }
    }
}
