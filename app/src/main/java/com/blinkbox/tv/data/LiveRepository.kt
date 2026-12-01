package com.blinkbox.tv.data

import com.blinkbox.tv.model.EpgProgram
import com.blinkbox.tv.model.LiveBundle
import com.blinkbox.tv.model.LiveGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 直播源加载：配置里的内联频道直接使用，外部 M3U / TXT 地址按需拉取，
 * 同时合并 XMLTV 节目单。
 */
class LiveRepository(
    private val api: TvBoxApi,
    private val spider: SpiderRepository,
) {

    suspend fun load(groups: List<LiveGroup>): Result<LiveBundle> {
        if (groups.isEmpty()) return Result.success(LiveBundle())
        val loaded = mutableListOf<LiveGroup>()
        var lastError: Throwable? = null

        for (group in groups) {
            if (group.channels.isNotEmpty()) {
                loaded += group
                continue
            }
            if (!group.spiderApi.isNullOrBlank()) {
                val result = spider.live(group)
                val text = result.getOrNull()
                if (text.isNullOrBlank()) {
                    lastError = result.exceptionOrNull()
                        ?: IllegalStateException("直播源 ${group.name} 返回空数据")
                    continue
                }
                val channels = withContext(Dispatchers.IO) { LiveParser.parse(text, group) }
                if (channels.isEmpty()) {
                    lastError = IllegalStateException("直播源 ${group.name} 没有解析到频道")
                    continue
                }
                loaded += group.copy(
                    channels = channels,
                    epg = group.epg ?: LiveParser.epgUrl(text),
                )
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
            val channels = withContext(Dispatchers.IO) { LiveParser.parse(text, group) }
            if (channels.isEmpty()) {
                lastError = IllegalStateException("直播源 ${group.name} 没有解析到频道")
                continue
            }
            loaded += group.copy(
                channels = channels,
                epg = group.epg ?: LiveParser.epgUrl(text),
            )
        }

        if (loaded.isEmpty()) {
            return Result.failure(lastError ?: IllegalStateException("直播源为空"))
        }

        val programs = loadEpg(loaded)
        return Result.success(LiveBundle(groups = loaded, programs = programs))
    }

    private suspend fun loadEpg(groups: List<LiveGroup>): Map<String, List<EpgProgram>> {
        val urls = groups.mapNotNull { it.epg?.takeIf { url -> url.isNotBlank() } }
            .distinct()
            .take(2)
        if (urls.isEmpty()) return emptyMap()
        val merged = mutableMapOf<String, List<EpgProgram>>()
        for (url in urls) {
            val text = api.fetchText(url).getOrNull() ?: continue
            val parsed = withContext(Dispatchers.IO) {
                runCatching { EpgParser.parse(text) }.getOrDefault(emptyMap())
            }
            parsed.forEach { (channel, list) ->
                val existing = merged[channel].orEmpty()
                merged[channel] = (existing + list)
                    .distinctBy { it.startMs to it.title }
                    .sortedBy { it.startMs }
                    .take(300)
            }
        }
        return merged
    }
}
