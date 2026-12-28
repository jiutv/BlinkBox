package com.github.tvbox.osc.player

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.orhanobut.hawk.Hawk

/**
 * 桌面歌词：用系统悬浮窗在其他应用上层显示当前歌词，参考落雪的桌面歌词。
 * 单行显示、可拖动、位置会记住，需要悬浮窗权限。
 */
class DesktopLyricService : Service() {

    companion object {
        private const val KEY_ENABLED = "music_desktop_lyric_enabled"
        private const val KEY_X = "music_desktop_lyric_x"
        private const val KEY_Y = "music_desktop_lyric_y"
        private const val KEY_SIZE = "music_desktop_lyric_size"
        private const val KEY_ALPHA = "music_desktop_lyric_alpha"
        private const val KEY_LOCK = "music_desktop_lyric_lock"

        @Volatile
        private var instance: DesktopLyricService? = null

        fun isEnabled(context: Context): Boolean {
            return try {
                Hawk.get(KEY_ENABLED, false) ?: false
            } catch (ignored: Throwable) {
                false
            }
        }

        fun hasPermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
            return try {
                Settings.canDrawOverlays(context)
            } catch (ignored: Throwable) {
                false
            }
        }

        fun setEnabled(context: Context, enabled: Boolean) {
            try {
                Hawk.put(KEY_ENABLED, enabled)
            } catch (ignored: Throwable) {
            }
            if (enabled) start(context) else stop(context)
        }

        fun start(context: Context) {
            if (!hasPermission(context)) return
            try {
                context.startService(Intent(context, DesktopLyricService::class.java))
            } catch (ignored: Throwable) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, DesktopLyricService::class.java))
            } catch (ignored: Throwable) {
            }
        }

        /** 更新歌词文本，服务没在运行时直接忽略 */
        fun update(text: String) {
            val service = instance ?: return
            service.handler.post { service.applyText(text) }
        }

        /** 字号（sp） */
        fun fontSize(): Int = Hawk.get(KEY_SIZE, 16) ?: 16

        fun setFontSize(size: Int) {
            Hawk.put(KEY_SIZE, size.coerceIn(10, 32))
            applyStyle()
        }

        /** 透明度百分比 40~100 */
        fun alphaPercent(): Int = Hawk.get(KEY_ALPHA, 85) ?: 85

        fun setAlphaPercent(percent: Int) {
            Hawk.put(KEY_ALPHA, percent.coerceIn(20, 100))
            applyStyle()
        }

        /** 锁定后不能拖动，避免误碰 */
        fun isLocked(): Boolean = Hawk.get(KEY_LOCK, false) ?: false

        fun setLocked(locked: Boolean) {
            Hawk.put(KEY_LOCK, locked)
            applyStyle()
        }

        /** 设置变化后立即生效 */
        fun applyStyle() {
            val service = instance ?: return
            service.handler.post { service.refreshStyle() }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var lyricView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        showWindow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (lyricView == null) showWindow()
        return START_STICKY
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        hideWindow()
        super.onDestroy()
    }

    private fun showWindow() {
        if (!hasPermission(this)) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm
        val view = TextView(this).apply {
            setTextColor(AndroidColor.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize().toFloat())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(56, 22, 56, 22)
            background = GradientDrawable().apply {
                cornerRadius = 80f
                setColor(0xCC000000.toInt())
            }
            alpha = alphaPercent() / 100f
            text = "♪ 桌面歌词"
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = Hawk.get(KEY_X, 0) ?: 0
            y = Hawk.get(KEY_Y, 160) ?: 160
        }
        view.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                if (isLocked()) return true
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startX = params.x
                        startY = params.y
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = startX + (event.rawX - downX).toInt()
                        params.y = startY + (event.rawY - downY).toInt()
                        try {
                            windowManager?.updateViewLayout(v, params)
                        } catch (ignored: Throwable) {
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        try {
                            Hawk.put(KEY_X, params.x)
                            Hawk.put(KEY_Y, params.y)
                        } catch (ignored: Throwable) {
                        }
                    }
                }
                return true
            }
        })
        try {
            wm.addView(view, params)
            lyricView = view
            layoutParams = params
        } catch (ignored: Throwable) {
            lyricView = null
            layoutParams = null
        }
    }

    private fun hideWindow() {
        val view = lyricView ?: return
        try {
            windowManager?.removeView(view)
        } catch (ignored: Throwable) {
        }
        lyricView = null
        layoutParams = null
    }

    private fun applyText(text: String) {
        lyricView?.text = if (text.isBlank()) "♪" else text
    }

    /** 字号 / 透明度变化后刷新悬浮窗样式 */
    private fun refreshStyle() {
        val view = lyricView ?: return
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize().toFloat())
        view.alpha = alphaPercent() / 100f
    }
}
