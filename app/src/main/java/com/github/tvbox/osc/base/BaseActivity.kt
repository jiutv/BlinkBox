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
import java.io.IOException
import java.io.InputStreamReader

/**
 * @author pj567
 * @date :2020/12/17
 * @description:
 */
abstract class BaseActivity : AppCompatActivity(), CustomAdapt {
    @JvmField
    protected var mContext: Context? = null

    private var mLoadService: LoadService<Any>? = null

    private val refreshAutoSizeRunnable = Runnable {
        if (shouldRefreshAutoSize()) {
            refreshAutoSize()
        }
    }

    private val hideSysBarRunnable = Runnable { hideSysBar() }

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
        setContentView(getLayoutResID())
        mContext = this
        initSystemUiListener()
        CutoutUtil.adaptCutoutAboveAndroidP(mContext, true) //设置刘海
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

    fun hideSysBar() {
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

    protected fun shouldRefreshAutoSize(): Boolean {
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

    fun hasPermission(permission: String): Boolean {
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

    protected fun setLoadSir(view: View) {
        if (mLoadService == null) {
            mLoadService = LoadSir.getDefault().register<Any>(view, object : Callback.OnReloadListener {
                override fun onReload(v: View) {
                }
            })
        }
    }

    protected fun showLoading() {
        if (mLoadService != null) {
            mLoadService!!.showCallback(LoadingCallback::class.java)
        }
    }

    protected fun isLoading(): Boolean {
        if (mLoadService != null && mLoadService!!.getCurrentCallback() != null) {
            return mLoadService!!.getCurrentCallback().equals(LoadingCallback::class.java)
        }
        return false
    }

    protected fun showEmpty() {
        if (null != mLoadService) {
            mLoadService!!.showCallback(EmptyCallback::class.java)
        }
    }

    protected fun showSuccess() {
        if (null != mLoadService) {
            mLoadService!!.showSuccess()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        AppManager.getInstance().finishActivity(this)
    }

    fun jumpActivity(clazz: Class<out BaseActivity>) {
        val intent = Intent(mContext, clazz)
        startActivity(intent)
    }

    fun jumpActivity(clazz: Class<out BaseActivity>, bundle: Bundle?) {
        val intent = Intent(mContext, clazz)
        intent.putExtras(bundle)
        startActivity(intent)
    }

    protected fun getAssetText(fileName: String): String {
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
        // 手机竖屏设计尺寸（弹窗等 View 布局按 mm 折算，保证在竖屏手机上比例合适）
        return if (isBaseOnWidth()) 600f else 1066f
    }

    override fun isBaseOnWidth(): Boolean {
        return !(screenRatio >= 4.0f)
    }

    fun changeWallpaper(force: Boolean) {
        if (!force && globalWp != null) getWindow().setBackgroundDrawable(globalWp)
        try {
            val wp = File(getFilesDir().getAbsolutePath() + "/wp")
            if (wp.exists()) {
                val opts = BitmapFactory.Options()
                opts.inJustDecodeBounds = true
                BitmapFactory.decodeFile(wp.absolutePath, opts)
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
                globalWp = BitmapDrawable(BitmapFactory.decodeFile(wp.absolutePath, opts))
            } else {
                globalWp = null
            }
        } catch (throwable: Throwable) {
            throwable.printStackTrace()
            globalWp = null
        }
        if (globalWp != null)
            getWindow().setBackgroundDrawable(globalWp)
        else
            getWindow().setBackgroundDrawableResource(R.drawable.app_bg)
    }

    companion object {
        private var screenRatio = -100.0f

        @JvmField
        var globalWp: BitmapDrawable? = null
    }
}
