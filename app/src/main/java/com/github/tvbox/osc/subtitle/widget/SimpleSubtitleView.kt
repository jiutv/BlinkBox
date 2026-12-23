package com.github.tvbox.osc.subtitle.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Html
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.view.ViewGroup
import android.widget.TextView
import com.github.tvbox.osc.cache.CacheManager
import com.github.tvbox.osc.subtitle.DefaultSubtitleEngine
import com.github.tvbox.osc.subtitle.SubtitleEngine
import com.github.tvbox.osc.subtitle.model.Subtitle
import com.github.tvbox.osc.util.MD5
import xyz.doikki.videoplayer.player.AbstractPlayer

/**
 * @author AveryZhong.
 */
@SuppressLint("AppCompatCustomView")
class SimpleSubtitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : TextView(context, attrs, defStyleAttr), SubtitleEngine, SubtitleEngine.OnSubtitleChangeListener,
    SubtitleEngine.OnSubtitlePreparedListener {

    private var mSubtitleEngine: SubtitleEngine? = null

    var isInternal: Boolean = false

    var hasInternal: Boolean = false

    private var backGroundText: TextView? = null // 用于描边的TextView
    private var lyricMode: Boolean = false

    init {
        backGroundText = if (attrs == null) {
            TextView(context)
        } else if (defStyleAttr == 0) {
            TextView(context, attrs)
        } else {
            TextView(context, attrs, defStyleAttr)
        }
        init()
    }

    private fun init() {
        mSubtitleEngine = DefaultSubtitleEngine()
        mSubtitleEngine!!.setOnSubtitlePreparedListener(this)
        mSubtitleEngine!!.setOnSubtitleChangeListener(this)
    }

    override fun onSubtitlePrepared(subtitles: List<Subtitle>?) {
        start()
    }

    override fun onSubtitleChanged(subtitle: Subtitle?) {
        if (subtitle == null) {
            setText(EMPTY_TEXT)
            return
        }
        val lines = subtitle.lines
        if (lyricMode && lines != null) {
            val builder = SpannableStringBuilder()
            for (i in lines.size - 1 downTo 0) {
                val line = lines[i]
                if (i > 0) builder.append('\n')
                val start = builder.length
                builder.append(Html.fromHtml(formatText(line.content)))
                val end = builder.length
                builder.setSpan(
                    ForegroundColorSpan(if (line.lyricCurrent) Color.GREEN else Color.YELLOW),
                    start,
                    end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            setText(builder)
            invalidate()
            return
        }
        setText(Html.fromHtml(formatText(subtitle.content)))
    }

    private fun formatText(text: String?): String {
        if (text == null) return EMPTY_TEXT
        var result = text
        result = result.replace(Regex("(?:\\r\\n)"), "<br />")
        result = result.replace(Regex("(?:\\r)"), "<br />")
        result = result.replace(Regex("(?:\\n)"), "<br />")
        result = result.replace(Regex("\\\\N"), "<br />")
        result = result.replace(Regex("\\{[\\s\\S]*?\\}"), "")
        result = result.replace(Regex("^.*?,.*?,.*?,.*?,.*?,.*?,.*?,.*?,.*?,"), "")
        return result
    }

    override fun setSubtitlePath(path: String?) {
        isInternal = false
        mSubtitleEngine!!.setSubtitlePath(path)
    }

    override fun setSubtitleDelay(mseconds: Int?) {
        mSubtitleEngine!!.setSubtitleDelay(mseconds)
    }

    override fun setPlaySubtitleCacheKey(cacheKey: String?) {
        mSubtitleEngine!!.setPlaySubtitleCacheKey(cacheKey)
    }

    fun setMergeSameTime(mergeSameTime: Boolean) {
        val engine = mSubtitleEngine
        if (engine is DefaultSubtitleEngine) {
            engine.setMergeSameTime(mergeSameTime)
        }
    }

    fun setLyricMode(lyricMode: Boolean) {
        this.lyricMode = lyricMode
    }

    override fun getPlaySubtitleCacheKey(): String? {
        return mSubtitleEngine!!.getPlaySubtitleCacheKey()
    }

    fun clearSubtitleCache() {
        val subtitleCacheKey = getPlaySubtitleCacheKey()
        if (subtitleCacheKey != null && subtitleCacheKey.isNotEmpty()) {
            CacheManager.delete(MD5.string2MD5(subtitleCacheKey), "")
        }
    }

    override fun reset() {
        mSubtitleEngine!!.reset()
    }

    override fun start() {
        mSubtitleEngine!!.start()
    }

    override fun pause() {
        mSubtitleEngine!!.pause()
    }

    override fun resume() {
        mSubtitleEngine!!.resume()
    }

    override fun stop() {
        mSubtitleEngine!!.stop()
    }

    override fun destroy() {
        mSubtitleEngine!!.destroy()
    }

    override fun bindToMediaPlayer(mediaPlayer: AbstractPlayer?) {
        mSubtitleEngine!!.bindToMediaPlayer(mediaPlayer)
    }

    override fun setOnSubtitlePreparedListener(listener: SubtitleEngine.OnSubtitlePreparedListener?) {
        mSubtitleEngine!!.setOnSubtitlePreparedListener(listener)
    }

    override fun setOnSubtitleChangeListener(listener: SubtitleEngine.OnSubtitleChangeListener?) {
        mSubtitleEngine!!.setOnSubtitleChangeListener(listener)
    }

    override fun onDetachedFromWindow() {
        destroy()
        super.onDetachedFromWindow()
    }

    override fun setLayoutParams(params: ViewGroup.LayoutParams?) {
        // 同步布局参数
        backGroundText?.setLayoutParams(params)
        super.setLayoutParams(params)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val tt: CharSequence? = backGroundText?.text
        val text: CharSequence? = if (lyricMode) getText().toString() else getText()
        // 两个TextView上的文字必须一致
        if (TextUtils.isEmpty(tt) || tt != text) {
            backGroundText?.setText(text)
            this.postInvalidate()
        }
        backGroundText?.measure(widthMeasureSpec, heightMeasureSpec)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun setTextSize(size: Float) {
        super.setTextSize(size)
        backGroundText?.setTextSize(size)
    }

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        backGroundText?.setText(if (lyricMode && text != null) text.toString() else text)
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        backGroundText?.layout(left, top, right, bottom)
        super.onLayout(changed, left, top, right, bottom)
    }

    override fun onDraw(canvas: Canvas) {
        // 其他地方，backGroundText和super的先后顺序影响不会很大，但是此处必须要先绘制backGroundText，
        drawBackGroundText()
        backGroundText?.draw(canvas)
        super.onDraw(canvas)
    }

    private fun drawBackGroundText() {
        val bg = backGroundText ?: return
        val tp: TextPaint = bg.paint
        // 设置描边宽度
        tp.strokeWidth = 10f
        // 背景描边并填充全部
        tp.style = Paint.Style.FILL_AND_STROKE
        // 设置描边颜色
        bg.setTextColor(Color.BLACK)
        // 将背景的文字对齐方式做同步
        bg.gravity = gravity
    }

    companion object {
        private const val EMPTY_TEXT = ""
    }
}
