package com.blinkbox.tv.data

import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.TvBoxConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 一个精简的 TVBox Web API（type 0/1）客户端。
 * 只依赖标准接口 ac=home / ac=category / ac=detail / ac=video，抓不到时回退到演示数据。
 */
class TvBoxApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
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

    suspend fun fetchConfig(url: String): TvBoxConfig = withContext(Dispatchers.IO) {
        require(url.isNotBlank()) { "请先填写配置地址" }
        ConfigParser.parse(get(url), url)
    }

    suspend fun home(site: SiteConfig): HomeFeed = withContext(Dispatchers.IO) {
        if (site.isDemo) return@withContext DemoData.home()
        runCatching {
            val raw = get(apiUrl(site, "home", "ac=home"))
            val root = json.parseToJsonElement(raw).jsonObject
            val categories = root.array("class").orEmpty().mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj.str("type_id", "typeId") ?: return@mapNotNull null
                val name = obj.str("type_name", "typeName") ?: id
                Category(id, name)
            }
            val items = root.array("list").orEmpty().mapNotNull { it.toItem(site) }
            val grouped = items.groupBy { it.typeName ?: "推荐" }
            val sections = grouped.map { (title, list) -> FeedSection(title, list) }
            HomeFeed(
                siteKey = site.key,
                siteName = site.name,
                categories = categories,
                sections = sections,
                banner = items.firstOrNull(),
            )
        }.getOrElse {
            DemoData.home(siteKey = site.key, siteName = site.name)
        }
    }

    suspend fun category(site: SiteConfig, typeId: String, page: Int = 1): List<MediaItem> =
        withContext(Dispatchers.IO) {
            if (site.isDemo) return@withContext DemoData.category(typeId, page)
            runCatching {
                val raw = get(apiUrl(site, "category", "ac=category&t=$typeId&pg=$page"))
                val root = json.parseToJsonElement(raw).jsonObject
                root.array("list").orEmpty().mapNotNull { it.toItem(site) }
            }.getOrElse { DemoData.category(typeId, page) }
        }

    suspend fun detail(site: SiteConfig, id: String): MediaDetail = withContext(Dispatchers.IO) {
        if (site.isDemo) return@withContext DemoData.detail(id)
        runCatching {
            val raw = get(apiUrl(site, "detail", "ac=detail&ids=$id"))
            val root = json.parseToJsonElement(raw).jsonObject
            val obj = root.array("list").orEmpty().firstOrNull() as? JsonObject
                ?: return@runCatching DemoData.detail(id)
            val item = obj.toItem(site) ?: return@runCatching DemoData.detail(id)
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
                        episodes += Episode(parts[0].ifBlank { "第${episodes.size + 1}集" }, parts[1], group)
                    }
                }
            }
            MediaDetail(
                item = item,
                content = obj.str("vod_content")?.replace(Regex("<[^>]+>"), ""),
                director = obj.str("vod_director"),
                actors = obj.str("vod_actor"),
                playGroups = groups.distinct(),
                episodes = episodes,
            )
        }.getOrElse { DemoData.detail(id) }
    }

    suspend fun search(site: SiteConfig, keyword: String): List<MediaItem> =
        withContext(Dispatchers.IO) {
            if (site.isDemo) return@withContext DemoData.search(keyword)
            runCatching {
                val encoded = URLEncoder.encode(keyword, "UTF-8")
                val raw = get(apiUrl(site, "search", "ac=video&wd=$encoded&quick=false"))
                val root = json.parseToJsonElement(raw).jsonObject
                root.array("list").orEmpty().mapNotNull { it.toItem(site) }
            }.getOrElse { DemoData.search(keyword) }
        }

    private fun apiUrl(site: SiteConfig, action: String, query: String): String {
        val base = site.api
        val joiner = if (base.contains("?")) "&" else "?"
        return "$base$joiner$query"
    }

    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "BlinkBox/1.0 (Android TV)")
            .build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            return response.body?.string().orEmpty()
        }
    }

    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        val value = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
        value.content.takeIf { it.isNotBlank() && !it.equals("null", true) }
    }

    private fun JsonObject.int(key: String): Int? {
        val value = this[key] as? JsonPrimitive ?: return null
        return value.intOrNull ?: value.content.toIntOrNull()
    }

    private fun JsonElement.toItem(site: SiteConfig): MediaItem? {
        val obj = this as? JsonObject ?: return null
        val id = obj.str("vod_id", "id", "vodId") ?: return null
        val name = obj.str("vod_name", "name") ?: return null
        val typeName = obj.str("type_name", "typeName")
        val remarks = obj.str("vod_remarks", "remarks")
        return MediaItem(
            id = id,
            name = name,
            siteKey = site.key,
            siteName = site.name,
            poster = obj.str("vod_pic", "pic", "vodPic"),
            remarks = remarks,
            year = obj.str("vod_year", "year"),
            area = obj.str("vod_area", "area"),
            typeName = typeName,
            score = obj.str("vod_score", "score"),
            artSeed = (name.hashCode() and 0x7fffffff) % 97,
        )
    }

    @Suppress("unused")
    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
}
