package com.github.catvod.net

import androidx.collection.ArrayMap
import com.github.catvod.utils.Auth
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * JAR 常用的网络入口兼容层。
 *
 * 方法签名尽量对齐 AVBox / FongMi 的 `com.github.catvod.net.OkHttp`，
 * 避免 JAR 在运行期因 `NoSuchMethodError` 直接失败。
 */
object OkHttp {

    private val TIMEOUT: Long = TimeUnit.SECONDS.toMillis(30)

    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) BlinkBox/Spider"

    private val okDns = OkDns()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        // JAR/壳内置的下载逻辑会直接复用 Spider.client()。
        // 这里必须挂上和主程序一致的 DoH，否则部分被污染/屏蔽的域名在 JAR 里解析不到。
        .dns(okDns)
        .build()

    private val noRedirectClient: OkHttpClient by lazy {
        client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    @JvmStatic
    fun get(): OkHttp = this

    @JvmStatic
    fun client(): OkHttpClient = client

    @JvmStatic
    fun player(): OkHttpClient = client

    /**
     * 带认证上下文的播放客户端。JAR 里常见的 `OkHttp.player(auth)` 入口。
     */
    @JvmStatic
    fun player(auth: Auth.Context?): Call.Factory =
        if (auth == null) {
            client
        } else {
            object : Call.Factory {
                override fun newCall(request: Request): Call =
                    client.newCall(applyAuth(request, auth))
            }
        }

    @JvmStatic
    fun applyAuth(request: Request, auth: Auth.Context?): Request {
        if (auth == null) return request
        val authorization = request.header("Authorization")
        val headers = if (authorization == null) {
            emptyMap()
        } else {
            mapOf("Authorization" to authorization)
        }
        val url = auth.getUrl(request.url.toString(), headers)
        val builder = request.newBuilder()
            .url(url)
            .tag(Auth.Context::class.java, auth)
        auth.getHeaders(url, headers).forEach { (key, value) -> builder.header(key, value) }
        return builder.build()
    }

    @JvmStatic
    fun client(timeout: Long): OkHttpClient = client.newBuilder()
        .connectTimeout(timeout, TimeUnit.MILLISECONDS)
        .readTimeout(timeout, TimeUnit.MILLISECONDS)
        .writeTimeout(timeout, TimeUnit.MILLISECONDS)
        .build()

    @JvmStatic
    fun client(redirect: Boolean, timeout: Long): OkHttpClient =
        if (redirect) client(timeout) else noRedirect(timeout)

    @JvmStatic
    fun noRedirect(): OkHttpClient = noRedirect(TIMEOUT)

    @JvmStatic
    fun noRedirect(timeout: Long): OkHttpClient = noRedirectClient.newBuilder()
        .connectTimeout(timeout, TimeUnit.MILLISECONDS)
        .readTimeout(timeout, TimeUnit.MILLISECONDS)
        .writeTimeout(timeout, TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    @JvmStatic
    fun dns(): OkDns = okDns

    @JvmStatic
    fun newCall(request: Request): Call = client.newCall(request)

    @JvmStatic
    fun newCall(url: String): Call =
        client.newCall(Request.Builder().url(url).build())

    @JvmStatic
    fun newCall(url: String, tag: String?): Call =
        client.newCall(Request.Builder().url(url).tag(tag).build())

    @JvmStatic
    fun newCall(client: OkHttpClient, url: String): Call =
        client.newCall(Request.Builder().url(url).build())

    @JvmStatic
    fun newCall(client: OkHttpClient, url: String, tag: String?): Call =
        client.newCall(Request.Builder().url(url).tag(tag).build())

    @JvmStatic
    fun newCall(url: String, headers: Map<String, String>?): Call {
        val builder = Request.Builder().url(url)
        headers?.forEach { (key, value) -> builder.header(key, value) }
        return client.newCall(builder.build())
    }

    @JvmStatic
    fun newCall(url: String, headers: Map<String, String>?, auth: Auth.Context?): Call {
        val builder = Request.Builder().url(url)
        headers?.forEach { (key, value) -> builder.header(key, value) }
        return client.newCall(applyAuth(builder.build(), auth))
    }

    @JvmStatic
    fun newCall(url: String, headers: Map<String, String>?, params: ArrayMap<String, String>?): Call {
        val builder = Request.Builder().url(buildUrl(url, params))
        headers?.forEach { (key, value) -> builder.header(key, value) }
        return client.newCall(builder.build())
    }

    @JvmStatic
    fun newCall(url: String, headers: Map<String, String>?, body: RequestBody): Call {
        val builder = Request.Builder().url(url).post(body)
        headers?.forEach { (key, value) -> builder.header(key, value) }
        return client.newCall(builder.build())
    }

    @JvmStatic
    fun newCall(url: String, body: RequestBody, tag: String?): Call =
        client.newCall(Request.Builder().url(url).post(body).tag(tag).build())

    @JvmStatic
    fun newCall(client: OkHttpClient, url: String, body: RequestBody): Call =
        client.newCall(Request.Builder().url(url).post(body).build())

    @JvmStatic
    fun string(url: String): String = string(url, null, null)

    @JvmStatic
    fun string(url: String, timeout: Long): String = runCatching {
        client(timeout).newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.isSuccessful) response.body?.string().orEmpty() else ""
        }
    }.getOrDefault("")

    @JvmStatic
    fun string(url: String, headers: Map<String, String>?): String =
        string(url, headers, null)

    @JvmStatic
    fun string(
        url: String,
        headers: Map<String, String>?,
        params: Map<String, String>?,
    ): String = runCatching {
        val target = if (params.isNullOrEmpty()) {
            url
        } else {
            val joiner = if (url.contains("?")) "&" else "?"
            url + joiner + params.entries.joinToString("&") { (key, value) ->
                "${java.net.URLEncoder.encode(key, "UTF-8")}=${java.net.URLEncoder.encode(value, "UTF-8")}"
            }
        }
        val builder = Request.Builder().url(target).header("User-Agent", USER_AGENT)
        headers?.forEach { (key, value) -> builder.header(key, value) }
        client.newCall(builder.build()).execute().use { response ->
            if (response.isSuccessful) response.body?.string().orEmpty() else ""
        }
    }.getOrDefault("")

    @JvmStatic
    fun get(url: String): String = string(url)

    @JvmStatic
    fun post(url: String, body: String?): String = post(url, body, null)

    @JvmStatic
    fun post(url: String, body: String?, headers: Map<String, String>?): String = runCatching {
        val builder = Request.Builder()
            .url(url)
            .post((body ?: "").toRequestBody())
            .header("User-Agent", USER_AGENT)
        headers?.forEach { (key, value) -> builder.header(key, value) }
        client.newCall(builder.build()).execute().use { response ->
            if (response.isSuccessful) response.body?.string().orEmpty() else ""
        }
    }.getOrDefault("")

    @JvmStatic
    fun cancel(tag: String?) = cancel(client, tag)

    @JvmStatic
    fun cancel(client: OkHttpClient?, tag: String?) {
        if (client == null || tag == null) return
        for (call in client.dispatcher.queuedCalls()) {
            if (call.request().tag() == tag) call.cancel()
        }
        for (call in client.dispatcher.runningCalls()) {
            if (call.request().tag() == tag) call.cancel()
        }
    }

    @JvmStatic
    fun cancelAll() = cancelAll(client)

    @JvmStatic
    fun cancelAll(client: OkHttpClient?) {
        client?.dispatcher?.cancelAll()
    }

    @JvmStatic
    fun toBody(params: Map<String, String>?): FormBody {
        val body = FormBody.Builder()
        params?.forEach { (key, value) -> body.add(key, value) }
        return body.build()
    }

    /** FongMi/AVBox 的 ArrayMap 重载，JAR 里非常常见。 */
    @JvmStatic
    fun toBody(params: ArrayMap<String, String>?): FormBody {
        val body = FormBody.Builder()
        params?.forEach { (key, value) -> body.add(key, value) }
        return body.build()
    }

    private fun buildUrl(url: String, params: Map<String, String>?): String {
        if (params.isNullOrEmpty()) return url
        val joiner = if (url.contains('?')) "&" else "?"
        val query = params.entries.joinToString("&") { (key, value) ->
            "${java.net.URLEncoder.encode(key, "UTF-8")}=${java.net.URLEncoder.encode(value, "UTF-8")}"
        }
        return url + joiner + query
    }
}
