package com.github.tvbox.osc.util

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** 短剧单集 */
data class ApkDramaEpisode(
    val index: Int = 0,
    val name: String = "",
    val url: String = ""
)

/** 解析出的短剧 */
data class ApkDramaItem(
    val id: String = "",
    val title: String = "",
    val cover: String = "",
    val category: String = "",
    val note: String = "",
    val episodes: List<ApkDramaEpisode> = emptyList()
)

/** APK 解析结果（可缓存到本地） */
data class ApkDramaResult(
    val source: String = "",
    val api: String = "",
    val createdAt: Long = 0L,
    val categories: List<String> = emptyList(),
    val dramas: List<ApkDramaItem> = emptyList()
)

class ApkParseException(message: String) : Exception(message)

/** APK 解析结果本地缓存 */
object ApkDramaCache {
    private const val FILE_NAME = "drama_apk_cache.json"
    private val gson: Gson = GsonBuilder().create()

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun load(context: Context): ApkDramaResult? {
        return try {
            val f = file(context)
            if (!f.exists() || f.length() <= 0) return null
            val data = gson.fromJson(f.readText(Charsets.UTF_8), ApkDramaResult::class.java)
            if (data == null || data.dramas.isNullOrEmpty()) return null
            data
        } catch (ignored: Throwable) {
            null
        }
    }

    fun save(context: Context, result: ApkDramaResult) {
        try {
            file(context).writeText(gson.toJson(result), Charsets.UTF_8)
        } catch (ignored: Throwable) {
        }
    }

    fun clear(context: Context) {
        try {
            val f = file(context)
            if (f.exists()) f.delete()
        } catch (ignored: Throwable) {
        }
    }
}

/**
 * 本地 APK 短剧解析：
 * 1. 校验 APK（zip + AndroidManifest.xml）
 * 2. 静态提取 dex 字符串 / assets 配置里的域名、接口地址与关键词
 * 3. 主动请求候选接口，尝试识别返回 JSON 中的分类 / 短剧 / 剧集
 *
 * 仅做静态解析与公开网络请求，不启动第三方 App、不注入、不需要 root。
 */
object ApkDramaParser {
    const val MAX_APK_SIZE = 300L * 1024 * 1024
    private const val MAX_TEXT_BYTES = 512 * 1024
    private const val MAX_EPISODES_PER_DRAMA = 500
    private const val MAX_DRAMAS = 300
    private const val MAX_PROBE_COUNT = 20
    private const val PROBE_BATCH = 4
    private const val MAX_DEX_STRINGS = 800_000
    private const val MAX_ENRICH_SUMMARIES = 8

    private val gson = Gson()

    private val URL_REGEX = Regex("""https?://[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%-]{4,220}""")
    private val HOST_REGEX = Regex("""(?i)\b(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+(?:com|cn|net|tv|cc|top|xyz|vip|io|me|org|info|site|club|app|shop|pro|co)\b""")
    private val HOST_PORT_REGEX = Regex("""(?i)\b(?:[a-z0-9-]+\.)+[a-z]{2,8}:\d{2,5}\b""")
    private val PATH_LIKE_REGEX = Regex("""^/[A-Za-z0-9_\-]+(/[A-Za-z0-9_\-]+){0,4}$""")
    private val PATH_FIND_REGEX = Regex("""(?<![A-Za-z0-9_])/[A-Za-z0-9_\-]+(?:/[A-Za-z0-9_\-]+){0,4}""")
    private val PARAM_ERROR_HINTS = listOf("参数错误", "缺少参数", "参数不能为空", "缺少", "required", "invalid param", "bad request", "非法请求", "必填")
    private const val COMMON_POST_BODY = """{"page":1,"pageNum":1,"pageSize":20,"size":20,"limit":20,"type":"","categoryId":"","keyword":""}"""
    private val PACKAGE_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")
    private val BASE64_LONG_REGEX = Regex("""^[A-Za-z0-9+/=\s]{80,}$""")

    private val SKIP_HOST_PARTS = listOf(
        "google", "gstatic", "googleapis", "facebook", "umeng", "talkingdata", "bugly",
        "qq.com", "weixin", "wechat", "alipay", "amap", "baidu.com", "sina", "weibo",
        "doubleclick", "crashlytics", "firebase", "appsflyer", "adjust.com", "sentry",
        "huawei", "xiaomi", "miui", "oppo", "vivo", "umengcloud", "jpush", "getui",
        "igexin", "aliyuncs", "alicdn", "schemas.android.com", "w3.org", "github",
        "jsdelivr", "bootstrapcdn", "cloudflare", "gitee", "applovin", "unityads",
        "pangle", "bytedance.sdk", "snssdk.com", "byteimg", "douyinpic", "pstatp",
        "kspkg", "gifshow", "kuaishou", "bilibili", "qiyi", "youku", "mgtv"
    )
    private val SKIP_EXTENSIONS = listOf(
        ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico", ".css", ".js",
        ".woff", ".woff2", ".ttf", ".otf", ".mp4", ".mkv", ".avi", ".flv", ".ts",
        ".apk", ".zip", ".rar", ".7z", ".pdf", ".html", ".htm", ".xml", ".so", ".dex"
    )
    private val PACKER_MARKERS = listOf(
        "libjiagu", "libshell", "libdexhelper", "libprotect", "libmobisec",
        "libexecmain", "libnesec", "libsgmain", "libsgsecuritybody", "libtup",
        "libbaiduprotect", "com.tencent.stubshell", "com.secneo.apkwrapper",
        "com.baidu.protect", "com.qihoo.util", "com.aliyun.security", "libddog",
        "libpmsc", "libkwscmm", "libx3g", "libzuma", "libchaosvmp"
    )
    private val COMMON_API_PATHS = listOf(
        "/api/drama", "/api/drama/list", "/api/short/list", "/api/home", "/api/index",
        "/api/drama/home", "/api/v1/drama", "/api/v1/home", "/api/getDramaList",
        "/api/drama/getList", "/api/list", "/api/drama/listV2", "/api/short/home",
        "/api/video/list", "/api/getList", "/api/app/drama", "/api/app/home"
    )

