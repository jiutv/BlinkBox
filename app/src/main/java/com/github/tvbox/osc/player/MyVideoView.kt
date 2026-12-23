package com.github.tvbox.osc.player

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import com.github.tvbox.osc.util.ImgUtil
import master.flame.danmaku.controller.DrawHandler
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.DanmakuTimer
import master.flame.danmaku.ui.widget.DanmakuView
import xyz.doikki.videoplayer.player.AbstractPlayer
import xyz.doikki.videoplayer.player.VideoView

open class MyVideoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : VideoView<AbstractPlayer>(context, attrs, defStyleAttr), DrawHandler.Callback {

    fun interface DanmuSeekListener {
        fun onDanmuSeek(position: Long)
    }

    /** 视频宽高变化回调：详情页据此决定预览比例与全屏方向 */
    fun interface VideoSizeListener {
        fun onVideoSizeChanged(width: Int, height: Int)
    }

    private var danmuView: DanmakuView? = null
    private var artworkView: ImageView? = null
    private var danmuSeekListener: DanmuSeekListener? = null
    private var videoSizeListener: VideoSizeListener? = null

    open fun getMediaPlayer(): AbstractPlayer {
        return platformCast(mMediaPlayer)
    }

    open fun setArtwork(url: String?) {
        if (TextUtils.isEmpty(url)) {
            clearArtwork()
            return
        }
        var view = artworkView
        if (view == null) {
            view = ImageView(getContext())
            view.setBackgroundColor(Color.BLACK)
            view.setScaleType(ImageView.ScaleType.FIT_CENTER)
            view.setClickable(false)
            view.setFocusable(false)
            val index = if (mRenderView == null) 0 else Math.min(1, mPlayerContainer.getChildCount())
            mPlayerContainer.addView(
                view,
                index,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
            )
            artworkView = view
        }
        view.setVisibility(View.VISIBLE)
        ImgUtil.load(url, view, 0, 0, 0, "", ImageView.ScaleType.FIT_CENTER)
    }

    open fun clearArtwork() {
        val view = artworkView
        if (view != null) {
            view.setVisibility(View.GONE)
            view.setImageDrawable(null)
        }
    }

    @get:JvmName("getVideoSizeCompat")
    val videoSize: IntArray
        get() = mVideoSize

    override fun getVideoSize(): IntArray {
        return mVideoSize
    }

    override fun onVideoSizeChanged(videoWidth: Int, videoHeight: Int) {
        super.onVideoSizeChanged(videoWidth, videoHeight)
        val listener = videoSizeListener
        if (listener != null) {
            listener.onVideoSizeChanged(videoWidth, videoHeight)
        }
    }

    open fun setVideoSizeListener(listener: VideoSizeListener?) {
        videoSizeListener = listener
    }

    open fun getPlaybackPosition(): Long {
        return mCurrentPosition
    }

    override fun seekTo(pos: Long) {
        super.seekTo(pos)
        val listener = danmuSeekListener
        if (listener != null) {
            listener.onDanmuSeek(pos)
        } else if (haveDanmu()) {
            danmuView!!.seekTo(pos)
        }
    }

    override fun resume() {
        super.resume()
        if (haveDanmu()) danmuView!!.resume()
    }

    override fun start() {
        super.start()
        if (haveDanmu()) danmuView!!.resume()
    }

    override fun pause() {
        super.pause()
        if (haveDanmu()) danmuView!!.pause()
    }

    override fun release() {
        super.release()
        if (haveDanmu()) danmuView!!.release()
    }

    private fun haveDanmu(): Boolean {
        return danmuView != null && danmuView!!.isPrepared()
    }

    open fun setDanmuView(view: DanmakuView?) {
        danmuView = view
        if (view != null) view.setCallback(this)
    }

    open fun getDanmuView(): DanmakuView? {
        return danmuView
    }

    open fun setDanmuSeekListener(listener: DanmuSeekListener?) {
        danmuSeekListener = listener
    }

    override fun prepared() {
        post {
            val view = danmuView ?: return@post
            if (isPlaying() && view.isPrepared()) {
                view.start(getCurrentPosition())
            }
        }
    }

    override fun updateTimer(timer: DanmakuTimer?) {
    }

    override fun danmakuShown(danmaku: BaseDanmaku?) {
    }

    override fun drawingFinished() {
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> platformCast(value: Any?): T = value as T
}
