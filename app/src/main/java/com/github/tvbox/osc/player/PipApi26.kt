package com.github.tvbox.osc.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Looper
import android.util.Rational
import com.github.tvbox.osc.R
import kotlin.math.roundToInt

/** Android 8.0+ 画中画实现，单独隔离避免旧系统加载 API 26 类型 */
internal object PipApi26 {

    fun updateParams(host: PipController.PipHost) {
        val activity = host.pipActivity
        if (Looper.myLooper() != Looper.getMainLooper()) {
            activity.runOnUiThread {
                try {
                    activity.setPictureInPictureParams(buildParams(host))
                } catch (ignored: Throwable) {
                }
            }
            return
        }
        try {
            activity.setPictureInPictureParams(buildParams(host))
        } catch (ignored: Throwable) {
        }
    }

    fun enter(host: PipController.PipHost): Boolean {
        val activity = host.pipActivity
        return try {
            activity.enterPictureInPictureMode(buildParams(host))
            true
        } catch (th: Throwable) {
            false
        }
    }

    private fun buildParams(host: PipController.PipHost): PictureInPictureParams {
        val activity = host.pipActivity
        val playing = host.isPipPlaying()
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(normalizeAspectRatio(host.pipAspectRatio()))
        host.pipSourceRectHint()?.let { rect ->
            if (!rect.isEmpty) builder.setSourceRectHint(rect)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(playing && host.canAutoEnterPip())
            builder.setSeamlessResizeEnabled(true)
        }
        builder.setActions(buildActions(activity, playing))
        return builder.build()
    }

    private fun normalizeAspectRatio(ratio: Float): Rational {
        if (!ratio.isFinite() || ratio <= 0f) return Rational(16, 9)
        val clamped = ratio.coerceIn(0.41841004f, 2.39f)
        return Rational((clamped * 1000f).roundToInt(), 1000)
    }

    private fun buildActions(context: Context, playing: Boolean): List<RemoteAction> {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val toggleIntent = Intent(context, PipActionReceiver::class.java)
            .setAction(PipController.ACTION_TOGGLE_PLAY)
        val togglePending = PendingIntent.getBroadcast(context, 1001, toggleIntent, flags)
        val closeIntent = Intent(context, PipActionReceiver::class.java)
            .setAction(PipController.ACTION_CLOSE)
        val closePending = PendingIntent.getBroadcast(context, 1002, closeIntent, flags)
        val toggleLabel = if (playing) "暂停" else "播放"
        val toggleAction = RemoteAction(
            Icon.createWithResource(context, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play),
            toggleLabel,
            toggleLabel,
            togglePending
        )
        val closeAction = RemoteAction(
            Icon.createWithResource(context, R.drawable.ic_pip_close),
            "关闭",
            "关闭画中画",
            closePending
        )
        return listOf(toggleAction, closeAction)
    }
}

/** 画中画窗口操作按钮广播接收器 */
class PipActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            PipController.ACTION_TOGGLE_PLAY -> PipController.toggleFromPip()
            PipController.ACTION_CLOSE -> PipController.closeFromPip()
        }
    }
}
