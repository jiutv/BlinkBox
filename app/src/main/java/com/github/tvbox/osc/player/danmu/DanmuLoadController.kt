package com.github.tvbox.osc.player.danmu

import android.text.TextUtils
import android.view.View
import com.github.tvbox.osc.api.DanmakuApi
import com.github.tvbox.osc.player.MyVideoView
import com.github.tvbox.osc.player.controller.VodController
import com.github.tvbox.osc.util.DanmuHelper
import com.github.tvbox.osc.util.LOG
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.IDisplayer
import master.flame.danmaku.danmaku.model.android.DanmakuContext
import master.flame.danmaku.ui.widget.DanmakuView
import xyz.doikki.videoplayer.player.VideoView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

open class DanmuLoadController(
    private val videoView: MyVideoView?,
    private val controller: VodController?,
    private val danmuView: DanmakuView?
) {

    fun interface LoadCallback {
        fun onFailed()
    }

    private val danmakuContext: DanmakuContext = DanmakuContext.create()
    private val loadSeq = AtomicInteger()
    private var executor: ExecutorService? = null
    private var danmuText = ""
    private var danmuTitle = ""
    private var danmuEpisode = ""
    private var startedSeq = -1
    private var pendingPrepare = false
    private var temporarilyClosed = false
    private var loadCallback: LoadCallback? = null
    /** 当前已装载的解析器与其起始位置，用于进度前跳时直接 seekTo，避免整段重载 */
    private var preparedParser: Parser? = null
    private var preparedSeq = -1
    private var preparedBasePosition = 0L
    @Volatile
    private var seekGeneration = 0
    @Volatile
    private var pendingSeekPosition = -1L

    init {
        val vv = videoView
        if (vv != null) {
            vv.setDanmuView(danmuView)
            vv.setDanmuSeekListener { position -> onDanmuSeek(position) }
        }
        applySettings(false)
    }

    open fun applySettings(reload: Boolean) {
        if (danmuView == null) return
        if (!DanmuHelper.isOpen()) {
            releaseView()
            controller?.setHasDanmu(!TextUtils.isEmpty(danmuText))
            return
        }
        val maxLines = HashMap<Int, Int>()
        val maxLine = DanmuHelper.getMaxLine()
        maxLines[BaseDanmaku.TYPE_FIX_TOP] = maxLine
        maxLines[BaseDanmaku.TYPE_SCROLL_RL] = maxLine
        maxLines[BaseDanmaku.TYPE_SCROLL_LR] = maxLine
        maxLines[BaseDanmaku.TYPE_FIX_BOTTOM] = maxLine
        danmakuContext.setMaximumLines(maxLines)
            .setScrollSpeedFactor(DanmuHelper.getSpeed())
            .setDanmakuTransparency(DanmuHelper.getAlpha())
            .setScaleTextSize(DanmuHelper.getSizeScale())
        danmakuContext.setDanmakuStyle(IDisplayer.DANMAKU_STYLE_STROKEN, 3f)
            .setDanmakuMargin(8)
        if (reload && !TextUtils.isEmpty(danmuText) && DanmuHelper.isOpen()) {
            prepare(danmuText)
        }
    }

    open fun check(danmu: String?) {
        check(danmu, "", "")
    }

    open fun check(danmu: String?, title: String?, episode: String?) {
        check(danmu, title, episode, null)
    }

    open fun check(danmu: String?, title: String?, episode: String?, callback: LoadCallback?) {
        DanmakuApi.cancel()
        loadCallback = callback
        seekGeneration++
        pendingSeekPosition = -1
        temporarilyClosed = false
        danmuText = if (TextUtils.isEmpty(danmu)) "" else danmu!!.trim()
        danmuTitle = if (TextUtils.isEmpty(title)) "" else title!!
        danmuEpisode = if (TextUtils.isEmpty(episode)) "" else episode!!
        releaseView()
        val hasDanmu = !TextUtils.isEmpty(danmuText)
        controller?.setHasDanmu(hasDanmu)
        if (!hasDanmu || !DanmuHelper.isOpen()) {
            danmuView?.visibility = View.GONE
            return
        }
        danmuView?.visibility = View.VISIBLE
        if (!isVideoReady()) {
            pendingPrepare = true
            // 视频还没就绪，先把弹幕内容下载到缓存，起播后解析命中缓存不再等网络
            prefetch(danmuText)
            return
        }
        prepare(danmuText)
    }

    open fun startIfReady() {
        val vv = videoView
        if (pendingPrepare && !TextUtils.isEmpty(danmuText) && DanmuHelper.isOpen()
            && vv != null && vv.isPlaying
        ) {
            pendingPrepare = false
            prepare(danmuText)
            return
        }
        startIfReady(loadSeq.get())
    }

    open fun reset() {
        DanmakuApi.cancel()
        seekGeneration++
        pendingSeekPosition = -1
        temporarilyClosed = false
        danmuText = ""
        danmuTitle = ""
        danmuEpisode = ""
        pendingPrepare = false
        loadCallback = null
        loadSeq.incrementAndGet()
        startedSeq = -1
        controller?.setHasDanmu(false)
        releaseView()
    }

    open fun close() {
        DanmakuApi.cancel()
        loadSeq.incrementAndGet()
        seekGeneration++
        pendingSeekPosition = -1
        startedSeq = -1
        pendingPrepare = false
        releaseView()
    }

    open fun toggle(): Boolean {
        if (temporarilyClosed) {
            temporarilyClosed = false
            reloadForPlayback()
            startIfReady()
            return true
        }
        temporarilyClosed = true
        close()
        return false
    }

    open fun reloadForPlayback() {
        temporarilyClosed = false
        loadSeq.incrementAndGet()
        seekGeneration++
        pendingSeekPosition = -1
        startedSeq = -1
        releaseView()
        pendingPrepare = !TextUtils.isEmpty(danmuText) && DanmuHelper.isOpen()
    }

    open fun destroy() {
        reset()
        videoView?.setDanmuSeekListener(null)
        val currentExecutor = executor
        if (currentExecutor != null) {
            currentExecutor.shutdownNow()
            executor = null
        }
    }

    private fun prepare(danmu: String) {
        if (TextUtils.isEmpty(danmu)) return
        pendingPrepare = false
        val seq = loadSeq.incrementAndGet()
        startedSeq = -1
        val currentSeekGeneration = seekGeneration
        LOG.i(
            "echo-danmu load title: " + safeLog(danmuTitle)
                + ", episode: " + safeLog(danmuEpisode)
                + ", source: " + getSourceSummary(danmu)
        )
        val exec = obtainExecutor()
        val vv = videoView
        val initialPosition: Long
        if (pendingSeekPosition >= 0) {
            initialPosition = pendingSeekPosition
        } else if (vv == null) {
            initialPosition = 0
        } else {
            val currentPosition = vv.getCurrentPosition()
            initialPosition = if (currentPosition > 0) currentPosition else vv.getPlaybackPosition()
        }
        LOG.i("echo-danmu parse start at: $initialPosition")
        exec.execute {
            val currentParser = Parser(danmu, Parser.CancelChecker { seq != loadSeq.get() }, initialPosition)
            if (seq != loadSeq.get()) return@execute
            val danmuCount = currentParser.getDanmuCount()
            LOG.i("echo-danmu parsed count: $danmuCount")
            val view = danmuView ?: return@execute
            view.post {
                if (seq != loadSeq.get()) return@post
                try {
                    view.release()
                    preparedParser = null
                    preparedSeq = -1
                    videoView?.setDanmuView(view)
                    if (danmuCount <= 0) {
                        LOG.e("echo-danmu empty after parse")
                        view.visibility = View.GONE
                        notifyLoadFailed(seq)
                        return@post
                    }
                    view.prepare(currentParser, danmakuContext)
                    preparedParser = currentParser
                    preparedSeq = seq
                    preparedBasePosition = initialPosition
                    clearLoadCallback(seq)
                    view.visibility = if (DanmuHelper.isOpen()) View.VISIBLE else View.GONE
                    startIfReady(seq)
                    view.postDelayed({ startIfReady(seq) }, 300L)
                    view.postDelayed({ startIfReady(seq) }, 1000L)
                    appendRemaining(currentParser, seq, currentSeekGeneration)
                } catch (th: Throwable) {
                    LOG.e("echo-danmu prepare error: " + th.message)
                    view.visibility = View.GONE
                    notifyLoadFailed(seq)
                }
            }
        }
    }

    private fun obtainExecutor(): ExecutorService {
        val current = executor
        if (current == null || current.isShutdown) {
            return Executors.newSingleThreadExecutor().also { executor = it }
        }
        return current
    }

    private fun prefetch(danmu: String) {
        if (TextUtils.isEmpty(danmu) || !DanmuHelper.isOpen()) return
        val exec = obtainExecutor()
        if (exec.isShutdown) return
        exec.execute { Parser.prefetch(danmu) }
    }

    private fun appendRemaining(parser: Parser, seq: Int, generation: Int) {
        appendRemaining(parser, seq, generation, false)
    }

    private fun appendRemaining(parser: Parser, seq: Int, generation: Int, seekFirstBatch: Boolean) {
        if (seq != loadSeq.get() || generation != seekGeneration || !DanmuHelper.isOpen() || !parser.hasMoreDanmaku()) return
        val view = danmuView ?: return
        if (!view.isPrepared()) {
            view.postDelayed({ appendRemaining(parser, seq, generation, seekFirstBatch) }, 100L)
            return
        }
        val exec = executor
        if (exec == null || exec.isShutdown) return
        exec.execute {
            if (seq != loadSeq.get() || generation != seekGeneration || !DanmuHelper.isOpen()) return@execute
            val currentView = danmuView ?: return@execute
            val batch = parser.parseNextBatch()
            if (batch.isEmpty()) return@execute
            for (item in batch) {
                if (seq != loadSeq.get() || generation != seekGeneration || !DanmuHelper.isOpen()) return@execute
                currentView.addDanmaku(item)
            }
            LOG.i("echo-danmu appended count: " + batch.size)
            if (seq == loadSeq.get() && generation == seekGeneration && DanmuHelper.isOpen() && parser.hasMoreDanmaku()) {
                val delay = if (seekFirstBatch) 1000L else 50L
                currentView.postDelayed({ appendRemaining(parser, seq, generation) }, delay)
            }
        }
    }

    private fun onDanmuSeek(position: Long) {
        val targetPosition = Math.max(0L, position)
        pendingSeekPosition = targetPosition
        // 弹幕已全部装载且是向前拖动时，原地 seekTo 即可，省掉重新解析与重建弹幕层
        if (canSeekInPlace(targetPosition)) {
            danmuView?.seekTo(targetPosition)
            return
        }
        seekGeneration++
        loadSeq.incrementAndGet()
        startedSeq = -1
        preparedParser = null
        preparedSeq = -1
        if (DanmuHelper.isOpen() && !TextUtils.isEmpty(danmuText)) {
            pendingPrepare = true
            danmuView?.visibility = View.GONE
        }
    }

    private fun canSeekInPlace(position: Long): Boolean {
        if (!DanmuHelper.isOpen() || temporarilyClosed || pendingPrepare) return false
        if (TextUtils.isEmpty(danmuText)) return false
        val view = danmuView ?: return false
        val parser = preparedParser ?: return false
        return preparedSeq == loadSeq.get()
            && view.isPrepared()
            && position >= preparedBasePosition
            && !parser.hasMoreDanmaku()
    }

    private fun clearLoadCallback(seq: Int) {
        if (seq == loadSeq.get()) loadCallback = null
    }

    private fun notifyLoadFailed(seq: Int) {
        if (seq != loadSeq.get() || loadCallback == null) return
        val callback = loadCallback ?: return
        loadCallback = null
        callback.onFailed()
    }

    private fun startIfReady(seq: Int) {
        val vv = videoView
        val view = danmuView
        if (seq != loadSeq.get()
            || seq == startedSeq
            || vv == null
            || !vv.isPlaying
            || view == null
            || !view.isPrepared()
            || !DanmuHelper.isOpen()
        ) {
            return
        }
        val position = vv.getCurrentPosition()
        view.visibility = View.VISIBLE
        view.seekTo(position)
        view.start(position)
        startedSeq = seq
        LOG.i("echo-danmu start at: $position")
    }

    private fun isVideoReady(): Boolean {
        val vv = videoView ?: return false
        val state = vv.getCurrentPlayState()
        return state == VideoView.STATE_PREPARED
            || state == VideoView.STATE_BUFFERED
            || state == VideoView.STATE_PLAYING
    }

    private fun releaseView() {
        preparedParser = null
        preparedSeq = -1
        val view = danmuView ?: return
        try {
            view.release()
        } catch (ignored: Throwable) {
        }
        view.visibility = View.GONE
    }

    private fun getSourceSummary(danmu: String?): String {
        if (TextUtils.isEmpty(danmu)) return ""
        val source = danmu!!
        if (source.startsWith("http") || source.startsWith("file")) return source
        return "inline xml length=" + source.length
    }

    private fun safeLog(text: String?): String {
        return if (TextUtils.isEmpty(text)) "" else text!!
    }
}
