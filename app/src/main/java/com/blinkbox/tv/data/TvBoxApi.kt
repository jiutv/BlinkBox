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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 标准 TVBox Web API（type 0/1）客户端。
 * 支持的接口：ac=flitter 分类、ac=videolist 列表/详情/搜索。
 */
class TvBoxApi {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        allowTrailingComma = true
    }

    suspend fun fetchConfig(url: String): TvBoxConfig? = withContext(Dispatchers.IO) {
        val raw = fetch(url) ?: return@withContext null
        runCatching { ConfigParser.parse(raw, url) }.getOrNull()
    }

    suspend fun home(site: SiteConfig): HomeFeed? = withContext(Dispatchers.IO) {
        val categories = categories(site)
        if (categories.isEmpty()) return@withContext null
        val sections = mutableListOf<FeedSection>()
        categories.take(4).forEach { category ->
            val items = listing(site, category.id, 1).take(14)
            if (items.isNotEmpty()) {
                sections += FeedSection(title = category.name, items = items)
            }
        }
        if (sections.isEmpty()) return@withContext null
        HomeFeed(
            siteKey = site.key,
            siteName = site.name,
            categories = categories,
            sections = sections,
            banner = sections.firstOrNull()?.items?.firstOrNull(),
        )
    }

    suspend fun categories(site: SiteConfig): List<Category> = withContext(Dispatchers.IO) {
        val raw = fetch(buildUrl(site.api, "ac" to "flitter")) ?: return@withContext emptyList()
        val root = runCatching { json.parseToJsonElement(raw).obj() }.getOrNull()
            ?: return@withContext emptyList()
        (root["class"] as? JsonArray)?.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("type_id") ?: obj.str("id") ?: return@mapNotNull null
            val name = obj.str("type_name") ?: obj.str("name") ?: id
            Category(id = id, name = name)
        } ?: emptyList()
    }

    suspend fun listing(site: SiteConfig, categoryId: String, page: Int): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val url = buildUrl(
                site.api,
                "ac" to "videolist",
                "t" to categoryId,
                "pg" to page.toString(),
            ) ?: return@withContext emptyList()
            val raw = fetch(url) ?: return@withContext emptyList()
            val root = runCatching { json.parseToJsonElement(raw).obj() }.getOrNull()
                ?: return@withContext emptyList()
            (root["list"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.toMedia(site) }
                ?: emptyList()
        }

    suspend fun detail(site: SiteConfig, id: String): MediaDetail? = withContext(Dispatchers.IO) {
        val url = buildUrl(site.api, "ac" to "videolist", "ids" to id)
            ?: return@withContext null
        val raw = fetch(url) ?: return@withContext null
        val root = runCatching { json.parseToJsonElement(raw).obj() }.getOrNull()
            ?: return@withContext null
        val obj = (root["list"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: return@withContext null
        val item = obj.toMedia(site) ?: return@withContext null

        val froms = obj.str("vod_play_from")
            ?.split("$$$")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        val urlGroups = obj.str("vod_play_url")?.split("$$$") ?: emptyList()

        val groups = mutableListOf<String>()
        val episodes = mutableListOf<Episode>()
        urlGroups.forEachIndexed { index, groupRaw ->
            val groupName = froms.getOrNull(index)?.takeIf { it.isNotBlank() } ?: "线路${index + 1}"
            val parsed = groupRaw.split("#")
                .mapNotNull { entry ->
                    val parts = entry.split("\$", limit = 2)
                    val epName = parts.getOrNull(0)?.trim().orEmpty()
                    val epUrl = parts.getOrNull(1)?.trim().orEmpty()
                    if (epUrl.isBlank()) null else Episode(
                        name = epName.ifBlank { "第${episodes.size + 1}集" },
                        url = epUrl,
                        group = groupName,
                    )
                }
            if (parsed.isNotEmpty()) {
                groups += groupName
                episodes += parsed
            }
        }

        MediaDetail(
            item = item,
            content = obj.str("vod_content")?.stripHtml(),
            director = obj.str("vod_director"),
            actors = obj.str("vod_actor"),
            playGroups = groups,
            episodes = episodes,
        )
    }

    suspend fun search(site: SiteConfig, keyword: String): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val url = buildUrl(
                site.api,
                "ac" to "videolist",
                "wd" to keyword,
                "pg" to "1",
            ) ?: return@withContext emptyList()
            val raw = fetch(url) ?: return@withContext emptyList()
            val root = runCatching { json.parseToJsonElement(raw).obj() }.getOrNull()
                ?: return@withContext emptyList()
            (root["list"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.toMedia(site) }
                ?: emptyList()
        }

    private fun fetch(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "BlinkBox/1.0 (Android TV)")
                .header("Accept", "application/json, text/plain, */*")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        }.getOrNull()
    }

    private fun buildUrl(base: String, vararg params: Pair<String, String>): String? {
        val parsed = base.toHttpUrlOrNull() ?: return null
        val builder = parsed.newBuilder()
        params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    private fun JsonObject.toMedia(site: SiteConfig): MediaItem? {
        val id = str("vod_id") ?: return null
        val name = str("vod_name") ?: return null
        return MediaItem(
            id = id,
            name = name,
            siteKey = site.key,
            siteName = site.name,
            poster = str("vod_pic"),
            remarks = str("vod_remarks"),
            year = str("vod_year"),
            area = str("vod_area"),
            typeName = str("type_name") ?: str("vod_class"),
            score = str("vod_score"),
            artSeed = (name.hashCode() and 0x7fffffff) % 97,
        )
    }

    private fun kotlinx.serialization.json.JsonElement.obj(): JsonObject = this as JsonObject

    private fun JsonObject.str(key: String): String? {
        val value = this[key] as? JsonPrimitive ?: return null
        val content = value.content
        return content.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun String.stripHtml(): String = replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .trim()
}
