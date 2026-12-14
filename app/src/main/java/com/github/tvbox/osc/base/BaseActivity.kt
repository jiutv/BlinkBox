package com.github.tvbox.osc.base

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.DisplayMetrics
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.PermissionChecker
import com.github.tvbox.osc.R
import com.github.tvbox.osc.callback.EmptyCallback
import com.github.tvbox.osc.callback.LoadingCallback
import com.github.tvbox.osc.util.AppManager
import com.kingja.loadsir.callback.Callback
import com.kingja.loadsir.core.LoadService
import com.kingja.loadsir.core.LoadSir
import me.jessyan.autosize.AutoSizeCompat
import me.jessyan.autosize.AutoSizeConfig
import me.jessyan.autosize.internal.CustomAdapt
import xyz.doikki.videoplayer.util.CutoutUtil
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

abstract class BaseActivity : AppCompatActivity(), CustomAdapt {
    protected lateinit var mContext: Context
    private var mLoadService: LoadService? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        try {
            if (screenRatio < 0) {
                val dm = DisplayMetrics()
                windowManager.defaultDisplay.getMetrics(dm)
                updateScreenRatio(dm)
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        super.onCreate(savedInstanceState)
        setContentView(getLayoutResID())
        mContext = this
        initSystemUiListener()
        CutoutUtil.adaptCutoutAboveAndroidP(mContext, true)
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

    open fun hideSysBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            val uiOptions = window.decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            window.decorView.systemUiVisibility = uiOptions
        }
    }

    private fun initSystemUiListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            val decorView = window.decorView
            decorView.setOnSystemUiVisibilityChangeListener { visibility ->
                val hiddenBars = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN
                if ((visibility and hiddenBars) != hiddenBars) {
                    decorView.removeCallbacks(hideSysBarRunnable)
                    decorView.postDelayed(hideSysBarRunnable, 300)
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        window.decorView.removeCallbacks(refreshAutoSizeRunnable)
        window.decorView.removeCallbacks(hideSysBarRunnable)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSysBar()
            if (shouldRefreshAutoSize()) scheduleRefreshAutoSize()
        }
    }

    protected open fun shouldRefreshAutoSize(): Boolean = false

    private fun scheduleRefreshAutoSize() {
        val decorView = window.decorView
        decorView.removeCallbacks(refreshAutoSizeRunnable)
        decorView.postDelayed(refreshAutoSizeRunnable, 300)
    }

    private fun refreshAutoSize() {
        try {
            val dm = DisplayMetrics()
            windowManager.defaultDisplay.getMetrics(dm)
            if (dm.widthPixels <= 0 || dm.heightPixels <= 0) return
            updateScreenRatio(dm)
            AutoSizeConfig.getInstance()
                .setScreenWidth(dm.widthPixels)
                .setScreenHeight(dm.heightPixels)
            AutoSizeCompat.autoConvertDensityOfCustomAdapt(super.getResources(), this)
            window.decorView.requestLayout()
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private fun updateScreenRatio(dm: DisplayMetrics) {
        val screenWidth = dm.widthPixels
        val screenHeight = dm.heightPixels
        val min = kotlin.math.min(screenWidth, screenHeight)
        if (min > 0) {
            screenRatio = maxOf(screenWidth, screenHeight).toFloat() / min
        }
    }

    override fun getResources(): Resources {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            AutoSizeCompat.autoConvertDensityOfCustomAdapt(super.getResources(), this)
        }
        return super.getResources()
    }

    fun hasPermission(permission: String): Boolean {
        return try {
            PermissionChecker.checkSelfPermission(this, permission) == PermissionChecker.PERMISSION_GRANTED
        } catch (e: Exception) {
            e.printStackTrace(); true
        }
    }

    protected abstract fun getLayoutResID(): Int
    protected abstract fun init()

    protected fun setLoadSir(view: View) {
        if (mLoadService == null) {
            mLoadService = LoadSir.getDefault().register(view) { }
        }
    }

    protected fun showLoading() {
        mLoadService?.showCallback(LoadingCallback::class.java)
    }

    protected fun isLoading(): Boolean {
        val svc = mLoadService ?: return false
        return svc.getCurrentCallback() != null && svc.getCurrentCallback() === LoadingCallback::class.java
    }

    protected fun showEmpty() {
        mLoadService?.showCallback(EmptyCallback::class.java)
    }

    protected fun showSuccess() {
        mLoadService?.showSuccess()
    }

    override fun onDestroy() {
        super.onDestroy()
        AppManager.getInstance().finishActivity(this)
    }

    fun jumpActivity(clazz: Class<out BaseActivity>) {
        startActivity(Intent(mContext, clazz))
    }

    fun jumpActivity(clazz: Class<out BaseActivity>, bundle: Bundle) {
        startActivity(Intent(mContext, clazz).apply { putExtras(bundle) })
    }

    protected fun getAssetText(fileName: String): String {
        return try {
            val assets: AssetManager = assets
            val reader = BufferedReader(InputStreamReader(assets.open(fileName)))
            val sb = StringBuilder()
            reader.useLines { lines -> lines.forEach { sb.append(it) } }
            sb.toString()
        } catch (e: java.io.IOException) {
            e.printStackTrace(); ""
        }
    }

    override fun getSizeInDp(): Float = if (isBaseOnWidth()) 600f else 1066f
    override fun isBaseOnWidth(): Boolean = !(screenRatio >= 4.0f)

    fun changeWallpaper(force: Boolean) {
        if (!force && globalWp != null) window.setBackgroundDrawable(globalWp)
        try {
            val wp = File(filesDir.absolutePath + "/wp")
            if (wp.exists()) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(wp.absolutePath, opts)
                val imageHeight = opts.outHeight; val imageWidth = opts.outWidth
                val picHeight = 720; val picWidth = 1080
                val scaleX = imageWidth / picWidth; val scaleY = imageHeight / picHeight
                var scale = 1
                if (scaleX > scaleY && scaleY >= 1) scale = scaleX
                if (scaleX < scaleY && scaleX >= 1) scale = scaleY
                opts.inJustDecodeBounds = false; opts.inSampleSize = scale
                globalWp = BitmapDrawable(BitmapFactory.decodeFile(wp.absolutePath, opts))
            } else {
                globalWp = null
            }
        } catch (t: Throwable) {
            t.printStackTrace(); globalWp = null
        }
        if (globalWp != null) window.setBackgroundDrawable(globalWp)
        else window.setBackgroundDrawableResource(R.drawable.app_bg)
    }

    private val refreshAutoSizeRunnable = Runnable {
        if (shouldRefreshAutoSize()) refreshAutoSize()
    }
    private val hideSysBarRunnable = Runnable { hideSysBar() }

    companion object {
        private var screenRatio: Float = -100f
        @JvmField var globalWp: BitmapDrawable? = null
    }
}
