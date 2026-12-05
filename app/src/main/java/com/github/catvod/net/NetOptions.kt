package com.github.catvod.net

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * 与 FongMi `com.github.catvod.net.NetOptions` 对齐的请求参数对象。
 * 字段名与 JSON 键一一对应，供 JAR 直接 `NetOptions.from(json)` 使用。
 */
class NetOptions {

    private var buffer: JsonElement? = null
    private var redirect: Int? = null
    private var timeout: Int? = null
    private var callTimeout: Int? = null
    private var postType: String? = null
    private var method: String? = null
    private var body: JsonElement? = null
    private var data: JsonElement? = null
    private var headers: JsonElement? = null
    private var params: JsonElement? = null
    private var cookie: Boolean? = null
    private var ping: Int? = null
    private var idle: Int? = null
    private var reconnect: Boolean? = null
    private var maxBytes: Long? = null
    private var size: Long? = null
    private var threads: Int? = null

    fun getMaxBytes(): Long = maxBytes ?: Long.MAX_VALUE

    fun getSize(): Long = size ?: -1

    fun getThreads(): Int = threads ?: 0

    fun getBuffer(): Int {
        val value = buffer ?: return 0
        if (value.isJsonNull) return 0
        val number = runCatching { value.asInt }.getOrNull() ?: return 0
        return number.coerceIn(0, 3)
    }

    fun getRedirect(): Int = redirect ?: 1

    fun getTimeout(): Int = timeout ?: 10000

    fun getCallTimeout(): Int = callTimeout ?: 0

    fun getPing(): Int = ping ?: 0

    fun getIdle(): Int = idle ?: 0

    fun isReconnect(): Boolean = reconnect == true

    fun getPostType(): String = postType?.takeIf { it.isNotEmpty() } ?: "json"

    fun getMethod(): String = method?.takeIf { it.isNotEmpty() } ?: "get"

    fun getBody(): String? {
        val raw = getRawBody() ?: return null
        return if (raw.isJsonPrimitive) raw.asString else null
    }

    fun getData(): JsonElement? = data

    /** POST 实际发送的内容：优先 data，其次 body。 */
    fun message(): String? {
        val raw = data ?: body ?: return null
        return if (raw.isJsonPrimitive) raw.asString else raw.toString()
    }

    fun getParams(): JsonElement? = params

    fun isRedirect(): Boolean = getRedirect() == 1

    fun isCookie(): Boolean = cookie == true

    fun getHeader(): Map<String, String> = toMap(headers)

    fun getCharset(): String {
        for ((key, value) in getHeader()) {
            if (!key.equals("Content-Type", ignoreCase = true)) continue
            for (part in value.split(';')) {
                val text = part.trim()
                if (text.startsWith("charset=")) return text.substring(8).replace("\"", "")
            }
        }
        return "UTF-8"
    }

    private fun getRawBody(): JsonElement? = body?.takeIf { !it.isJsonNull }

    companion object {

        private val GSON = Gson()

        @JvmStatic
        fun from(json: String?): NetOptions {
            if (json.isNullOrEmpty()) return NetOptions()
            return runCatching { GSON.fromJson(json, NetOptions::class.java) }
                .getOrNull() ?: NetOptions()
        }

        internal fun text(
            method: String,
            body: String?,
            headers: Map<String, String>?,
            timeout: Int,
        ): NetOptions {
            val options = NetOptions()
            val values: JsonObject = if (headers == null) {
                JsonObject()
            } else {
                GSON.toJsonTree(headers).asJsonObject
            }
            if (method.equals("POST", ignoreCase = true) &&
                values.keySet().none { it.equals("Content-Type", ignoreCase = true) }
            ) {
                values.addProperty("Content-Type", "application/json; charset=utf-8")
            }
            options.method = method
            options.body = body?.let { JsonParser.parseString(GSON.toJson(it)) }
            options.headers = values
            options.timeout = timeout
            return options
        }

        private fun toMap(element: JsonElement?): Map<String, String> {
            val values = LinkedHashMap<String, String>()
            var target = element ?: return values
            if (target.isJsonPrimitive) {
                target = runCatching { JsonParser.parseString(target.asString) }.getOrNull()
                    ?: return values
            }
            if (!target.isJsonObject) return values
            for ((key, value) in target.asJsonObject.entrySet()) {
                values[key] = runCatching { value.asString.trim() }.getOrDefault("")
            }
            return values
        }
    }
}
