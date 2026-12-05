package com.blinkbox.tv.data

import android.os.Bundle
import android.util.Base64
import com.blinkbox.tv.model.Category
import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.FeedSection
import com.blinkbox.tv.model.FilterGroup
import com.blinkbox.tv.model.FilterValue
import com.blinkbox.tv.model.HomeFeed
import com.blinkbox.tv.model.LiveGroup
import com.blinkbox.tv.model.MediaDetail
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.PlaybackKind
import com.blinkbox.tv.model.PlaybackSource
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.toPlaybackDrm
import com.blinkbox.tv.model.toPlaybackTimeshift
import com.blinkbox.tv.spider.SpiderClient
import com.blinkbox.tv.spider.SpiderProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonObject
import java.net.URLDecoder

/**
 * type 3 Spider 站点的数据入口。
 *
 * 该类只负责：下载 JAR、通过 :spider 进程调用、把返回 JSON 映射成现有 model。
 * 不直接加载任何 JAR 类。
 */
class SpiderRepository(
    private val client: SpiderClient,
    private val jarStore: JarStore,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        allowTrailingComma = true
    }

    suspend fun home(site: SiteConfig): Result<HomeFeed> {
        val raw = call(site, SpiderProtocol.ACTION_HOME) {
            putBoolean(SpiderProtocol.KEY_FILTER, true)
        }.getOrElse { return Result.failure(it) }
        // TVBox/AVBox 的首页推荐列表来自单独的 homeVod()，drpy2 的 home() 只返回分类。
        // 若 homeContent 本身已经带了推荐列表，就不再额外请求一次，省一个来回。
        val hasHomeItems = runCatching {
            root(raw).array("list").orEmpty().isNotEmpty()
        }.getOrDefault(false)
        val vodRaw = if (hasHomeItems) {
            null
        } else {
            call(site, SpiderProtocol.ACTION_HOME_VOD) {}.getOrNull()
        }
        return runCatching { parseHome(site, raw, vodRaw) }
    }

    suspend fun category(
        site: SiteConfig,
        typeId: String,
        page: Int,
        extend: Map<String, String> = emptyMap(),
    ): Result<List<MediaItem>> {
        val extendMap = extend.filterValues { it.isNotBlank() }
        val extendJson = if (extendMap.isEmpty()) {
            "{}"
        } else {
            JsonObject(extendMap.mapValues { (_, value) -> JsonPrimitive(value) }).toString()
        }
        val raw = call(site, SpiderProtocol.ACTION_CATEGORY) {
            putString(SpiderProtocol.KEY_TID, typeId)
            putString(SpiderProtocol.KEY_PAGE, page.toString())
            putBoolean(SpiderProtocol.KEY_FILTER, extendMap.isNotEmpty())
            putString(SpiderProtocol.KEY_EXTEND_MAP, extendJson)
        }.getOrElse { return Result.failure(it) }
        return runCatching {
            root(raw).array("list").orEmpty().mapNotNull { it.toItem(site) }
        }
    }

    suspend fun detail(site: SiteConfig, id: String): Result<MediaDetail> {
        val ids = buildJsonArray { add(JsonPrimitive(id)) }.toString()
        val raw = call(site, SpiderProtocol.ACTION_DETAIL) {
            putString(SpiderProtocol.KEY_IDS, ids)
        }.getOrElse { return Result.failure(it) }
        return runCatching { parseDetail(site, raw, id) }
    }

    suspend fun search(
        site: SiteConfig,
        keyword: String,
        quick: Boolean = false,
    ): Result<List<MediaItem>> {
        val raw = call(site, SpiderProtocol.ACTION_SEARCH) {
            putString(SpiderProtocol.KEY_KEYWORD, keyword)
            putBoolean(SpiderProtocol.KEY_QUICK, quick)
        }.getOrElse { return Result.failure(it) }
        return runCatching {
            root(raw).array("list").orEmpty().mapNotNull { it.toItem(site) }
        }
    }

    suspend fun player(
        site: SiteConfig,
        episode: Episode,
        flags: List<String> = emptyList(),
    ): Result<PlaybackSource> {
        val vip = buildJsonArray { flags.forEach { add(JsonPrimitive(it)) } }.toString()
        val raw = call(site, SpiderProtocol.ACTION_PLAYER) {
            putString(SpiderProtocol.KEY_FLAG, episode.group)
            putString(SpiderProtocol.KEY_URL, episode.url)
            putString(SpiderProtocol.KEY_VIP_FLAGS, vip)
        }.getOrElse { return Result.failure(it) }
        return runCatching {
            val obj = root(raw)
            val headers = UserAgents.resolveHeaders(obj.obj("header")?.headers().orEmpty())
            val rawUrl = obj.str("url", "playUrl", "vod_url")
                ?: error("Spider 没有返回播放地址")
            // JAR 的 webParse() 返回 proxy://go=SuperParse&...，交给主进程 WebView
            parseSuperParse(rawUrl)?.let { (videoUrl, flag) ->
                throw SuperParseRequired(
                    videoUrl = videoUrl,
                    flag = flag,
                    headers = headers,
                    userAgent = obj.str("ua", "userAgent"),
                )
            }
            val url = com.github.catvod.Proxy.normalize(rawUrl)
            val parse = (obj["parse"] as? JsonPrimitive)?.content?.trim()?.toIntOrNull() ?: 0
            if (parse == 1) {
                // parse=1：地址是解析页，需要 WebView 嗅探真实播放地址
                throw WebParseRequired(url, headers, obj.str("ua", "userAgent"))
            }
            PlaybackSource(
                url = url,
                headers = headers,
                kind = if (looksDirect(url) || spiderSaysVideo(site, url)) {
                    PlaybackKind.Direct
                } else {
                    PlaybackKind.Parsed
                },
                drm = obj.toPlaybackDrm(),
                timeshift = obj.toPlaybackTimeshift(),
            )
        }
    }

    /** 对齐 AVBox：只有 JAR 声明 manualVideoCheck 时才调用 isVideoFormat 判定直链。 */
    private suspend fun spiderSaysVideo(site: SiteConfig, url: String): Boolean =
        manualVideoCheck(site) && isVideoFormat(site, url)

    /** 解析 JAR 返回的 `proxy://go=SuperParse&flag=..&url=<base64>`。 */
    private fun parseSuperParse(raw: String): Pair<String, String?>? {
        if (!raw.startsWith("proxy://", ignoreCase = true)) return null
        val params = raw.removePrefix("proxy://").split('&').mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) null else part.substring(0, index) to part.substring(index + 1)
        }.toMap()
        val isSuper = "SuperParse".equals(params["go"], ignoreCase = true) ||
            "SuperParse".equals(params["do"], ignoreCase = true)
        if (!isSuper) return null
        val encoded = params["url"]?.takeIf { it.isNotBlank() } ?: return null
        val text = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)
        val videoUrl = runCatching {
            String(Base64.decode(text, Base64.URL_SAFE or Base64.NO_WRAP))
        }.recoverCatching {
            String(Base64.decode(text, Base64.DEFAULT))
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        return videoUrl to params["flag"]
    }

    /** 把净化后的 m3u8 交给 :spider 进程的 /proxyM3u8 槽位，返回槽位 key。 */
    suspend fun putM3u8(content: String): Result<String> =
        client.callUtility(SpiderProtocol.ACTION_PUT_M3U8) {
            putString(SpiderProtocol.KEY_M3U8_CONTENT, content)
        }.mapCatching { it.trim().ifBlank { error("m3u8 槽位 key 为空") } }

    /** 直播 spider：调用 liveContent 返回 m3u/txt/JSON 文本。 */
    suspend fun live(group: LiveGroup): Result<String> {
        val api = group.spiderApi?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalArgumentException("直播源缺少 api"))
        val site = SiteConfig(
            key = "live:${group.name}:$api",
            name = group.name,
            type = 3,
            api = api,
            ext = group.spiderExt,
            jar = group.spiderJar,
            headers = group.headers,
        )
        return call(site, SpiderProtocol.ACTION_LIVE) {
            putString(SpiderProtocol.KEY_URL, "")
        }
    }

    /** 站点自定义 action 列表/动作入口。 */
    suspend fun action(site: SiteConfig, actionValue: String): Result<String> =
        call(site, SpiderProtocol.ACTION_ACTION) {
            putString(SpiderProtocol.KEY_ACTION_VALUE, actionValue)
        }

    /** JAR 自带的播放地址嗅探判定。 */
    suspend fun isVideoFormat(site: SiteConfig, url: String): Boolean =
        call(site, SpiderProtocol.ACTION_IS_VIDEO) {
            putString(SpiderProtocol.KEY_URL, url)
        }.mapCatching { it.trim().toBoolean() }.getOrDefault(false)

    suspend fun manualVideoCheck(site: SiteConfig): Boolean =
        call(site, SpiderProtocol.ACTION_MANUAL_VIDEO_CHECK) {}
            .mapCatching { it.trim().toBoolean() }
            .getOrDefault(false)

    /** 配置 jxs 的 JSON 解析器，对应 JAR 内 `com.github.catvod.parser.Json<key>`。 */
    suspend fun jsonExt(
        site: SiteConfig,
        key: String,
        jxs: Map<String, String>,
        url: String,
    ): Result<String> = call(site, SpiderProtocol.ACTION_JSON_EXT) {
        putString(SpiderProtocol.KEY_PARSER_KEY, key)
        putString(SpiderProtocol.KEY_JXS, org.json.JSONObject(jxs).toString())
        putString(SpiderProtocol.KEY_URL, url)
    }

    /** 配置 jx 的混合解析器，对应 JAR 内 `com.github.catvod.parser.Mix<key>`。 */
    suspend fun jsonExtMix(
        site: SiteConfig,
        flag: String,
        key: String,
        name: String,
        jxs: Map<String, Map<String, String>>,
        url: String,
    ): Result<String> = call(site, SpiderProtocol.ACTION_JSON_EXT_MIX) {
        putString(SpiderProtocol.KEY_PARSER_KEY, key)
        putString(SpiderProtocol.KEY_MIX_FLAG, flag)
        putString(SpiderProtocol.KEY_NAME, name)
        putString(SpiderProtocol.KEY_JXS, org.json.JSONObject(jxs).toString())
        putString(SpiderProtocol.KEY_URL, url)
    }

    private suspend fun call(
        site: SiteConfig,
        action: String,
        configure: Bundle.() -> Unit,
    ): Result<String> {
        if (!site.isSpider) return Result.failure(IllegalStateException("不是 Spider 站点"))
        if (site.isJsSource) {
            val result = client.call(
                jarPath = site.jar.orEmpty(),
                api = site.api,
                extend = site.ext.orEmpty(),
                action = action,
                configure = {
                    putString(SpiderProtocol.KEY_SITE_KEY, site.key)
                    configure()
                },
                timeoutMs = JS_TIMEOUT_MS,
            )
            result.onFailure {
                Diagnostics.log("spider", "${site.name} JS $action 失败：${it.message}")
            }
            if (result.isSuccess && result.getOrNull().orEmpty().isBlank()) {
                Diagnostics.log("spider", "${site.name} JS $action 返回空数据（脚本内部异常或未实现）")
            }
            return result
        }
        val jar = jarStore.ensure(site).getOrElse {
            Diagnostics.log("spider", "${site.name} JAR 失败：${it.message}")
            return Result.failure(it)
        }
        return client.call(
            jarPath = jar.path,
            sha256 = jar.sha256,
            api = site.api,
            extend = site.ext.orEmpty(),
            action = action,
            configure = configure,
        ).onFailure {
            val msg = it.message.orEmpty()
            when {
                SpiderProtocol.isDisabledMessage(msg) -> {
                    Diagnostics.log("spider", "${site.name} JAR 本次不可用，稍后自动重试 $action")
                }
                SpiderProtocol.isIncompatibleMessage(msg) -> {
                    Diagnostics.log(
                        "spider",
                        "${site.name} JAR 本次加载失败（不做永久熔断，会自动重试）：${msg.take(400)}",
                    )
                }
                else -> {
                    Diagnostics.log("spider", "${site.name} $action 失败：$msg")
                }
            }
        }
    }

    private fun parseHome(site: SiteConfig, raw: String, vodRaw: String?): HomeFeed {
        val root = root(raw)
        val categories = root.array("class").orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("type_id", "typeId") ?: return@mapNotNull null
            Category(id, obj.str("type_name", "typeName") ?: id, parseFilters(root, id))
        }
        val homeItems = root.array("list").orEmpty().mapNotNull { it.toItem(site) }
        val vodItems = vodRaw?.let { homeRaw ->
            runCatching {
                root(homeRaw).array("list").orEmpty().mapNotNull { it.toItem(site) }
            }.getOrDefault(emptyList())
        }.orEmpty()
        val items = (homeItems + vodItems).distinctBy { it.id }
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

    private fun parseFilters(root: JsonObject, typeId: String): List<FilterGroup> {
        // 标准 TVBox 把 filters 挂在 class[].filters；少数源用根级 filters 映射。
        val element = root["filters"] ?: root.array("class").orEmpty()
            .filterIsInstance<JsonObject>()
            .firstOrNull { it.str("type_id") == typeId }
            ?.get("filters")
            ?: return emptyList()
        val groups = when (element) {
            is JsonArray -> element
            is JsonObject -> when (val entry = element[typeId]) {
                is JsonArray -> entry
                is JsonObject -> (entry["value"] as? JsonArray) ?: return emptyList()
                else -> return emptyList()
            }
            else -> return emptyList()
        }
        return groups.mapNotNull { group ->
            val obj = group as? JsonObject ?: return@mapNotNull null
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

    private fun parseDetail(site: SiteConfig, raw: String, fallbackId: String): MediaDetail {
        val root = root(raw)
        val obj = root.array("list").orEmpty().firstOrNull() as? JsonObject
            ?: error("Spider 详情为空")
        val item = obj.toItem(site) ?: MediaItem(
            id = fallbackId,
            name = obj.str("vod_name", "name") ?: fallbackId,
            siteKey = site.key,
            siteName = site.name,
        )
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
        return MediaDetail(
            item = item,
            content = obj.str("vod_content")?.replace(Regex("<[^>]+>"), ""),
            director = obj.str("vod_director"),
            actors = obj.str("vod_actor"),
            playGroups = groups.distinct(),
            episodes = episodes,
        )
    }

    private fun root(raw: String): JsonObject =
        json.parseToJsonElement(raw).jsonObject

    private fun JsonElement.toItem(site: SiteConfig): MediaItem? {
        val obj = this as? JsonObject ?: return null
        val id = obj.str("vod_id", "id", "vodId") ?: return null
        val name = obj.str("vod_name", "name") ?: return null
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
            )?.normalizeImage(site.api),
            remarks = obj.str("vod_remarks", "remarks"),
            year = obj.str("vod_year", "year"),
            area = obj.str("vod_area", "area"),
            typeName = obj.str("type_name", "typeName"),
            score = obj.str("vod_score", "score"),
            artSeed = (name.hashCode() and 0x7fffffff) % 97,
        )
    }

    /** 图片 URL 规范化：补全协议相对/站内相对地址，过滤占位与非法 data: MIME。 */
    private fun String.normalizeImage(api: String = ""): String? {
        val raw = trim()
        if (raw.isBlank()) return null
        val lowered = raw.lowercase()
        if (lowered in INVALID_PIC_PLACEHOLDERS) return null
        if (lowered.startsWith("data:")) {
            if (lowered.startsWith("data:image/")) return raw
            return null
        }
        // 协议相对地址（//img.example.com/a.jpg）补成 https
        if (raw.startsWith("//")) return "https:$raw"
        if (!lowered.startsWith("http://") && !lowered.startsWith("https://") && !lowered.startsWith("file://")) {
            // 站内相对路径：按接口域名补全；补不了才留空让 UI 显示 PosterArt
            if (raw.startsWith("/")) {
                apiOrigin(api)?.let { return it + raw }
            }
            return null
        }
        return raw
    }

    private fun apiOrigin(api: String): String? = runCatching {
        val uri = java.net.URI(api)
        val scheme = uri.scheme ?: return@runCatching null
        val host = uri.host ?: return@runCatching null
        "$scheme://$host"
    }.getOrNull()

    private companion object {
        val INVALID_PIC_PLACEHOLDERS = setOf(
            "null", "none", "无", "暂无", "/", "http://", "https://",
            "http://null", "https://null",
        )

        /** JS 源首次初始化需要下载脚本并建 QuickJS 上下文，给足时间。 */
        const val JS_TIMEOUT_MS = 45_000L
    }

    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        val value = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
        value.content.takeIf { it.isNotBlank() && !it.equals("null", true) }
    }

    private fun JsonObject.headers(): Map<String, String> = buildMap {
        forEach { (key, value) ->
            val text = (value as? JsonPrimitive)?.content ?: return@forEach
            if (key.isNotBlank() && text.isNotBlank()) put(key, text)
        }
    }

    private fun looksDirect(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".m3u8") ||
            path.endsWith(".mp4") ||
            path.endsWith(".flv") ||
            path.endsWith(".mkv") ||
            path.endsWith(".ts") ||
            url.startsWith("rtmp://") ||
            url.startsWith("rtsp://") ||
            url.startsWith("udp://")
    }
}
