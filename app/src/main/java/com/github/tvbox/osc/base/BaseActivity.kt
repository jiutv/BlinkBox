package com.github.tvbox.osc.base

import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.graphics.Color
import android.util.DisplayMetrics
import android.view.View
import android.view.Window
import android.view.WindowManager

import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.PermissionChecker
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

import com.github.tvbox.osc.R
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import com.github.tvbox.osc.callback.EmptyCallback
import com.github.tvbox.osc.callback.LoadingCallback
import com.github.tvbox.osc.util.AppManager
import com.kingja.loadsir.callback.Callback
import com.kingja.loadsir.core.LoadService
import com.kingja.loadsir.core.LoadSir

import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader

import me.jessyan.autosize.AutoSizeConfig
import me.jessyan.autosize.AutoSizeCompat
import me.jessyan.autosize.internal.CustomAdapt
import xyz.doikki.videoplayer.util.CutoutUtil

/**
 * @author pj567
 * @date :2020/12/17
 * @description:
 */
abstract class BaseActivity : AppCompatActivity(), CustomAdapt {
    @JvmField
    protected var mContext: Context = nullValue()
    private var mLoadService: LoadService<*>? = null

    private val refreshAutoSizeRunnable = Runnable {
        if (shouldRefreshAutoSize()) {
            refreshAutoSize()
        }
    }
    private val hideSysBarRunnable = Runnable {
        hideSysBar()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        try {
            if (screenRatio < 0) {
                val dm = DisplayMetrics()
                getWindowManager().getDefaultDisplay().getMetrics(dm)
                updateScreenRatio(dm)
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        super.onCreate(savedInstanceState)
        applySystemBarMode()
        setContentView(getLayoutResID())
        mContext = this
        initSystemUiListener()
        CutoutUtil.adaptCutoutAboveAndroidP(mContext, true) // 设置刘海
        AppManager.getInstance().addActivity(this)
        init()
    }

    override fun onResume() {
        super.onResume()
        hideSysBar()
        changeWallpaper(false)
        if (shouldRefreshAutoSize()) {
            refreshAutoSize()
            scheduleRefreshAutoSize()
        }
    }

    /** 为 true 时暂停自动隐藏系统栏（播放器控制层显示期间需要保持导航栏/状态栏可见） */
    private var keepSystemBarsVisible = false

    /**
     * 当前页面是否沉浸全屏（隐藏状态栏与导航栏）。
     * 默认 false：普通浏览/管理页显示上下系统栏，内容自动避开系统栏；
     * 播放页（短剧播放、直播播放、详情全屏播放）覆写为 true。
     */
    open fun isImmersiveMode(): Boolean {
        return false
    }

    /** 页面系统栏模式发生变化（如详情页进出全屏）后重新应用 */
    open fun refreshSystemBars() {
        keepSystemBarsVisible = false
        applySystemBarMode()
    }

    private fun applySystemBarMode() {
        if (isImmersiveMode()) {
            hideSysBar()
        } else {
            showSysBarForPage()
        }
    }

    /** 是否使用透明系统栏 + 背景延伸到系统栏下方（沉浸式边到边） */
    protected open fun useTransparentSystemBars(): Boolean {
        return false
    }

    /** 普通页面显示系统栏：清除沉浸标记，让内容回到状态栏与导航栏之间 */
    private fun showSysBarForPage() {
        try {
            val window: Window = getWindow()
            val decorView = window.getDecorView()
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            val pack: Int = Hawk.get(HawkConfig.THEME_PACK, 0)
            val dark = pack == 2 || pack == 4 || pack == 5
            if (useTransparentSystemBars()) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                val insets: WindowInsetsControllerCompat =
                    WindowCompat.getInsetsController(window, decorView)
                insets.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_BARS_BY_TOUCH)
                insets.setAppearanceLightStatusBars(!dark)
                insets.setAppearanceLightNavigationBars(!dark)
                window.setStatusBarColor(Color.TRANSPARENT)
                window.setNavigationBarColor(Color.TRANSPARENT)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.setNavigationBarContrastEnforced(false)
                }
                insets.show(WindowInsetsCompat.Type.systemBars())
                decorView.requestApplyInsets()
                return
            }
            val clearFlags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            var uiOptions = decorView.getSystemUiVisibility()
            uiOptions = uiOptions and clearFlags.inv()
            decorView.setSystemUiVisibility(uiOptions)
            val insets: WindowInsetsControllerCompat =
                WindowCompat.getInsetsController(window, decorView)
            insets.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_BARS_BY_TOUCH)
            insets.setAppearanceLightStatusBars(!dark)
            insets.setAppearanceLightNavigationBars(!dark)
            window.setStatusBarColor(Color.parseColor(if (dark) "#0A0C10" else "#F8E4D6"))
            window.setNavigationBarColor(Color.parseColor(if (dark) "#0A0C10" else "#F8ECE4"))
            insets.show(WindowInsetsCompat.Type.systemBars())
            decorView.requestApplyInsets()
        } catch (ignored: Throwable) {
        }
    }

    /** 播放器控制层可见时显示系统栏（保持沉浸布局，由播放器自行处理边距） */
    private fun showSysBarForController() {
        try {
            val insets: WindowInsetsControllerCompat =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
            insets.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_BARS_BY_TOUCH)
            insets.setAppearanceLightStatusBars(false)
            insets.setAppearanceLightNavigationBars(false)
            insets.show(WindowInsetsCompat.Type.systemBars())
        } catch (ignored: Throwable) {
        }
    }

    open fun setKeepSystemBarsVisible(keep: Boolean) {
        keepSystemBarsVisible = keep
        try {
            val decorView = getWindow().getDecorView()
            decorView.removeCallbacks(hideSysBarRunnable)
            if (keep) {
                showSysBarForController()
            } else {
                hideSysBar()
            }
        } catch (ignored: Throwable) {
        }
    }

    open fun hideSysBar() {
        if (!isImmersiveMode()) {
            showSysBarForPage()
            return
        }
        if (keepSystemBarsVisible) {
            // 控制层可见期间保持系统栏显示（回到前台/重新获焦时也重新拉起）
            showSysBarForController()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            var uiOptions = getWindow().getDecorView().getSystemUiVisibility()
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_FULLSCREEN
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            getWindow().getDecorView().setSystemUiVisibility(uiOptions)
        }
    }

    private fun initSystemUiListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            val decorView = getWindow().getDecorView()
            decorView.setOnSystemUiVisibilityChangeListener(object : View.OnSystemUiVisibilityChangeListener {
                override fun onSystemUiVisibilityChange(visibility: Int) {
                    if (keepSystemBarsVisible || !isImmersiveMode()) {
                        decorView.removeCallbacks(hideSysBarRunnable)
                        return
                    }
                    val hiddenBars = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN
                    if ((visibility and hiddenBars) != hiddenBars) {
                        decorView.removeCallbacks(hideSysBarRunnable)
                        decorView.postDelayed(hideSysBarRunnable, 300)
                    }
                }
            })
        }
    }

    override fun onPause() {
        super.onPause()
        getWindow().getDecorView().removeCallbacks(refreshAutoSizeRunnable)
        getWindow().getDecorView().removeCallbacks(hideSysBarRunnable)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSysBar()
            if (shouldRefreshAutoSize()) {
                scheduleRefreshAutoSize()
            }
        }
    }

    protected open fun shouldRefreshAutoSize(): Boolean {
        return false
    }

    private fun scheduleRefreshAutoSize() {
        val decorView = getWindow().getDecorView()
        decorView.removeCallbacks(refreshAutoSizeRunnable)
        decorView.postDelayed(refreshAutoSizeRunnable, 300)
    }

    private fun refreshAutoSize() {
        try {
            val dm = DisplayMetrics()
            getWindowManager().getDefaultDisplay().getMetrics(dm)
            if (dm.widthPixels <= 0 || dm.heightPixels <= 0) {
                return
            }
            updateScreenRatio(dm)
            AutoSizeConfig.getInstance()
                .setScreenWidth(dm.widthPixels)
                .setScreenHeight(dm.heightPixels)
            AutoSizeCompat.autoConvertDensityOfCustomAdapt(super.getResources(), this)
            getWindow().getDecorView().requestLayout()
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun updateScreenRatio(dm: DisplayMetrics) {
        val screenWidth = dm.widthPixels
        val screenHeight = dm.heightPixels
        val min = Math.min(screenWidth, screenHeight)
        if (min > 0) {
            screenRatio = Math.max(screenWidth, screenHeight).toFloat() / min.toFloat()
        }
    }

    override fun getResources(): Resources {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            AutoSizeCompat.autoConvertDensityOfCustomAdapt(super.getResources(), this)
        }
        return super.getResources()
    }

    open fun hasPermission(permission: String): Boolean {
        var has = true
        try {
            has = PermissionChecker.checkSelfPermission(this, permission) == PermissionChecker.PERMISSION_GRANTED
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return has
    }

    protected abstract fun getLayoutResID(): Int

    protected abstract fun init()

    protected open fun setLoadSir(view: View) {
        if (mLoadService == null) {
            mLoadService = LoadSir.getDefault().register(view, object : Callback.OnReloadListener {
                override fun onReload(v: View?) {
                }
            })
        }
    }

    protected open fun showLoading() {
        mLoadService?.showCallback(LoadingCallback::class.java)
    }

    protected open fun isLoading(): Boolean {
        val loadService = mLoadService
        if (loadService != null && loadService.getCurrentCallback() != null) {
            return loadService.getCurrentCallback() == LoadingCallback::class.java
        }
        return false
    }

    protected open fun showEmpty() {
        mLoadService?.showCallback(EmptyCallback::class.java)
    }

    protected open fun showSuccess() {
        mLoadService?.showSuccess()
    }

    override fun onDestroy() {
        super.onDestroy()
        AppManager.getInstance().finishActivity(this)
    }

    open fun jumpActivity(clazz: Class<out BaseActivity>) {
        val intent = Intent(mContext, clazz)
        startActivity(intent)
    }

    open fun jumpActivity(clazz: Class<out BaseActivity>, bundle: Bundle) {
        val intent = Intent(mContext, clazz)
        intent.putExtras(bundle)
        startActivity(intent)
    }

    protected open fun getAssetText(fileName: String): String {
        val stringBuilder = StringBuilder()
        try {
            val assets: AssetManager = getAssets()
            val bf = BufferedReader(InputStreamReader(assets.open(fileName)))
            while (true) {
                val line = bf.readLine() ?: break
                stringBuilder.append(line)
            }
            return stringBuilder.toString()
        } catch (e: IOException) {
            e.printStackTrace()
        }
        return ""
    }

    override fun getSizeInDp(): Float {
        // 平板 / 宽屏（最小宽度 >= 600dp）：以实际屏幕宽度为基准，避免沿用 600dp 设计宽度把 XML 视图整体等比放大，
        // 同时与 Compose 侧按 dp/sp 的自然缩放保持一致。
        // 注意：必须用 super.getResources()，否则会经由本类重写的 getResources() 再次触发 AutoSize 回调导致栈溢出
        val config = super.getResources().configuration
        if (config.smallestScreenWidthDp >= 600) {
            return if (isBaseOnWidth()) {
                config.screenWidthDp.toFloat().coerceAtLeast(600f)
            } else {
                config.screenHeightDp.toFloat().coerceAtLeast(960f)
            }
        }
        // 手机竖屏设计尺寸（弹窗等 View 布局按 mm 折算，保证在竖屏手机上比例合适）
        return if (isBaseOnWidth()) 600f else 1066f
    }

    override fun isBaseOnWidth(): Boolean {
        return !(screenRatio >= 4.0f)
    }

    open fun changeWallpaper(force: Boolean) {
        val currentWp = globalWp
        if (!force && currentWp != null) {
            getWindow().setBackgroundDrawable(currentWp)
        }
        try {
            val wp = File(getFilesDir().getAbsolutePath() + "/wp")
            if (wp.exists()) {
                val opts = BitmapFactory.Options()
                opts.inJustDecodeBounds = true
                BitmapFactory.decodeFile(wp.getAbsolutePath(), opts)
                // 从Options中获取图片的分辨率
                val imageHeight = opts.outHeight
                val imageWidth = opts.outWidth
                val picHeight = 720
                val picWidth = 1080
                val scaleX = imageWidth / picWidth
                val scaleY = imageHeight / picHeight
                var scale = 1
                if (scaleX > scaleY && scaleY >= 1) {
                    scale = scaleX
                }
                if (scaleX < scaleY && scaleX >= 1) {
                    scale = scaleY
                }
                opts.inJustDecodeBounds = false
                // 采样率
                opts.inSampleSize = scale
                globalWp = BitmapDrawable(BitmapFactory.decodeFile(wp.getAbsolutePath(), opts) ?: nullValue())
            } else {
                globalWp = null
            }
        } catch (throwable: Throwable) {
            throwable.printStackTrace()
            globalWp = null
        }
        val wpDrawable = globalWp
        if (wpDrawable != null) {
            getWindow().setBackgroundDrawable(wpDrawable)
        } else {
            getWindow().setBackgroundDrawableResource(R.color.window_base)
        }
    }

    companion object {
        private var screenRatio = -100.0f

        @JvmField
        protected var globalWp: BitmapDrawable? = null

        // 保持 Java 平台类型的可空行为，同时让现有 Kotlin 调用无需空安全改造
        @Suppress("UNCHECKED_CAST")
        private fun <T> nullValue(): T = null as T
    }
}
