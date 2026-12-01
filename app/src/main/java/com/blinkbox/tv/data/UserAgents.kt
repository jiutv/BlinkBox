package com.blinkbox.tv.data

/**
 * TVBox 配置里常用 `MOBILE_UA` / `PC_UA` 这类占位符，
 * 真正发请求前必须替换成可用的 UA，否则站点会直接拒绝。
 */
object UserAgents {

    const val MOBILE =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"

    const val PC =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    fun resolve(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return when (trimmed.uppercase()) {
            "MOBILE_UA", "MOBILE", "ANDROID_UA" -> MOBILE
            "PC_UA", "PC", "WINDOWS_UA", "COMPUTER_UA" -> PC
            else -> trimmed
        }
    }

    fun resolveHeaders(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return headers
        var changed = false
        val out = LinkedHashMap<String, String>(headers.size)
        for ((name, value) in headers) {
            if (name.equals("user-agent", ignoreCase = true)) {
                val resolved = resolve(value)
                if (resolved != null && resolved != value) changed = true
                out[name] = resolved ?: value
            } else {
                out[name] = value
            }
        }
        return if (changed) out else headers
    }
}
