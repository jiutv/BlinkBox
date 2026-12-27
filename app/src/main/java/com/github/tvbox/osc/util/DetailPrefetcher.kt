package com.github.tvbox.osc.util

import android.os.Handler
import android.os.Looper
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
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

    /** 首屏封面批量预取：只把原图写进 Glide 磁盘缓存，不占内存，后续加载直接解码 */
    fun prefetchCovers(videos: List<com.github.tvbox.osc.bean.Movie.Video>?, limit: Int = COVER_PREFETCH_LIMIT) {
        if (videos.isNullOrEmpty()) return
        val pics = ArrayList<String>()
        for (video in videos) {
            if (pics.size >= limit) break
            val pic = video.pic
            if (!pic.isNullOrEmpty() && !ImgUtil.isBase64Image(pic)) pics.add(pic)
        }
        if (pics.isEmpty()) return
        mainHandler.post {
            if (coverPrefetchRunning) return@post
            coverPrefetchRunning = true
            executor.execute {
                try {
                    val models = ArrayList<Any>()
                    for (pic in pics) {
                        try {
                            val model = ImgUtil.getImageModel(pic)
                            if (model != null) models.add(model)
                        } catch (_: Throwable) {
                        }
                    }
                    mainHandler.post {
                        try {
                            for (model in models) {
                                Glide.with(App.getInstance())
                                    .asBitmap()
                                    .load(model)
                                    .diskCacheStrategy(DiskCacheStrategy.DATA)
                                    .skipMemoryCache(true)
                                    .preload(PRELOAD_SIZE * 2, PRELOAD_SIZE * 3)
                            }
                        } catch (_: Throwable) {
                        } finally {
                            coverPrefetchRunning = false
                        }
                    }
                } catch (_: Throwable) {
                    coverPrefetchRunning = false
                }
            }
        }
    }

    private const val PRELOAD_SIZE = 96
    private const val COVER_PREFETCH_LIMIT = 10
    private var coverPrefetchRunning = false
}
