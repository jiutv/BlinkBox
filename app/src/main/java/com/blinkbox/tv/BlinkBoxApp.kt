package com.blinkbox.tv

import android.app.Application
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.BackupRepository
import com.blinkbox.tv.data.ConfigRepository
import com.blinkbox.tv.data.LiveRepository
import com.blinkbox.tv.data.PlaybackResolver
import com.blinkbox.tv.data.SearchRepository
import com.blinkbox.tv.data.SiteHealthStore
import com.blinkbox.tv.data.TvBoxApi

class BlinkBoxApp : Application() {

    val repository: AppRepository by lazy { AppRepository(this) }
    val api: TvBoxApi by lazy { TvBoxApi() }
    val healthStore: SiteHealthStore by lazy { SiteHealthStore(this) }
    val searchRepository: SearchRepository by lazy { SearchRepository(api, healthStore) }
    val configRepository: ConfigRepository by lazy { ConfigRepository(this, api) }
    val liveRepository: LiveRepository by lazy { LiveRepository(api) }
    val playbackResolver: PlaybackResolver by lazy { PlaybackResolver(api) }
    val backupRepository: BackupRepository by lazy { BackupRepository(this, repository) }

    companion object {
        lateinit var instance: BlinkBoxApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }
}
