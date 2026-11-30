package com.blinkbox.tv

import android.app.Application
import com.blinkbox.tv.data.AppRepository
import com.blinkbox.tv.data.TvBoxApi

class BlinkBoxApp : Application() {

    val repository: AppRepository by lazy { AppRepository(this) }
    val api: TvBoxApi by lazy { TvBoxApi() }

    companion object {
        lateinit var instance: BlinkBoxApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }
}
