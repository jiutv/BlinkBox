package com.github.tvbox.osc.util

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.io.File
import java.io.StringReader
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 短剧 JSON 数据源：
 * - 支持「接口配置 JSON」：按配置请求列表 / 详情接口，解析成短剧与剧集
 * - 支持「数据 JSON」：直接粘贴包含 dramas 的 JSON，离线展示与播放
 * 复用 [ApkDramaResult] / [ApkDramaItem] / [ApkDramaEpisode] 数据结构。
 */
object DramaJsonSource {
    private const val CONFIG_FILE = "drama_json_config.txt"
    private const val RESULT_FILE = "drama_json_result.json"
    private const val MAX_EPISODES = 500
    private const val MAX_DRAMAS = 500

    /** 内置红果短剧（网页版公开接口）配置 */
    val BUILTIN_HONGGUO_JSON = """
        {
          "name": "红果短剧",
          "api": "https://hongguoduanju.com",
          "list": {
            "url": "/api/home/theater",
            "method": "GET",
            "params": { "kind": "drama", "category": "", "sort": "hot", "page": "{page}", "count": 50 }
          },
          "listPath": "sections.0.videos",
          "fields": {
            "id": "series_id",
            "title": "series_name",
            "cover": "series_cover",
            "note": "episode_right_text",
            "category": "tags.0",
            "episodes": "vid_list"
          },
          "episode": { "id": "id" },
          "play": {
            "url": "/api/video/protected/fallback-play-info",
            "method": "POST",
            "body": { "item_id": "{id}", "force_refresh": false },
            "urlPath": "main_url"
          }
        }
    """.trimIndent()

    private val gson = Gson()
    private val cacheGson: Gson = GsonBuilder().create()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    data class Config(
        val name: String = "JSON短剧",
        val baseUrl: String = "",
        val headers: Map<String, String> = emptyMap(),
        val categories: List<String> = emptyList(),
        val listUrl: String = "",
        val listMethod: String = "GET",
        val listParams: Map<String, String> = emptyMap(),
        val listBody: String? = null,
        val contentType: String = "json",
        val listPath: String = "",
        val fieldId: String = "id",
        val fieldTitle: String = "title",
        val fieldCover: String = "cover",
        val fieldCategory: String = "category",
        val fieldNote: String = "note",
        val fieldEpisodes: String = "",
        val fieldUrl: String = "",
        val epUrl: String = "",
        val epName: String = "",
        val epIndex: String = "",
        val epId: String = "id",
        val playUrl: String = "",
        val playMethod: String = "GET",
        val playParams: Map<String, String> = emptyMap(),
        val playBody: String? = null,
        val playUrlPath: String = "",
        val detailUrl: String = "",
        val detailMethod: String = "GET",
        val detailParams: Map<String, String> = emptyMap(),
        val detailBody: String? = null,
        val detailEpisodesPath: String = "",
        val rawRoot: JsonElement? = null
    )

    private val TITLE_DEFAULTS = listOf(
        "title", "name", "dramaName", "drama_name", "shortName", "short_name",
        "bookName", "book_name", "vodName", "vod_name", "playName", "play_name",
        "seriesName", "series_name", "showName", "show_name"
    )
    private val COVER_DEFAULTS = listOf(
        "cover", "pic", "poster", "coverUrl", "cover_url", "coverImg", "cover_img",
        "picUrl", "pic_url", "imgUrl", "img_url", "imageUrl", "image_url",
        "verticalCover", "vertical_cover", "horizontalCover", "horizontal_cover",
        "thumb", "thumbnail", "image", "img"
    )
    private val ID_DEFAULTS = listOf(
        "id", "dramaId", "drama_id", "bookId", "book_id", "shortId", "short_id",
        "vid", "vodId", "vod_id", "playletId", "playlet_id", "seriesId", "series_id"
    )
    private val CATEGORY_DEFAULTS = listOf(
        "category", "categoryName", "category_name", "typeName", "type_name",
        "channelName", "channel_name", "groupName", "group_name", "type"
    )
    private val NOTE_DEFAULTS = listOf(
        "note", "remark", "episodeCount", "episode_count", "totalEpisodes",
        "total_episodes", "total", "status", "desc", "description", "subtitle"
    )
    private val EPISODES_DEFAULTS = listOf(
        "episodes", "episodeList", "episode_list", "episodeList", "chapters",
        "chapterList", "chapter_list", "playList", "play_list", "videoList",
        "video_list", "urls", "urlList", "url_list", "episodeUrls", "episode_urls",
        "list"
    )
    private val EP_URL_DEFAULTS = listOf(
        "url", "playUrl", "play_url", "videoUrl", "video_url", "vodUrl", "vod_url",
        "playAddr", "play_addr", "src", "streamUrl", "stream_url", "m3u8",
        "link", "address", "fileUrl", "file_url", "path", "mediaUrl", "media_url"
    )
    private val EP_NAME_DEFAULTS = listOf(
        "name", "title", "episodeName", "episode_name", "episodeTitle", "episode_title",
        "epName", "ep_name", "chapterName", "chapter_name", "num"
    )
    private val EP_INDEX_DEFAULTS = listOf(
        "index", "epIndex", "ep_index", "epNum", "ep_num", "episode", "episodeIndex",
        "episode_index", "order", "sort", "num"
    )
    private val EP_ID_DEFAULTS = listOf(
        "id", "vid", "item_id", "itemId", "vid_id", "episodeId", "episode_id",
        "videoId", "video_id", "chapterId", "chapter_id", "episode"
    )
    private val PLAY_URL_KEYS = listOf(
        "main_url", "mainUrl", "play_url", "playUrl", "video_url", "videoUrl",
        "url", "play_addr", "playAddr", "src", "m3u8", "address"
    )
    private val EP_KEYS = listOf(
        "episodes", "episodeList", "episode_list", "chapters", "chapterList",
        "chapter_list", "playList", "play_list", "videoList", "video_list",
        "urls", "urlList", "url_list", "episodeUrls", "episode_urls", "list", "data"
    )

