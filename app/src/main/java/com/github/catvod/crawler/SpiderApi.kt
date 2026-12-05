package com.github.catvod.crawler

import android.content.pm.ActivityInfo
import com.blinkbox.tv.spider.js.AppContextHolder
import com.github.catvod.Proxy
import com.github.catvod.net.OkHttp
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import okhttp3.Request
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
        if (array == null || array.size() == 0) return "[]"
        val tasks = array.mapNotNull { element ->
            (element as? JsonObject)?.let { obj ->
                val url = obj.get("url")?.asString.orEmpty()
                val headers = obj.get("headers")
                    ?.takeIf { it.isJsonObject }
                    ?.asJsonObject
                if (url.isBlank()) null else url to headers
            }
        }
        if (tasks.isEmpty()) return "[]"
        val result = JsonArray()
        val latch = CountDownLatch(tasks.size)
        val pool = Executors.newFixedThreadPool(minOf(tasks.size, 4))
        tasks.forEach { (url, headers) ->
            pool.execute {
                try {
                    val builder = Request.Builder().url(url).get()
                    headers?.entrySet()?.forEach { entry ->
                        runCatching { builder.header(entry.key, entry.value.asString) }
                    }
                    OkHttp.client().newCall(builder.build()).execute().use { response ->
                        val body = response.body?.string().orEmpty()
                        synchronized(result) { result.add(body) }
                    }
                } catch (ignored: Throwable) {
                    synchronized(result) { result.add("") }
                } finally {
                    latch.countDown()
                }
            }
        }
        runCatching { latch.await(10, TimeUnit.SECONDS) }
        pool.shutdownNow()
        return result.toString()
    }

    /** 旧签名保留，避免老 JAR 出现 NoSuchMethodError。 */
    open fun webParse(json: String?): String = ""

    /** AVBox 签名；未接入 SuperParse 时返回空串，让 JAR 走自己的兜底。 */
    open fun webParse(url: String?, flag: String?): String = ""
}
