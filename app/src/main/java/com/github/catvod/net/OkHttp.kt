package com.github.catvod.net

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * JAR 常用的网络入口兼容层。
 * 只提供 GET/POST 字符串与 Call 创建，复杂请求仍可直接使用 OkHttp。
 */
object OkHttp {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        // JAR/壳内置的下载逻辑会直接复用 Spider.client()。
        // 这里必须挂上和主程序一致的 DoH，否则部分被污染/屏蔽的域名在 JAR 里解析不到。
        .dns(com.blinkbox.tv.data.DohResolver)
        .build()

    @JvmStatic
    fun client(): OkHttpClient = client

    @JvmStatic
    fun dns(): okhttp3.Dns = com.blinkbox.tv.data.DohResolver

    @JvmStatic
    fun newCall(request: Request): Call = client.newCall(request)

    @JvmStatic
    fun string(url: String): String = string(url, emptyMap(), null)

    @JvmStatic
    fun string(url: String, headers: Map<String, String>?): String =
        string(url, headers, null)

    @JvmStatic
    fun string(
        url: String,
        headers: Map<String, String>?,
        params: Map<String, String>?,
    ): String {
        val target = if (params.isNullOrEmpty()) {
            url
        } else {
            val joiner = if (url.contains("?")) "&" else "?"
            url + joiner + params.entries.joinToString("&") { (key, value) ->
                "${java.net.URLEncoder.encode(key, "UTF-8")}=${java.net.URLEncoder.encode(value, "UTF-8")}"
            }
        }
        val builder = Request.Builder()
            .url(target)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) BlinkBox/Spider")
        headers?.forEach { (key, value) -> builder.header(key, value) }
        client.newCall(builder.build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            return response.body?.string().orEmpty()
        }
    }

    @JvmStatic
    fun get(url: String): String = string(url)

    @JvmStatic
    fun post(url: String, body: String?, headers: Map<String, String>?): String {
        val builder = Request.Builder()
            .url(url)
            .post((body ?: "").toRequestBody())
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) BlinkBox/Spider")
        headers?.forEach { (key, value) -> builder.header(key, value) }
        client.newCall(builder.build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            return response.body?.string().orEmpty()
        }
    }
}
