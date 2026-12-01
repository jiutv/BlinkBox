package com.blinkbox.tv.data

import com.blinkbox.tv.model.Episode
import com.blinkbox.tv.model.ParseConfig
import com.blinkbox.tv.model.PlaybackSource
import com.blinkbox.tv.model.SiteConfig

/**
 * 播放地址决策：Spider 站点交给独立进程，普通站点直链优先，其次按配置顺序尝试 type 1/2 解析接口。
 */
class PlaybackResolver(
    private val api: TvBoxApi,
    private val spider: SpiderRepository,
) {

    suspend fun resolve(
        episode: Episode,
        site: SiteConfig?,
        parses: List<ParseConfig>,
    ): Result<PlaybackSource> {
        if (site?.isSpider == true) {
            val spiderResult = spider.player(site, episode)
            if (spiderResult.isSuccess) return spiderResult
        }
        val raw = episode.url.trim()
        val proxied = raw.startsWith("proxy://")
        val direct = com.github.catvod.Proxy.normalize(raw)
        if (direct.isBlank()) return Result.failure(IllegalArgumentException("播放地址为空"))
        val baseHeaders = site?.headers.orEmpty()
        if (proxied || looksDirect(direct)) {
            return Result.success(PlaybackSource(direct, baseHeaders))
        }

        var lastError: Throwable? = null

        // 1) JSON 解析接口（type 1/2）
        val jsonParsers = parses.filter {
            it.url.isNotBlank() && (it.type == 1 || it.type == 2)
        }
        for (parse in jsonParsers) {
            val merged = parse.copy(headers = baseHeaders + parse.headers)
            val result = api.resolveParse(merged, direct)
            if (result.isSuccess) {
                return Result.success(result.getOrThrow())
            }
            val error = result.exceptionOrNull()
            if (error is WebParseRequired) {
                // 解析接口返回 {"parse":1,"url":...}，需要 WebView 继续嗅探
                val web = WebParse.resolve(
                    direct,
                    listOf(error.url),
                    baseHeaders + error.headers,
                    error.userAgent,
                )
                if (web.isSuccess) return web
                lastError = web.exceptionOrNull() ?: error
            } else {
                lastError = error
            }
        }

        // 2) 网页解析接口（type 0 / SuperParse）：按播放 flag 选择，未匹配则使用全部
        val webParsers = parses.filter { it.url.isNotBlank() && (it.type == 0 || it.type == 3) }
        if (webParsers.isNotEmpty()) {
            val matched = webParsers.filter { matchesFlag(it, episode.group) }
            val selected = matched.ifEmpty { webParsers }
            val pages = selected.map { webParseUrl(it, direct) }
            val web = WebParse.resolve(direct, pages, baseHeaders)
            if (web.isSuccess) return web
            lastError = web.exceptionOrNull() ?: lastError
        }

        if (jsonParsers.isEmpty() && webParsers.isEmpty()) {
            val message = if (parses.isEmpty()) {
                "该配置没有提供解析接口"
            } else {
                "解析接口均不可用"
            }
            return Result.failure(IllegalStateException(message))
        }
        return Result.failure(lastError ?: IllegalStateException("解析失败"))
    }

    private fun matchesFlag(parse: ParseConfig, flag: String): Boolean =
        parse.flags.isEmpty() || (flag.isNotBlank() && parse.flags.any { it.equals(flag, true) })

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
