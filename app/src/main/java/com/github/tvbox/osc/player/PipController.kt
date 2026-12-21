package com.github.tvbox.osc.player

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build

/**
 * 画中画（PiP）统一封装。
 *
 * - Android 8.0（API 26）起支持画中画；
 * - Android 12（API 31）起开启 setAutoEnterEnabled，回到桌面时自动无缝进入；
 * - Android 8~11 在 Activity.onUserLeaveHint 中显式进入；
 * - 画中画菜单提供 播放/暂停、关闭 两个自定义操作。
 *
 * Android 8.0 以下系统不加载 [PipApi26]，避免旧系统加载到不存在的 API 类型。
 */
object PipController {

    const val ACTION_TOGGLE_PLAY = "com.github.tvbox.osc.action.PIP_TOGGLE_PLAY"
    const val ACTION_CLOSE = "com.github.tvbox.osc.action.PIP_CLOSE"

    interface PipHost {
        val pipActivity: Activity

        /** 当前是否处于播放/缓冲/已就绪状态，用于按钮图标与自动进入判断 */
        fun isPipPlaying(): Boolean

        /** 是否允许回到桌面时自动进入画中画（例如预览画面已隐藏时禁止） */
        fun canAutoEnterPip(): Boolean = isPipPlaying()

        fun togglePipPlayPause()

        fun closeFromPip()

        /** 视频宽高比（宽/高），未知返回 16:9 */
        fun pipAspectRatio(): Float

        /** 视频画面在屏幕上的位置，用于进入/退出画中画的平滑过渡 */
        fun pipSourceRectHint(): Rect?

        fun onPipModeChanged(isInPip: Boolean)
    }

    private var currentHost: PipHost? = null
    /** 已同步 autoEnter=true 的宿主：离开应用时可能马上进入画中画 */
    private var expectedHost: PipHost? = null

    fun isSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** 当前 Activity 是否处于画中画模式（低版本安全返回 false） */
    fun isInPip(activity: Activity?): Boolean {
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            activity.isInPictureInPictureMode
        } catch (th: Throwable) {
            false
        }
    }

    fun register(host: PipHost) {
        if (currentHost !== host) expectedHost = null
        currentHost = host
    }

    fun unregister(host: PipHost) {
        if (currentHost === host) currentHost = null
        if (expectedHost === host) expectedHost = null
    }

    /** 该 Activity 离开时是否预期会进入画中画 */
    fun isEnterExpected(activity: Activity?): Boolean =
        activity != null && expectedHost?.pipActivity === activity

    fun toggleFromPip() {
        currentHost?.togglePipPlayPause()
    }

    fun closeFromPip() {
        currentHost?.closeFromPip()
    }

    /** 同步画中画参数：宽高比、过渡区域、自动进入开关、操作按钮 */
    fun updateParams(host: PipHost) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!isSupported(host.pipActivity)) return
        val expected = host.isPipPlaying() && host.canAutoEnterPip()
        if (expected) {
            expectedHost = host
        } else if (expectedHost === host) {
            expectedHost = null
        }
        PipApi26.updateParams(host)
    }

    /** 主动进入画中画，返回是否成功发起 */
    fun enter(host: PipHost): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!isSupported(host.pipActivity)) return false
        return PipApi26.enter(host)
    }
}
