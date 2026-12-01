package com.blinkbox.tv.data

import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 一个精简的 TVBox Web API（type 0/1）客户端。
 *
 * 只做网络请求与 JSON 解析，任何失败都以 Result 返回，不再静默回退演示数据。
 */
class TvBoxApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(DohResolver)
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
        val raw = get(apiUrl(site, "ac=home"), site.headers)
        val root = json.parseToJsonElement(raw).jsonObject
        val categories = root.array("class").orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("type_id", "typeId") ?: return@mapNotNull null
            val name = obj.str("type_name", "typeName") ?: id
            Category(id, name)
        }
        val items = root.array("list").orEmpty().mapNotNull { it.toItem(site) }
        val sections = items.groupBy { it.typeName ?: "推荐" }
            .map { (title, list) -> FeedSection(title, list) }
        HomeFeed(
            siteKey = site.key,
            siteName = site.name,
            categories = categories,
            sections = sections,
            banner = items.firstOrNull(),
        )
    }

    suspend fun category(site: SiteConfig, typeId: String, page: Int = 1): Result<List<MediaItem>> {
        val first = runResult { fetchCategory(site, "ac=category&t=$typeId&pg=$page") }
        val firstList = first.getOrNull()
        if (!firstList.isNullOrEmpty()) return Result.success(firstList)
        val second = runResult { fetchCategory(site, "ac=detail&t=$typeId&pg=$page") }
        val secondList = second.getOrNull()
        if (!secondList.isNullOrEmpty()) return Result.success(secondList)
        return when {
            firstList != null -> Result.success(firstList)
            secondList != null -> Result.success(secondList)
            else -> first
        }
    }

    private suspend fun fetchCategory(site: SiteConfig, query: String): List<MediaItem> {
        val raw = get(apiUrl(site, query), site.headers)
        val root = json.parseToJsonElement(raw).jsonObject
        return root.array("list").orEmpty().mapNotNull { it.toItem(site) }
    }

    suspend fun detail(site: SiteConfig, id: String): Result<MediaDetail> = runResult {
        val raw = get(apiUrl(site, "ac=detail&ids=$id"), site.headers)
        val root = json.parseToJsonElement(raw).jsonObject
        val obj = root.array("list").orEmpty().firstOrNull() as? JsonObject
            ?: error("详情为空")
        val item = obj.toItem(site) ?: error("详情缺少片名或 ID")
        val playFrom = obj.str("vod_play_from")?.split("$$$").orEmpty()
        val playUrl = obj.str("vod_play_url")?.split("$$$").orEmpty()
        val groups = mutableListOf<String>()
        val episodes = mutableListOf<Episode>()
        playUrl.forEachIndexed { index, block ->
            val group = playFrom.getOrNull(index) ?: "线路${index + 1}"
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

    suspend fun search(site: SiteConfig, keyword: String): Result<List<MediaItem>> = runResult {
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        val raw = get(apiUrl(site, "ac=video&wd=$encoded&quick=false"), site.headers)
        val root = json.parseToJsonElement(raw).jsonObject
        root.array("list").orEmpty().mapNotNull { it.toItem(site) }
    }

    suspend fun fetchText(url: String, headers: Map<String, String> = emptyMap()): Result<String> =
        runResult { get(url, headers) }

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

    private fun apiUrl(site: SiteConfig, query: String): String {
        val base = site.api
        val joiner = if (base.contains("?")) "&" else "?"
        return "$base$joiner$query"
    }

    private suspend fun get(url: String, headers: Map<String, String> = emptyMap()): String =
        suspendCancellableCoroutine { cont ->
            val host = runCatching { java.net.URI(url).host }.getOrNull() ?: url.take(40)
            Diagnostics.log("http", "GET $host")
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
            headers.forEach { (name, value) -> builder.header(name, value) }
            val call = client.newCall(builder.build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Diagnostics.log("http", "失败 $host：${e.message ?: e.javaClass.simpleName}")
                if (cont.isActive) cont.resumeWith(Result.failure<String>(e))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) {
                            Diagnostics.log("http", "HTTP ${it.code} $host")
                            if (cont.isActive) {
                                cont.resumeWith(Result.failure<String>(IOException("HTTP ${it.code}")))
                            }
                        } else {
                            val body = it.body?.string().orEmpty()
                            if (cont.isActive) cont.resumeWith(Result.success(body))
                        }
                    }
                } catch (error: Throwable) {
                    if (cont.isActive) cont.resumeWith(Result.failure<String>(error))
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
    }
}
