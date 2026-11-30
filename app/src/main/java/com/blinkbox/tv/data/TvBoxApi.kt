package com.blinkbox.tv.data

import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.ParseConfig
import com.blinkbox.tv.model.SiteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/**
 * 面向 TVBox 标准 Web API（type 0/1）的轻量客户端。
 * 只依赖 ac=videolist / ac=detail 两种公开接口，不会执行 spider jar。
 */
class TvBoxApi(private val client: OkHttpClient) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        allowTrailingComma = true
    }

    suspend fun fetchConfig(url: String): Pair<String, com.blinkbox.tv.model.TvBoxConfig> =
        withContext(Dispatchers.IO) {
            val raw = get(url)
            raw to ConfigParser.parse(raw, url)
        }

    suspend fun home(site: SiteConfig): HomeFeed = withContext(Dispatchers.IO) {
        if (site.isDemo) return@withContext DemoData.homeFeed(site)
        val payload = jsonObject(get(buildUrl(site.api, "ac" to "videolist", "pg" to "1")))
        val items = payload.listItems(site)
        val categories = payload.array("class").orEmpty().mapNotNull(::category)
        HomeFeed(
            siteKey = site.key,
            siteName = site.name,
            categories = categories,
            sections = listOfNotNull(
                FeedSection("最新推荐", items).takeIf { it.items.isNotEmpty() }
            ),
            banner = items.firstOrNull(),
        )
    }

    suspend fun category(site: SiteConfig, typeId: String, page: Int): Pair<List<MediaItem>, Boolean> =
        withContext(Dispatchers.IO) {
            if (site.isDemo) return@withContext DemoData.category(typeId) to false
            val payload = jsonObject(
                get(buildUrl(site.api, "ac" to "videolist", "t" to typeId, "pg" to page.toString()))
            )
            val items = payload.listItems(site)
            items to (items.size >= 12)
        }

    suspend fun detail(site: SiteConfig, id: String): MediaDetail? = withContext(Dispatchers.IO) {
        if (site.isDemo) return@withContext DemoData.detail(id)

        val payload = runCatching { jsonObject(get(buildUrl(site.api, "ac" to "detail", "ids" to id))) }
            .getOrNull()
            ?: runCatching { jsonObject(get(buildUrl(site.api, "ac" to "videolist", "ids" to id))) }
                .getOrNull()
            ?: return@withContext null

        val obj = payload.array("list").orEmpty().firstOrNull() as? JsonObject
            ?: return@withContext null
        val item = obj.toMediaItem(site) ?: return@withContext null
        val groups = parsePlayGroups(obj)

        MediaDetail(
            item = item,
            content = obj.string("vod_content", "content")?.stripHtml(),
            director = obj.string("vod_director", "director"),
            actors = obj.string("vod_actor", "actor"),
            playGroups = groups.map { it.first },
            episodes = groups.flatMap { it.second },
        )
    }

    suspend fun search(site: SiteConfig, keyword: String): List<MediaItem> =
        withContext(Dispatchers.IO) {
            if (site.isDemo) return@withContext DemoData.search(site, keyword)
            val payload = runCatching {
                jsonObject(get(buildUrl(site.api, "ac" to "videolist", "wd" to keyword)))
            }.getOrNull() ?: return@withContext emptyList()
            payload.listItems(site)
        }

    suspend fun resolvePlayUrl(raw: String, parses: List<ParseConfig>): String? =
        withContext(Dispatchers.IO) {
            val url = raw.trim()
            if (url.startsWith("http://") || url.startsWith("https://")) return@withContext url
            if (url.startsWith("//")) return@withContext "https:$url"
            if (url.startsWith("magnet:") || url.startsWith("ed2k:")) return@withContext null

            for (parse in parses) {
                val candidate = runCatching { get(buildUrl(parse.url, "url" to url)) }.getOrNull()
                    ?: continue
                val found = runCatching {
                    when (val element = json.parseToJsonElement(candidate)) {
                        is JsonObject -> element.string("url", "playUrl", "data")
                        is JsonPrimitive -> element.content
                        else -> null
                    }?.takeIf { it.startsWith("http") }
                }.getOrNull()
                if (found != null) return@withContext found
            }
            null
        }

    // ---- parsing helpers ----

    private fun parsePlayGroups(obj: JsonObject): List<Pair<String, List<Episode>>> {
        val froms = obj.string("vod_play_from")?.split("$$$")?.map { it.trim() }.orEmpty()
        val urls = obj.string("vod_play_url")?.split("$$$").orEmpty()
        return urls.mapIndexedNotNull { index, raw ->
            val group = froms.getOrNull(index)?.takeIf { it.isNotBlank() } ?: "线路${index + 1}"
            val episodes = raw.split("#").mapIndexedNotNull { epIndex, line ->
                val text = line.trim()
                if (text.isEmpty()) return@mapIndexedNotNull null
                val name = text.substringBefore('$').trim()
                val url = text.substringAfter('$', "").trim()
                if (url.isBlank()) return@mapIndexedNotNull null
                Episode(name.ifBlank { "第${epIndex + 1}集" }, url, group)
            }
            if (episodes.isEmpty()) null else group to episodes
        }
    }

    private fun JsonObject.listItems(site: SiteConfig): List<MediaItem> =
        array("list").orEmpty().mapNotNull { (it as? JsonObject)?.toMediaItem(site) }

    private fun JsonObject.toMediaItem(site: SiteConfig): MediaItem? {
        val id = string("vod_id", "id") ?: return null
        val name = string("vod_name", "name") ?: return null
        return MediaItem(
            id = id,
            name = name,
            siteKey = site.key,
            siteName = site.name,
            poster = string("vod_pic", "pic"),
            remarks = string("vod_remarks", "remarks"),
            year = string("vod_year", "year"),
            area = string("vod_area", "area"),
            typeName = string("type_name", "typeName"),
            score = string("vod_score", "score"),
            artSeed = (id.hashCode() and 0x7fffffff) % 97,
        )
    }

    private fun category(element: JsonElement): Category? {
        val obj = element as? JsonObject ?: return null
        val id = obj.string("type_id", "typeId", "id") ?: return null
        val name = obj.string("type_name", "typeName", "name") ?: id
        return Category(id, name)
    }

    private fun JsonObject.string(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key ->
            (this[key] as? JsonPrimitive)?.content
                ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        }

    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    private fun jsonObject(raw: String): JsonObject =
        json.parseToJsonElement(raw).jsonObject

    private fun buildUrl(base: String, vararg params: Pair<String, String>): String {
        val sb = StringBuilder(base)
        var separator = when {
            !base.contains('?') -> "?"
            base.endsWith("?") || base.endsWith("&") -> ""
            else -> "&"
        }
        params.forEach { (key, value) ->
            sb.append(separator)
            sb.append(key).append('=').append(URLEncoder.encode(value, "UTF-8"))
            separator = "&"
        }
        return sb.toString()
    }

    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13; BlinkBox) AppleWebKit/537.36 " +
                    "Chrome/120.0 Mobile Safari/537.36",
            )
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return response.body?.string().orEmpty()
        }
    }

    private fun String.stripHtml(): String = this
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("\\s+"), " ")
        .trim()
}
