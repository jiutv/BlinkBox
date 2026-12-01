package com.github.catvod.utils

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * JAR 常用的 JSON 兼容入口，底层使用 Gson。
 */
object Json {

    private val gson = Gson()

    @JvmStatic
    fun parse(text: String?): JsonObject? =
        runCatching { JsonParser.parseString(text ?: "").asJsonObject }.getOrNull()

    @JvmStatic
    fun toJson(value: Any?): String = gson.toJson(value)

    @JvmStatic
    fun getString(obj: JsonObject?, key: String?): String = safe(obj, key).orEmpty()

    @JvmStatic
    fun getInt(obj: JsonObject?, key: String?): Int =
        safe(obj, key)?.toIntOrNull() ?: 0

    @JvmStatic
    fun getBoolean(obj: JsonObject?, key: String?): Boolean =
        safe(obj, key)?.toBooleanStrictOrNull() ?: false

    private fun safe(obj: JsonObject?, key: String?): String? {
        if (obj == null || key == null) return null
        val element: JsonElement = obj.get(key) ?: return null
        if (element.isJsonNull) return null
        return runCatching { element.asString }.getOrNull()
            ?: runCatching { element.toString() }.getOrNull()
    }
}
