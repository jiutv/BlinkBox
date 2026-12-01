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

        val candidates = parses.filter {
            it.url.isNotBlank() && (it.type == 1 || it.type == 2)
        }
        if (candidates.isEmpty()) {
            val message = if (parses.isEmpty()) {
                "该配置没有提供解析接口"
            } else {
                "解析接口需要 WebView，当前版本暂不支持"
            }
            return Result.failure(IllegalStateException(message))
        }

        var lastError: Throwable? = null
        for (parse in candidates) {
            val merged = parse.copy(headers = baseHeaders + parse.headers)
            val result = api.resolveParse(merged, direct)
            if (result.isSuccess) {
                return Result.success(result.getOrThrow())
            }
            lastError = result.exceptionOrNull()
        }
        return Result.failure(lastError ?: IllegalStateException("解析失败"))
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
