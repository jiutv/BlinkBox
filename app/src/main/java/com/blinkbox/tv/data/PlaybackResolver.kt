package com.blinkbox.tv.data

import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.ParseConfig
import com.blinkbox.tv.model.PlaybackKind
import com.blinkbox.tv.model.PlaybackSource
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.toPlaybackDrm
import com.blinkbox.tv.model.toPlaybackTimeshift
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import android.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * 播放地址决策：Spider 站点交给独立进程，普通站点直链优先，
 * 其余解析接口（JSON / WebView）并发竞速，先成功的先播。
 */
class PlaybackResolver(
    private val api: TvBoxApi,
    private val spider: SpiderRepository,
) {

    private companion object {
        const val TOTAL_TIMEOUT_MS = 30_000L
    }

    suspend fun resolve(
        episode: Episode,
        site: SiteConfig?,
        parses: List<ParseConfig>,
        flags: List<String> = emptyList(),
        filterAds: Boolean = true,
    ): Result<PlaybackSource> {
        val result = resolveSource(episode, site, parses, flags)
        val source = result.getOrNull() ?: return result
        val withGlobal = source.copy(headers = ConfigHeaders.merged(source.headers))
        val purified = if (filterAds) {
            try {
                M3u8Purify.wrap(api, spider, withGlobal)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (ignored: Throwable) {
                withGlobal
            }
        } else {
            withGlobal
        }
        return Result.success(purified)
    }

    private suspend fun resolveSource(
        episode: Episode,
        site: SiteConfig?,
        parses: List<ParseConfig>,
        flags: List<String>,
    ): Result<PlaybackSource> {
        var lastError: Throwable? = null

        if (site?.isSpider == true) {
            val spiderResult = spider.player(site, episode, flags)
            if (spiderResult.isSuccess) return spiderResult
            val error = spiderResult.exceptionOrNull()
            if (error is WebParseRequired) {
                // spider 返回 parse=1：地址是解析页，直接交给嗅探 WebView
                val web = WebParse.resolve(
                    error.url,
                    listOf(error.url),
                    error.headers,
                    error.userAgent,
                )
                if (web.isSuccess) return web
                lastError = web.exceptionOrNull() ?: error
            }
            if (error is SuperParseRequired) {
                // JAR 的 webParse()：把配置里的网页解析接口聚合成一个 iframe 页面
                val webParsers = parses.filter {
                    it.url.isNotBlank() && it.type == 0
                }
                val selected = error.flag?.takeIf { it.isNotBlank() }
                    ?.let { flag ->
                        webParsers.filter { matchesFlag(it, flag) }.ifEmpty { webParsers }
                    }
                    ?: webParsers
                val pages = selected.map { webParseUrl(it, error.videoUrl) }
                val web = if (pages.isEmpty()) {
                    Result.failure(IllegalStateException("SuperParse 缺少可用的网页解析接口"))
                } else {
                    WebParse.resolve(error.videoUrl, pages, error.headers, error.userAgent)
                }
                if (web.isSuccess) return web
                lastError = web.exceptionOrNull() ?: error
            }
        }
        val raw = episode.url.trim()
        val (playUrl, pushHeaders) = extractPush(raw, site?.headers.orEmpty())
        val proxied = playUrl.startsWith("proxy://")
        val direct = com.github.catvod.Proxy.normalize(playUrl)
        if (direct.isBlank()) return Result.failure(IllegalArgumentException("播放地址为空"))
        val baseHeaders = ConfigHeaders.merged(pushHeaders)
        if (proxied || looksDirect(direct)) {
            return Result.success(PlaybackSource(direct, baseHeaders))
        }

        // 并行竞速：JSON 解析、JAR jsonExt/jsonMix、网页解析聚合页同时开跑，谁先拿到播放地址谁赢
        val jsonParsers = parses.filter { it.url.isNotBlank() && it.type == 1 }
        val extParsers = parses.filter { it.url.isNotBlank() && it.type == 2 }
        val mixParsers = parses.filter { it.url.isNotBlank() && it.type == 3 }
        val webParsers = parses.filter { it.url.isNotBlank() && it.type == 0 }
        // type 4：超级解析，自身不直接解析，而是把上面所有通道按 flag 并联
        val superParsers = parses.filter { it.url.isNotBlank() && it.type == 4 }
        val jarSite = site?.takeIf { it.isSpider && !it.isJsSource }
        if (jsonParsers.isEmpty() && extParsers.isEmpty() &&
            mixParsers.isEmpty() && webParsers.isEmpty() && superParsers.isEmpty()
        ) {
            return Result.failure(
                lastError ?: IllegalStateException(
                    if (parses.isEmpty()) "该配置没有提供解析接口" else "解析接口均不可用",
                ),
            )
        }

        suspend fun httpParse(parse: ParseConfig): Result<PlaybackSource> {
            val merged = parse.copy(headers = baseHeaders + parse.headers)
            val result = api.resolveParse(merged, direct)
            val error = result.exceptionOrNull()
            return if (error is WebParseRequired) {
                // 解析接口返回 {"parse":1,"url":...}，这条线路继续用 WebView 嗅探
                WebParse.resolve(
                    direct,
                    listOf(error.url),
                    baseHeaders + error.headers,
                    error.userAgent,
                )
            } else {
                result
            }
        }

        val channels = ArrayList<ParseChannel>()
        for (parse in jsonParsers) {
            channels += ParseChannel(parse.flags) { httpParse(parse) }
        }
        if (jarSite != null && extParsers.isNotEmpty()) {
            // type 2：JAR 内 com.github.catvod.parser.Json<key>
            val jxs = parses.filter { it.type == 1 }.associate { it.name to extUrl(it) }
            for (parse in extParsers) {
                channels += ParseChannel(parse.flags) {
                    spider.jsonExt(jarSite, parse.url, jxs, direct)
                        .mapCatching { parseJarResult(it, baseHeaders) }
                }
            }
        }
        if (jarSite != null && mixParsers.isNotEmpty()) {
            // type 3：JAR 内 com.github.catvod.parser.Mix<key>
            val jxs = parses.associate { it.name to mixMap(it) }
            for (parse in mixParsers) {
                channels += ParseChannel(parse.flags) {
                    spider.jsonExtMix(
                        jarSite,
                        episode.group,
                        parse.url,
                        parse.name,
                        jxs,
                        direct,
                    ).mapCatching { parseJarResult(it, baseHeaders) }
                }
            }
        }
        if (webParsers.isNotEmpty()) {
            // 多个网页接口聚合到同一个隐藏 WebView 的 iframe 里并发加载
            channels += ParseChannel(emptyList()) {
                val selected = webParsers.filter { matchesFlag(it, episode.group) }.ifEmpty { webParsers }
                WebParse.resolve(direct, selected.map { webParseUrl(it, direct) }, baseHeaders)
            }
        }

        val attempts = ArrayList<suspend () -> Result<PlaybackSource>>(
            channels.size + superParsers.size,
        )
        if (superParsers.isNotEmpty()) {
            // 超级解析：每个 type 4 入口都扇出到全部通道，按自己的 flag 优先筛选
            for (superParse in superParsers) {
                attempts += {
                    val preferred = channels.filter { channel ->
                        channel.flags.isEmpty() || superParse.flags.isEmpty() ||
                            channel.flags.any { flag ->
                                superParse.flags.any { it.equals(flag, true) }
                            }
                    }
                    val selected = preferred.ifEmpty { channels }
                    if (selected.isNotEmpty()) {
                        race(selected.map { it.run })
                    } else if (superParse.url.isNotBlank()) {
                        // 配置里只给了 type 4，没有其它通道时，把它本身当作 JSON 解析接口
                        httpParse(superParse)
                    } else {
                        Result.failure(IllegalStateException("SuperParse 缺少可用的解析通道"))
                    }
                }
            }
        } else {
            channels.forEach { channel -> attempts += channel.run }
        }
        return race(attempts)
    }

    /**
     * 多个解析线路并发执行，第一个成功的结果胜出；其余线路（含 WebView）立即取消。
     */
    private suspend fun race(
        attempts: List<suspend () -> Result<PlaybackSource>>,
    ): Result<PlaybackSource> = coroutineScope {
        val winner = CompletableDeferred<Result<PlaybackSource>>()
        val firstFailure = AtomicReference<Throwable?>(null)
        val remaining = AtomicInteger(attempts.size)
        val jobs = attempts.map { attempt ->
            launch {
                val result = try {
                    attempt()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (th: Throwable) {
                    Result.failure(th)
                }
                if (result.isSuccess) {
                    winner.complete(result)
                } else {
                    firstFailure.compareAndSet(null, result.exceptionOrNull())
                    if (remaining.decrementAndGet() == 0) {
                        winner.complete(
                            Result.failure(
                                firstFailure.get() ?: IllegalStateException("解析失败"),
                            ),
                        )
                    }
                }
            }
        }
        val result = withTimeoutOrNull(TOTAL_TIMEOUT_MS) { winner.await() }
            ?: Result.failure(IllegalStateException("解析超时"))
        jobs.forEach { it.cancel() }
        result
    }

    private fun matchesFlag(parse: ParseConfig, flag: String): Boolean =
        parse.flags.isEmpty() || (flag.isNotBlank() && parse.flags.any { it.equals(flag, true) })

    /**
     * TVBox 的推送链接：`push://<真实地址>`；
     * 部分配置还会把请求头编码在 `@Headers=<urlencoded json>@` 里。
     */
    private fun extractPush(
        raw: String,
        base: Map<String, String>,
    ): Pair<String, Map<String, String>> {
        var url = raw
        val headers = LinkedHashMap(base)
        val marker = "@Headers="
        val start = url.indexOf(marker)
        if (start >= 0) {
            val valueStart = start + marker.length
            val end = url.indexOf('@', valueStart)
            if (end > valueStart) {
                val text = runCatching {
                    java.net.URLDecoder.decode(url.substring(valueStart, end), "UTF-8")
                }.getOrNull()
                runCatching {
                    Json.parseToJsonElement(text.orEmpty()).jsonObject
                }.getOrNull()?.forEach { (name, value) ->
                    val content = (value as? JsonPrimitive)?.content
                    if (name.isNotBlank() && !content.isNullOrBlank()) headers[name] = content
                }
                url = url.substring(0, start) + url.substring(end + 1)
            }
        }
        if (url.startsWith("push://", ignoreCase = true)) {
            url = url.substring("push://".length)
        }
        return url to headers
    }

    private fun webParseUrl(parse: ParseConfig, videoUrl: String): String {
        val encoded = java.net.URLEncoder.encode(videoUrl, "UTF-8")
        return if (parse.url.contains("{url}")) {
            parse.url.replace("{url}", encoded)
        } else {
            parse.url + encoded
        }
    }

    /**
     * FongMi Parse.extUrl()：type 1 的 ext 以 `cat_ext=<base64url>` 注入到 query。
     */
    private fun extUrl(parse: ParseConfig): String {
        val ext = parse.ext?.takeIf { it.isNotBlank() && it != "{}" && it != "null" }
            ?: return parse.url
        val index = parse.url.indexOf('?')
        if (index < 0) return parse.url
        val encoded = Base64.encodeToString(
            ext.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP,
        )
        return parse.url.substring(0, index + 1) + "cat_ext=" + encoded +
            "&" + parse.url.substring(index + 1)
    }

    /** FongMi Parse.mixMap()：解析接口的 type/ext/url 描述。 */
    private fun mixMap(parse: ParseConfig): Map<String, String> = linkedMapOf(
        "type" to parse.type.toString(),
        "ext" to (parse.ext ?: "{}"),
        "url" to parse.url,
    )

    /** 把 JAR jsonExt/jsonMix 返回的 JSON 转成播放源。 */
    private suspend fun parseJarResult(
        raw: String,
        baseHeaders: Map<String, String>,
    ): PlaybackSource {
        if (raw.isBlank()) error("JAR 解析接口返回为空")
        val element = Json.parseToJsonElement(raw)
        val root = (element as? JsonArray)?.firstOrNull() as? JsonObject
            ?: element.jsonObject
        val headers = baseHeaders + root.jarHeaders()
        val url = root.jarUrl() ?: error("JAR 解析接口缺少播放地址")
        val fixed = if (url.startsWith("//")) "https:$url" else url
        val parse = (root["parse"] as? JsonPrimitive)?.content?.trim()?.toIntOrNull() ?: 0
        if (parse == 1) {
            return WebParse.resolve(fixed, listOf(fixed), headers).getOrThrow()
        }
        return PlaybackSource(
            url = fixed,
            headers = headers,
            kind = PlaybackKind.Parsed,
            drm = root.toPlaybackDrm(),
            timeshift = root.toPlaybackTimeshift(),
        )
    }

    private fun JsonObject.jarUrl(): String? {
        val direct = (this["url"] as? JsonPrimitive)?.content?.trim()
        if (!direct.isNullOrBlank() && direct != "null") return direct
        return ((this["data"] as? JsonObject)?.get("url") as? JsonPrimitive)
            ?.content?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.jarHeaders(): Map<String, String> {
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

    private fun looksDirect(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".m3u8") ||
            path.endsWith(".mp4") ||
            path.endsWith(".flv") ||
            path.endsWith(".mkv") ||
            path.endsWith(".ts") ||
            path.endsWith(".mpd") ||
            url.startsWith("rtmp://") ||
            url.startsWith("rtsp://") ||
            url.startsWith("udp://") ||
            url.startsWith("rtp://")
    }
}

/** 一条解析通道：flag 用于 SuperParse 按线路筛选，run 是真正执行的解析动作。 */
private class ParseChannel(
    val flags: List<String>,
    val run: suspend () -> Result<PlaybackSource>,
)
