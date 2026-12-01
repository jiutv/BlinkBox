package com.blinkbox.tv.data

import android.net.Uri

import org.json.JSONObject

import java.util.concurrent.ConcurrentHashMap

/**
 * 与 AVBox VideoParseRuler 对齐的嗅探规则：
 *
 * 配置里的 `rules` 可以按 host 指定“什么 URL 算视频”“什么 URL 要过滤”
 * “页面加载完要执行什么点击脚本”“哪些 URL 直接排除”。
 * WebView 解析时用它判断拦截到的请求是不是真正的播放地址。
 */
object VideoParseRuler {

    @Volatile
    private var hostRules: Map<String, List<List<String>>> = emptyMap()

    @Volatile
    private var hostFilters: Map<String, List<List<String>>> = emptyMap()

    @Volatile
    private var hostScripts: Map<String, List<String>> = emptyMap()

    @Volatile
    private var hostExcludes: Map<String, List<String>> = emptyMap()

    private val regexCache = ConcurrentHashMap<String, Regex>()

    fun update(rawRules: List<String>) {
        val rules = HashMap<String, MutableList<MutableList<String>>>()
        val filters = HashMap<String, MutableList<MutableList<String>>>()
        val scripts = HashMap<String, MutableList<String>>()
        val excludes = HashMap<String, MutableList<String>>()
        for (raw in rawRules) {
            if (raw.isBlank()) continue
            runCatching { applyOne(JSONObject(raw), rules, filters, scripts, excludes) }
        }
        hostRules = rules
        hostFilters = filters
        hostScripts = scripts
        hostExcludes = excludes
    }

    private fun applyOne(
        obj: JSONObject,
        rules: HashMap<String, MutableList<MutableList<String>>>,
        filters: HashMap<String, MutableList<MutableList<String>>>,
        scripts: HashMap<String, MutableList<String>>,
        excludes: HashMap<String, MutableList<String>>,
    ) {
        if (obj.has("host")) {
            val host = obj.optString("host")
            if (host.isNotBlank()) {
                val rule = stringList(obj.optJSONArray("rule"))
                if (rule.isNotEmpty()) {
                    rules.getOrPut(host) { ArrayList() }.add(ArrayList(rule))
                }
                val filter = stringList(obj.optJSONArray("filter"))
                if (filter.isNotEmpty()) {
                    filters.getOrPut(host) { ArrayList() }.add(ArrayList(filter))
                }
            }
        }
        if (obj.has("hosts")) {
            val hosts = stringList(obj.optJSONArray("hosts"))
            val regex = stringList(obj.optJSONArray("regex"))
            if (hosts.isNotEmpty() && regex.isNotEmpty()) {
                for (host in hosts) {
                    rules.getOrPut(host) { ArrayList() }.add(ArrayList(regex))
                }
            }
            val hostScripts = stringList(obj.optJSONArray("script"))
            if (hosts.isNotEmpty() && hostScripts.isNotEmpty()) {
                for (host in hosts) {
                    scripts.getOrPut(host) { ArrayList() }.addAll(hostScripts)
                }
            }
            val hostExcludes = stringList(obj.optJSONArray("exclude"))
            if (hosts.isNotEmpty() && hostExcludes.isNotEmpty()) {
                for (host in hosts) {
                    excludes.getOrPut(host) { ArrayList() }.addAll(hostExcludes)
                }
            }
        }
    }

    private fun stringList(array: org.json.JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (index in 0 until array.length()) {
            val value = array.optString(index).trim()
            if (value.isNotEmpty()) out.add(value)
        }
        return out
    }

    @Synchronized
    fun checkIsVideoForParse(webUrl: String?, url: String): Boolean {
        return try {
            if (isExcluded(webUrl, url)) {
                false
            } else {
                var isVideo = isVideoUrl(url)
                if (!isVideo && webUrl != null) {
                    val host = Uri.parse(webUrl).host
                    val rules = if (!host.isNullOrEmpty() && hostRules.containsKey(host)) {
                        hostRules[host]
                    } else {
                        hostRules["*"]
                    }
                    isVideo = matches(rules, url)
                }
                isVideo
            }
        } catch (th: Throwable) {
            false
        }
    }

    @Synchronized
    fun isFilter(webUrl: String?, url: String): Boolean {
        return try {
            if (webUrl == null) return false
            val host = Uri.parse(webUrl).host ?: return false
            matches(hostFilters[host], url)
        } catch (th: Throwable) {
            false
        }
    }

    @Synchronized
    fun hostScript(url: String): String {
        for ((host, scripts) in hostScripts) {
            if (url.contains(host) && scripts.isNotEmpty()) return scripts[0]
        }
        return ""
    }

    private fun matches(rules: List<List<String>>?, url: String): Boolean {
        if (rules.isNullOrEmpty()) return false
        for (rule in rules) {
            if (rule.isEmpty()) continue
            var hit = true
            for (patternText in rule) {
                val regex = regex(patternText) ?: continue
                if (!regex.containsMatchIn(url)) {
                    hit = false
                    break
                }
            }
            if (hit) return true
        }
        return false
    }

    private fun regex(patternText: String): Regex? {
        regexCache[patternText]?.let { return it }
        val compiled = runCatching { Regex(patternText) }.getOrNull() ?: return null
        regexCache[patternText] = compiled
        return compiled
    }

    private fun isExcluded(webUrl: String?, url: String): Boolean {
        if (webUrl == null) return false
        val host = runCatching { Uri.parse(webUrl).host }.getOrNull() ?: return false
        val excludes = hostExcludes[host] ?: hostExcludes["*"] ?: return false
        for (exclude in excludes) {
            if (exclude.isEmpty()) continue
            if (url.contains(exclude)) return true
            val regex = regex(exclude) ?: continue
            if (regex.containsMatchIn(url)) return true
        }
        return false
    }

    private fun isVideoUrl(url: String): Boolean {
        val path = url.lowercase().substringBefore('?').substringBefore('#')
        return path.endsWith(".m3u8") ||
            path.endsWith(".mp4") ||
            path.endsWith(".flv") ||
            path.endsWith(".mkv") ||
            path.endsWith(".mpd") ||
            path.endsWith(".ts") ||
            path.endsWith(".m4s") ||
            path.endsWith(".avi") ||
            path.endsWith(".wmv") ||
            path.endsWith(".mov") ||
            path.endsWith(".m3u")
    }
}
