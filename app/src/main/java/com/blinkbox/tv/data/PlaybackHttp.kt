package com.blinkbox.tv.data

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 播放请求专用 OkHttp：与接口请求共用 hosts 映射与 DoH，
 * 供 ExoPlayer 的 OkHttpDataSource 使用，避免播放绕过配置里的 DNS 规则。
 */
object PlaybackHttp {

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(DohResolver)
            .proxySelector(ProxyRules.selector)
            .proxyAuthenticator(ProxyRules.authenticator)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
