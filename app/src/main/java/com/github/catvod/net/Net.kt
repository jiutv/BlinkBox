package com.github.catvod.net

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * FongMi catvod `com.github.catvod.net.Net` 的兼容实现。
 *
 * 只覆盖 JAR 最常用的请求/Cookie 方法；批量、缓存、WebSocket 等高级能力
 * 仍可由 JAR 直接使用 OkHttp。所有异常均降级为空串，避免把宿主拖崩。
 */
class Net : AutoCloseable {

    private val cookies = ConcurrentHashMap<String, String>()

    @Volatile
    private var closed = false

    fun session(): Net = this

    fun get(url: String): String = get(url, null)

    fun get(url: String, headers: Map<String, String>?): String =
        request("GET", url, null, headers)

    fun get(url: String, timeout: Int): String =
        OkHttp.string(url, timeout.toLong())

    fun post(url: String, json: String?): String = post(url, json, null)

    fun post(url: String, json: String?, headers: Map<String, String>?): String =
        request("POST", url, (json ?: "").toRequestBody(null), headers)

    fun json(url: String, options: String?): String = req(url, options)

    fun jsonText(url: String, options: String?): String = req(url, options)

    fun req(url: String, json: String?): String {
        val options = runCatching { JsonParser.parseString(json.orEmpty()).asJsonObject }.getOrNull()
            ?: return request("GET", url, null, null)
        val method = options.get("method")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            .ifBlank { "GET" }
        val headers = options.get("headers")?.takeIf { it.isJsonObject }?.asJsonObject
            ?.entrySet()?.mapNotNull { (key, value) ->
                runCatching { key to value.asString }.getOrNull()
            }?.toMap()
        if (method.equals("GET", ignoreCase = true)) {
            val params = options.get("params")?.takeIf { it.isJsonObject }?.asJsonObject
            return request("GET", appendParams(url, params), null, headers)
        }
        return request("POST", url, buildBody(options), headers)
    }

    fun getCookie(url: String): String =
        cookies[host(url)].orEmpty()

    fun setCookie(url: String, value: String): Boolean {
        val host = host(url)
        if (host.isBlank()) return false
        if (value.isBlank()) cookies.remove(host) else cookies[host] = value
        return true
    }

    fun sleep(milliseconds: Long) {
        if (milliseconds > 0) Thread.sleep(milliseconds)
    }

    override fun close() {
        closed = true
        cookies.clear()
    }

    private fun request(
        method: String,
        url: String,
        body: RequestBody?,
        headers: Map<String, String>?,
    ): String {
        if (closed) return ""
        val builder = Request.Builder().url(url)
        headers?.forEach { (key, value) -> runCatching { builder.header(key, value) } }
        val hasCookie = headers?.keys?.any { it.equals("Cookie", ignoreCase = true) } == true
        if (!hasCookie) {
            cookies[host(url)]?.let { runCatching { builder.header("Cookie", it) } }
        }
        if (method.equals("POST", ignoreCase = true)) {
            builder.post(body ?: ByteArray(0).toRequestBody(null))
        } else {
            builder.get()
        }
        return runCatching {
            OkHttp.client().newCall(builder.build()).execute().use { response ->
                if (response.isSuccessful) response.body?.string().orEmpty() else ""
            }
        }.getOrDefault("")
    }

    private fun buildBody(options: JsonObject): RequestBody {
        val data = options.get("data")
            ?: options.get("body")
            ?: options.get("params")
            ?: return ByteArray(0).toRequestBody(null)
        if (data.isJsonNull) return ByteArray(0).toRequestBody(null)
        val postType = options.get("postType")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (postType.equals("form", ignoreCase = true) && data.isJsonObject) {
            val form = FormBody.Builder()
            data.asJsonObject.entrySet().forEach { (key, value) ->
                form.add(key, text(value))
            }
            return form.build()
        }
        return text(data).toRequestBody(null)
    }

    private fun appendParams(url: String, params: JsonObject?): String {
        if (params == null || params.size() == 0) return url
        val joiner = if (url.contains('?')) "&" else "?"
        val query = params.entrySet().joinToString("&") { (key, value) ->
            "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(text(value), "UTF-8")}"
        }
        return url + joiner + query
    }

    private fun text(element: JsonElement): String =
        if (element.isJsonPrimitive) element.asJsonPrimitive.asString else element.toString()

    private fun host(url: String): String =
        runCatching { url.toHttpUrlOrNull()?.host }.getOrNull().orEmpty()
}
