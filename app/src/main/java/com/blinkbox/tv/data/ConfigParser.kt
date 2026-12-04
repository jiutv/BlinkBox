package com.blinkbox.tv.data

import com.blinkbox.tv.model.ConfigLine
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.ParseConfig
import com.blinkbox.tv.model.ProxyRule
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.net.URI

/**
 * 宽容解析 TVBox 配置 JSON。
 *
 * 参考了 FongMi 的完整字段模型、AVBox 的容错读取与相对路径处理、takagen 的多类型转换，
 * 再统一成 BlinkBox 的领域模型：
 * - 支持 JSONP / HTML 外层包裹、BOM、尾部多余字符；
 * - 支持 config depot（`urls` 聚合地址）；
 * - 支持站点 / 解析 / 直播的字段类型混用；
 * - 支持 `./`、`../` 相对资源解析；
 * - 解析异常和跳过项以 warnings 形式返回，不再静默。
 */
object ConfigParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        allowTrailingComma = true
    }

    fun parse(raw: String, sourceUrl: String? = null): TvBoxConfig {
        val warnings = mutableListOf<String>()
        val root = parseRoot(fixContentPath(sourceUrl, raw))

        val message = root.string("msg")
        if (!message.isNullOrBlank()) throw IllegalArgumentException(message)

        val depots = parseDepots(root)
        if (depots.isNotEmpty()) {
            return TvBoxConfig(
                depotLines = depots,
                warnings = listOf("该地址是配置仓库，已自动选择可用线路"),
                sourceUrl = sourceUrl,
            )
        }

        val sites = parseSites(root, sourceUrl, warnings)
        val globalSpider = root.string("spider")?.let { resolveUrl(sourceUrl, it) }
        val lives = parseLives(root, sourceUrl, globalSpider, warnings)
        val parses = parseParses(root, sourceUrl)

        if (sites.isEmpty() && lives.isEmpty()) {
            warnings += "配置中没有解析到任何站点或直播源"
        }

        return TvBoxConfig(
            spider = globalSpider,
            wallpaper = root.string("wallpaper", "wallPaper", "wallpaperUrl", "wallPaperUrl")
                ?.let { resolveUrl(sourceUrl, it) },
            logo = root.string("logo"),
            notice = root.string("notice"),
            sites = sites,
            lives = lives,
            parses = parses,
            flags = root.stringList("flags"),
            hosts = root.stringList("hosts"),
            ads = root.stringList("ads"),
            rules = root.array("rules")?.mapNotNull { element ->
                when (element) {
                    is JsonPrimitive -> element.content.takeIf { it.isNotBlank() }
                    else -> element.toString()
                }
            }.orEmpty(),
            doh = root.dohList(),
            proxy = root.proxyRules(),
            headers = root.headers("headers", "header"),
            warnings = warnings,
            sourceUrl = sourceUrl,
        )
    }

    /**
     * 配置里的 `"./xxx"`、`"../xxx"` 是相对配置文件地址的路径（drpy 的 ext、直播源、壁纸等都会这么写）。
     * 必须在解析前统一换成绝对 URL，否则 JS 引擎会把相对路径当成代码 eval。
     */
    private fun fixContentPath(sourceUrl: String?, content: String): String {
        if (sourceUrl.isNullOrBlank() || !sourceUrl.startsWith("http", ignoreCase = true)) return content
        if (!content.contains("\"./") && !content.contains("\"../")) return content
        val folder = resolveRelative(sourceUrl, "./")
        val parent = resolveRelative(sourceUrl, "../")
        var out = content
        if (out.contains("\"../")) out = out.replace("\"../", "\"$parent")
        if (out.contains("\"./")) out = out.replace("\"./", "\"$folder")
        return out
    }

    private fun resolveRelative(base: String, relative: String): String {
        val resolved = runCatching { java.net.URI(base).resolve(relative).toString() }.getOrNull()
        if (!resolved.isNullOrBlank()) return if (resolved.endsWith("/")) resolved else "$resolved/"
        val clean = base.substringBefore('?').substringBefore('#')
        val cut = clean.lastIndexOf('/')
        return if (cut >= 0) clean.substring(0, cut + 1) else "$clean/"
    }

    private fun parseRoot(raw: String): JsonObject {
        var text = raw.trim()
        if (text.startsWith("\uFEFF")) text = text.substring(1).trim()
        text = stripComments(text)
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start >= 0 && end > start) text = text.substring(start, end + 1)
        if (text.isBlank()) throw IllegalArgumentException("配置内容为空")
        return json.parseToJsonElement(text) as? JsonObject
            ?: throw IllegalArgumentException("配置根节点不是 JSON 对象")
    }

    /**
     * 很多 TVBox 配置会在 JSON 中写单行或块注释，标准 JSON 不允许。
     * 这里只在字符串外移除注释，避免破坏 URL（https://...）与 ext 里的内容。
     */
    private fun stripComments(input: String): String {
        val out = StringBuilder(input.length)
        var inString = false
        var escaped = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inString) {
                out.append(c)
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                i++
                continue
            }
            when {
                c == '"' -> {
                    inString = true
                    out.append(c)
                    i++
                }
                c == '/' && i + 1 < input.length && input[i + 1] == '/' -> {
                    i += 2
                    while (i < input.length && input[i] != '\n' && input[i] != '\r') i++
                }
                c == '/' && i + 1 < input.length && input[i + 1] == '*' -> {
                    i += 2
                    while (i + 1 < input.length && !(input[i] == '*' && input[i + 1] == '/')) i++
                    i = (i + 2).coerceAtMost(input.length)
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    // ---- sections ----

    private fun parseDepots(root: JsonObject): List<ConfigLine> {
        // 带 sites 的配置即使有 urls 也按普通配置处理
        if (root.element("sites") != null) return emptyList()
        val array = root.element("urls") as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.content.takeIf { it.isNotBlank() }
                    ?.let { ConfigLine(name = it, url = it) }
                is JsonObject -> {
                    val url = element.string("url", "api")?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    ConfigLine(name = element.string("name")?.takeIf { it.isNotBlank() } ?: url, url = url)
                }
                else -> null
            }
        }.distinctBy { it.url }
    }

    private fun parseSites(
        root: JsonObject,
        sourceUrl: String?,
        warnings: MutableList<String>,
    ): List<SiteConfig> {
        val array = root.array("sites") ?: return emptyList()
        var skipped = 0
        val sites = array.mapNotNull { element ->
            val obj = element as? JsonObject ?: run {
                skipped++
                return@mapNotNull null
            }
            val api = obj.string("api")?.trim().orEmpty()
            if (api.isBlank()) {
                skipped++
                return@mapNotNull null
            }
            val key = obj.string("key")?.trim()?.takeIf { it.isNotBlank() }
                ?: api.hashCode().toString()
            val name = obj.string("name")?.trim()?.takeIf { it.isNotBlank() } ?: key
            SiteConfig(
                key = key,
                name = name,
                type = obj.int("type") ?: 0,
                api = resolveUrl(sourceUrl, api),
                searchable = obj.bool("searchable", true),
                quickSearch = obj.bool("quickSearch", false),
                filter = obj.bool("filter", obj.bool("filterable", false)),
                ext = obj.raw("ext", "extend"),
                jar = obj.string("jar")?.let { resolveUrl(sourceUrl, it) },
                logo = obj.string("logo", "icon"),
                note = obj.string("note"),
                playerType = obj.int("playerType") ?: 0,
                categories = obj.stringList("categories", "cate"),
                headers = obj.headers("header", "headers"),
                style = obj.string("style"),
                hide = obj.bool("hide", false),
                timeout = obj.int("timeout") ?: 0,
                changeable = obj.bool("changeable", true),
                danmaku = obj.bool("danmaku", true),
            )
        }.distinctBy { it.key to it.api }

        if (skipped > 0) warnings += "已跳过 $skipped 个字段不完整的站点"
        val unsupported = sites.count { !it.isWebApi && !it.isSpider }
        if (unsupported > 0) warnings += "$unsupported 个站点类型暂不支持（仅 type 0/1/3/4）"
        return sites
    }

    private fun parseLives(
        root: JsonObject,
        sourceUrl: String?,
        globalSpider: String?,
        warnings: MutableList<String>,
    ): List<LiveGroup> {
        val element = root.element("lives") ?: return emptyList()
        if (element is JsonPrimitive) {
            val url = resolveUrl(sourceUrl, element.content)
            return listOf(LiveGroup(name = "直播", sourceUrl = url))
        }
        val array = element as? JsonArray ?: return emptyList()
        var skipped = 0
        val groups = array.mapNotNull { item ->
            val obj = item as? JsonObject ?: run {
                skipped++
                return@mapNotNull null
            }
            val name = obj.string("name", "group") ?: "直播"
            val epg = obj.string("epg", "epgUrl")?.let { resolveUrl(sourceUrl, it) }
            val ua = obj.string("ua", "userAgent")
            val headers = obj.headers("header", "headers")
            val liveUrl = obj.string("url")?.let { resolveUrl(sourceUrl, it) }
            val spiderApi = obj.string("api")?.let { resolveUrl(sourceUrl, it) }
            val spiderJar = obj.string("jar")?.let { resolveUrl(sourceUrl, it) } ?: globalSpider
            val spiderExt = obj.raw("ext", "extend")
            val catchup = obj.raw("catchup")
            val channels = obj.array("channels")
                ?.mapNotNull { it.asChannel(name) }
                .orEmpty()

            if (channels.isNotEmpty()) {
                LiveGroup(name, channels, epg, liveUrl, ua, headers, spiderApi, spiderExt, spiderJar, catchup)
            } else if (!liveUrl.isNullOrBlank()) {
                val playlist = liveUrl.endsWith(".m3u", true) || liveUrl.endsWith(".txt", true)
                if (playlist || liveUrl.contains("genre", true)) {
                    LiveGroup(name, emptyList(), epg, liveUrl, ua, headers, spiderApi, spiderExt, spiderJar, catchup)
                } else {
                    LiveGroup(
                        name = name,
                        channels = listOf(
                            LiveChannel(
                                name = name,
                                url = liveUrl,
                                logo = obj.string("logo", "icon"),
                                group = name,
                                artSeed = name.hashCode().and(0x7fffffff) % 97,
                                catchup = obj.raw("catchup-source") ?: catchup,
                            ),
                        ),
                        epg = epg,
                        ua = ua,
                        headers = headers,
                        catchup = catchup,
                    )
                }
            } else if (!spiderApi.isNullOrBlank()) {
                // 直播 spider：通过 :spider 进程调用 liveContent 拉取频道
                LiveGroup(
                    name = name,
                    epg = epg,
                    ua = ua,
                    headers = headers,
                    spiderApi = spiderApi,
                    spiderExt = spiderExt,
                    spiderJar = spiderJar,
                    catchup = catchup,
                )
            } else {
                skipped++
                null
            }
        }
        if (skipped > 0) warnings += "已跳过 $skipped 个没有频道的直播分组"
        return groups
    }

    private fun parseParses(root: JsonObject, sourceUrl: String?): List<ParseConfig> {
        val array = root.array("parses") ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val url = obj.string("url")?.trim().orEmpty()
            if (url.isBlank()) return@mapNotNull null
            val ext = obj["ext"] as? JsonObject
            ParseConfig(
                name = obj.string("name")?.takeIf { it.isNotBlank() } ?: url,
                type = obj.int("type") ?: 0,
                url = resolveUrl(sourceUrl, url),
                ext = obj.raw("ext", "extend"),
                headers = obj.headers("header", "headers"),
                flags = obj.stringList("flag", "flags")
                    .ifEmpty { ext?.stringList("flag", "flags").orEmpty() },
            )
        }.distinctBy { it.name to it.url }
    }

    // ---- tolerant readers ----

    private fun JsonObject.element(vararg keys: String): JsonElement? =
        keys.firstNotNullOfOrNull { key ->
            this[key]?.takeIf { it !is JsonNull }
        }

    private fun JsonObject.string(vararg keys: String): String? {
        val value = element(*keys) as? JsonPrimitive ?: return null
        return value.content.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun JsonObject.raw(vararg keys: String): String? {
        val value = element(*keys) ?: return null
        return when (value) {
            is JsonPrimitive -> value.content.takeIf {
                it.isNotBlank() && !it.equals("null", ignoreCase = true)
            }
            else -> value.toString()
        }
    }

    private fun JsonObject.int(vararg keys: String): Int? {
        val value = element(*keys) as? JsonPrimitive ?: return null
        return value.intOrNull ?: value.content.toIntOrNull()
    }

    private fun JsonObject.bool(key: String, default: Boolean): Boolean {
        val value = element(key) as? JsonPrimitive ?: return default
        return value.booleanOrNull
            ?: when (value.content.trim().lowercase()) {
                "1", "true", "yes", "on" -> true
                "0", "false", "no", "off" -> false
                else -> default
            }
    }

    private fun JsonObject.array(key: String): JsonArray? = element(key) as? JsonArray

    private fun JsonObject.stringList(vararg keys: String): List<String> {
        val array = element(*keys) as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.content.takeIf { it.isNotBlank() }
                is JsonObject -> element.string("name", "key", "id")
                else -> null
            }
        }
    }

    /** `doh` 可能是字符串数组，也可能是 `{name,url}` 对象数组。 */
    private fun JsonObject.dohList(): List<String> {
        val array = element("doh") as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.content.takeIf { it.isNotBlank() }
                is JsonObject -> element.string("url", "api")
                else -> null
            }
        }.filter { it.startsWith("http://") || it.startsWith("https://") }
            .distinct()
    }

    /** `proxy` 标准格式是 `{name, hosts, urls}` 对象数组，也兼容纯 URL 字符串。 */
    private fun JsonObject.proxyRules(): List<ProxyRule> {
        val array = element("proxy") as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            when (element) {
                is JsonObject -> {
                    val hosts = element.array("hosts")?.mapNotNull {
                        (it as? JsonPrimitive)?.content?.takeIf { text -> text.isNotBlank() }
                    }.orEmpty()
                    val urls = element.array("urls")?.mapNotNull {
                        (it as? JsonPrimitive)?.content?.takeIf { text -> text.isNotBlank() }
                    }.orEmpty()
                    if (hosts.isEmpty() && urls.isEmpty()) {
                        null
                    } else {
                        ProxyRule(element.string("name").orEmpty(), hosts, urls)
                    }
                }
                is JsonPrimitive -> element.content.trim().takeIf { it.isNotBlank() }?.let { url ->
                    ProxyRule(name = "", hosts = listOf("*"), urls = listOf(url))
                }
                else -> null
            }
        }
    }

    private fun JsonObject.headers(vararg keys: String): Map<String, String> {
        val obj = keys.firstNotNullOfOrNull { this[it] as? JsonObject } ?: return emptyMap()
        return buildMap {
            obj.forEach { (name, value) ->
                val text = (value as? JsonPrimitive)?.content ?: return@forEach
                if (name.isBlank() || text.isBlank()) return@forEach
                if (name.contains('\n') || name.contains('\r')) return@forEach
                if (text.contains('\n') || text.contains('\r')) return@forEach
                put(name, text)
            }
        }
    }

    private fun JsonElement.asChannel(group: String): LiveChannel? {
        val obj = this as? JsonObject ?: return null
        val name = obj.string("name", "title") ?: return null
        val urls = obj.array("urls")?.mapNotNull { (it as? JsonPrimitive)?.content }
            .orEmpty()
        val url = urls.firstOrNull { it.isNotBlank() }
            ?: obj.string("url")
            ?: return null
        return LiveChannel(
            name = name,
            url = url,
            logo = obj.string("logo", "icon"),
            group = obj.string("group") ?: group,
            artSeed = name.hashCode().and(0x7fffffff) % 97,
            tvgId = obj.string("tvg-id", "tvgId"),
            tvgName = obj.string("tvg-name", "tvgName"),
            catchup = obj.raw("catchup-source") ?: obj.raw("catchup"),
        )
    }

    /**
     * 解析 `./`、`../` 以及省略协议的地址。`clan://`、`file://`、`content://` 原样保留。
     */
    private fun resolveUrl(base: String?, value: String): String {
        val target = value.trim()
        if (target.isBlank()) return target
        if (target.startsWith("//")) return "https:$target"
        if (target.startsWith("http://") || target.startsWith("https://")) return target
        if (target.startsWith("clan://") || target.startsWith("file://") ||
            target.startsWith("content://") || target.startsWith("rtmp://") ||
            target.startsWith("rtsp://")
        ) {
            return target
        }
        if (!target.startsWith("./") && !target.startsWith("../")) return target
        val origin = base?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: return target
        return runCatching { URI(origin).resolve(target).toString() }.getOrDefault(target)
    }
}