    // ================= 配置解析 =================

    fun parseConfig(jsonText: String): Config {
        val root = parseLoose(jsonText)
            ?: throw ApkParseException("JSON 格式不正确，请检查括号与逗号")
        if (root.isJsonArray) {
            // 顶层直接是短剧数组的数据模式
            if (root.asJsonArray.size() == 0) throw ApkParseException("JSON 列表为空")
            return Config(name = "JSON短剧", rawRoot = root)
        }
        if (!root.isJsonObject) throw ApkParseException("JSON 顶层需要是一个对象 { ... }")
        val obj = root.asJsonObject

        val headersObj = obj.get("headers")?.takeIf { it.isJsonObject }?.asJsonObject
        val headers = LinkedHashMap<String, String>()
        headersObj?.entrySet()?.forEach { (k, v) ->
            if (v.isJsonPrimitive) headers[k] = v.asString
        }
        obj.get("header")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { (k, v) ->
            if (v.isJsonPrimitive) headers[k] = v.asString
        }
        optStr(obj, "ua", "userAgent")?.takeIf { it.isNotEmpty() }?.let { headers["User-Agent"] = it }

        val listObj = obj.get("list")?.takeIf { it.isJsonObject }?.asJsonObject
        val detailObj = obj.get("detail")?.takeIf { it.isJsonObject }?.asJsonObject
        val playObj = obj.get("play")?.takeIf { it.isJsonObject }?.asJsonObject
        val fieldsObj = obj.get("fields")?.takeIf { it.isJsonObject }?.asJsonObject
        val epObj = obj.get("episode")?.takeIf { it.isJsonObject }?.asJsonObject
            ?: obj.get("episodeFields")?.takeIf { it.isJsonObject }?.asJsonObject

        val baseUrl = optStr(obj, "api", "baseUrl", "base_url", "base", "host")
            .ifEmpty { optStr(listObj, "baseUrl", "base") }

        val listUrl = optStr(listObj, "url", "api", "path", "endpoint")
            .ifEmpty { optStr(obj, "listUrl", "list_url", "listApi", "list_api") }
        val listMethod = optStr(listObj, "method").ifEmpty { optStr(obj, "listMethod") }.ifEmpty { "GET" }.uppercase(Locale.ROOT)
        val listParams = parseMap(listObj?.get("params")) + parseMap(obj.get("params"))
        val listBody = bodyToString(listObj?.get("body") ?: obj.get("body"))
        val contentType = optStr(listObj, "contentType", "type").ifEmpty { optStr(obj, "contentType") }.ifEmpty { "json" }.lowercase(Locale.ROOT)

        val detailUrl = optStr(detailObj, "url", "api", "path", "endpoint")
            .ifEmpty { optStr(obj, "detailUrl", "detail_url", "detailApi") }
        val detailMethod = optStr(detailObj, "method").ifEmpty { optStr(obj, "detailMethod") }.ifEmpty { "GET" }.uppercase(Locale.ROOT)
        val detailParams = parseMap(detailObj?.get("params"))
        val detailBody = bodyToString(detailObj?.get("body"))

        val categories = parseCategories(obj.get("categories"))

        val fieldId = optStr(fieldsObj, "id", "dramaId", "drama_id")
            .ifEmpty { optStr(obj, "idField", "id_field") }
            .ifEmpty { "id" }
        val fieldTitle = optStr(fieldsObj, "title", "name")
            .ifEmpty { optStr(obj, "titleField", "title_field") }
            .ifEmpty { "title" }
        val fieldCover = optStr(fieldsObj, "cover", "pic", "poster")
            .ifEmpty { optStr(obj, "coverField", "cover_field") }
            .ifEmpty { "cover" }
        val fieldCategory = optStr(fieldsObj, "category", "type")
            .ifEmpty { optStr(obj, "categoryField", "category_field") }
            .ifEmpty { "category" }
        val fieldNote = optStr(fieldsObj, "note", "remark")
            .ifEmpty { optStr(obj, "noteField", "note_field") }
            .ifEmpty { "note" }
        val fieldEpisodes = optStr(fieldsObj, "episodes", "episodeList", "episode_list", "chapters")
            .ifEmpty { optStr(obj, "episodesField", "episodes_field", "episodesPath", "episodes_path") }
        val fieldUrl = optStr(fieldsObj, "url", "playUrl", "play_url")
            .ifEmpty { optStr(obj, "urlField", "url_field") }

        val epUrl = optStr(epObj, "url", "playUrl", "play_url")
            .ifEmpty { optStr(obj, "episodeUrl", "episode_url", "epUrl") }
            .ifEmpty { optStr(fieldsObj, "episodeUrl", "episode_url", "epUrl") }
        val epName = optStr(epObj, "name", "title")
            .ifEmpty { optStr(obj, "episodeName", "episode_name", "epName") }
            .ifEmpty { optStr(fieldsObj, "episodeName", "episode_name", "epName") }
        val epIndex = optStr(epObj, "index", "num")
            .ifEmpty { optStr(obj, "episodeIndex", "episode_index", "epIndex") }
            .ifEmpty { optStr(fieldsObj, "episodeIndex", "episode_index", "epIndex") }
        val epId = optStr(epObj, "id", "vid", "itemId", "item_id")
            .ifEmpty { optStr(obj, "episodeIdField", "episode_id_field") }
            .ifEmpty { "id" }

        val playUrl = optStr(playObj, "url", "api", "endpoint")
            .ifEmpty { optStr(obj, "playUrl", "play_url", "playApi", "play_api") }
        val parsedPlayBody = bodyToString(playObj?.get("body"))
        val playMethod = optStr(playObj, "method").ifEmpty { optStr(obj, "playMethod") }
            .ifEmpty { if (parsedPlayBody != null) "POST" else "GET" }
            .uppercase(Locale.ROOT)
        val playParams = parseMap(playObj?.get("params"))
        val playUrlPath = optStr(playObj, "urlPath", "url_path", "resultPath", "result_path", "urlField", "url_field")

        val listPath = optStr(obj, "listPath", "list_path", "dataPath", "data_path")
            .ifEmpty { optStr(listObj, "listPath", "list_path", "dataPath", "data_path") }
        val detailEpisodesPath = optStr(detailObj, "episodesPath", "episodes_path", "listPath", "dataPath")
            .ifEmpty { optStr(obj, "detailEpisodesPath", "detail_episodes_path") }

        val name = optStr(obj, "name", "title").ifEmpty { "JSON短剧" }

        val isApiMode = listUrl.isNotEmpty()
        val rootForData = if (isApiMode) null else root

        if (!isApiMode) {
            // 数据模式：至少要能找到一个短剧数组
            val arr = findDramaArray(root, "", fieldTitle, fieldCover, fieldId)
            if (arr == null || arr.size() == 0) {
                throw ApkParseException("JSON 中未找到短剧数据：请填写 list.url 接口，或提供 dramas 数组")
            }
        }

        return Config(
            name = name,
            baseUrl = normalizeBase(baseUrl),
            headers = headers,
            categories = categories,
            listUrl = listUrl,
            listMethod = listMethod,
            listParams = listParams,
            listBody = listBody,
            contentType = contentType,
            listPath = listPath,
            fieldId = fieldId,
            fieldTitle = fieldTitle,
            fieldCover = fieldCover,
            fieldCategory = fieldCategory,
            fieldNote = fieldNote,
            fieldEpisodes = fieldEpisodes,
            fieldUrl = fieldUrl,
            epUrl = epUrl,
            epName = epName,
            epIndex = epIndex,
            epId = epId,
            playUrl = playUrl,
            playMethod = playMethod,
            playParams = playParams,
            playBody = parsedPlayBody,
            playUrlPath = playUrlPath,
            detailUrl = detailUrl,
            detailMethod = detailMethod,
            detailParams = detailParams,
            detailBody = detailBody,
            detailEpisodesPath = detailEpisodesPath,
            rawRoot = rootForData
        )
    }

