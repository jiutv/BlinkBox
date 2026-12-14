package com.github.tvbox.osc.util

import android.os.Handler
import android.os.Looper
import com.bumptech.glide.Glide
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App

/**
 * 点击卡片时预热详情：站点配置与封面。失败静默，不影响正式请求。
 */
object DetailPrefetcher {

    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "blink-prefetch").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    fun prefetch(sourceKey: String?, pic: String?) {
        if (sourceKey.isNullOrEmpty() && pic.isNullOrEmpty()) return
        executor.execute {
            try {
                if (!sourceKey.isNullOrEmpty()) ApiConfig.get().getSource(sourceKey)
            } catch (_: Throwable) {
            }
            try {
                if (!pic.isNullOrEmpty()) {
                    val model = ImgUtil.getImageModel(pic)
                    if (model != null) {
                        mainHandler.post {
                            try {
                                Glide.with(App.getInstance()).load(model).preload(PRELOAD_SIZE, PRELOAD_SIZE)
                            } catch (_: Throwable) {
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private const val PRELOAD_SIZE = 96
}
