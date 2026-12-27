package com.github.tvbox.osc.util

import com.github.tvbox.osc.api.ApiConfig
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Collections
import java.util.LinkedHashSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 站点域名预热：在真正请求之前先发一次 HEAD，提前完成 DNS 解析与 TCP / TLS 握手，
 * 后续首页、分类、封面请求可以直接复用连接池里的长连接，首屏更快。
 * 全部静默执行，失败忽略；同一域名每次启动只预热一次。
 */
object Preconnect {
    /** 单次预热最多处理的域名数量，避免一次性发太多请求 */
    private const val MAX_HOSTS = 4

    private val warmed: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val pool: ExecutorService = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "blink-preconnect").apply { isDaemon = true }
    }

    @Volatile
    private var lastClient: OkHttpClient? = null

    /** 传入站点 api / jar 等地址，按域名去重后静默预热 */
    @JvmStatic
    fun warm(vararg urls: String?) {
        warm(urls.toList())
    }

    @JvmStatic
    fun warm(urls: Collection<String?>?) {
        if (urls.isNullOrEmpty()) return
        val client = OkGoHelper.getDefaultClient() ?: return
        synchronized(warmed) {
            // 换了 OkHttpClient 连接池就重建了，需要重新预热
            if (lastClient !== client) {
                lastClient = client
                warmed.clear()
            }
        }
        val urls2 = ArrayList<String>()
        val hosts = LinkedHashSet<String>()
        for (url in urls) {
            val httpUrl = parse(url) ?: continue
            val host = httpUrl.host()
            if (host.isEmpty() || isLocal(host)) continue
            if (hosts.contains(host)) continue
            hosts.add(host)
            urls2.add(httpUrl.newBuilder().encodedPath("/").query(null).build().toString())
            if (hosts.size >= MAX_HOSTS) break
        }
        for (url in urls2) {
            val host = parse(url)?.host() ?: continue
            if (!warmed.add(host)) continue
            pool.execute { request(client, url) }
        }
    }

    /** 首页站点 api 与自定义 JAR 地址一起预热 */
    @JvmStatic
    fun warmSource(api: String?, jar: String?) {
        warm(api, jar, ApiConfig.get().spider)
    }

    private fun parse(url: String?): HttpUrl? {
        if (url.isNullOrEmpty()) return null
        val value = if (url.startsWith("http://") || url.startsWith("https://")) url else "http://" + url
        return try {
            HttpUrl.get(value)
        } catch (_: Throwable) {
            null
        }
    }

    private fun isLocal(host: String): Boolean {
        return host == "localhost" || host == "127.0.0.1" || host == "0.0.0.0" || host == "::1"
    }

    private fun request(client: OkHttpClient, url: String) {
        try {
            val call = client.newCall(Request.Builder().url(url).head().build())
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    response.close()
                }
            })
        } catch (_: Throwable) {
        }
    }
}
