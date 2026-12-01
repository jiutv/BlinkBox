package com.blinkbox.tv.data

import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/**
 * WebView 广告拦截（融合 FongMi 的 host 匹配 + AVBox 的 URL 子串匹配）。
 *
 * 规则来源为配置 `ads`。支持三种写法：
 * - `doubleclick.net`      → host/URL 包含即命中
 * - `*.ad.com`             → 通配符
 * - `(^|\\.)ads?\\.`       → 正则
 *
 * 只拦截资源请求，不碰 about:/data:/blob:。
 */
object AdBlocker {

    private val rules = ConcurrentHashMap<String, Pattern>()

    private val broken = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var current: List<String> = emptyList()

    @Synchronized
    fun update(raw: List<String>) {
        current = raw.map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#EXT") && it.toDoubleOrNull() == null }
            .distinct()
        rules.clear()
        broken.clear()
        current.forEach { patternOf(it) }
    }

    fun isAd(url: String): Boolean {
        if (url.isEmpty()) return false
        val lower = url.lowercase()
        if (lower.startsWith("about:") || lower.startsWith("data:") || lower.startsWith("blob:")) {
            return false
        }
        if (current.isEmpty()) return false
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase()
        for (rule in current) {
            val text = rule.lowercase()
            if (host != null && host.contains(text)) return true
            if (lower.contains(text)) return true
            val regex = rules[rule] ?: continue
            if (regex.matcher(lower).find()) return true
        }
        return false
    }

    private fun patternOf(rule: String): Pattern? {
        if (broken.contains(rule)) return null
        rules[rule]?.let { return it }
        val compiled = if (rule.contains('*') || rule.contains('?')) {
            runCatching {
                Pattern.compile(wildcardToRegex(rule), Pattern.CASE_INSENSITIVE)
            }.getOrNull()
        } else {
            runCatching { Pattern.compile(rule, Pattern.CASE_INSENSITIVE) }.getOrNull()
        }
        if (compiled == null) {
            broken.add(rule)
            return null
        }
        rules[rule] = compiled
        return compiled
    }

    private fun wildcardToRegex(rule: String): String {
        val sb = StringBuilder()
        for (ch in rule) {
            when (ch) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                else -> sb.append(Pattern.quote(ch.toString()))
            }
        }
        return sb.toString()
    }
}
