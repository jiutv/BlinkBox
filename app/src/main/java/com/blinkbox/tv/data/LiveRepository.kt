package com.blinkbox.tv.data

import com.blinkbox.tv.model.EpgProgram
import com.blinkbox.tv.model.LiveBundle
import com.blinkbox.tv.model.LiveChannel
import com.blinkbox.tv.model.LiveGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 直播源加载：配置里的内联频道直接使用，外部 M3U / TXT 地址按需拉取，
 * 节目单单独在后台加载，支持 XMLTV 和 {name}/{date} 模板接口。
 */
class LiveRepository(
    private val api: TvBoxApi,
    private val spider: SpiderRepository,
) {

    private val epgCache = ConcurrentHashMap<String, List<EpgProgram>>()

    /** 节目单服务整体不可用时，暂时停一段时间，避免每轮刷新都刷几十个失败请求。 */
    @Volatile
    private var epgBlockedUntil = 0L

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

        // 节目单在网络请求之外单独加载，先让频道列表尽快显示
        return Result.success(LiveBundle(groups = loaded))
    }

    suspend fun loadEpg(groups: List<LiveGroup>): Map<String, List<EpgProgram>> {
        val date = EpgParser.today()
        val merged = mutableMapOf<String, List<EpgProgram>>()

        // 1) {name} 模板（112114 等）：按频道并发拉取 JSON 节目单
        val template = groups.firstNotNullOfOrNull { group ->
            group.epg?.takeIf { it.contains("{name}") }
        }
        // 模板 host 在黑名单里（已知 DNS 污染 / 永久失效）直接跳过，不占熔断计数
        if (template != null && !isEpgHostBlocked(template) &&
            System.currentTimeMillis() >= epgBlockedUntil
        ) {
            val channels = groups
                .filter { it.epg?.contains("{name}") == true }
                .flatMap { it.channels }
                .distinctBy { it.name }
                .take(MAX_TEMPLATE_CHANNELS)
            // 同站点串行 → 最多同时 2 个，熔断阈值 2，连死 2 个立刻停剩余
            val gate = Semaphore(2)
            val failures = AtomicInteger(0)
            val success = AtomicInteger(0)
            val results = coroutineScope {
                channels.map { channel ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            // 连续失败且一个都没成功：服务大概率不可达，停止剩余请求
                            if (failures.get() >= EPG_MAX_FAILURES && success.get() == 0) {
                                channel.name to emptyList()
                            } else {
                                val pair = fetchChannelEpg(template, channel, date)
                                if (pair == null) {
                                    failures.incrementAndGet()
                                    channel.name to emptyList()
                                } else {
                                    success.incrementAndGet()
                                    pair
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            if (success.get() == 0 && failures.get() >= EPG_MAX_FAILURES) {
                epgBlockedUntil = System.currentTimeMillis() + EPG_BLOCK_MS
            }
            results.forEach { (channel, list) -> merge(merged, channel, list) }
        }

        // 2) 整包 XMLTV：{date} 仅替换日期后整包拉取
        groups.asSequence()
            .mapNotNull { it.epg }
            .filterNot { it.contains("{name}") }
            .map { it.replace("{date}", date) }
            .filter { it.isNotBlank() && !isEpgHostBlocked(it) }
            .distinct()
            .take(2)
            .forEach { url ->
                val text = withTimeoutOrNull(WHOLE_EPG_TIMEOUT_MS) {
                    api.fetchText(url).getOrNull()
                } ?: return@forEach
                val parsed = withContext(Dispatchers.IO) {
                    runCatching { EpgParser.parse(text) }.getOrDefault(emptyMap())
                }
                parsed.forEach { (channel, list) -> merge(merged, channel, list) }
            }

        return merged
    }

    private suspend fun fetchChannelEpg(
        template: String,
        channel: LiveChannel,
        date: String,
    ): Pair<String, List<EpgProgram>>? {
        val key = channelKey(channel)
        val cacheKey = "$key|$date"
        epgCache[cacheKey]?.let { return key to it }
        val url = template.replace("{name}", channel.name).replace("{date}", date)
        val text = withTimeoutOrNull(EPG_TIMEOUT_MS) {
            api.fetchText(url).getOrNull()
        } ?: return null
        val parsed = runCatching {
            EpgParser.parseJson(text, key, date)[key].orEmpty()
        }.getOrDefault(emptyList())
        if (parsed.isNotEmpty()) {
            if (epgCache.size > MAX_EPG_CACHE) epgCache.clear()
            epgCache[cacheKey] = parsed
        }
        return key to parsed
    }

    private fun merge(
        target: MutableMap<String, List<EpgProgram>>,
        channel: String,
        list: List<EpgProgram>,
    ) {
        if (list.isEmpty()) return
        val existing = target[channel].orEmpty()
        target[channel] = (existing + list)
            .distinctBy { it.startMs to it.title }
            .sortedBy { it.startMs }
            .take(300)
    }

    private fun channelKey(channel: LiveChannel): String =
        channel.tvgId?.takeIf { it.isNotBlank() }
            ?: channel.tvgName?.takeIf { it.isNotBlank() }
            ?: channel.name

    /**
     * 已知被 DNS 污染 / 永久失效的 EPG 域名（后缀匹配）。
     * 命中后直接跳过请求，不占用熔断计数，也不会在日志里刷一堆 Socket closed。
     */
    private fun isEpgHostBlocked(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase() ?: return false
        return BLOCKED_EPG_SUFFIXES.any { suffix -> host == suffix || host.endsWith(".$suffix") }
    }

    private companion object {
        const val EPG_TIMEOUT_MS = 6_000L
        const val WHOLE_EPG_TIMEOUT_MS = 12_000L
        const val MAX_TEMPLATE_CHANNELS = 30
        // 最多 2 个并发 + 熔断阈值 2 → 连死 2 个立刻停剩余，只等 12s 而不是 24s
        const val EPG_MAX_FAILURES = 2
        const val EPG_BLOCK_MS = 15 * 60 * 1000L
        const val MAX_EPG_CACHE = 600

        /** 已知 DNS 污染或永久失效的 EPG 域名后缀。 */
        val BLOCKED_EPG_SUFFIXES = setOf(
            "112114.xyz",          // 被污染到 199.96.62.21，Socket closed
        )
    }
}
