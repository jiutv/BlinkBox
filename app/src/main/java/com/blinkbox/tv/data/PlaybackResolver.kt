package com.blinkbox.tv.data

import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.ParseConfig
import com.blinkbox.tv.model.PlaybackSource
import com.blinkbox.tv.model.SiteConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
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
                    it.url.isNotBlank() && (it.type == 0 || it.type == 3)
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

        // 并行竞速：所有 JSON 解析接口 + 网页解析聚合页同时开跑，谁先拿到播放地址谁赢
        val jsonParsers = parses.filter {
            it.url.isNotBlank() && (it.type == 1 || it.type == 2)
        }
        val webParsers = parses.filter {
            it.url.isNotBlank() && (it.type == 0 || it.type == 3)
        }
        if (jsonParsers.isEmpty() && webParsers.isEmpty()) {
            return Result.failure(
                lastError ?: IllegalStateException(
                    if (parses.isEmpty()) "该配置没有提供解析接口" else "解析接口均不可用",
                ),
            )
        }

        val attempts = ArrayList<suspend () -> Result<PlaybackSource>>(jsonParsers.size + 1)
        for (parse in jsonParsers) {
            attempts += {
                val merged = parse.copy(headers = baseHeaders + parse.headers)
                val result = api.resolveParse(merged, direct)
                val error = result.exceptionOrNull()
                if (error is WebParseRequired) {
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
        }
        if (webParsers.isNotEmpty()) {
            // 多个网页接口聚合到同一个隐藏 WebView 的 iframe 里并发加载
            val selected = webParsers.filter { matchesFlag(it, episode.group) }.ifEmpty { webParsers }
            val pages = selected.map { webParseUrl(it, direct) }
            attempts += { WebParse.resolve(direct, pages, baseHeaders) }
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
