package com.blinkbox.tv.data

import com.blinkbox.tv.model.PlaybackSource

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 点播 m3u8 去广告：拉取播放列表 → M3u8 净化 → 存入 :spider 进程的 /proxyM3u8 槽位。
 * 任一环节失败都回退原地址，不影响正常播放。
 */
object M3u8Purify {

    private const val FETCH_TIMEOUT_MS = 5_000L

    private const val STORE_TIMEOUT_MS = 8_000L

    fun isM3u8(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".m3u8") || path.endsWith(".m3u")
    }

    suspend fun wrap(
        api: TvBoxApi,
        spider: SpiderRepository,
        source: PlaybackSource,
    ): PlaybackSource {
        if (!isM3u8(source.url)) return source
        if (source.url.startsWith("http://127.0.0.1") || source.url.startsWith("http://localhost")) {
            return source
        }
        // 部分 CDN 会拒绝非浏览器 UA；没有显式 UA 时用桌面 Chrome 拉播放列表
        val hasUa = source.headers.keys.any { it.equals("User-Agent", ignoreCase = true) }
        val fetchHeaders = if (hasUa) {
            source.headers
        } else {
            source.headers + ("User-Agent" to UserAgents.PC)
        }
        val (finalUrl, text) = withTimeoutOrNull(FETCH_TIMEOUT_MS) {
            api.fetchTextWithUrl(source.url, fetchHeaders).getOrNull()
        } ?: return source
        if (!text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("#EXTM3U")) return source
        val purified = withContext(Dispatchers.Default) {
            runCatching { M3u8.purify(text, finalUrl) }.getOrNull()
        } ?: return source
        if (purified == text) return source
        val key = withTimeoutOrNull(STORE_TIMEOUT_MS) {
            spider.putM3u8(purified).getOrNull()
        } ?: return source
        Diagnostics.log("m3u8", "去广告完成，删除 ${M3u8.currentAdCount} 个分片")
        return source.copy(
            // 保留 .m3u8 后缀，ExoPlayer 才能按 HLS 解析本地地址
            url = "http://127.0.0.1:${com.github.catvod.Proxy.getPort()}/proxyM3u8/playlist.m3u8?k=$key",
        )
    }
}
