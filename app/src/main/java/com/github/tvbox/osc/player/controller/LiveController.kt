package com.github.tvbox.osc.player.controller

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import com.github.tvbox.osc.R

/**
 * 直播控制器
 */
open class LiveController @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : BaseController(context, attrs, defStyleAttr) {

    private var minFlingDistance = 100             //最小识别距离
    private var minFlingVelocity = 10              //最小识别速度

    interface LiveControlListener {
        fun singleTap(xFraction: Float, yFraction: Float): Boolean

        fun longPress()

        fun playStateChanged(playState: Int)

        fun changeSource(direction: Int)
    }

    private var listener: LiveController.LiveControlListener? = null

    open fun setListener(listener: LiveController.LiveControlListener?) {
        this.listener = listener
    }

    protected override fun getLayoutId(): Int {
        return R.layout.player_live_control_view
    }

    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
        val xFraction = if (getWidth() > 0) e.getX() / getWidth() else 0.5f
        val yFraction = if (getHeight() > 0) e.getY() / getHeight() else 0.5f
        if (listener?.singleTap(xFraction, yFraction) == true) return true
        return super.onSingleTapConfirmed(e)
    }

    override fun onLongPress(e: MotionEvent) {
        listener?.longPress()
        super.onLongPress(e)
    }

    protected override fun onPlayStateChanged(playState: Int) {
        super.onPlayStateChanged(playState)
        listener?.playStateChanged(playState)
    }

    override fun onFling(e1: MotionEvent, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
        if (e1.getX() - e2.getX() > minFlingDistance && Math.abs(velocityX) > minFlingVelocity) {
            listener?.changeSource(-1)          //左滑
        } else if (e2.getX() - e1.getX() > minFlingDistance && Math.abs(velocityX) > minFlingVelocity) {
            listener?.changeSource(1)           //右滑
        } else if (e1.getY() - e2.getY() > minFlingDistance && Math.abs(velocityY) > minFlingVelocity) {
        } else if (e2.getY() - e1.getY() > minFlingDistance && Math.abs(velocityY) > minFlingVelocity) {
        }
        return false
    }
}
