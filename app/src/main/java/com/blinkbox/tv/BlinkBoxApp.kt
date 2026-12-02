package com.blinkbox.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.BackupRepository
import com.blinkbox.tv.data.ConfigRepository
import com.blinkbox.tv.data.JarStore
import com.blinkbox.tv.data.LiveRepository
import com.blinkbox.tv.data.PlaybackResolver
import com.blinkbox.tv.data.SearchRepository
import com.blinkbox.tv.data.SiteHealthStore
import com.blinkbox.tv.data.SpiderRepository
import com.blinkbox.tv.data.TvBoxApi
import com.blinkbox.tv.spider.SpiderClient
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class BlinkBoxApp : Application(), ImageLoaderFactory {

    val repository: AppRepository by lazy { AppRepository(this) }
    val api: TvBoxApi by lazy { TvBoxApi() }
    val healthStore: SiteHealthStore by lazy { SiteHealthStore(this) }
    val spiderClient: SpiderClient by lazy { SpiderClient(this) }
    val jarStore: JarStore by lazy { JarStore(this) }
    val spiderRepository: SpiderRepository by lazy { SpiderRepository(spiderClient, jarStore) }
    val searchRepository: SearchRepository by lazy { SearchRepository(api, healthStore, spiderRepository) }
    val configRepository: ConfigRepository by lazy { ConfigRepository(this, api) }
    val liveRepository: LiveRepository by lazy { LiveRepository(api, spiderRepository) }
    val playbackResolver: PlaybackResolver by lazy { PlaybackResolver(api, spiderRepository) }
    val backupRepository: BackupRepository by lazy { BackupRepository(this, repository) }

    /**
     * 图片下载统一带浏览器 UA；豆瓣图片额外带 Referer，避免防盗链导致海报全部失败。
     */
    private val imageClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                val builder = request.newBuilder()
                // 图片地址自带的 header（@Referer= / @User-Agent=）优先，不被覆盖
                if (request.header("User-Agent") == null) {
                    builder.header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
                    )
                }
                if (request.url.host.contains("douban", ignoreCase = true) &&
                    request.header("Referer") == null
                ) {
                    builder.header("Referer", "https://movie.douban.com/")
                }
                chain.proceed(builder.build())
            }
            .build()
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(imageClient)
        .crossfade(true)
        .build()

    companion object {
        lateinit var instance: BlinkBoxApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        com.blinkbox.tv.spider.js.AppContextHolder.init(this)
        runCatching { com.whl.quickjs.android.QuickJSLoader.init() }
            .onFailure { android.util.Log.e("BlinkBox", "QuickJS 初始化失败", it) }
    }
}
