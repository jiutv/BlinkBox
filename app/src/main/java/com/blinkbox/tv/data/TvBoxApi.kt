package com.blinkbox.tv.data

import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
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
 * 演示数据只在 site.isDemo 为 true 时显式返回。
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
        if (site.isDemo) {
            return@runResult DemoData.home(siteKey = site.key, siteName = site.name)
        }
        val raw = get(apiUrl(site, "ac=home"))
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

    suspend fun category(site: SiteConfig, typeId: String, page: Int = 1): Result<List<MediaItem>> = runResult {
        if (site.isDemo) {
            return@runResult DemoData.category(typeId, page)
        }
        val raw = get(apiUrl(site, "ac=category&t=$typeId&pg=$page"))
        val root = json.parseToJsonElement(raw).jsonObject
        root.array("list").orEmpty().mapNotNull { it.toItem(site) }
    }

    suspend fun detail(site: SiteConfig, id: String): Result<MediaDetail> = runResult {
        if (site.isDemo) {
            return@runResult DemoData.detail(id)
        }
        val raw = get(apiUrl(site, "ac=detail&ids=$id"))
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
        if (site.isDemo) {
            return@runResult DemoData.search(keyword)
        }
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        val raw = get(apiUrl(site, "ac=video&wd=$encoded&quick=false"))
        val root = json.parseToJsonElement(raw).jsonObject
        root.array("list").orEmpty().mapNotNull { it.toItem(site) }
    }

    private fun apiUrl(site: SiteConfig, query: String): String {
        val base = site.api
        val joiner = if (base.contains("?")) "&" else "?"
        return "$base$joiner$query"
    }

    private suspend fun get(url: String): String = suspendCancellableCoroutine { cont ->
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWith(Result.failure<String>(e))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) {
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
            poster = obj.str("vod_pic", "pic", "vodPic"),
            remarks = obj.str("vod_remarks", "remarks"),
            year = obj.str("vod_year", "year"),
            area = obj.str("vod_area", "area"),
            typeName = typeName,
            score = obj.str("vod_score", "score"),
            artSeed = (name.hashCode() and 0x7fffffff) % 97,
        )
    }

    private companion object {
        const val USER_AGENT = "BlinkBox/1.1 (Android TV)"
    }
}