    private fun normalizeBase(base: String): String {
        val b = base.trim()
        if (b.isEmpty()) return ""
        if (!b.startsWith("http://", true) && !b.startsWith("https://", true)) return "https://$b"
        return b.trimEnd('/')
    }

    private fun parseCategories(element: JsonElement?): List<String> {
        if (element == null || !element.isJsonArray) return emptyList()
        val out = LinkedHashSet<String>()
        for (item in element.asJsonArray) {
            if (item.isJsonPrimitive && item.asJsonPrimitive.isString) {
                val s = item.asString.trim()
                if (s.isNotEmpty()) out.add(s)
            } else if (item.isJsonObject) {
                val n = optStr(item.asJsonObject, "name", "title", "label", "categoryName")
                if (n.isNotEmpty()) out.add(n)
            }
        }
        return out.toList()
    }

    private fun parseMap(element: JsonElement?): Map<String, String> {
        if (element == null || !element.isJsonObject) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((k, v) in element.asJsonObject.entrySet()) {
            if (v.isJsonPrimitive) {
                out[k] = v.asString
            } else if (!v.isJsonNull) {
                out[k] = v.toString()
            }
        }
        return out
    }

    private fun bodyToString(element: JsonElement?): String? {
        if (element == null || element.isJsonNull) return null
        if (element.isJsonPrimitive) return element.asString
        return element.toString()
    }

    // ================= 加载 =================

    /** 解析 JSON 并返回短剧结果；接口模式会立刻请求一次列表接口 */
    suspend fun load(jsonText: String, category: String = "全部"): ParsedSource = withContext(Dispatchers.IO) {
        val config = parseConfig(jsonText)
        val result = fetchList(config, category)
        ParsedSource(config, result)
    }

    data class ParsedSource(val config: Config, val result: ApkDramaResult)

    /** 按配置拉取短剧列表 */
    suspend fun fetchList(config: Config, category: String = "全部"): ApkDramaResult = withContext(Dispatchers.IO) {
        val root: JsonElement
        var effectiveBase = config.baseUrl
        if (config.listUrl.isEmpty() && config.rawRoot != null) {
            root = config.rawRoot
        } else {
            val vars = mapOf(
                "page" to "1",
                "category" to if (category == "全部") "" else category,
                "categoryId" to if (category == "全部") "" else category,
                "keyword" to ""
            )
            val requestUrl = buildUrl(config.baseUrl, config.listUrl, vars)
            if (effectiveBase.isEmpty()) effectiveBase = originOf(requestUrl)
            val text = executeRequest(
                config, requestUrl, config.listMethod, config.listParams,
                config.contentType, config.listBody, vars
            )
            root = parseLoose(text) ?: throw ApkParseException("列表接口返回格式不正确（不是 JSON）")
        }

        val arr = findDramaArray(root, config.listPath, config.fieldTitle, config.fieldCover, config.fieldId)
            ?: throw ApkParseException("未在返回数据中找到短剧列表，请检查 listPath 配置")
        val dramas = ArrayList<ApkDramaItem>()
        val categorySet = LinkedHashSet<String>()
        var index = 0
        for (item in arr) {
            if (!item.isJsonObject) continue
            val obj = item.asJsonObject
            val title = pickStr(obj, config.fieldTitle, TITLE_DEFAULTS)
            if (title.isEmpty()) continue
            val coverRaw = pickStr(obj, config.fieldCover, COVER_DEFAULTS)
            val cover = resolveUrl(effectiveBase, coverRaw)
            val id = pickScalar(obj, config.fieldId, ID_DEFAULTS).ifEmpty { "json_${index}_${title.hashCode()}" }
            val cat = pickStr(obj, config.fieldCategory, CATEGORY_DEFAULTS)
                .ifEmpty { if (category == "全部") "" else category }
            val note = pickStr(obj, config.fieldNote, NOTE_DEFAULTS)
            if (cat.isNotEmpty()) categorySet.add(cat)

            val episodes = parseItemEpisodes(obj, config, effectiveBase)
            dramas.add(
                ApkDramaItem(
                    id = id,
                    title = title,
                    cover = cover,
                    category = cat,
                    note = note,
                    episodes = episodes
                )
            )
            index++
            if (dramas.size >= MAX_DRAMAS) break
        }
        if (dramas.isEmpty()) {
            throw ApkParseException("短剧列表为空，请检查字段配置（title / cover / episodes 等）")
        }
        val categories = LinkedHashSet<String>()
        categories.add("全部")
        if (config.categories.isNotEmpty()) {
            config.categories.forEach { if (it != "全部") categories.add(it) }
        }
        categorySet.forEach { categories.add(it) }
        ApkDramaResult(
            source = config.name,
            api = config.listUrl.ifEmpty { "json-data" },
            createdAt = System.currentTimeMillis(),
            categories = categories.toList(),
            dramas = dramas
        )
    }