    private val TITLE_KEYS = listOf(
        "title", "name", "dramaname", "drama_name", "shortname", "short_name",
        "bookname", "book_name", "seriesname", "series_name", "showname", "show_name",
        "vodname", "vod_name", "playname", "play_name", "videoname", "video_name",
        "titlename", "title_name", "playtitle", "play_title", "namecn", "cnname",
        "dramanamecn", "shortplayname", "short_play_name"
    )
    private val COVER_KEYS = listOf(
        "cover", "pic", "poster", "coverurl", "cover_url", "coverimg", "cover_img",
        "picurl", "pic_url", "imgurl", "img_url", "imageurl", "image_url",
        "thumbnail", "thumb", "posterurl", "poster_url", "verticalcover",
        "vertical_cover", "horizontalcover", "horizontal_cover", "bgimg", "bg_img",
        "image", "img", "picurlbig"
    )
    private val EPISODE_KEYS = listOf(
        "episodes", "episodelist", "episode_list", "eps", "ep_list", "eplist",
        "chapterlist", "chapter_list", "chapters", "chapter", "plays", "playlist",
        "play_list", "videolist", "video_list", "videos", "urllist", "url_list",
        "urls", "play_urls", "playurls", "video_urls", "resourcelist", "resource_list",
        "serieslist", "series_list", "episodeurls", "episode_urls", "episodesdata", "list"
    )
    private val EPISODE_URL_KEYS = listOf(
        "url", "playurl", "play_url", "videourl", "video_url", "playaddr", "play_addr",
        "src", "streamurl", "stream_url", "m3u8", "address", "episodeurl", "episode_url",
        "fileurl", "file_url", "path", "playpath", "play_path", "video", "link",
        "playurls", "play_urls", "vodurl", "vod_url", "playlink", "play_link",
        "mediaurl", "media_url", "stream", "downloadurl", "download_url",
        "videopath", "video_path", "mp4url", "m3u8url", "m3u8_url", "video_urls"
    )
    private val EPISODE_NAME_KEYS = listOf(
        "name", "title", "episodename", "episode_name", "episodetitle", "episode_title",
        "epnum", "ep_num", "num", "index", "episode", "ordernum", "order", "sort", "jishu"
    )
    private val DRAMA_ID_KEYS = listOf(
        "id", "dramaId", "drama_id", "bookId", "book_id", "shortId", "short_id",
        "vid", "vodId", "vod_id", "playletId", "playlet_id", "seriesId", "series_id", "cid"
    )
    private val COMMON_DETAIL_PATHS = listOf(
        "/api/drama/detail", "/api/drama/info", "/api/drama/episodes", "/api/drama/chapter",
        "/api/drama/getDetail", "/api/drama/playList", "/api/short/detail", "/api/short/info",
        "/api/video/detail", "/api/detail", "/api/episode/list", "/api/play/episodes",
        "/api/drama/detailV2", "/api/short/episodes"
    )
    private val LOGIN_HINTS = listOf(
        "请先登录", "请登录", "未登录", "登录失效", "登录过期", "需要登录",
        "验证码", "人机验证", "滑块验证", "captcha", "verify_code", "need_login",
        "token失效", "token已失效", "请重新登录"
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** 下载 APK 到本地临时文件（带大小限制），失败抛出 [ApkParseException] */
    suspend fun downloadApk(url: String, target: File, status: (String) -> Unit) = withContext(Dispatchers.IO) {
        val link = url.trim()
        if (link.isEmpty()) throw ApkParseException("下载链接为空")
        if (!link.startsWith("http://", true) && !link.startsWith("https://", true)) {
            throw ApkParseException("链接格式不正确，请输入 http/https 链接")
        }
        val downloadClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
        try {
            status("下载 APK 中…")
            val request = Request.Builder().url(link).header("User-Agent", mobileUa()).build()
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw ApkParseException("下载失败：服务器返回 HTTP ${response.code()}")
                }
                val body = response.body() ?: throw ApkParseException("下载失败：响应为空")
                val total = body.contentLength()
                if (total > MAX_APK_SIZE) throw ApkParseException("APK 文件过大（超过 300MB）")
                target.parentFile?.mkdirs()
                if (target.exists()) target.delete()
                var written = 0L
                var lastPercent = -1
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            written += read
                            if (written > MAX_APK_SIZE) {
                                output.close()
                                target.delete()
                                throw ApkParseException("APK 文件过大（超过 300MB）")
                            }
                            output.write(buffer, 0, read)
                            if (total > 0) {
                                val percent = ((written * 100) / total).toInt()
                                if (percent / 10 != lastPercent) {
                                    lastPercent = percent / 10
                                    status("下载 APK 中… $percent%")
                                }
                            }
                        }
                    }
                }
                if (written <= 0) throw ApkParseException("下载失败：文件为空")
            }
        } catch (e: ApkParseException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ApkParseException("下载超时，请检查网络后重试")
        } catch (e: UnknownHostException) {
            throw ApkParseException("网络异常：无法解析下载地址")
        } catch (e: IOException) {
            throw ApkParseException("下载失败：${e.message ?: "网络异常"}")
        }
    }

    /**
     * 解析 APK 并探测接口。全部在 IO 线程执行。
     * @param status 状态回调（可能在 IO 线程回调，调用方自行切主线程）
     */
    suspend fun parseOrThrow(
        context: Context,
        apkFile: File,
        sourceLabel: String,
        status: (String) -> Unit
    ): ApkDramaResult = withContext(Dispatchers.IO) {
        status("文件校验中…")
        validateApk(apkFile)

        status("本地解析中…")
        val staticInfo = staticAnalyze(apkFile)

        if (staticInfo.endpoints.isEmpty() && staticInfo.hosts.isEmpty()) {
            if (staticInfo.packed) {
                throw ApkParseException("APK 已加固，无法自动提取接口")
            }
            throw ApkParseException("未从 APK 中提取到可用接口")
        }
        if (staticInfo.endpoints.isEmpty() && staticInfo.hosts.isEmpty() && staticInfo.packed) {
            throw ApkParseException("APK 已加固，无法自动提取接口")
        }

        val candidates = buildCandidates(staticInfo)
        if (candidates.isEmpty()) {
            if (staticInfo.packed) throw ApkParseException("APK 已加固，无法自动提取接口")
            throw ApkParseException("未从 APK 中提取到可用接口")
        }

        var loginHint = false
        var encryptedHint = false
        var formatHint = false
        var serverMessage = ""
        var bestSummary: Pair<String, ParsedPayload>? = null
        var done = 0
        status("请求接口中（0/${candidates.size}）…")

        for (batch in candidates.chunked(PROBE_BATCH)) {
            val results = coroutineScope {
                batch.map { url ->
                    async(Dispatchers.IO) { probeEndpoint(url) }
                }.awaitAll()
            }
            for (res in results) {
                done++
                status("请求接口中（$done/${candidates.size}）…")
                if (res.loginHint) loginHint = true
                if (res.encryptedHint) encryptedHint = true
                if (res.formatHint) formatHint = true
                if (serverMessage.isEmpty() && res.message.isNotEmpty()) serverMessage = res.message
                val payload = res.payload
                if (payload != null && payload.dramas.isNotEmpty()) {
                    return@withContext ApkDramaResult(
                        source = sourceLabel,
                        api = res.apiUrl,
                        createdAt = System.currentTimeMillis(),
                        categories = payload.categories,
                        dramas = payload.dramas
                    )
                }
                if (payload != null && payload.summaries.isNotEmpty()) {
                    if (bestSummary == null || payload.summaries.size > bestSummary!!.second.summaries.size) {
                        bestSummary = res.apiUrl to payload
                    }
                }
            }
        }

        // 列表接口成功但列表项里没有播放地址：尝试请求详情接口补齐剧集
        val summaryHit = bestSummary
        if (summaryHit != null) {
            status("获取剧集中…")
            val enriched = enrichSummaries(staticInfo, summaryHit.first, summaryHit.second)
            if (enriched.dramas.isNotEmpty()) {
                return@withContext ApkDramaResult(
                    source = sourceLabel,
                    api = summaryHit.first,
                    createdAt = System.currentTimeMillis(),
                    categories = enriched.categories,
                    dramas = enriched.dramas
                )
            }
            throw ApkParseException(
                "已获取短剧列表（${summaryHit.second.summaries.size} 部），但未能提取播放地址（接口可能需要签名或剧集接口未找到）"
            )
        }

        throw ApkParseException(
            when {
                loginHint -> "接口需要登录或验证码，无法自动解析"
                encryptedHint -> "接口返回加密数据，暂无法自动解析"
                formatHint -> "返回数据格式不正确，未找到短剧内容" +
                    if (serverMessage.isNotEmpty()) "（接口提示：$serverMessage）" else ""
                else -> "未找到可用短剧接口（接口可能已更换或需要签名）"
            }
        )
    }

    private fun validateApk(file: File) {
        if (!file.exists() || file.length() <= 0) throw ApkParseException("不是有效的 APK 文件")
        if (file.length() > MAX_APK_SIZE) throw ApkParseException("APK 文件过大（超过 300MB）")
        val header = ByteArray(4)
        try {
            file.inputStream().use { it.read(header) }
        } catch (ignored: Throwable) {
        }
        val isZip = header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte() &&
            header[2] == 3.toByte() && header[3] == 4.toByte()
        if (!isZip) throw ApkParseException("不是有效的 APK 文件")
        try {
            ZipFile(file).use { zip ->
                if (zip.getEntry("AndroidManifest.xml") == null) {
                    throw ApkParseException("不是有效的 APK 文件（缺少 AndroidManifest.xml）")
                }
                if (zip.entries().asSequence().none { it.name.matches(Regex("classes\\d*\\.dex")) }) {
                    throw ApkParseException("不是有效的 APK 文件（缺少 dex）")
                }
            }
        } catch (e: ApkParseException) {
            throw e
        } catch (e: Throwable) {
            throw ApkParseException("不是有效的 APK 文件")
        }
    }

    private data class StaticInfo(
        val packageName: String = "",
        val packed: Boolean = false,
        val endpoints: List<String> = emptyList(),
        val hosts: List<String> = emptyList(),
        val paths: List<String> = emptyList()
    )

    private fun staticAnalyze(file: File): StaticInfo {
        val urlSet = LinkedHashSet<String>()
        val hostSet = LinkedHashSet<String>()
        val pathSet = LinkedHashSet<String>()
        var packed = false
        var packageName = ""
        val assetBuffers = ArrayList<Pair<String, ByteArray>>()
        var assetBytes = 0L

        try {
            ZipFile(file).use { zip ->
                val entries = zip.entries().toList()
                for (entry in entries) {
                    val name = entry.name
                    val lower = name.lowercase(Locale.ROOT)
                    if (PACKER_MARKERS.any { lower.contains(it) }) {
                        packed = true
                    }
                    if (lower == "androidmanifest.xml") {
                        val bytes = readEntryBytes(zip, entry, 4 * 1024 * 1024) ?: ByteArray(0)
                        val strings = extractAxmlStrings(bytes)
                        val pkg = guessPackage(strings)
                        if (pkg.isNotEmpty()) packageName = pkg
                        strings.forEach { s ->
                            if (PACKER_MARKERS.any { s.lowercase(Locale.ROOT).contains(it) }) packed = true
                            collectFromText(s, urlSet, hostSet)
                        }
                        continue
                    }
                    if (name.matches(Regex("classes\\d*\\.dex"))) {
                        val bytes = readEntryBytes(zip, entry, 120 * 1024 * 1024) ?: continue
                        var count = 0
                        extractDexStrings(bytes) { s ->
                            count++
                            if (PACKER_MARKERS.any { s.lowercase(Locale.ROOT).contains(it) }) packed = true
                            collectFromText(s, urlSet, hostSet)
                            collectPathFromString(s, pathSet)
                        }
                        continue
                    }
                    if (!entry.isDirectory && isConfigAsset(lower, entry.size) &&
                        (lower.startsWith("assets/") || lower.startsWith("res/raw/") ||
                            lower.count { it == '/' } <= 1) &&
                        assetBuffers.size < 80 && assetBytes < 4L * 1024 * 1024
                    ) {
                        val bytes = readEntryBytes(zip, entry, 512 * 1024) ?: continue
                        assetBytes += bytes.size
                        assetBuffers.add(name to bytes)
                    }
                }
            }
        } catch (e: ApkParseException) {
            throw e
        } catch (e: Throwable) {
            throw ApkParseException("本地解析失败：APK 文件损坏或无法读取")
        }

        for ((_, bytes) in assetBuffers) {
            val text = try {
                String(bytes, Charsets.UTF_8)
            } catch (ignored: Throwable) {
                ""
            }
            if (text.isNotEmpty()) {
                collectFromText(text, urlSet, hostSet)
                PATH_FIND_REGEX.findAll(text).forEach { m ->
                    collectPathCandidate(m.value, pathSet)
                }
            }
        }

        val endpoints = urlSet.filter { isCandidateEndpoint(it) }
            .sortedByDescending { scoreEndpoint(it) }
            .take(24)
        val hosts = hostSet
            .filter { h -> !isSkippedHost(h) }
            .sortedByDescending { scoreHost(it, urlSet) }
            .take(8)
        val paths = pathSet
            .filter { scorePath(it) > -2 }
            .sortedByDescending { scorePath(it) }
            .take(24)
        return StaticInfo(packageName, packed, endpoints, hosts, paths)
    }

    private fun collectPathFromString(raw: String, paths: MutableSet<String>) {
        val t = raw.trim()
        if (t.length !in 2..90) return
        if (raw.length > 200) return
        if (t.startsWith("http", true)) return
        if (t.any { it == ' ' || it == '{' || it == '}' || it == '$' || it == '%' || it == '"' || it == '\'' || it == '?' || it == '#' }) return
        val candidate = when {
            t.startsWith("/") -> t
            !t.contains(".") && t.contains("/") && t[0].isLetter() -> "/$t"
            else -> return
        }
        collectPathCandidate(candidate, paths)
    }

    private fun collectPathCandidate(candidateRaw: String, paths: MutableSet<String>) {
        if (paths.size > 200) return
        val candidate = candidateRaw.trim()
        if (candidate.length !in 2..90) return
        if (!PATH_LIKE_REGEX.matches(candidate)) return
        val lower = candidate.lowercase(Locale.ROOT)
        if (lower.startsWith("/android") || lower.startsWith("/java") || lower.startsWith("/kotlin") ||
            lower.startsWith("/com/") || lower.startsWith("/org/") || lower.startsWith("/io/") ||
            lower.startsWith("/net/") || lower.startsWith("/assets/") || lower.startsWith("/res/") ||
            lower.startsWith("/lib/") || lower.startsWith("/mnt/") || lower.startsWith("/system/") ||
            lower.startsWith("/data/") || lower.startsWith("/storage/") || lower.startsWith("/proc/")
        ) return
        if (SKIP_EXTENSIONS.any { lower.contains(it) }) return
        paths.add(candidate)
    }

    private fun scorePath(path: String): Int {
        val lower = path.lowercase(Locale.ROOT)
        var score = 0
        if (lower.contains("api")) score += 2
        if (lower.contains("drama") || lower.contains("short") || lower.contains("episode") ||
            lower.contains("duanju") || lower.contains("juben") || lower.contains("playlet")
        ) score += 4
        if (lower.contains("list") || lower.contains("home") || lower.contains("index") ||
            lower.contains("play") || lower.contains("video") || lower.contains("category") ||
            lower.contains("recommend") || lower.contains("feed") || lower.contains("search")
        ) score += 2
        if (lower.contains("login") || lower.contains("user") || lower.contains("pay") ||
            lower.contains("order") || lower.contains("vip") || lower.contains("wallet") ||
            lower.contains("member") || lower.contains("auth")
        ) score -= 4
        if (lower.contains("config") || lower.contains("version") || lower.contains("update") ||
            lower.contains("init") || lower.contains("splash") || lower.contains("advert") ||
            lower.contains("report") || lower.contains("track") || lower.contains("log") ||
            lower.contains("stat") || lower.contains("feedback") || lower.contains("about")
        ) score -= 4
        return score
    }

    private fun isConfigAsset(lower: String, size: Long): Boolean {
        if (size <= 0 || size > 512 * 1024) return false
        return lower.endsWith(".json") || lower.endsWith(".xml") || lower.endsWith(".properties") ||
            lower.endsWith(".txt") || lower.endsWith(".conf") || lower.endsWith(".cfg") ||
            lower.contains("config") || lower.contains("api")
    }

    private fun readEntryBytes(zip: ZipFile, entry: ZipEntry, max: Long): ByteArray? {
        if (entry.size > max) return null
        return try {
            zip.getInputStream(entry).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > max) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        } catch (ignored: Throwable) {
            null
        }
    }

    private fun extractDexStrings(dex: ByteArray, onString: (String) -> Unit) {
        if (dex.size < 0x70) return
        if (dex[0] != 'd'.code.toByte() || dex[1] != 'e'.code.toByte() ||
            dex[2] != 'x'.code.toByte() || dex[3] != '\n'.code.toByte()
        ) return
        try {
            val buffer = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
            val stringIdsSize = buffer.getInt(0x38)
            val stringIdsOff = buffer.getInt(0x3C)
            if (stringIdsSize <= 0 || stringIdsOff <= 0 || stringIdsSize > MAX_DEX_STRINGS) return
            var count = 0
            var i = 0
            while (i < stringIdsSize) {
                val offPos = stringIdsOff + i * 4
                if (offPos + 4 > dex.size) break
                val dataOff = buffer.getInt(offPos)
                if (dataOff > 0 && dataOff < dex.size) {
                    var p = dataOff
                    // 跳过 uleb128 长度
                    var shift = 0
                    while (p < dex.size) {
                        val b = dex[p].toInt() and 0xFF
                        p++
                        if (b and 0x80 == 0) break
                        shift += 7
                        if (shift > 35) break
                    }
                    val start = p
                    while (p < dex.size && dex[p].toInt() != 0) p++
                    val len = p - start
                    if (len in 1..4096) {
                        val s = String(dex, start, len, Charsets.UTF_8)
                        onString(s)
                        count++
                        if (count >= MAX_DEX_STRINGS) return
                    }
                }
                i++
            }
        } catch (ignored: Throwable) {
        }
    }

    /** 解析 AndroidManifest 二进制字符串池，用于提取包名 */
    private fun extractAxmlStrings(data: ByteArray): List<String> {
        val out = ArrayList<String>()
        try {
            val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            var pos = 8
            while (pos + 8 <= data.size) {
                val type = buf.getShort(pos).toInt() and 0xFFFF
                val headerSize = buf.getShort(pos + 2).toInt() and 0xFFFF
                val chunkSize = buf.getInt(pos + 4)
                if (type == 0x0001 && chunkSize > headerSize) {
                    val stringCount = buf.getInt(pos + 8)
                    val flags = buf.getInt(pos + 16)
                    val stringsStart = buf.getInt(pos + 20)
                    val isUtf8 = (flags and 0x100) != 0
                    val offsetsBase = pos + headerSize
                    val dataBase = pos + stringsStart
                    var i = 0
                    while (i < stringCount && offsetsBase + i * 4 + 4 <= data.size) {
                        val strOff = buf.getInt(offsetsBase + i * 4)
                        var p = dataBase + strOff
                        if (p in 1 until data.size) {
                            if (isUtf8) {
                                var b = data[p].toInt() and 0xFF
                                p++
                                if (b and 0x80 != 0) p++
                                if (p < data.size) {
                                    b = data[p].toInt() and 0xFF
                                    p++
                                    var byteLen = b
                                    if (b and 0x80 != 0 && p < data.size) {
                                        val b2 = data[p].toInt() and 0xFF
                                        p++
                                        byteLen = ((b and 0x7F) shl 8) or b2
                                    }
                                    if (byteLen > 0 && p + byteLen <= data.size) {
                                        out.add(String(data, p, byteLen, Charsets.UTF_8))
                                    }
                                }
                            } else {
                                var b = data[p].toInt() and 0xFF
                                p++
                                var charLen = b
                                if (b and 0x80 != 0 && p < data.size) {
                                    val b2 = data[p].toInt() and 0xFF
                                    p++
                                    charLen = ((b and 0x7F) shl 8) or b2
                                }
                                val byteLen = charLen * 2
                                if (byteLen > 0 && p + byteLen <= data.size) {
                                    out.add(String(data, p, byteLen, Charsets.UTF_16LE))
                                }
                            }
                        }
                        i++
                    }
                    break
                }
                if (chunkSize <= 0) break
                pos += chunkSize
            }
        } catch (ignored: Throwable) {
        }
        return out
    }

    private fun guessPackage(strings: List<String>): String {
        val exclude = listOf(
            "android.", "androidx.", "java.", "kotlin", "google.", "com.google",
            "http", "www.", "schemas", "permission", "android.permission"
        )
        for (s in strings) {
            val text = s.trim()
            if (text.length !in 5..64) continue
            if (!PACKAGE_REGEX.matches(text)) continue
            if (exclude.any { text.lowercase(Locale.ROOT).contains(it) }) continue
            return text
        }
        return ""
    }

    private fun collectFromText(text: String, urls: MutableSet<String>, hosts: MutableSet<String>) {
        URL_REGEX.findAll(text).forEach { match ->
            val raw = match.value.trim().trimEnd(',', ';', ')', ']', '}', '"', '\'')
            if (raw.length <= 220) urls.add(raw)
            try {
                val host = Uri.parse(raw).host
                if (!host.isNullOrEmpty()) hosts.add(host.lowercase(Locale.ROOT))
            } catch (ignored: Throwable) {
            }
        }
        HOST_REGEX.findAll(text).forEach { match ->
            hosts.add(match.value.lowercase(Locale.ROOT))
        }
        HOST_PORT_REGEX.findAll(text).forEach { match ->
            hosts.add(match.value.lowercase(Locale.ROOT))
        }
    }

    private fun isCandidateEndpoint(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        if (SKIP_EXTENSIONS.any { lower.contains(it) }) return false
        val uri = try {
            Uri.parse(url)
        } catch (ignored: Throwable) {
            return false
        }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (isSkippedHost(host)) return false
        val path = uri.path.orEmpty()
        if (path.isEmpty() || path == "/") return false
        if (path.length > 120) return false
        return true
    }

    private fun scoreEndpoint(url: String): Int {
        val lower = url.lowercase(Locale.ROOT)
        var score = 0
        if (lower.contains("api")) score += 3
        if (lower.contains("drama") || lower.contains("short") || lower.contains("episode") ||
            lower.contains("duanju") || lower.contains("juben") || lower.contains("playlet")
        ) score += 4
        if (lower.contains("play") || lower.contains("video") || lower.contains("list") ||
            lower.contains("home") || lower.contains("index") || lower.contains("category") ||
            lower.contains("search") || lower.contains("feed") || lower.contains("recommend")
        ) score += 2
        if (lower.contains("login") || lower.contains("user") || lower.contains("pay") ||
            lower.contains("order") || lower.contains("vip") || lower.contains("wallet") ||
            lower.contains("member")
        ) score -= 3
        if (lower.contains("ads") || lower.contains("advert") || lower.contains("report") ||
            lower.contains("log") || lower.contains("stat") || lower.contains("track") ||
            lower.contains("config") || lower.contains("version") || lower.contains("update") ||
            lower.contains("init") || lower.contains("splash")
        ) score -= 4
        return score
    }

    private fun scoreHost(host: String, urls: Set<String>): Int {
        val lower = host.lowercase(Locale.ROOT)
        var score = 0
        if (lower.startsWith("api") || lower.contains("api.")) score += 3
        if (lower.contains("drama") || lower.contains("short") || lower.contains("play")) score += 2
        val referenced = urls.any { it.lowercase(Locale.ROOT).contains(lower) }
        if (referenced) score += 2
        if (lower.contains("img") || lower.contains("cdn") || lower.contains("static") ||
            lower.contains("res") || lower.contains("file") || lower.contains("pic")
        ) score -= 3
        return score
    }

    private fun isSkippedHost(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        if (h.length < 4 || h.contains(" ")) return true
        return SKIP_HOST_PARTS.any { h.contains(it) }
    }

    private fun buildCandidates(info: StaticInfo): List<String> {
        val out = LinkedHashSet<String>()
        info.endpoints.forEach { url ->
            if (out.size < 10) out.add(url)
            // 带 query 的接口也尝试不带 query 的基础路径
            try {
                val uri = Uri.parse(url)
                if (!uri.query.isNullOrEmpty()) {
                    val base = "${uri.scheme}://${uri.authority}${uri.path}"
                    if (out.size < 14) out.add(base)
                }
            } catch (ignored: Throwable) {
            }
        }
        val hosts = info.hosts.filter { !isSkippedHost(it) }
        fun prefixOf(host: String): String =
            if (host.contains(":")) "http://$host" else "https://$host"

        // 发现路径（dex/assets 里提取到的接口路径）优先与域名拼接
        val goodPaths = info.paths.filter { scorePath(it) >= 0 }.sortedByDescending { scorePath(it) }
        for (host in hosts) {
            for (path in goodPaths.take(3)) {
                if (out.size >= MAX_PROBE_COUNT) break
                out.add(prefixOf(host) + path)
            }
            if (out.size >= MAX_PROBE_COUNT) break
        }
        // 再用常见短剧接口路径兜底
        for (host in hosts.take(6)) {
            for (path in COMMON_API_PATHS) {
                if (out.size >= MAX_PROBE_COUNT) break
                out.add(prefixOf(host) + path)
            }
            if (out.size >= MAX_PROBE_COUNT) break
        }
        // 仍有空位时补充剩余发现路径
        if (out.size < MAX_PROBE_COUNT) {
            for (host in hosts.take(4)) {
                for (path in info.paths.take(12)) {
                    if (out.size >= MAX_PROBE_COUNT) break
                    out.add(prefixOf(host) + path)
                }
                if (out.size >= MAX_PROBE_COUNT) break
            }
        }
        return out.take(MAX_PROBE_COUNT)
    }

    private data class HttpText(val code: Int, val text: String?)

    private fun looksLikeParamError(text: String): Boolean {
        if (text.isEmpty() || text.length > 1200) return false
        val lower = text.lowercase(Locale.ROOT)
        return PARAM_ERROR_HINTS.any { lower.contains(it) }
    }

    private fun containsLoginHint(text: String): Boolean {
        if (text.isEmpty()) return false
        val lower = text.lowercase(Locale.ROOT)
        return LOGIN_HINTS.any { lower.contains(it.lowercase(Locale.ROOT)) }
    }

    private data class ProbeResult(
        val apiUrl: String = "",
        val payload: ParsedPayload? = null,
        val loginHint: Boolean = false,
        val encryptedHint: Boolean = false,
        val formatHint: Boolean = false,
        val message: String = ""
    )

    private data class DramaSummary(
        val id: String,
        val title: String,
        val cover: String,
        val category: String,
        val note: String
    )

    private data class ParsedPayload(
        val categories: List<String>,
        val dramas: List<ApkDramaItem>,
        val summaries: List<DramaSummary> = emptyList()
    )

    private fun probeEndpoint(url: String): ProbeResult {
        val resp = requestText(url, post = false)
            ?: requestText(url, post = true)
            ?: return ProbeResult(apiUrl = url)
        var result = evaluateResponse(url, resp)
        val firstPayload = result.payload
        if (firstPayload != null && firstPayload.dramas.isNotEmpty()) return result

        val text = resp.text.orEmpty()
        val needRetry = resp.code == 405 || resp.code == 415 || resp.code == 400 ||
            (resp.code !in 401..403 && looksLikeParamError(text))
        if (needRetry) {
            val postResp = requestText(url, post = true, body = COMMON_POST_BODY)
            if (postResp != null) {
                val second = evaluateResponse(url, postResp)
                if (second.payload != null && second.payload.dramas.isNotEmpty()) return second
                result = result.copy(
                    loginHint = result.loginHint || second.loginHint,
                    encryptedHint = result.encryptedHint || second.encryptedHint,
                    formatHint = result.formatHint || second.formatHint,
                    message = if (result.message.isNotEmpty()) result.message else second.message
                )
                if (result.payload == null && second.payload != null) {
                    result = result.copy(payload = second.payload)
                }
            }
        }
        return result
    }

    private fun evaluateResponse(apiUrl: String, resp: HttpText?): ProbeResult {
        if (resp == null) return ProbeResult(apiUrl = apiUrl)
        val text = resp.text?.trim().orEmpty()
        if (resp.code == 401 || resp.code == 403) {
            // 只有明确返回登录/验证码提示才算需要登录，避免误判普通鉴权接口
            return ProbeResult(apiUrl = apiUrl, loginHint = containsLoginHint(text))
        }
        if (resp.code < 200 || resp.code >= 300) return ProbeResult(apiUrl = apiUrl)
        if (text.isEmpty()) return ProbeResult(apiUrl = apiUrl)
        if (text.startsWith("<")) return ProbeResult(apiUrl = apiUrl)
        return try {
            val rawRoot = parseJsonLoose(text) ?: tryDecodeBase64Json(text)
            val root = rawRoot?.let { unwrapStringRoot(it) }
            if (root == null || (!root.isJsonObject && !root.isJsonArray)) {
                val b64 = text.length > 80 && BASE64_LONG_REGEX.matches(text)
                return ProbeResult(apiUrl = apiUrl, encryptedHint = b64, formatHint = !b64)
            }
            val scan = scanForHints(root)
            var login = scan.first
            val encrypted = scan.second
            val payload = extractDramas(root, apiUrl)
            if (payload.dramas.isNotEmpty() || payload.summaries.isNotEmpty()) {
                return ProbeResult(apiUrl = apiUrl, payload = payload)
            }
            val errText = findErrorMessage(root)
            if (!login && !encrypted && errText.isNotEmpty() && containsLoginHint(errText)) login = true
            ProbeResult(
                apiUrl = apiUrl,
                loginHint = login,
                encryptedHint = encrypted,
                formatHint = !login && !encrypted,
                message = errText.trim().replace(Regex("\\s+"), " ").take(60)
            )
        } catch (e: Throwable) {
            val b64 = text.length > 80 && BASE64_LONG_REGEX.matches(text)
            ProbeResult(
                apiUrl = apiUrl,
                encryptedHint = b64,
                formatHint = !b64
            )
        }
    }

    /** 宽松解析 JSON：兼容 JSONP、首尾杂字符，以及被字符串包裹的 JSON */
    private fun parseJsonLoose(text: String): JsonElement? {
        var t = text.trim()
        if (t.isEmpty()) return null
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
        } catch (e: Throwable) {
            null
        }
    }

    private fun tryDecodeBase64Json(text: String): JsonElement? {
        val t = text.trim()
        if (t.length < 16 || t.length > MAX_TEXT_BYTES) return null
        return try {
            val decoded = Base64.decode(t, Base64.DEFAULT)
            if (decoded.isEmpty() || decoded.size > MAX_TEXT_BYTES) return null
            val str = String(decoded, Charsets.UTF_8).trim()
            if (!str.startsWith("{") && !str.startsWith("[")) return null
            parseJsonLoose(str)
        } catch (e: Throwable) {
            null
        }
    }

    /** 根节点或 data 字段是字符串时，尝试当 JSON 展开 */
    private fun unwrapStringRoot(root: JsonElement): JsonElement {
        if (root.isJsonPrimitive && root.asJsonPrimitive.isString) {
            val s = root.asString.trim()
            parseJsonLoose(s)?.let { return unwrapStringRoot(it) }
            tryDecodeBase64Json(s)?.let { return unwrapStringRoot(it) }
        }
        return root
    }

    /** 返回 (是否需要登录, 是否疑似加密数据) */
    private fun scanForHints(root: JsonElement): Pair<Boolean, Boolean> {
        var login = false
        var encrypted = false
        fun walk(element: JsonElement, depth: Int) {
            if (depth > 8) return
            if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
                val s = element.asString
                val trimmed = s.trim()
                if (trimmed.length in 4..MAX_TEXT_BYTES && (trimmed.startsWith("{") || trimmed.startsWith("["))) {
                    parseJsonLoose(trimmed)?.let { walk(it, depth + 1) }
                    return
                }
                val lower = s.lowercase(Locale.ROOT)
                if (s.length <= 120 && LOGIN_HINTS.any { lower.contains(it.lowercase(Locale.ROOT)) }) {
                    login = true
                }
                if (s.length >= 100 && BASE64_LONG_REGEX.matches(s)) {
                    val decoded = tryDecodeBase64Json(s)
                    if (decoded != null) {
                        walk(decoded, depth + 1)
                    } else {
                        encrypted = true
                    }
                }
                return
            }
            if (element.isJsonObject) {
                for ((k, v) in element.asJsonObject.entrySet()) {
                    val lk = k.lowercase(Locale.ROOT)
                    if ((lk == "data" || lk == "content" || lk == "payload" || lk == "result") &&
                        v.isJsonPrimitive && v.asJsonPrimitive.isString
                    ) {
                        val s = v.asString.trim()
                        if (s.length > 80 && BASE64_LONG_REGEX.matches(s)) encrypted = true
                    }
                    walk(v, depth + 1)
                }
            } else if (element.isJsonArray) {
                for (item in element.asJsonArray) walk(item, depth + 1)
            }
        }
        walk(root, 0)
        return login to encrypted
    }

    private fun findErrorMessage(root: JsonElement): String {
        if (!root.isJsonObject) return ""
        val obj = root.asJsonObject
        for (key in listOf("msg", "message", "errmsg", "error", "err", "info", "toast", "tips")) {
            val v = obj.get(key) ?: continue
            if (v.isJsonPrimitive && v.asJsonPrimitive.isString) return v.asString
        }
        return ""
    }

    private data class DetailProbe(val urlTemplate: String, val bodyTemplate: String? = null)

    /** 列表只有标题/封面、没有播放地址时，尝试详情接口把剧集补齐 */
    private suspend fun enrichSummaries(
        info: StaticInfo,
        listApiUrl: String,
        payload: ParsedPayload
    ): ParsedPayload {
        val ordered = payload.summaries.sortedByDescending { it.note.isNotEmpty() }
        if (ordered.isEmpty()) return ParsedPayload(payload.categories, emptyList(), emptyList())
        val probes = buildDetailProbes(info, listApiUrl)
        if (probes.isEmpty()) return ParsedPayload(payload.categories, emptyList(), ordered)

        val dramas = ArrayList<ApkDramaItem>()
        val first = ordered.first()
        var working: DetailProbe? = null
        for (batch in probes.chunked(PROBE_BATCH)) {
            val matches = coroutineScope {
                batch.map { probe ->
                    async(Dispatchers.IO) { probe to fetchDetailEpisodes(probe, first.id) }
                }.awaitAll()
            }
            for ((probe, eps) in matches) {
                if (eps.isNotEmpty()) {
                    working = probe
                    dramas.add(
                        ApkDramaItem(
                            id = first.id, title = first.title, cover = first.cover,
                            category = first.category, note = first.note, episodes = eps
                        )
                    )
                    break
                }
            }
            if (working != null) break
        }
        val active = working ?: return ParsedPayload(payload.categories, emptyList(), ordered)

        val rest = ordered.drop(1).take(MAX_ENRICH_SUMMARIES - 1)
        for (batch in rest.chunked(PROBE_BATCH)) {
            val results = coroutineScope {
                batch.map { summary ->
                    async(Dispatchers.IO) { summary to fetchDetailEpisodes(active, summary.id) }
                }.awaitAll()
            }
            for ((summary, eps) in results) {
                if (eps.isNotEmpty()) {
                    dramas.add(
                        ApkDramaItem(
                            id = summary.id, title = summary.title, cover = summary.cover,
                            category = summary.category, note = summary.note, episodes = eps
                        )
                    )
                }
            }
        }
        return ParsedPayload(payload.categories, dramas, ordered)
    }

    private fun buildDetailProbes(info: StaticInfo, listApiUrl: String): List<DetailProbe> {
        val base = try {
            val uri = Uri.parse(listApiUrl)
            val scheme = uri.scheme ?: "https"
            val authority = uri.authority ?: return emptyList()
            "$scheme://$authority"
        } catch (ignored: Throwable) {
            return emptyList()
        }
        val paths = LinkedHashSet<String>()
        info.paths.filter {
            val l = it.lowercase(Locale.ROOT)
            l.contains("detail") || l.contains("info") || l.contains("episode") ||
                l.contains("chapter") || l.contains("play") || l.contains("video") ||
                l.contains("content") || l.contains("drama")
        }.forEach { if (scorePath(it) >= 0) paths.add(it) }
        COMMON_DETAIL_PATHS.forEach { paths.add(it) }
        // 部分接口直接用列表接口 + id 参数查详情
        try {
            Uri.parse(listApiUrl).path?.takeIf { it.isNotEmpty() && it != "/" }?.let { paths.add(it) }
        } catch (ignored: Throwable) {
        }

        val out = ArrayList<DetailProbe>()
        val query = "?id={ID}&dramaId={ID}&bookId={ID}&vid={ID}&playletId={ID}&page=1&pageSize=500"
        val minQuery = "?id={ID}"
        val body = "{\"id\":\"__ID__\",\"dramaId\":\"__ID__\",\"bookId\":\"__ID__\",\"vid\":\"__ID__\",\"playletId\":\"__ID__\",\"page\":1,\"pageSize\":500}"
        val pathList = paths.toList()
        for (path in pathList.take(6)) {
            out.add(DetailProbe(base + path + query))
        }
        for (path in pathList.take(6)) {
            out.add(DetailProbe(base + path + minQuery))
        }
        for (path in pathList.take(4)) {
            out.add(DetailProbe(base + path, body))
        }
        return out
    }

    private fun fetchDetailEpisodes(probe: DetailProbe, id: String): List<ApkDramaEpisode> {
        val url = probe.urlTemplate.replace("{ID}", Uri.encode(id))
        val resp = try {
            if (probe.bodyTemplate != null) {
                val escaped = id.replace("\\", "\\\\").replace("\"", "\\\"")
                requestText(url, post = true, body = probe.bodyTemplate.replace("__ID__", escaped))
            } else {
                requestText(url, post = false)
            }
        } catch (ignored: Throwable) {
            null
        }
        if (resp == null || resp.code !in 200..299) return emptyList()
        val text = resp.text?.trim().orEmpty()
        if (text.isEmpty() || text.startsWith("<")) return emptyList()
        val root = try {
            parseJsonLoose(text)?.let { unwrapStringRoot(it) }
        } catch (ignored: Throwable) {
            null
        } ?: return emptyList()
        val out = ArrayList<ApkDramaEpisode>()
        collectEpisodesFromElement(root, url, out, 0)
        return out
    }

    private fun collectEpisodesFromElement(
        element: JsonElement,
        apiUrl: String,
        out: MutableList<ApkDramaEpisode>,
        depth: Int
    ) {
        if (depth > 8 || out.size >= MAX_EPISODES_PER_DRAMA) return
        if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
            val s = element.asString.trim()
            if (s.length >= 4 && (s.startsWith("{") || s.startsWith("["))) {
                parseJsonLoose(s)?.let { collectEpisodesFromElement(it, apiUrl, out, depth + 1) }
            } else if (s.length >= 80 && BASE64_LONG_REGEX.matches(s)) {
                tryDecodeBase64Json(s)?.let { collectEpisodesFromElement(it, apiUrl, out, depth + 1) }
            }
            return
        }
        if (element.isJsonArray) {
            val arr = element.asJsonArray
            if (isEpisodeContainer(element)) {
                var idx = 1
                for (item in arr) {
                    val ep = parseEpisode(item, apiUrl, idx)
                    if (ep != null) {
                        out.add(ep.copy(index = idx))
                        idx++
                    }
                    if (out.size >= MAX_EPISODES_PER_DRAMA) break
                }
                return
            }
            for (item in arr) {
                collectEpisodesFromElement(item, apiUrl, out, depth + 1)
                if (out.size >= MAX_EPISODES_PER_DRAMA) return
            }
            return
        }
        if (!element.isJsonObject) return
        val obj = element.asJsonObject
        val container = findEpisodeArray(obj)
        if (container != null) {
            val value = container.second
            if (value.isJsonArray) {
                var idx = 1
                for (item in value.asJsonArray) {
                    val ep = parseEpisode(item, apiUrl, idx)
                    if (ep != null) {
                        out.add(ep.copy(index = idx))
                        idx++
                    }
                    if (out.size >= MAX_EPISODES_PER_DRAMA) break
                }
                if (out.isNotEmpty()) return
            } else if (value.isJsonObject) {
                var idx = 1
                for ((epKey, item) in value.asJsonObject.entrySet()) {
                    val urlRaw = if (item.isJsonPrimitive && item.asJsonPrimitive.isString) {
                        item.asString.trim()
                    } else if (item.isJsonObject) {
                        findEpisodeUrl(item.asJsonObject)
                    } else ""
                    val u = resolveUrl(apiUrl, urlRaw)
                    if (looksPlayableUrl(u)) {
                        out.add(ApkDramaEpisode(idx, "第${epKey}集", u))
                        idx++
                    }
                    if (out.size >= MAX_EPISODES_PER_DRAMA) break
                }
                if (out.isNotEmpty()) return
            }
        }
        for ((_, v) in obj.entrySet()) {
            collectEpisodesFromElement(v, apiUrl, out, depth + 1)
            if (out.size >= MAX_EPISODES_PER_DRAMA) return
        }
    }

    private fun extractDramas(root: JsonElement, apiUrl: String): ParsedPayload {
        val dramas = ArrayList<ApkDramaItem>()
        val summaries = ArrayList<DramaSummary>()
        val seenTitles = HashSet<String>()
        val seenSummaryKeys = HashSet<String>()
        val categorySet = LinkedHashSet<String>()
        val observedCategories = LinkedHashSet<String>()

        fun addDrama(item: ApkDramaItem) {
            if (item.title.isEmpty() || item.episodes.isEmpty()) return
            if (dramas.size >= MAX_DRAMAS) return
            val key = item.title + "|" + (item.cover.take(80)) + "|" + item.episodes.firstOrNull()?.url
            if (!seenTitles.add(key)) return
            dramas.add(item)
            if (item.category.isNotEmpty()) observedCategories.add(item.category)
        }

        fun addSummary(obj: JsonObject, category: String) {
            if (summaries.size >= MAX_DRAMAS) return
            val title = findString(obj, TITLE_KEYS)
            val coverRaw = findString(obj, COVER_KEYS)
            val id = findScalar(obj, DRAMA_ID_KEYS)
            if (title.isEmpty() || id.isEmpty() || coverRaw.isEmpty()) return
            val key = if (id.isNotEmpty()) id else title
            if (!seenSummaryKeys.add(key)) return
            val note = findString(obj, listOf("note", "remark", "subtitle", "desc", "description", "status", "episodeCount", "episode_count", "totalEpisodes", "total_episodes", "total"))
            summaries.add(
                DramaSummary(
                    id = id,
                    title = title,
                    cover = resolveUrl(apiUrl, coverRaw),
                    category = category,
                    note = note
                )
            )
        }

        fun scan(element: JsonElement, inheritedCategory: String, depth: Int) {
            if (depth > 8) return
            // 兼容 data 字段为 JSON 字符串 / Base64 的情况
            if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
                val s = element.asString.trim()
                if (s.length >= 4 && (s.startsWith("{") || s.startsWith("["))) {
                    parseJsonLoose(s)?.let { scan(it, inheritedCategory, depth + 1) }
                } else if (s.length >= 80 && BASE64_LONG_REGEX.matches(s)) {
                    tryDecodeBase64Json(s)?.let { scan(it, inheritedCategory, depth + 1) }
                }
                return
            }
            if (element.isJsonArray) {
                val arr = element.asJsonArray
                // 分类数组
                val firstObj = arr.firstOrNull { it.isJsonObject }?.asJsonObject
                if (firstObj != null && !looksLikeDrama(firstObj)) {
                    for (item in arr) {
                        if (!item.isJsonObject) continue
                        val obj = item.asJsonObject
                        val catName = findString(obj, listOf("name", "title", "categoryname", "typename", "label"))
                        if (catName.isNotEmpty() && catName.length <= 20 &&
                            !findString(obj, COVER_KEYS).let { it.startsWith("http") }
                        ) {
                            categorySet.add(catName)
                        }
                    }
                }
                for (item in arr) scan(item, inheritedCategory, depth + 1)
                return
            }
            if (!element.isJsonObject) return
            val obj = element.asJsonObject
            val ownCategory = findCategory(obj) ?: inheritedCategory
            if (looksLikeDrama(obj)) {
                val drama = buildDrama(obj, apiUrl, ownCategory, dramas.size)
                if (drama != null) addDrama(drama)
                return
            }
            if (looksLikeDramaSummary(obj)) {
                addSummary(obj, ownCategory)
                return
            }
            for ((_, v) in obj.entrySet()) {
                scan(v, ownCategory, depth + 1)
            }
        }

        scan(root, "", 0)

        val categories = LinkedHashSet<String>()
        categories.add("全部")
        categorySet.forEach { categories.add(it) }
        observedCategories.forEach { categories.add(it) }
        summaries.forEach { if (it.category.isNotEmpty()) categories.add(it.category) }
        return ParsedPayload(categories.toList(), dramas, summaries)
    }

    /** 读取字符串或数字类型的标量字段（用于 id、集号等可能是数字的字段） */
    private fun findScalar(obj: JsonObject, keys: List<String>): String {
        for (key in keys) {
            val v = obj.get(key) ?: continue
            if (v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isString || p.isNumber) {
                    val s = p.asString.trim()
                    if (s.isNotEmpty()) return s
                }
            }
        }
        val lowerKeys = keys.map { it.lowercase(Locale.ROOT) }
        for ((k, v) in obj.entrySet()) {
            val lk = k.lowercase(Locale.ROOT)
            if (lk !in lowerKeys) continue
            if (v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isString || p.isNumber) {
                    val s = p.asString.trim()
                    if (s.isNotEmpty()) return s
                }
            }
        }
        return ""
    }

    private fun findString(obj: JsonObject, keys: List<String>): String {
        for (key in keys) {
            val v = obj.get(key)
            if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                val s = v.asString.trim()
                if (s.isNotEmpty()) return s
            }
        }
        val lowerKeys = keys.map { it.lowercase(Locale.ROOT) }
        for ((k, v) in obj.entrySet()) {
            val lk = k.lowercase(Locale.ROOT)
            if (lk !in lowerKeys) continue
            if (v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                val s = v.asString.trim()
                if (s.isNotEmpty()) return s
            }
        }
        // 宽松匹配：字段名包含 cover / poster / title 等
        for ((k, v) in obj.entrySet()) {
            if (!v.isJsonPrimitive || !v.asJsonPrimitive.isString) continue
            val lk = k.lowercase(Locale.ROOT)
            val s = v.asString.trim()
            if (s.isEmpty() || s.length > 300) continue
            if (keys === COVER_KEYS && (lk.contains("cover") || lk.contains("poster") || lk.contains("pic")) &&
                (s.startsWith("http") || s.startsWith("/"))
            ) return s
            if (keys === TITLE_KEYS && (lk.endsWith("title") || lk.endsWith("name")) &&
                !lk.contains("icon") && !lk.contains("file") && !lk.contains("pack") &&
                !lk.contains("user") && !s.startsWith("http")
            ) return s
        }
        return ""
    }

    private fun findCategory(obj: JsonObject): String? {
        for (key in listOf("category", "categoryname", "category_name", "typename", "type_name", "channelname", "channel_name", "groupname", "group_name")) {
            val v = obj.get(key) ?: continue
            if (v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                val s = v.asString.trim()
                if (s.isNotEmpty() && s.length <= 20 && !s.matches(Regex("\\d+"))) return s
            }
        }
        return null
    }

    private fun looksLikeDrama(obj: JsonObject): Boolean {
        val title = findString(obj, TITLE_KEYS)
        if (title.isEmpty() || title.length > 80) return false
        if (title.startsWith("http") || title.startsWith("{") || title.startsWith("[")) return false
        if (looksLikeEpisode(obj)) return false
        val hasEpisodes = findEpisodeArray(obj) != null
        val directUrl = findEpisodeUrl(obj)
        val hasDirectUrl = directUrl.startsWith("http") || directUrl.startsWith("/")
        val hasCover = findString(obj, COVER_KEYS).isNotEmpty()
        return hasEpisodes || (hasDirectUrl && hasCover)
    }

    private fun looksLikeDramaSummary(obj: JsonObject): Boolean {
        val title = findString(obj, TITLE_KEYS)
        if (title.isEmpty() || title.length > 80) return false
        if (title.startsWith("http") || title.startsWith("{") || title.startsWith("[")) return false
        if (looksLikeEpisode(obj)) return false
        if (findEpisodeArray(obj) != null) return false
        val cover = findString(obj, COVER_KEYS)
        val hasCover = cover.startsWith("http") || cover.startsWith("/") || cover.startsWith("//")
        val id = findScalar(obj, DRAMA_ID_KEYS)
        return hasCover && id.isNotEmpty() && id.length <= 64
    }

    private fun looksLikeEpisode(obj: JsonObject): Boolean {
        val url = findEpisodeUrl(obj)
        if (url.isEmpty()) return false
        return (url.startsWith("http") || url.startsWith("/") || url.startsWith("//")) &&
            url.length > 8
    }

    private fun looksEpisodeUrlString(s: String): Boolean {
        val u = s.trim()
        if (u.length < 8) return false
        if (u.contains("{") || u.contains("}") || u.contains("\${") || u.contains("%s")) return false
        val lower = u.lowercase(Locale.ROOT)
        val looksUrl = lower.startsWith("http://") || lower.startsWith("https://") ||
            lower.startsWith("/") || lower.startsWith("//") ||
            lower.contains(".m3u8") || lower.contains(".mp4") ||
            lower.contains(".flv") || lower.contains(".mkv")
        return looksUrl && looksPlayableUrl(u)
    }

    /** 先按已知字段名找播放地址，找不到时再扫描对象内带播放语义字段的字符串值（排除图片等静态资源） */
    private fun findEpisodeUrl(obj: JsonObject): String {
        val direct = findString(obj, EPISODE_URL_KEYS)
        if (direct.isNotEmpty() && looksEpisodeUrlString(direct)) return direct
        val urlKeyHints = listOf("url", "play", "video", "m3u8", "stream", "src", "link", "file", "path", "address", "media")
        for ((k, v) in obj.entrySet()) {
            if (!v.isJsonPrimitive || !v.asJsonPrimitive.isString) continue
            val lk = k.lowercase(Locale.ROOT)
            if (lk.contains("cover") || lk.contains("pic") || lk.contains("img") ||
                lk.contains("image") || lk.contains("poster") || lk.contains("icon") ||
                lk.contains("logo") || lk.contains("share") || lk.contains("web") || lk.contains("h5")
            ) continue
            if (urlKeyHints.none { lk.contains(it) }) continue
            val s = v.asString.trim()
            if (s.length > 400) continue
            if (looksEpisodeUrlString(s)) return s
        }
        return ""
    }

    private fun findEpisodeArray(obj: JsonObject): Pair<String, JsonElement>? {
        // 按优先级查找剧集数组
        for (key in EPISODE_KEYS) {
            val v = obj.get(key) ?: continue
            if (isEpisodeContainer(v)) return key to v
        }
        for ((k, v) in obj.entrySet()) {
            val lk = k.lowercase(Locale.ROOT)
            if (lk in EPISODE_KEYS) continue
            if ((lk.contains("episode") || lk.contains("chapter") || lk.contains("play") ||
                    lk.contains("ep") || lk.contains("url")) && isEpisodeContainer(v)
            ) return k to v
        }
        // 兜底：字段名不认识时，按内容判断是否为剧集数组
        for ((k, v) in obj.entrySet()) {
            if (isEpisodeContainer(v)) return k to v
        }
        return null
    }

    private fun isEpisodeContainer(v: JsonElement): Boolean {
        if (v.isJsonArray) {
            val arr = v.asJsonArray
            if (arr.size() == 0) return false
            val first = arr.firstOrNull { !it.isJsonNull } ?: return false
            if (first.isJsonPrimitive && first.asJsonPrimitive.isString) {
                val s = first.asString
                return s.startsWith("http") || s.startsWith("/") || s.contains(".m3u8") ||
                    s.contains(".mp4") || s.startsWith("{")
            }
            if (first.isJsonObject) {
                val o = first.asJsonObject
                if (looksLikeEpisode(o)) return true
                // 有些章节对象结构：{name, url}
                val hasUrl = findEpisodeUrl(o).let {
                    it.startsWith("http") || it.startsWith("/") || it.contains(".m3u8") || it.contains(".mp4")
                }
                return hasUrl
            }
            return false
        }
        if (v.isJsonObject) {
            // {"1":"http://...","2":"http://..."} 形式
            val o = v.asJsonObject
            if (o.entrySet().isEmpty()) return false
            val first = o.entrySet().first().value
            if (first.isJsonPrimitive && first.asJsonPrimitive.isString) {
                val s = first.asString
                return s.startsWith("http") || s.startsWith("/") || s.contains(".m3u8")
            }
            return false
        }
        return false
    }

    private fun buildDrama(obj: JsonObject, apiUrl: String, category: String, index: Int): ApkDramaItem? {
        val title = findString(obj, TITLE_KEYS)
        if (title.isEmpty()) return null
        val coverRaw = findString(obj, COVER_KEYS)
        val cover = resolveUrl(apiUrl, coverRaw)
        val episodes = ArrayList<ApkDramaEpisode>()
        val container = findEpisodeArray(obj)
        if (container != null) {
            val value = container.second
            when {
                value.isJsonArray -> {
                    var epIndex = 1
                    for (item in value.asJsonArray) {
                        val ep = parseEpisode(item, apiUrl, epIndex)
                        if (ep != null) {
                            episodes.add(ep.copy(index = epIndex))
                            epIndex++
                        }
                        if (episodes.size >= MAX_EPISODES_PER_DRAMA) break
                    }
                }
                value.isJsonObject -> {
                    var epIndex = 1
                    for ((epKey, item) in value.asJsonObject.entrySet()) {
                        val urlRaw = if (item.isJsonPrimitive && item.asJsonPrimitive.isString) {
                            item.asString.trim()
                        } else if (item.isJsonObject) {
                            findEpisodeUrl(item.asJsonObject)
                        } else ""
                        val url = resolveUrl(apiUrl, urlRaw)
                        if (looksPlayableUrl(url)) {
                            episodes.add(ApkDramaEpisode(epIndex, "第${epKey}集", url))
                            epIndex++
                        }
                        if (episodes.size >= MAX_EPISODES_PER_DRAMA) break
                    }
                }
            }
        }
        if (episodes.isEmpty()) {
            val urlRaw = findEpisodeUrl(obj)
            val url = resolveUrl(apiUrl, urlRaw)
            if (looksPlayableUrl(url)) {
                episodes.add(ApkDramaEpisode(1, "第1集", url))
            }
        }
        if (episodes.isEmpty()) return null

        val note = findString(obj, listOf("note", "remark", "subtitle", "desc", "description", "status", "episodeCount", "episode_count", "totalEpisodes", "total_episodes", "total"))
        val id = findScalar(obj, DRAMA_ID_KEYS)
            .ifEmpty { "apk_${index}_${title.hashCode()}" }
        return ApkDramaItem(
            id = id,
            title = title,
            cover = cover,
            category = category,
            note = note,
            episodes = episodes.toList()
        )
    }

    private fun parseEpisode(item: JsonElement, apiUrl: String, fallbackIndex: Int): ApkDramaEpisode? {
        if (item.isJsonPrimitive && item.asJsonPrimitive.isString) {
            val url = resolveUrl(apiUrl, item.asString.trim())
            if (!looksPlayableUrl(url)) return null
            return ApkDramaEpisode(fallbackIndex, "第${fallbackIndex}集", url)
        }
        if (!item.isJsonObject) return null
        val obj = item.asJsonObject
        val urlRaw = findEpisodeUrl(obj)
        val url = resolveUrl(apiUrl, urlRaw)
        if (!looksPlayableUrl(url)) return null
        val name = findString(obj, EPISODE_NAME_KEYS).ifEmpty { "第${fallbackIndex}集" }
        val numRaw = findScalar(obj, listOf("epindex", "ep_index", "epnum", "ep_num", "num", "index", "episode", "order", "sort"))
        val num = numRaw.toIntOrNull() ?: fallbackIndex
        return ApkDramaEpisode(num, name, url)
    }

    private fun looksPlayableUrl(url: String): Boolean {
        val u = url.trim()
        if (u.length < 8) return false
        // 过滤地址模板（如 /play/{id}、%s 占位符）
        if (u.contains("{") || u.contains("}") || u.contains("\${") || u.contains("%s")) return false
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

    private fun resolveUrl(base: String, raw: String): String {
        val r = raw.trim()
        if (r.isEmpty()) return ""
        if (r.startsWith("http://", true) || r.startsWith("https://", true)) return r
        return try {
            if (r.startsWith("//")) {
                val scheme = Uri.parse(base).scheme ?: "https"
                return "$scheme:$r"
            }
            URL(URL(base), r).toString()
        } catch (ignored: Throwable) {
            ""
        }
    }

    private fun requestText(url: String, post: Boolean, body: String = "{}"): HttpText? {
        return try {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", mobileUa())
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "zh-CN,zh;q=0.9")
            if (post) {
                val requestBody = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), body)
                builder.post(requestBody)
            } else {
                builder.get()
            }
            client.newCall(builder.build()).execute().use { response ->
                val code = response.code()
                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (contentType.contains("text/html") && code in 200..299) return HttpText(code, null)
                val respBody = response.body()
                if (respBody != null && respBody.contentLength() > MAX_TEXT_BYTES) {
                    return HttpText(code, null)
                }
                val text = respBody?.let { readonlyText(it.byteStream(), MAX_TEXT_BYTES.toLong()) }
                HttpText(code, text)
            }
        } catch (e: SocketTimeoutException) {
            null
        } catch (e: Throwable) {
            null
        }
    }

    private fun readonlyText(input: InputStream, max: Long): String? {
        return try {
            input.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > max) return null
                    out.write(buf, 0, read)
                }
                String(out.toByteArray(), Charsets.UTF_8)
            }
        } catch (ignored: Throwable) {
            null
        }
    }

    private fun mobileUa(): String =
        "Mozilla/5.0 (Linux; Android 12; Pixel 5) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
}
