package com.github.tvbox.osc.player.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.util.AttributeSet
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import xyz.doikki.videoplayer.player.AbstractPlayer
import xyz.doikki.videoplayer.render.IRenderView
import xyz.doikki.videoplayer.render.MeasureHelper

open class SurfaceRenderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SurfaceView(context, attrs, defStyleAttr), IRenderView, SurfaceHolder.Callback {

    private val mMeasureHelper: MeasureHelper = MeasureHelper()

    private var mMediaPlayer: AbstractPlayer? = null

    init {
        val surfaceHolder = getHolder()
        surfaceHolder.addCallback(this)
        surfaceHolder.setFormat(PixelFormat.RGBA_8888)
    }

    override fun attachToPlayer(player: AbstractPlayer) {
        this.mMediaPlayer = player
        val holder = getHolder()
        if (holder.getSurface() != null && holder.getSurface().isValid) {
            player.setDisplay(holder)
        }
    }

    override fun setVideoSize(videoWidth: Int, videoHeight: Int) {
        if (videoWidth > 0 && videoHeight > 0) {
            mMeasureHelper.setVideoSize(videoWidth, videoHeight)
            requestLayout()
        }
    }

    override fun setVideoRotation(degree: Int) {
        mMeasureHelper.setVideoRotation(degree)
        setRotation(degree.toFloat())
    }

    override fun setScaleType(scaleType: Int) {
        mMeasureHelper.setScreenScale(scaleType)
        requestLayout()
    }

    override fun getView(): View {
        return this
    }

    override fun doScreenShot(): Bitmap? {
        return null
    }

    override fun release() {
    }

    protected override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val measuredSize = mMeasureHelper.doMeasure(widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(measuredSize[0], measuredSize[1])
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (mMediaPlayer != null) {
            mMediaPlayer!!.setDisplay(holder)
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (mMediaPlayer != null) {
            mMediaPlayer!!.setDisplay(holder)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (mMediaPlayer != null) {
            mMediaPlayer!!.setDisplay(null)
        }
    }
}