    /** 列表项自带剧集时直接解析；如果有直达 url 字段也作为单集 */
    private fun parseItemEpisodes(obj: JsonObject, config: Config, base: String): List<ApkDramaEpisode> {
        val out = ArrayList<ApkDramaEpisode>()
        // 1) 配置了 episodes 字段路径
        if (config.fieldEpisodes.isNotEmpty()) {
            val node = resolvePath(obj, config.fieldEpisodes)
            if (node != null) out.addAll(parseEpisodes(node, config, base))
        }
        // 2) 自动查找常见剧集字段
        if (out.isEmpty()) {
            for (key in EPISODES_DEFAULTS) {
                val node = obj.get(key) ?: continue
                val eps = parseEpisodes(node, config, base)
                if (eps.isNotEmpty()) {
                    out.addAll(eps)
                    break
                }
            }
        }
        // 3) 配置了单集 url 字段
        if (out.isEmpty() && config.fieldUrl.isNotEmpty()) {
            val raw = pickStr(obj, config.fieldUrl, EP_URL_DEFAULTS)
            val url = resolveUrl(base, raw)
            if (looksPlayableUrl(url)) {
                out.add(ApkDramaEpisode(1, "第1集", url))
            }
        }
        return out.take(MAX_EPISODES)
    }

    /** 点击暂无剧集的短剧时，用 detail 配置拉取剧集 */
    suspend fun loadEpisodes(config: Config, drama: ApkDramaItem): List<ApkDramaEpisode> = withContext(Dispatchers.IO) {
        if (drama.episodes.isNotEmpty()) return@withContext drama.episodes
        if (config.detailUrl.isEmpty()) {
            throw ApkParseException("该短剧没有播放地址，JSON 中也未配置 detail.url")
        }
        val vars = mapOf(
            "id" to drama.id,
            "dramaId" to drama.id,
            "bookId" to drama.id,
            "vid" to drama.id,
            "title" to drama.title
        )
        val requestUrl = buildUrl(config.baseUrl, config.detailUrl, vars)
        val base = config.baseUrl.ifEmpty { originOf(requestUrl) }
        val text = executeRequest(
            config, requestUrl, config.detailMethod, config.detailParams,
            config.contentType, config.detailBody, vars
        )
        val root = parseLoose(text) ?: throw ApkParseException("详情接口返回格式不正确（不是 JSON）")
        val node = if (config.detailEpisodesPath.isNotEmpty()) {
            resolvePath(root, config.detailEpisodesPath)
        } else {
            findEpisodesNode(root, config, base)
        } ?: throw ApkParseException("详情接口中未找到剧集数组，请检查 detailEpisodesPath 配置")
        val eps = parseEpisodes(node, config, base)
        if (eps.isEmpty()) throw ApkParseException("详情接口未解析到可播放地址，请检查 episode.url 字段配置")
        eps
    }

