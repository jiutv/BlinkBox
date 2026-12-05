package com.github.catvod.crawler

import android.content.pm.ActivityInfo
import android.util.Base64
import com.blinkbox.tv.spider.js.AppContextHolder
import com.github.catvod.Proxy
import com.github.catvod.net.OkHttp
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * CatVod SpiderApi 兼容实现，方法签名与 AVBox 对齐。
 *
 * JAR 若覆写 initApi(SpiderApi) 会拿到这个对象。除了保留旧的无参 getAddress
 * 之外，同时提供 AVBox 使用的 getAddress(local)、getPort():String、multiReq(JsonArray)、
 * webParse(url, flag)，避免 JAR 在 init 阶段因为 NoSuchMethodError 被误判为损坏。
 */
open class SpiderApi {

    /** 旧签名，等价于 getAddress(true)。 */
    open fun getAddress(): String = getAddress(true)

    /** AVBox 签名：返回本地代理的基础地址（不带 /proxy 路径）。 */
    open fun getAddress(local: Boolean): String =
        Proxy.getUrl(local).removeSuffix("/proxy")

    /** AVBox 的 getPort() 返回字符串，这里保持一致。 */
    open fun getPort(): String = Proxy.getPort().toString()

    open fun log(message: String?) = SpiderDebug.log(message)

    open fun getScreenOrientation(): Int = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

    /** 并发请求，返回响应体组成的 JSON 数组；与 AVBox 行为一致。 */
    open fun multiReq(array: JsonArray?): String {
        if (array == null || array.size() == 0) return ""
        val tasks = array.mapNotNull { element ->
            (element as? JsonObject)?.let { obj ->
                val url = obj.get("url")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (url.isBlank()) null else obj
            }
        }
        if (tasks.isEmpty()) return ""
        val result = JsonArray()
        val latch = CountDownLatch(tasks.size)
        val pool = Executors.newFixedThreadPool(minOf(tasks.size, 6))
        tasks.forEach { obj ->
            pool.execute {
                try {
                    val url = obj.get("url")?.asString.orEmpty()
                    val method = obj.get("method")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    val builder = Request.Builder().url(url)
                    obj.get("headers")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { entry ->
                        runCatching { builder.header(entry.key, entry.value.asString) }
                    }
                    if (method.equals("POST", ignoreCase = true)) builder.post(body(obj))
                    OkHttp.client().newCall(builder.build()).execute().use { response ->
                        val text = response.body?.string().orEmpty()
                        synchronized(result) { result.add(toResult(text)) }
                    }
                } catch (ignored: Throwable) {
                    synchronized(result) { result.add(JsonPrimitive("")) }
                } finally {
                    latch.countDown()
                }
            }
        }
        runCatching { latch.await(10, TimeUnit.SECONDS) }
        pool.shutdownNow()
        return result.toString()
    }

    private fun toResult(text: String): JsonElement {
        val trim = text.trim()
        if (trim.startsWith("{") || trim.startsWith("[")) {
            return runCatching { JsonParser.parseString(trim) }.getOrElse { JsonPrimitive(text) }
        }
        return JsonPrimitive(text)
    }

    private fun body(obj: JsonObject): RequestBody {
        val data = obj.get("data")
        if (data == null || data.isJsonNull) return "".toRequestBody(null)
        val postType = obj.get("postType")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (postType.equals("form", ignoreCase = true) && data.isJsonObject) {
            val builder = FormBody.Builder()
            data.asJsonObject.entrySet().forEach { (key, value) ->
                builder.add(key, if (value.isJsonPrimitive) value.asJsonPrimitive.asString else value.toString())
            }
            return builder.build()
        }
        val text = if (data.isJsonPrimitive) data.asJsonPrimitive.asString else data.toString()
        return text.toRequestBody(null)
    }

    /** 旧签名保留；JSON 里带 url/flag 时等价于 webParse(url, flag)。 */
    open fun webParse(json: String?): String {
        val obj = runCatching { JsonParser.parseString(json.orEmpty()).asJsonObject }.getOrNull()
            ?: return ""
        val url = obj.get("url")?.takeIf { it.isJsonPrimitive }?.asString ?: return ""
        val flag = obj.get("flag")?.takeIf { it.isJsonPrimitive }?.asString
        return webParse(url, flag)
    }

    /**
     * AVBox/FongMi 签名：返回 SuperParse 代理地址，由主进程 WebView 聚合嗅探。
     * `url` 是待解析的视频页，`flag` 用于筛选解析接口。
     */
    open fun webParse(url: String?, flag: String?): String {
        if (url.isNullOrBlank()) return ""
        val encoded = Base64.encodeToString(
            url.toByteArray(Charsets.UTF_8),
            Base64.DEFAULT or Base64.URL_SAFE or Base64.NO_WRAP,
        )
        return "proxy://go=SuperParse&flag=" + flag.orEmpty() + "&url=" + encoded
    }
}
