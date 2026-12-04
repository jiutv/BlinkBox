package com.blinkbox.tv.data

import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.CategoryPage
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.FilterGroup
import com.blinkbox.tv.model.FilterValue
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.ParseConfig
import com.blinkbox.tv.model.PlaybackKind
import com.blinkbox.tv.model.PlaybackSource
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import android.util.Base64
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 一个精简的 TVBox Web API（type 0/1）客户端。
 *
 * 只做网络请求与 JSON 解析，任何失败都以 Result 返回，不再静默回退演示数据。
 */
class TvBoxApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(DohResolver)
        .proxySelector(ProxyRules.selector)
        .proxyAuthenticator(ProxyRules.authenticator)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        allowTrailingComma = true
    }

    /** type 4 站点的 ext（分类/筛选项 JSON）缓存。 */
    private val extCache = ConcurrentHashMap<String, Pair<Long, String>>()

    data class ConfigFetch(
        val raw: String?,
        val etag: String?,
        val notModified: Boolean,
    )

    suspend fun fetchConfigRaw(url: String, etag: String?): Result<ConfigFetch> = withContext(Dispatchers.IO) {
        runResult {
            require(url.isNotBlank()) { "请先填写配置地址" }
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .apply { if (!etag.isNullOrBlank()) header("If-None-Match", etag) }
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 304) {
                    ConfigFetch(raw = null, etag = etag, notModified = true)
                } else {
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    ConfigFetch(
                        raw = response.body?.string().orEmpty(),
                        etag = response.header("ETag"),
                        notModified = false,
                    )
                }
            }
        }
    }

    suspend fun fetchConfig(url: String): Result<TvBoxConfig> =
        fetchConfigRaw(url, null).mapCatching { fetch ->
            val raw = fetch.raw ?: error("配置内容为空")
            ConfigParser.parse(raw, url)
        }

    suspend fun home(site: SiteConfig): Result<HomeFeed> = runResult {
        if (site.type == 4) {
            val ext = siteExtend(site) ?: error("type 4 站点缺少 ext 配置")
            return@runResult homeFromExt(site, ext)
        }
        // type 0 是 TVBox 的 XML 接口：首页用 ac=list；其余类型仍是 JSON
        val raw = if (site.type == 0) {
            runCatching { getFor(site, apiUrl(site, "ac=list")) }
                .getOrElse { getFor(site, apiUrl(site, "ac=home")) }
        } else {
            getFor(site, apiUrl(site, "ac=home"))
        }
        if (site.type == 0 && !looksLikeJson(raw)) {
            homeFromXml(site, raw)
        } else {
            buildHome(site, json.parseToJsonElement(raw).jsonObject)
        }
    }

    private fun homeFromXml(site: SiteConfig, raw: String): HomeFeed {
        val doc = parseXml(raw)
        val categories = doc.select("class ty").mapNotNull { element ->
            val id = element.attr("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Category(id, element.text().ifBlank { id })
        }
        val items = doc.select("list video").mapNotNull { xmlItem(site, it) }
        val sections = items.groupBy { it.typeName ?: "推荐" }
            .map { (title, list) -> FeedSection(title, list) }
        return HomeFeed(
            siteKey = site.key,
            siteName = site.name,
            categories = categories,
            sections = sections,
            banner = items.firstOrNull(),
        )
    }

    private fun homeFromExt(site: SiteConfig, ext: String): HomeFeed {
        val root = json.parseToJsonElement(ext).jsonObject
        return buildHome(site, root)
    }

    private fun buildHome(site: SiteConfig, root: JsonObject): HomeFeed {
        val categories = root.array("class").orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("type_id", "typeId") ?: return@mapNotNull null
            val name = obj.str("type_name", "typeName") ?: id
            Category(id, name, parseFilters(root, id))
        }
        val items = root.array("list").orEmpty().mapNotNull { it.toItem(site) }
        val sections = items.groupBy { it.typeName ?: "推荐" }
            .map { (title, list) -> FeedSection(title, list) }
        return HomeFeed(
            siteKey = site.key,
            siteName = site.name,
            categories = categories,
            sections = sections,
            banner = items.firstOrNull(),
        )
    }

    suspend fun category(
        site: SiteConfig,
        typeId: String,
        page: Int = 1,
        extend: Map<String, String> = emptyMap(),
    ): Result<CategoryPage> {
        val extJson = extend.filterValues { it.isNotBlank() }
            .takeIf { it.isNotEmpty() }
            ?.let { values ->
                JsonObject(values.mapValues { (_, value) -> JsonPrimitive(value) }).toString()
            }
            .orEmpty()
        if (site.type == 4) {
            return runResult {
                val query = buildString {
                    append("ac=detail&filter=true&t=").append(URLEncoder.encode(typeId, "UTF-8"))
                    append("&pg=").append(page)
                    append("&ext=")
                        .append(URLEncoder.encode(base64(extJson.ifEmpty { "{}" }), "UTF-8"))
                    siteExtend(site)?.takeIf { it.isNotBlank() }?.let {
                        append("&extend=").append(URLEncoder.encode(it, "UTF-8"))
                    }
                }
                fetchCategoryPage(site, typeId, query)
            }
        }
        if (site.type == 0) {
            return runResult {
                val query = "ac=videolist&t=${URLEncoder.encode(typeId, "UTF-8")}&pg=$page"
                val raw = getFor(site, apiUrl(site, query))
                if (looksLikeJson(raw)) {
                    categoryFromJson(site, raw, typeId)
                } else {
                    categoryFromXml(site, raw)
                }
            }
        }
        val filterQuery = if (extJson.isEmpty()) {
            ""
        } else {
            "&filter=true&f=" + URLEncoder.encode(extJson, "UTF-8")
        }
        val first = runResult {
            fetchCategoryPage(site, typeId, "ac=category&t=$typeId&pg=$page$filterQuery")
        }
        val firstItems = first.getOrNull()?.items
        if (!firstItems.isNullOrEmpty()) return first
        val second = runResult {
            fetchCategoryPage(site, typeId, "ac=detail&t=$typeId&pg=$page$filterQuery")
        }
        val secondItems = second.getOrNull()?.items
        if (!secondItems.isNullOrEmpty()) return second
        return when {
            firstItems != null -> first
            secondItems != null -> second
            else -> first
        }
    }

    private suspend fun fetchCategoryPage(
        site: SiteConfig,
        typeId: String,
        query: String,
    ): CategoryPage {
        val raw = getFor(site, apiUrl(site, query))
        return categoryFromJson(site, raw, typeId)
    }

    private fun categoryFromJson(site: SiteConfig, raw: String, typeId: String): CategoryPage {
        val root = json.parseToJsonElement(raw).jsonObject
        val items = root.array("list").orEmpty().mapNotNull { it.toItem(site) }
        // TVBox 接口通常返回 pagecount / total，用于判断是否还有下一页
        val pageCount = root.str("pagecount")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val total = root.str("total")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        return CategoryPage(items, parseFilters(root, typeId), pageCount, total)
    }

    private fun categoryFromXml(site: SiteConfig, raw: String): CategoryPage {
        val doc = parseXml(raw)
        val items = doc.select("list video").mapNotNull { xmlItem(site, it) }
        val list = doc.selectFirst("list")
        val pageCount = list?.attr("pagecount")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val total = list?.attr("recordcount")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        return CategoryPage(items, emptyList(), pageCount, total)
    }

    private fun parseFilters(root: JsonObject, typeId: String): List<FilterGroup> {
        val element = root["filters"] ?: return emptyList()
        val groups = when (element) {
            is JsonArray -> element
            is JsonObject -> when (val entry = element[typeId]) {
                is JsonArray -> entry
                is JsonObject -> (entry["value"] as? JsonArray) ?: return emptyList()
                else -> return emptyList()
            }
            else -> return emptyList()
        }
        return groups.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val key = obj.str("key") ?: return@mapNotNull null
            val name = obj.str("name") ?: key
            val values = obj.array("value").orEmpty().mapNotNull { item ->
                val valueObj = item as? JsonObject ?: return@mapNotNull null
                val valueName = valueObj.str("n", "name") ?: return@mapNotNull null
                FilterValue(valueName, valueObj.str("v", "value") ?: "")
            }
            if (values.isEmpty()) null else FilterGroup(key, name, values)
        }
    }

    suspend fun detail(site: SiteConfig, id: String): Result<MediaDetail> = runResult {
        val query = buildString {
            append(if (site.type == 0) "ac=videolist&ids=" else "ac=detail&ids=")
                .append(URLEncoder.encode(id, "UTF-8"))
            if (site.type == 4) {
                siteExtend(site)?.takeIf { it.isNotBlank() }?.let {
                    append("&extend=").append(URLEncoder.encode(it, "UTF-8"))
                }
            }
        }
        val raw = getFor(site, apiUrl(site, query))
        if (site.type == 0 && !looksLikeJson(raw)) {
            detailFromXml(site, raw)
        } else {
            val root = json.parseToJsonElement(raw).jsonObject
            val obj = root.array("list").orEmpty().firstOrNull() as? JsonObject
                ?: error("详情为空")
            val item = obj.toItem(site) ?: error("详情缺少片名或 ID")
            val playFrom = obj.str("vod_play_from")?.split("$$$").orEmpty()
            val playUrl = obj.str("vod_play_url")?.split("$$$").orEmpty()
            val groups = mutableListOf<String>()
            val episodes = mutableListOf<Episode>()
            playUrl.forEachIndexed { index, block ->
                val group = playFrom.getOrNull(index)?.takeIf { it.isNotBlank() }
                    ?: "线路${index + 1}"
                groups += group
                block.split("#").forEach { entry ->
                    val parts = entry.split("$")
                    if (parts.size >= 2 && parts[1].isNotBlank()) {
                        episodes += Episode(
                            parts[0].ifBlank { "第${episodes.size + 1}集" },
                            parts[1],
                            group,
                        )
                    }
                }
            }
            if (episodes.isEmpty()) error("该内容没有可播放线路")
            MediaDetail(
                item = item,
                content = obj.str("vod_content")?.replace(Regex("<[^>]+>"), ""),
                director = obj.str("vod_director"),
                actors = obj.str("vod_actor"),
                playGroups = groups.distinct(),
                episodes = episodes,
            )
        }
    }

    private fun detailFromXml(site: SiteConfig, raw: String): MediaDetail {
        val doc = parseXml(raw)
        val video = doc.selectFirst("list video") ?: doc.selectFirst("video")
            ?: error("详情为空")
        val item = xmlItem(site, video) ?: error("详情缺少片名或 ID")
        val groups = mutableListOf<String>()
        val episodes = mutableListOf<Episode>()
        video.select("dl dd").forEachIndexed { index, dd ->
            // 与 TVBox 保持一致：线路名取 dd 的 flag（JSON 源则是 vod_play_from），
            // flag 缺失时才退到 dt 文本，最后才用序号兜底
            val group = dd.attr("flag").trim().takeIf { it.isNotBlank() }
                ?: dd.lineNameOrNull()
                ?: "线路${index + 1}"
            groups += group
            dd.text().split("#").forEach { entry ->
                val parts = entry.split("$")
                when {
                    parts.size >= 2 && parts[1].isNotBlank() -> episodes += Episode(
                        parts[0].ifBlank { "第${episodes.size + 1}集" },
                        parts[1].trim(),
                        group,
                    )
                    entry.trim().startsWith("http") -> episodes += Episode(
                        "第${episodes.size + 1}集",
                        entry.trim(),
                        group,
                    )
                }
            }
        }
        if (episodes.isEmpty()) error("该内容没有可播放线路")
        return MediaDetail(
            item = item,
            content = video.selectFirst("des")?.text()?.replace(Regex("<[^>]+>"), ""),
            director = video.selectFirst("director")?.text()?.takeIf { it.isNotBlank() },
            actors = video.selectFirst("actor")?.text()?.takeIf { it.isNotBlank() },
            playGroups = groups.distinct(),
            episodes = episodes,
        )
    }

    suspend fun search(
        site: SiteConfig,
        keyword: String,
        quick: Boolean = false,
    ): Result<List<MediaItem>> = runResult {
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        if (site.type == 0) {
            val raw = getFor(site, apiUrl(site, "wd=$encoded"))
            if (!looksLikeJson(raw)) {
                return@runResult parseXml(raw).select("list video")
                    .mapNotNull { xmlItem(site, it) }
            }
        }
        val query = if (site.type == 4) {
            buildString {
                append("wd=").append(encoded).append("&ac=detail&quick=").append(quick)
                siteExtend(site)?.takeIf { it.isNotBlank() }?.let {
                    append("&extend=").append(URLEncoder.encode(it, "UTF-8"))
                }
            }
        } else {
            "wd=$encoded&ac=detail&quick=$quick"
        }
        val raw = getFor(site, apiUrl(site, query))
        val items = runCatching {
            json.parseToJsonElement(raw).jsonObject.array("list").orEmpty()
                .mapNotNull { it.toItem(site) }
        }.getOrDefault(emptyList())
        if (items.isNotEmpty() || site.type == 4) items else {
            // 少数 type 1 站点仍用旧参数 ac=video，失败时兼容一次
            val fallback = runCatching {
                getFor(site, apiUrl(site, "ac=video&wd=$encoded&quick=$quick"))
            }.getOrNull().orEmpty()
            runCatching {
                json.parseToJsonElement(fallback).jsonObject.array("list").orEmpty()
                    .mapNotNull { it.toItem(site) }
            }.getOrDefault(emptyList())
        }
    }

    suspend fun fetchText(url: String, headers: Map<String, String> = emptyMap()): Result<String> =
        runResult { get(url, headers) }

    /** 同时返回重定向后的最终地址，供 m3u8 相对分片解析使用。 */
    suspend fun fetchTextWithUrl(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): Result<Pair<String, String>> = runResult { getWithFinalUrl(url, headers) }

    /**
     * 调用 type 1/2 的解析接口，返回可直连的播放地址。
     */
    suspend fun resolveParse(parse: ParseConfig, videoUrl: String): Result<PlaybackSource> = runResult {
        require(parse.url.isNotBlank()) { "解析接口为空" }
        val encoded = URLEncoder.encode(videoUrl, "UTF-8")
        val endpoint = if (parse.url.contains("{url}")) {
            parse.url.replace("{url}", encoded)
        } else {
            val joiner = if (parse.url.contains("?")) "&" else "?"
            "${parse.url}${joiner}url=$encoded"
        }
        val body = get(endpoint, parse.headers).trim()
        if (body.isBlank()) error("解析接口返回为空")
        if (body.startsWith("<")) error("解析接口返回网页，需要 WebView 解析")
        if (body.startsWith("http://", true) || body.startsWith("https://", true) || body.startsWith("//")) {
            return@runResult PlaybackSource(normalizeUrl(body), parse.headers, PlaybackKind.Parsed)
        }
        val root = json.parseToJsonElement(body).jsonObject
        val needsWeb = (root["parse"] as? JsonPrimitive)?.let { it.intOrNull ?: it.content.toIntOrNull() } == 1
        if (needsWeb) {
            val webUrl = root.str("url") ?: error("解析结果缺少网页地址")
            throw WebParseRequired(
                url = normalizeUrl(webUrl),
                headers = root.headerMap() + parse.headers,
                userAgent = root.str("ua"),
            )
        }
        val url = root.playUrl() ?: error("解析结果缺少播放地址")
        PlaybackSource(
            url = normalizeUrl(url),
            headers = root.headerMap() + parse.headers,
            kind = PlaybackKind.Parsed,
        )
    }

    private fun JsonObject.playUrl(): String? {
        val keys = listOf("url", "video", "src", "playUrl")
        for (key in keys) {
            when (val value = this[key]) {
                is JsonPrimitive -> value.content.takeIf { it.startsWith("http", true) || it.startsWith("//") }
                    ?.let { return it }
                is JsonArray -> value.firstNotNullOfOrNull { item ->
                    (item as? JsonPrimitive)?.content?.takeIf {
                        it.startsWith("http", true) || it.startsWith("//")
                    }
                }?.let { return it }
                else -> Unit
            }
        }
        return (this["data"] as? JsonObject)?.playUrl()
    }

    private fun JsonObject.headerMap(): Map<String, String> {
        val obj = (this["header"] ?: this["headers"]) as? JsonObject ?: return emptyMap()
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

    private fun normalizeUrl(url: String): String = when {
        url.startsWith("//") -> "https:$url"
        else -> url
    }

    /** TVBox type 0 的 XML 接口。 */
    private fun parseXml(raw: String): Document =
        Jsoup.parse(raw, "", Parser.xmlParser())

    private fun looksLikeJson(raw: String): Boolean {
        val text = raw.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        return text.startsWith("{") || text.startsWith("[")
    }

    private fun xmlItem(site: SiteConfig, element: Element): MediaItem? {
        val id = element.selectFirst("id")?.text()?.trim().orEmpty()
        if (id.isBlank()) return null
        val name = element.selectFirst("title")?.text()?.trim().orEmpty().ifBlank { id }
        return MediaItem(
            id = id,
            name = name,
            siteKey = site.key,
            siteName = site.name,
            poster = element.selectFirst("pic")?.text()?.trim()?.takeIf { it.isNotBlank() },
            remarks = element.selectFirst("note")?.text()?.trim()?.takeIf { it.isNotBlank() }
                ?: element.selectFirst("state")?.text()?.trim()?.takeIf { it.isNotBlank() },
            year = element.selectFirst("year")?.text()?.trim()?.takeIf { it.isNotBlank() },
            area = element.selectFirst("area")?.text()?.trim()?.takeIf { it.isNotBlank() },
            typeName = element.selectFirst("type")?.text()?.trim()?.takeIf { it.isNotBlank() },
            score = element.selectFirst("score")?.text()?.trim()?.takeIf { it.isNotBlank() }
                ?: element.selectFirst("rating")?.text()?.trim()?.takeIf { it.isNotBlank() },
            artSeed = name.hashCode().and(0x7fffffff) % 97,
        )
    }

    /** 站点级超时（TVBox `timeout` 单位：秒），0 表示用全局超时。 */
    private suspend fun getFor(site: SiteConfig, url: String): String {
        val seconds = site.timeout
        if (seconds <= 0) return get(url, site.headers)
        return try {
            withTimeout(seconds * 1000L) { get(url, site.headers) }
        } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
            throw java.io.IOException("请求超时（${seconds}s）")
        }
    }

    /**
     * type 4 站点的 ext：可能是内联 JSON，也可能是 URL（本地/远程）指向的 JSON。
     * 远程内容做 6 小时内存缓存，避免每次分类/详情都重复拉取。
     */
    private suspend fun siteExtend(site: SiteConfig): String? {
        val raw = site.ext?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals("null", true)) return null
        if (raw.startsWith("{") || raw.startsWith("[")) return raw
        val source = if (raw.startsWith("//")) "https:$raw" else raw
        val now = System.currentTimeMillis()
        extCache[source]?.let { (time, value) ->
            if (now - time < EXT_CACHE_MS) return value
        }
        val text = when {
            source.startsWith("http", ignoreCase = true) -> getFor(site, source)
            source.startsWith("file://") -> withContext(Dispatchers.IO) {
                val path = runCatching { java.net.URI(source).path }.getOrNull()
                    ?: source.removePrefix("file://")
                File(path).readText()
            }

            source.startsWith("/") -> withContext(Dispatchers.IO) { File(source).readText() }
            else -> getFor(site, source)
        }
        if (text.isNotBlank()) extCache[source] = now to text
        return text
    }

    private fun base64(text: String): String =
        Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun apiUrl(site: SiteConfig, query: String): String {
        val base = site.api
        val joiner = if (base.contains("?")) "&" else "?"
        return "$base$joiner$query"
    }

    private suspend fun get(url: String, headers: Map<String, String> = emptyMap()): String =
        getWithFinalUrl(url, headers).second

    private suspend fun getWithFinalUrl(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): Pair<String, String> =
        suspendCancellableCoroutine { cont ->
            val host = runCatching { java.net.URI(url).host }.getOrNull() ?: url.take(40)
            Diagnostics.log("http", "GET $host")
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
            // 配置级全局 header 打底，站点/解析器的 header 覆盖同名项
            ConfigHeaders.merged(headers).forEach { (name, value) ->
                val resolved = if (name.equals("User-Agent", ignoreCase = true)) {
                    UserAgents.resolve(value) ?: value
                } else {
                    value
                }
                builder.header(name, resolved)
            }
            val call = client.newCall(builder.build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Diagnostics.log("http", "失败 $host：${e.message ?: e.javaClass.simpleName}")
                if (cont.isActive) cont.resumeWith(Result.failure<Pair<String, String>>(e))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) {
                            Diagnostics.log("http", "HTTP ${it.code} $host")
                            if (cont.isActive) {
                                cont.resumeWith(
                                    Result.failure<Pair<String, String>>(
                                        IOException("HTTP ${it.code}"),
                                    ),
                                )
                            }
                        } else {
                            val finalUrl = it.request.url.toString()
                            val body = it.body?.string().orEmpty()
                            if (cont.isActive) {
                                cont.resumeWith(Result.success(finalUrl to body))
                            }
                        }
                    }
                } catch (error: Throwable) {
                    if (cont.isActive) {
                        cont.resumeWith(Result.failure<Pair<String, String>>(error))
                    }
                }
            }
        })
    }

    private suspend fun <T> runResult(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        val value = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
        value.content.takeIf { it.isNotBlank() && !it.equals("null", true) }
    }

    @Suppress("unused")
    private fun JsonObject.int(key: String): Int? {
        val value = this[key] as? JsonPrimitive ?: return null
        return value.intOrNull ?: value.content.toIntOrNull()
    }

    private fun JsonElement.toItem(site: SiteConfig): MediaItem? {
        val obj = this as? JsonObject ?: return null
        val id = obj.str("vod_id", "id", "vodId") ?: return null
        val name = obj.str("vod_name", "name") ?: return null
        val typeName = obj.str("type_name", "typeName")
        return MediaItem(
            id = id,
            name = name,
            siteKey = site.key,
            siteName = site.name,
            poster = obj.str(
                "vod_pic", "pic", "vodPic",
                "vod_pic_url", "vodPicUrl",
                "vod_image", "vodImg",
                "vod_pic_thumb", "vodPicThumb",
                "vod_pic_m", "vodPicM",
            )?.normalizeImage(),
            remarks = obj.str("vod_remarks", "remarks"),
            year = obj.str("vod_year", "year"),
            area = obj.str("vod_area", "area"),
            typeName = typeName,
            score = obj.str("vod_score", "score"),
            artSeed = (name.hashCode() and 0x7fffffff) % 97,
        )
    }

    private fun String.normalizeImage(): String? {
        val raw = trim()
        if (raw.isBlank()) return null
        val lowered = raw.lowercase()
        if (lowered in INVALID_PIC_PLACEHOLDERS) return null
        if (lowered.startsWith("data:")) {
            if (lowered.startsWith("data:image/")) return raw
            return null
        }
        if (!lowered.startsWith("http://") && !lowered.startsWith("https://") && !lowered.startsWith("file://")) {
            return null
        }
        return raw
    }

    private val INVALID_PIC_PLACEHOLDERS = setOf(
        "null", "none", "无", "暂无", "/", "http://", "https://",
        "http://null", "https://null",
    )

    private companion object {
        const val USER_AGENT = "BlinkBox/1.1 (Android TV)"
        const val EXT_CACHE_MS = 6 * 60 * 60 * 1000L
    }
}

/**
 * 解析 XML 详情里的线路名：
 * 1. 同一 dl 内、当前 dd 前面最近的 dt；
 * 2. dl 外面紧邻的 dt（部分源的结构）；
 * 3. 父级只有一个 dt 时才用它，避免多线路被第一个 dt 覆盖。
 */
private fun Element.lineNameOrNull(): String? {
    var node = previousElementSibling()
    while (node != null) {
        if (node.tagName().equals("dt", true)) {
            node.text().trim().takeIf { it.isNotBlank() }?.let { return it }
        }
        node = node.previousElementSibling()
    }
    parent()?.previousElementSibling()
        ?.takeIf { it.tagName().equals("dt", true) }
        ?.text()?.trim()?.takeIf { it.isNotBlank() }
        ?.let { return it }
    val siblings = parent()?.select("dt").orEmpty()
    return siblings.singleOrNull()?.text()?.trim()?.takeIf { it.isNotBlank() }
}