    /** 读取红果详情页 SSR 数据里的可播放剧集（网页版仅开放少量试看集） */
    suspend fun loadHongguoDetailEpisodes(seriesId: String): List<ApkDramaEpisode> = withContext(Dispatchers.IO) {
        val id = seriesId.trim()
        if (id.isEmpty()) return@withContext emptyList()
        try {
            val req = Request.Builder()
                .url("https://hongguoduanju.com/detail?series_id=$id")
                .header("User-Agent", mobileUa())
                .header("Accept", "text/html,application/xhtml+xml")
                .build()
            val html = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                resp.body()?.string().orEmpty()
            }
            val marker = "_ROUTER_DATA = "
            val idx = html.indexOf(marker)
            if (idx < 0) return@withContext emptyList()
            val reader = JsonReader(StringReader(html.substring(idx + marker.length)))
            val root = JsonParser.parseReader(reader)
            val loader = root.asJsonObject.getAsJsonObject("loaderData") ?: return@withContext emptyList()
            val page = loader.getAsJsonObject("detail_page") ?: return@withContext emptyList()
            val detail = page.getAsJsonObject("seriesDetail") ?: return@withContext emptyList()
            val vids = detail.getAsJsonArray("vid_list") ?: return@withContext emptyList()
            val out = ArrayList<ApkDramaEpisode>()
            var seq = 1
            for (v in vids) {
                if (!v.isJsonPrimitive || !v.asJsonPrimitive.isString) continue
                val vid = v.asString.trim()
                if (vid.isEmpty()) continue
                out.add(ApkDramaEpisode(seq, "第${seq}集", "playid:$vid"))
                seq++
            }
            out
        } catch (ignored: Throwable) {
            emptyList()
        }
    }

    /** 通过 play 接口把剧集 ID 换成真实播放地址 */
    suspend fun resolvePlayUrl(config: Config, episodeRef: String): String = withContext(Dispatchers.IO) {
        if (config.playUrl.isEmpty()) throw ApkParseException("JSON 未配置 play.url")
        val ref = episodeRef.trim()
        if (ref.isEmpty()) throw ApkParseException("剧集 ID 为空")
        val vars = mapOf(
            "id" to ref,
            "vid" to ref,
            "itemId" to ref,
            "item_id" to ref,
            "episodeId" to ref,
            "episode_id" to ref,
            "episode" to ref
        )
        val requestUrl = buildUrl(config.baseUrl, config.playUrl, vars)
        val base = config.baseUrl.ifEmpty { originOf(requestUrl) }
        val text = executeRequest(
            config, requestUrl, config.playMethod, config.playParams,
            config.contentType, config.playBody, vars
        )
        val root = parseLoose(text) ?: throw ApkParseException("播放接口返回格式不正确（不是 JSON）")
        val node = if (config.playUrlPath.isNotEmpty()) resolvePath(root, config.playUrlPath) else findPlayUrlNode(root)
        val raw = scalarString(node)
        val url = resolveUrl(base, raw)
        if (!looksPlayableUrl(url)) {
            val msg = errorMessage(text)
            throw ApkParseException(
                if (msg.isNotEmpty()) "播放接口未返回可用地址：$msg"
                else "播放接口未返回可用地址，请检查 play.urlPath 配置"
            )
        }
        url
    }

    private fun scalarString(element: JsonElement?): String {
        if (element == null || element.isJsonNull) return ""
        if (element.isJsonPrimitive) {
            val p = element.asJsonPrimitive
            if (p.isString || p.isNumber) return p.asString.trim()
        }
        if (element.isJsonArray) {
            for (item in element.asJsonArray) {
                val s = scalarString(item)
                if (s.isNotEmpty()) return s
            }
        }
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            for (key in PLAY_URL_KEYS) {
                val v = obj.get(key) ?: continue
                val s = scalarString(v)
                if (s.isNotEmpty()) return s
            }
        }
        return ""
    }

    private fun findPlayUrlNode(root: JsonElement): JsonElement? {
        fun walk(element: JsonElement, depth: Int): JsonElement? {
            if (depth > 5) return null
            if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
                val s = element.asString.trim()
                if (s.length >= 4 && (s.startsWith("{") || s.startsWith("["))) {
                    parseLoose(s)?.let { return walk(it, depth + 1) }
                }
                return null
            }
            if (element.isJsonObject) {
                val obj = element.asJsonObject
                for (key in PLAY_URL_KEYS) {
                    val v = obj.get(key) ?: continue
                    val s = scalarString(v)
                    if (looksPlayableUrl(s) || s.startsWith("http") || s.startsWith("//")) return v
                }
                for ((_, v) in obj.entrySet()) {
                    walk(v, depth + 1)?.let { return it }
                }
            } else if (element.isJsonArray) {
                for (item in element.asJsonArray) {
                    walk(item, depth + 1)?.let { return it }
                }
            }
            return null
        }
        return walk(root, 0)
    }

    private fun findEpisodesNode(root: JsonElement, config: Config, base: String): JsonElement? {
        fun walk(element: JsonElement, depth: Int): JsonElement? {
            if (depth > 6) return null
            if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
                val s = element.asString.trim()
                if (s.length >= 4 && (s.startsWith("{") || s.startsWith("["))) {
                    parseLoose(s)?.let { return walk(it, depth + 1) }
                }
                return null
            }
            if (element.isJsonArray) {
                if (parseEpisodes(element, config, base).isNotEmpty()) return element
                for (item in element.asJsonArray) {
                    walk(item, depth + 1)?.let { return it }
                }
                return null
            }
            if (element.isJsonObject) {
                val obj = element.asJsonObject
                for (key in EP_KEYS) {
                    val v = obj.get(key) ?: continue
                    if (parseEpisodes(v, config, base).isNotEmpty()) return v
                }
                for ((_, v) in obj.entrySet()) {
                    walk(v, depth + 1)?.let { return it }
                }
            }
            return null
        }
        return walk(root, 0)
    }

    private fun parseEpisodes(value: JsonElement, config: Config, base: String): List<ApkDramaEpisode> {
        val out = ArrayList<ApkDramaEpisode>()
        if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
            val s = value.asString.trim()
            if (s.length >= 4 && (s.startsWith("[") || s.startsWith("{"))) {
                parseLoose(s)?.let { return parseEpisodes(it, config, base) }
            }
            return out
        }
        if (value.isJsonArray) {
            var seq = 1
            for (item in value.asJsonArray) {
                val ep = parseEpisodeItem(item, config, base, seq)
                if (ep != null) {
                    out.add(ep)
                    seq++
                }
                if (out.size >= MAX_EPISODES) break
            }
            return out
        }
        if (value.isJsonObject) {
            val obj = value.asJsonObject
            // 可能是包裹层，优先找内部剧集数组
            for (key in EP_KEYS) {
                val v = obj.get(key) ?: continue
                if (v.isJsonArray || v.isJsonObject) {
                    val inner = parseEpisodes(v, config, base)
                    if (inner.isNotEmpty()) return inner
                }
            }
            // {"1":"url","2":"url"} 或 {"1":{...},"2":{...}}
            var seq = 1
            for ((epKey, item) in obj.entrySet()) {
                val raw = if (item.isJsonPrimitive && item.asJsonPrimitive.isString) item.asString.trim() else null
                if (raw != null) {
                    val url = resolveUrl(base, raw)
                    if (looksPlayableUrl(url)) {
                        out.add(ApkDramaEpisode(seq, "第${epKey}集", url))
                        seq++
                    } else if (config.playUrl.isNotEmpty() && looksEpisodeRef(raw)) {
                        out.add(ApkDramaEpisode(seq, "第${epKey}集", "playid:$raw"))
                        seq++
                    }
                } else if (item.isJsonObject) {
                    val ep = parseEpisodeItem(item, config, base, seq)
                    if (ep != null) {
                        out.add(ep.copy(name = ep.name.ifEmpty { "第${epKey}集" }))
                        seq++
                    }
                }
                if (out.size >= MAX_EPISODES) break
            }
        }
        return out
    }

    private fun looksEpisodeRef(raw: String): Boolean {
        val r = raw.trim()
        if (r.isEmpty() || r.length > 120) return false
        if (r.contains("/") || r.contains(" ") || r.contains("{") || r.contains("}")) return false
        if (r.startsWith("http", true)) return false
        return r.length >= 4
    }

    private fun parseEpisodeItem(item: JsonElement, config: Config, base: String, seq: Int): ApkDramaEpisode? {
        if (item.isJsonPrimitive && item.asJsonPrimitive.isString) {
            val raw = item.asString.trim()
            val url = resolveUrl(base, raw)
            if (looksPlayableUrl(url)) return ApkDramaEpisode(seq, "第${seq}集", url)
            if (config.playUrl.isNotEmpty() && looksEpisodeRef(raw)) {
                return ApkDramaEpisode(seq, "第${seq}集", "playid:$raw")
            }
            return null
        }
        if (!item.isJsonObject) return null
        val obj = item.asJsonObject
        val rawUrl = pickStr(obj, config.epUrl, EP_URL_DEFAULTS)
        val url = resolveUrl(base, rawUrl)
        val name = pickStr(obj, config.epName, EP_NAME_DEFAULTS)
        val idxRaw = pickScalar(obj, config.epIndex, EP_INDEX_DEFAULTS)
        val idx = idxRaw.toIntOrNull()?.takeIf { it > 0 } ?: seq
        if (looksPlayableUrl(url)) {
            return ApkDramaEpisode(idx, name.ifEmpty { "第${idx}集" }, url)
        }
        // 接口只给剧集 ID，播放地址需要走 play 接口换
        if (config.playUrl.isNotEmpty()) {
            val ref = pickScalar(obj, config.epId, EP_ID_DEFAULTS)
            if (ref.isNotEmpty() && looksEpisodeRef(ref)) {
                return ApkDramaEpisode(idx, name.ifEmpty { "第${idx}集" }, "playid:$ref")
            }
        }
        return null
    }

    // ================= HTTP =================

    private fun executeRequest(
        config: Config,
        url: String,
        method: String,
        params: Map<String, String>,
        contentType: String,
        bodyTemplate: String?,
        vars: Map<String, String>
    ): String {
        val resolved = LinkedHashMap<String, String>()
        params.forEach { (k, v) ->
            val value = applyTpl(v, vars)
            if (value.isNotEmpty() || !v.contains("{")) {
                resolved[k] = value
            }
        }
        var finalUrl = url
        val builder = Request.Builder()
            .header("User-Agent", mobileUa())
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
        config.headers.forEach { (k, v) -> builder.header(k, v) }

        val isPost = method.equals("POST", true)
        if (isPost) {
            val mediaType = if (contentType == "form") {
                MediaType.parse("application/x-www-form-urlencoded; charset=utf-8")
            } else {
                MediaType.parse("application/json; charset=utf-8")
            }
            val bodyText: String = if (contentType == "form") {
                resolved.entries.joinToString("&") { (k, v) ->
                    "${enc(k)}=${enc(v)}"
                }
            } else {
                val raw = bodyTemplate ?: ""
                if (raw.isNotEmpty()) {
                    applyTpl(raw, vars)
                } else if (resolved.isNotEmpty()) {
                    val jo = JsonObject()
                    resolved.forEach { (k, v) -> jo.addProperty(k, v) }
                    jo.toString()
                } else {
                    "{}"
                }
            }
            builder.post(RequestBody.create(mediaType, bodyText))
        } else {
            if (resolved.isNotEmpty()) {
                val query = resolved.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
                finalUrl = if (finalUrl.contains("?")) "$finalUrl&$query" else "$finalUrl?$query"
            }
            builder.get()
        }
        builder.url(finalUrl)

        try {
            client.newCall(builder.build()).execute().use { response ->
                val code = response.code()
                val text = response.body()?.string().orEmpty()
                if (!response.isSuccessful) {
                    val msg = errorMessage(text)
                    throw ApkParseException(
                        if (msg.isNotEmpty()) "接口请求失败（HTTP $code）：$msg"
                        else "接口请求失败（HTTP $code）"
                    )
                }
                if (text.isBlank()) throw ApkParseException("接口返回为空")
                return text
            }
        } catch (e: ApkParseException) {
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            throw ApkParseException("接口请求超时，请检查网络后重试")
        } catch (e: java.net.UnknownHostException) {
            throw ApkParseException("网络异常：无法解析接口域名")
        } catch (e: Throwable) {
            throw ApkParseException("网络请求失败：${e.message ?: "未知错误"}")
        }
    }

    private fun enc(s: String): String = try {
        URLEncoder.encode(s, "UTF-8")
    } catch (ignored: Throwable) {
        s
    }

    private fun mobileUa(): String =
        "Mozilla/5.0 (Linux; Android 12; Pixel 5) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    /** 下载 JSON 配置文本（支持把接口地址当 JSON 来源） */
    suspend fun fetchText(url: String): String = withContext(Dispatchers.IO) {
        val link = url.trim()
        if (link.isEmpty()) throw ApkParseException("链接为空")
        if (!link.startsWith("http://", true) && !link.startsWith("https://", true)) {
            throw ApkParseException("链接格式不正确")
        }
        try {
            val req = Request.Builder().url(link).header("User-Agent", mobileUa()).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw ApkParseException("加载失败：HTTP ${resp.code()}")
                resp.body()?.string().orEmpty().ifBlank { throw ApkParseException("链接内容为空") }
            }
        } catch (e: ApkParseException) {
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            throw ApkParseException("加载超时，请检查网络后重试")
        } catch (e: Throwable) {
            throw ApkParseException("加载失败：${e.message ?: "网络异常"}")
        }
    }

    // ================= 字段与 JSON 工具 =================

    private fun buildUrl(base: String, path: String, vars: Map<String, String>): String {
        val p = applyTpl(path.trim(), vars)
        val full = when {
            p.startsWith("http://", true) || p.startsWith("https://", true) -> p
            base.isEmpty() -> p
            p.isEmpty() -> base
            p.startsWith("/") -> base.trimEnd('/') + p
            else -> base.trimEnd('/') + "/" + p
        }
        return full
    }

    private fun originOf(url: String): String {
        return try {
            val u = Uri.parse(url)
            val scheme = u.scheme ?: "https"
            val authority = u.authority ?: return ""
            "$scheme://$authority"
        } catch (ignored: Throwable) {
            ""
        }
    }

    private fun applyTpl(template: String, vars: Map<String, String>): String {
        var out = template
        for ((k, v) in vars) out = out.replace("{$k}", v)
        return out
    }

    private fun parseLoose(text: String): JsonElement? {
        var t = text.trim()
        if (t.isEmpty()) return null
        if (t.startsWith("\uFEFF")) t = t.substring(1).trim()
        if (!t.startsWith("{") && !t.startsWith("[")) {
            val s1 = t.indexOf('{')
            val s2 = t.indexOf('[')
            val starts = listOf(s1, s2).filter { it >= 0 }
            if (starts.isEmpty()) return null
            val start = starts.minOrNull() ?: return null
            val end = maxOf(t.lastIndexOf('}'), t.lastIndexOf(']'))
            if (end <= start) return null
            t = t.substring(start, end + 1)
        }
        return try {
            JsonParser.parseString(t)
        } catch (ignored: Throwable) {
            null
        }
    }

    private fun errorMessage(text: String): String {
        val root = parseLoose(text) ?: return text.trim().take(60)
        if (!root.isJsonObject) return ""
        for (key in listOf("msg", "message", "errmsg", "error", "err", "info", "toast", "tips")) {
            val v = root.asJsonObject.get(key) ?: continue
            if (v.isJsonPrimitive && v.asJsonPrimitive.isString) return v.asString.trim().take(60)
        }
        return ""
    }

    private fun optStr(obj: JsonObject?, vararg keys: String): String {
        if (obj == null) return ""
        for (k in keys) {
            val v = obj.get(k) ?: continue
            if (v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isString || p.isNumber || p.isBoolean) {
                    val s = p.asString.trim()
                    if (s.isNotEmpty()) return s
                }
            }
        }
        val lowerKeys = keys.map { it.lowercase(Locale.ROOT) }
        for ((k, v) in obj.entrySet()) {
            if (k.lowercase(Locale.ROOT) !in lowerKeys) continue
            if (v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isString || p.isNumber || p.isBoolean) {
                    val s = p.asString.trim()
                    if (s.isNotEmpty()) return s
                }
            }
        }
        return ""
    }

    private fun pickStr(obj: JsonObject, primaryPath: String, defaults: List<String>): String {
        if (primaryPath.isNotEmpty()) {
            val direct = pickScalar(obj, primaryPath, emptyList())
            if (direct.isNotEmpty()) return direct
        }
        return pickScalar(obj, "", defaults)
    }

    private fun pickScalar(obj: JsonObject, primaryPath: String, defaults: List<String>): String {
        if (primaryPath.isNotEmpty()) {
            val node = resolvePath(obj, primaryPath)
            if (node != null && node.isJsonPrimitive) {
                val p = node.asJsonPrimitive
                if (p.isString || p.isNumber || p.isBoolean) {
                    val s = p.asString.trim()
                    if (s.isNotEmpty()) return s
                }
            }
        }
        // 直接字段（精确 + 忽略大小写）
        val lowerDefaults = defaults.map { it.lowercase(Locale.ROOT) }
        for (k in defaults) {
            val v = obj.get(k) ?: continue
            if (v.isJsonPrimitive) {
                val s = v.asString.trim()
                if (s.isNotEmpty()) return s
            }
        }
        for ((k, v) in obj.entrySet()) {
            if (k.lowercase(Locale.ROOT) !in lowerDefaults) continue
            if (v.isJsonPrimitive) {
                val s = v.asString.trim()
                if (s.isNotEmpty()) return s
            }
        }
        // 宽松匹配：*title / *name / *cover / *pic / *url 等
        if (defaults === TITLE_DEFAULTS) {
            for ((k, v) in obj.entrySet()) {
                val lk = k.lowercase(Locale.ROOT)
                if ((lk.endsWith("title") || lk.endsWith("name")) &&
                    !lk.contains("icon") && !lk.contains("file") && !lk.contains("pack") &&
                    !lk.contains("url") && v.isJsonPrimitive && v.asJsonPrimitive.isString
                ) {
                    val s = v.asString.trim()
                    if (s.isNotEmpty() && !s.startsWith("http") && s.length <= 120) return s
                }
            }
        }
        if (defaults === COVER_DEFAULTS) {
            for ((k, v) in obj.entrySet()) {
                val lk = k.lowercase(Locale.ROOT)
                if ((lk.contains("cover") || lk.contains("poster") || lk.contains("pic") || lk.contains("img")) &&
                    v.isJsonPrimitive && v.asJsonPrimitive.isString
                ) {
                    val s = v.asString.trim()
                    if (s.startsWith("http") || s.startsWith("/")) return s
                }
            }
        }
        return ""
    }

    private fun resolvePath(root: JsonElement?, path: String): JsonElement? {
        if (root == null) return null
        val p = path.trim()
        if (p.isEmpty()) return root
        val tokens = p.replace("[", ".").replace("]", "").split('.').filter { it.isNotEmpty() }
        var cur: JsonElement? = root
        for (seg in tokens) {
            val node = cur ?: return null
            cur = when {
                node.isJsonObject -> {
                    val obj = node.asJsonObject
                    obj.get(seg) ?: obj.entrySet().firstOrNull { it.key.equals(seg, true) }?.value
                }
                node.isJsonArray -> seg.toIntOrNull()?.let { idx ->
                    val arr = node.asJsonArray
                    if (idx in 0 until arr.size()) arr.get(idx) else null
                }
                else -> null
            }
        }
        return cur
    }

    /** 根据 listPath 或自动探测找到短剧数组 */
    private fun findDramaArray(
        root: JsonElement,
        listPath: String,
        fieldTitle: String,
        fieldCover: String,
        fieldId: String
    ): JsonArray? {
        if (listPath.isNotEmpty()) {
            val node = resolvePath(root, listPath)
            return firstArray(node)
        }
        // 常见位置优先
        if (root.isJsonObject) {
            val obj = root.asJsonObject
            for (key in listOf("dramas", "list", "records", "items", "rows", "data", "result", "content")) {
                val v = obj.get(key) ?: continue
                firstArray(v)?.let { arr ->
                    if (dramaArrayScore(arr, fieldTitle, fieldCover, fieldId) >= 3) return arr
                }
                // data 下再找一层
                if (v.isJsonObject) {
                    for (key2 in listOf("list", "records", "items", "rows", "dramas", "content")) {
                        val v2 = v.asJsonObject.get(key2) ?: continue
                        firstArray(v2)?.let { arr ->
                            if (dramaArrayScore(arr, fieldTitle, fieldCover, fieldId) >= 3) return arr
                        }
                    }
                }
            }
        }
        // 递归找分数最高的数组
        var best: JsonArray? = null
        var bestScore = 2
        fun walk(element: JsonElement, depth: Int) {
            if (depth > 6) return
            if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
                val s = element.asString.trim()
                if (s.length >= 4 && (s.startsWith("[") || s.startsWith("{"))) {
                    parseLoose(s)?.let { walk(it, depth + 1) }
                }
                return
            }
            if (element.isJsonArray) {
                val arr = element.asJsonArray
                val score = dramaArrayScore(arr, fieldTitle, fieldCover, fieldId)
                if (score > bestScore) {
                    bestScore = score
                    best = arr
                }
                for (item in arr) walk(item, depth + 1)
                return
            }
            if (element.isJsonObject) {
                for ((_, v) in element.asJsonObject.entrySet()) walk(v, depth + 1)
            }
        }
        walk(root, 0)
        return best
    }

    private fun firstArray(element: JsonElement?): JsonArray? {
        if (element == null) return null
        if (element.isJsonArray) {
            val arr = element.asJsonArray
            return if (arr.size() > 0) arr else null
        }
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            for (key in listOf("list", "records", "items", "rows", "dramas", "data", "result", "content")) {
                val v = obj.get(key)
                if (v != null && v.isJsonArray && v.asJsonArray.size() > 0) return v.asJsonArray
            }
        }
        if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
            val s = element.asString.trim()
            if (s.startsWith("[")) return parseLoose(s)?.takeIf { it.isJsonArray }?.asJsonArray
        }
        return null
    }

    private fun dramaArrayScore(arr: JsonArray, fieldTitle: String, fieldCover: String, fieldId: String): Int {
        val first = arr.firstOrNull { it.isJsonObject }?.asJsonObject ?: return 0
        var score = 0
        if (pickStr(first, fieldTitle, TITLE_DEFAULTS).isNotEmpty()) score += 2
        if (pickStr(first, fieldCover, COVER_DEFAULTS).isNotEmpty()) score += 2
        if (pickScalar(first, fieldId, ID_DEFAULTS).isNotEmpty()) score += 1
        var hasEpisodes = false
        for (key in EPISODES_DEFAULTS) {
            val v = first.get(key) ?: continue
            if ((v.isJsonArray && v.asJsonArray.size() > 0) || v.isJsonObject) {
                hasEpisodes = true
                break
            }
        }
        if (hasEpisodes) score += 2
        return score
    }

    private fun resolveUrl(base: String, raw: String): String {
        val r = raw.trim()
        if (r.isEmpty()) return ""
        if (r.startsWith("http://", true) || r.startsWith("https://", true)) return r
        if (r.startsWith("//")) {
            val scheme = try {
                Uri.parse(base).scheme ?: "https"
            } catch (ignored: Throwable) {
                "https"
            }
            return "$scheme:$r"
        }
        if (base.isNotEmpty()) {
            try {
                return URL(URL(base), r).toString()
            } catch (ignored: Throwable) {
            }
        }
        return r
    }

    private fun looksPlayableUrl(url: String): Boolean {
        val u = url.trim()
        if (u.length < 8) return false
        if (u.contains("{") || u.contains("}")) return false
        val lower = u.lowercase(Locale.ROOT)
        if (lower.startsWith("javascript:") || lower.startsWith("about:") ||
            lower.startsWith("data:") || lower.startsWith("tel:") || lower.startsWith("mailto:")
        ) return false
        if (lower.startsWith("http://") || lower.startsWith("https://") ||
            lower.startsWith("//") || lower.startsWith("/")
        ) {
            if (lower.contains(".jpg") || lower.contains(".jpeg") || lower.contains(".png") ||
                lower.contains(".webp") || lower.contains(".gif") || lower.contains(".svg")
            ) return false
            return true
        }
        return lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".flv") || lower.contains(".mkv")
    }

    // ================= 本地缓存 =================

    fun save(context: Context, jsonText: String, result: ApkDramaResult) {
        try {
            File(context.filesDir, CONFIG_FILE).writeText(jsonText, Charsets.UTF_8)
            File(context.filesDir, RESULT_FILE).writeText(cacheGson.toJson(result), Charsets.UTF_8)
        } catch (ignored: Throwable) {
        }
    }

    fun loadSavedConfig(context: Context): String? {
        return try {
            val f = File(context.filesDir, CONFIG_FILE)
            if (!f.exists() || f.length() <= 0) null else f.readText(Charsets.UTF_8)
        } catch (ignored: Throwable) {
            null
        }
    }

    fun loadSavedResult(context: Context): ApkDramaResult? {
        return try {
            val f = File(context.filesDir, RESULT_FILE)
            if (!f.exists() || f.length() <= 0) return null
            val data = cacheGson.fromJson(f.readText(Charsets.UTF_8), ApkDramaResult::class.java)
            if (data == null || data.dramas.isNullOrEmpty()) null else data
        } catch (ignored: Throwable) {
            null
        }
    }

    fun clear(context: Context) {
        try {
            File(context.filesDir, CONFIG_FILE).delete()
            File(context.filesDir, RESULT_FILE).delete()
        } catch (ignored: Throwable) {
        }
    }
}
