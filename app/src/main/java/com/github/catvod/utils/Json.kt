package com.github.catvod.utils

import android.text.TextUtils
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/**
 * JAR 常用的 JSON 兼容入口，底层使用 Gson。
 * 方法签名对齐 FongMi catvod 的 `com.github.catvod.utils.Json`。
 */
object Json {

    private val gson = Gson()

    private val output = Gson()

    @JvmStatic
    fun strict(value: String?): JsonElement {
        if (value.isNullOrBlank()) throw IllegalArgumentException("Value must be JSON")
        return parse(value)
    }

    @JvmStatic
    fun link(name: String, target: JsonObject?): String {
        if (target == null) throw IllegalArgumentException("Link requires a target object")
        return "[a=cr:" + output.toJson(target) + "/]" + name + "[/a]"
    }

    @JvmStatic
    fun parse(json: String?): JsonElement =
        runCatching { JsonParser.parseString(json.orEmpty()) }.getOrDefault(JsonNull.INSTANCE)

    @JvmStatic
    fun toJson(value: Any?): String = gson.toJson(value)

    @JvmStatic
    fun isObj(text: String?): Boolean {
        if (TextUtils.isEmpty(text)) return false
        return runCatching { parse(text).isJsonObject }.getOrDefault(false)
    }

    @JvmStatic
    fun isArray(text: String?): Boolean {
        if (TextUtils.isEmpty(text)) return false
        return runCatching { parse(text).isJsonArray }.getOrDefault(false)
    }

    @JvmStatic
    fun isEmpty(obj: JsonObject?, key: String?): Boolean {
        if (obj == null || key == null || !obj.has(key)) return true
        val element = obj.get(key)
        if (element.isJsonNull) return true
        if (element.isJsonArray) return element.asJsonArray.size() == 0
        if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
            return element.asString.trim().isEmpty()
        }
        return true
    }

    @JvmStatic
    fun getString(obj: JsonObject?, key: String?): String =
        safeString(obj, key)

    @JvmStatic
    fun getInt(obj: JsonObject?, key: String?): Int =
        safeString(obj, key).toIntOrNull() ?: 0

    @JvmStatic
    fun getBoolean(obj: JsonObject?, key: String?): Boolean =
        safeString(obj, key).toBooleanStrictOrNull() ?: false

    @JvmStatic
    fun safeString(obj: JsonObject?, key: String?): String {
        if (obj == null || key == null) return ""
        return runCatching { obj.getAsJsonPrimitive(key).asString.trim() }.getOrDefault("")
    }

    @JvmStatic
    fun safeListString(obj: JsonObject?, key: String?): List<String> {
        val result = mutableListOf<String>()
        if (obj == null || key == null || !obj.has(key)) return result
        val element = obj.get(key)
        if (element.isJsonObject) {
            result.add(safeString(obj, key))
            return result
        }
        val array = runCatching { element.asJsonArray }.getOrNull() ?: return result
        array.forEach { item -> runCatching { result.add(item.asString) } }
        return result
    }

    @JvmStatic
    fun safeListElement(obj: JsonObject?, key: String?): List<JsonElement> {
        val result = mutableListOf<JsonElement>()
        if (obj == null || key == null || !obj.has(key)) return result
        val element = obj.get(key)
        if (element.isJsonObject) {
            result.add(element)
            return result
        }
        val array: JsonArray = runCatching { element.asJsonArray }.getOrNull() ?: return result
        array.forEach { item -> runCatching { result.add(item.asJsonObject) } }
        return result
    }

    @JvmStatic
    fun safeObject(element: JsonElement?): JsonObject {
        if (element == null) return JsonObject()
        return runCatching {
            if (element.isJsonPrimitive) parse(element.asString).asJsonObject
            else element.asJsonObject
        }.getOrDefault(JsonObject())
    }

    @JvmStatic
    fun toMap(json: String?): Map<String, String>? =
        if (TextUtils.isEmpty(json)) null else toMap(parse(json))

    @JvmStatic
    fun toMap(element: JsonElement?): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val objectValue = safeObject(element)
        objectValue.entrySet().forEach { (key, _) -> map[key] = safeString(objectValue, key) }
        return map
    }

    @JvmStatic
    fun jsonPrimitive(value: String): JsonPrimitive = JsonPrimitive(value)
}
