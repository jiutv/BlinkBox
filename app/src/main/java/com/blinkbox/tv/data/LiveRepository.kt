package com.blinkbox.tv.data

import com.blinkbox.tv.model.LiveGroup

/**
 * 直播源加载：配置里的内联频道直接使用，外部 M3U / TXT 地址按需拉取。
 */
class LiveRepository(
    private val api: TvBoxApi,
) {

    suspend fun load(groups: List<LiveGroup>): Result<List<LiveGroup>> {
        if (groups.isEmpty()) return Result.success(emptyList())
        val result = mutableListOf<LiveGroup>()
        var lastError: Throwable? = null

        for (group in groups) {
            if (group.channels.isNotEmpty()) {
                result += group
                continue
            }
            val source = group.sourceUrl?.takeIf { it.isNotBlank() } ?: continue
            val headers = buildMap {
                putAll(group.headers)
                group.ua?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
            }
            val textResult = api.fetchText(source, headers)
            val text = textResult.getOrNull()
            if (text == null) {
                lastError = textResult.exceptionOrNull()
                continue
            }
            val channels = LiveParser.parse(text, group)
            if (channels.isEmpty()) {
                lastError = IllegalStateException("直播源 ${group.name} 没有解析到频道")
                continue
            }
            result += group.copy(
                channels = channels,
                epg = group.epg ?: LiveParser.epgUrl(text),
            )
        }

        if (result.isEmpty()) {
            return Result.failure(lastError ?: IllegalStateException("直播源为空"))
        }
        return Result.success(result)
    }
}
