package com.github.tvbox.osc.util

import java.lang.reflect.Array
import java.util.Collection
import java.util.List
import java.util.Map

object StringUtils {
    private const val U2028 = "\u2028"
    private const val U2029 = "\u2029"

    @JvmStatic fun isEmpty(str: CharSequence?): Boolean = str == null || str.length == 0
    @JvmStatic fun isNotEmpty(str: CharSequence?): Boolean = !isEmpty(str)
    @JvmStatic fun isNull(obj: Any?): Boolean = obj == null
    @JvmStatic fun isNotNull(obj: Any?): Boolean = !isNull(obj)

    @JvmStatic
    fun isEmpty(obj: Any?): Boolean {
        if (obj == null) return true
        return when (obj) {
            is CharSequence -> obj.length == 0
            is Collection<*> -> obj.isEmpty()
            is Map<*, *> -> obj.isEmpty()
            else -> obj.javaClass.isArray && Array.getLength(obj) == 0
        }
    }

    @JvmStatic fun isNotEmpty(obj: Any?): Boolean = !isEmpty(obj)

    @JvmStatic
    fun escapeJavaScriptString(line: String): String {
        val sb = StringBuilder()
        for (c in line) {
            when (c) {
                '"', '\'', '\\' -> { sb.append('\\'); sb.append(c) }
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(c)
            }
        }
        return sb.toString().replace(U2028, "\\u2028").replace(U2029, "\\u2029")
    }

    @JvmStatic
    fun getBaseUrl(url: String?): String? {
        if (isEmpty(url)) return url
        val baseUrls = url!!.replace("http://", "").replace("https://", "")
        val baseUrl2 = baseUrls.split("/")[0]
        return if (url.startsWith("https")) "https://$baseUrl2" else "http://$baseUrl2"
    }

    @JvmStatic
    @JvmOverloads
    fun arrayToString(list: Array<String>?, fromIndex: Int = 0, endIndex: Int = (list?.size ?: 0), cha: String): String {
        if (list == null || list.size <= fromIndex) return ""
        if (list.size <= 1) return list[0]
        val builder = StringBuilder(list[fromIndex])
        for (i in 1 + fromIndex until list.size.coerceAtMost(endIndex)) builder.append(cha).append(list[i])
        return builder.toString()
    }

    @JvmStatic
    fun listToString(list: List<String>?, cha: String): String {
        if (list == null || list.isEmpty()) return ""
        if (list.size <= 1) return list[0]
        val builder = StringBuilder(list[0])
        for (i in 1 until list.size) builder.append(cha).append(list[i])
        return builder.toString()
    }

    @JvmStatic
    @JvmOverloads
    fun listToString(list: List<String>?, fromIndex: Int = 0, cha: String): String {
        if (list == null || list.size <= fromIndex) return ""
        if (list.size <= 1) return list[0]
        val builder = StringBuilder(list[fromIndex])
        for (i in fromIndex + 1 until list.size) builder.append(cha).append(list[i])
        return builder.toString()
    }

    @JvmStatic
    fun listToString(list: List<String>?): String = listToString(list, "&&")

    @JvmStatic fun isBlank(text: String?): Boolean = trim(text).length == 0

    @JvmStatic
    fun trimBlanks(str: String?): String? {
        if (str == null || str.length == 0) return str
        var st = 0
        var len = str.length
        while (st < len && "\n\r\f\t".indexOf(str[st]) >= 0) st++
        while (st < len && "\n\r\f\t".indexOf(str[len - 1]) >= 0) len--
        return if (st > 0 || len < str.length) str.substring(st, len) else str
    }

    @JvmStatic
    fun trim(string: String?): String {
        if (string == null || string.length == 0 || " " == string) return ""
        var start = 0
        var end = string.length - 1
        while (start < end && (string[start] <= ' ' || string[start] == '　')) start++
        while (start < end && (string[end] <= ' ' || string[end] == '　')) end--
        if (end < string.length) end++
        return if (start > 0 || end < string.length) string.substring(start, end) else string
    }

    @JvmStatic
    fun isJsonType(text: String?): Boolean {
        if (!isNotEmpty(text)) return false
        val t = trim(text)
        return (t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]"))
    }

    @JvmStatic
    fun isJsonObject(text: String?): Boolean {
        if (!isNotEmpty(text)) return false
        val t = trim(text)
        return t.startsWith("{") && t.endsWith("}")
    }

    @JvmStatic
    fun isJsonArray(text: String?): Boolean {
        if (!isNotEmpty(text)) return false
        val t = trim(text)
        return t.startsWith("[") && t.endsWith("]")
    }
}
