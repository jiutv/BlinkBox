package com.github.tvbox.osc.ui.dialog

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.BaseActivity
import xyz.doikki.videoplayer.util.CutoutUtil

open class BaseDialog : Dialog {

    constructor(context: Context) : super(context, R.style.CustomDialogStyle)

    constructor(context: Context, customDialogStyle: Int) : super(context, customDialogStyle)

    override fun onCreate(savedInstanceState: Bundle?) {
        CutoutUtil.adaptCutoutAboveAndroidP(this, true) // 设置刘海
        super.onCreate(savedInstanceState)
    }

    override fun show() {
        if (isContextInvalid()) {
            return
        }
        window?.setFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        )
        super.show()
        if (isHostImmersive()) {
            hideSysBar()
        }
        window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    }

    /** 仅播放器沉浸页面内的弹窗隐藏系统栏；普通页面弹窗保持系统栏可见 */
    private fun isHostImmersive(): Boolean {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is BaseActivity) return ctx.isImmersiveMode()
            ctx = ctx.baseContext
        }
        return false
    }

    private fun isContextInvalid(): Boolean {
        val ctx = context
        if (ctx !is Activity) {
            return false
        }
        return ctx.isFinishing || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && ctx.isDestroyed)
    }

    private fun hideSysBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            var uiOptions = window?.decorView?.systemUiVisibility ?: 0
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_FULLSCREEN
            uiOptions = uiOptions or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            window?.decorView?.systemUiVisibility = uiOptions
        }
    }
}
