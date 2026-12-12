package com.github.tvbox.osc.ui.tv.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.AttributeSet
import android.view.View
import java.util.Random

class AudioWaveView : View {

    private var paint: Paint? = null
    private var rectF1: RectF? = null
    private var rectF2: RectF? = null
    private var rectF3: RectF? = null
    private var rectF4: RectF? = null
    private var rectF5: RectF? = null
    private var viewWidth = 0
    private var viewHeight = 0

    /** 每个条的宽度 */
    private var rectWidth = 0

    /** 条数 */
    private val columnCount = 7

    /** 条间距 */
    private val space = 8

    /** 条随机高度 */
    private var randomHeight = 0
    private var random: Random? = null

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            invalidate()
        }
    }

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        viewWidth = MeasureSpec.getSize(widthMeasureSpec)
        viewHeight = MeasureSpec.getSize(heightMeasureSpec)
        rectWidth = (viewWidth - space * (columnCount - 1)) / columnCount
    }

    private fun init() {
        paint = Paint().apply {
            color = Color.RED // 字节跳动颜色
            style = Paint.Style.FILL
        }
        random = Random()
        rectF1 = RectF()
        rectF2 = RectF()
        rectF3 = RectF()
        rectF4 = RectF()
        rectF5 = RectF()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = paint ?: return
        val r1 = rectF1 ?: return
        val r2 = rectF2 ?: return
        val r3 = rectF3 ?: return
        val r4 = rectF4 ?: return
        val r5 = rectF5 ?: return
        val rnd = random ?: return
        val left = rectWidth + space

        // 画每个条之前高度都重新随机生成
        randomHeight = rnd.nextInt(viewHeight)
        r1.set((left * 0).toFloat(), randomHeight.toFloat(), (left * 0 + rectWidth).toFloat(), viewHeight.toFloat())
        randomHeight = rnd.nextInt(viewHeight)
        r2.set((left * 1).toFloat(), randomHeight.toFloat(), (left * 1 + rectWidth).toFloat(), viewHeight.toFloat())
        randomHeight = rnd.nextInt(viewHeight)
        r3.set((left * 2).toFloat(), randomHeight.toFloat(), (left * 2 + rectWidth).toFloat(), viewHeight.toFloat())
        randomHeight = rnd.nextInt(viewHeight)
        r4.set((left * 3).toFloat(), randomHeight.toFloat(), (left * 3 + rectWidth).toFloat(), viewHeight.toFloat())
        randomHeight = rnd.nextInt(viewHeight)
        r5.set((left * 4).toFloat(), randomHeight.toFloat(), (left * 4 + rectWidth).toFloat(), viewHeight.toFloat())

        canvas.drawRect(r1, p)
        canvas.drawRect(r2, p)
        canvas.drawRect(r3, p)
        canvas.drawRect(r4, p)
        canvas.drawRect(r5, p)

        handler.sendEmptyMessageDelayed(0, 200) // 每间隔200毫秒刷新
    }
}
