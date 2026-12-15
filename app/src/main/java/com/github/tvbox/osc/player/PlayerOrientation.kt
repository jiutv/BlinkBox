package com.github.tvbox.osc.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.view.Surface
import android.view.View

/**
 * 播放器屏幕方向与沉浸式策略。
 *
 * 参考 FongMi 的 PlaybackOrientation，把散落在 Activity 里的 SCREEN_ORIENTATION_*
 * 收敛到一处，并明确四类语义：
 *  - [followSystem]    跟随系统：交给传感器与用户偏好（全屏进出后延时切换用）
 *  - [enterFullscreen] 全屏：横屏视频用 SENSOR_LANDSCAPE，竖屏视频用 USER_PORTRAIT
 *  - [rotate]          手动切换横竖屏
 *  - [lock]            旋转锁定：钉死当前物理朝向
 */
object PlayerOrientation {

    /** 系统「自动旋转」开关状态 */
    fun isAutoRotateEnabled(context: Context): Boolean = try {
        Settings.System.getInt(
            context.contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            0
        ) == 1
    } catch (ignored: Throwable) {
        true
    }

    fun isLandscape(config: Configuration): Boolean =
        config.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** 跟随系统方向，不做任何朝向限制 */
    fun followSystem(activity: Activity) {
        apply(activity, ActivityInfo.SCREEN_ORIENTATION_FULL_USER)
    }

    /** 进入全屏 */
    fun enterFullscreen(activity: Activity, portraitVideo: Boolean) {
        apply(
            activity,
            if (portraitVideo) ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        )
    }

    /** 退出全屏，回到竖屏详情页 */
    fun exitFullscreen(activity: Activity) {
        apply(activity, ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT)
    }

    /** 手动切换横竖屏 */
    fun rotate(activity: Activity) {
        apply(
            activity,
            if (isLandscape(activity.resources.configuration)) {
                ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        )
    }

    /** 旋转锁定：钉死当前物理朝向，之后手机怎么转都不变 */
    fun lock(activity: Activity) {
        apply(activity, currentOrientation(activity))
    }

    /** 当前物理朝向对应的固定方向常量 */
    fun currentOrientation(activity: Activity): Int {
        val rotation = displayRotation(activity)
        return if (isLandscape(activity.resources.configuration)) {
            if (rotation == Surface.ROTATION_270) {
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
        } else {
            if (rotation == Surface.ROTATION_180) {
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun displayRotation(activity: Activity): Int = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display?.rotation ?: Surface.ROTATION_0
        } else {
            activity.windowManager.defaultDisplay.rotation
        }
    } catch (ignored: Throwable) {
        Surface.ROTATION_0
    }

    private fun apply(activity: Activity, orientation: Int) {
        if (activity.requestedOrientation != orientation) {
            activity.requestedOrientation = orientation
        }
    }

    /**
     * 全屏沉浸：与 BaseActivity.hideSysBar 使用同一套 legacy flag，
     * 避免 legacy flag 与 WindowInsetsController 两套 API 互相抵消（部分 ROM 旋转后系统栏回弹）。
     */
    fun hideSystemBars(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) return
        try {
            val decor = activity.window.decorView
            var options = decor.systemUiVisibility
            options = options or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            options = options or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            options = options or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            options = options or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            options = options or View.SYSTEM_UI_FLAG_FULLSCREEN
            options = options or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            decor.systemUiVisibility = options
        } catch (ignored: Throwable) {
        }
    }
}
