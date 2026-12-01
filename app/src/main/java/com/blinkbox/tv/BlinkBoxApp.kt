package com.blinkbox.tv

import android.app.Application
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

class BlinkBoxApp : Application() {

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
