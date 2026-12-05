package com.blinkbox.tv.data

import com.blinkbox.tv.model.AggregatedHit
import com.blinkbox.tv.model.MediaItem
import com.blinkbox.tv.model.SearchEvent
import com.blinkbox.tv.model.SiteConfig
import com.blinkbox.tv.model.SourceHit
import com.blinkbox.tv.model.SourcePhase
import com.blinkbox.tv.model.SourceState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 多源聚合搜索。
 *
 * 约束：
 * - 最多同时请求 4 个站点，单站 8 秒超时；
 * - 每完成一个站点就发一次快照，UI 可以增量渲染；
 * - 结果按片名归并，站点顺序由健康分决定；
 * - 只通过 TvBoxApi 访问网络，健康分只写 SiteHealthStore。
 */
class SearchRepository(
    private val api: TvBoxApi,
    private val health: SiteHealthStore,
    private val spider: SpiderRepository,
) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    @Volatile private var hotCache: List<String> = emptyList()
    @Volatile private var hotCacheDay: String = ""

    fun search(
        sites: List<SiteConfig>,
        keyword: String,
        quick: Boolean = false,
    ): Flow<SearchEvent> = channelFlow {
        val target = keyword.trim()
        val candidates = sites.filter {
            it.searchable && it.api.isNotBlank() && (it.isWebApi || it.isSpider)
        }
        if (target.isBlank() || candidates.isEmpty()) {
            send(SearchEvent.Finished(0L))
            return@channelFlow
        }

        val startedAt = System.currentTimeMillis()
        val healthMap = health.snapshot()
        val ordered = health.sort(healthMap, candidates)
        val ranks = healthMap.mapValues { it.value.score }
        val lock = Any()
        val states = ordered.associate { it.key to SourceState(it.key, it.name) }.toMutableMap()
        val grouped = linkedMapOf<String, AggregateBuilder>()

        fun snapshot(): Pair<List<SourceState>, List<AggregatedHit>> = synchronized(lock) {
            states.values.toList() to grouped.values
                .map { it.build(ranks) }
                .sortedWith(compareByDescending<AggregatedHit> { it.sourceCount }.thenBy { it.name })
        }

        send(SearchEvent.Started(states.values.toList()))
        val gate = Semaphore(CONCURRENCY)

        coroutineScope {
            ordered.forEach { site ->
                launch {
                    synchronized(lock) { states[site.key] = SourceState(site.key, site.name, SourcePhase.Running) }
                    val running = snapshot()
                    send(SearchEvent.Update(running.first, running.second))

                    val begin = System.currentTimeMillis()
                    val result = withTimeoutOrNull(SITE_TIMEOUT_MS) {
                        gate.withPermit {
                            if (site.isSpider) {
                                spider.search(site, target, quick || site.quickSearch)
                            } else {
                                api.search(site, target, quick || site.quickSearch)
                            }
                        }
                    }
                    val cost = System.currentTimeMillis() - begin

                    if (result == null) {
                        synchronized(lock) {
                            states[site.key] = SourceState(site.key, site.name, SourcePhase.Failed, costMs = cost, message = "请求超时")
                        }
                        runCatching { health.recordSearch(site.key, false, cost) }
                    } else {
                        result.fold(
                            onSuccess = { items ->
                                synchronized(lock) {
                                    states[site.key] = SourceState(site.key, site.name, SourcePhase.Done, items.size, cost)
                                    items.forEach { item ->
                                        val key = aggregateKey(item.name, item.year)
                                        grouped.getOrPut(key) { AggregateBuilder(key, item.name, item.year) }
                                            .add(site, item)
                                    }
                                }
                                runCatching { health.recordSearch(site.key, true, cost) }
                            },
                            onFailure = { error ->
                                synchronized(lock) {
                                    states[site.key] = SourceState(
                                        site.key,
                                        site.name,
                                        SourcePhase.Failed,
                                        costMs = cost,
                                        message = error.message ?: "搜索失败",
                                    )
                                }
                                runCatching { health.recordSearch(site.key, false, cost) }
                            },
                        )
                    }

                    val updated = snapshot()
                    send(SearchEvent.Update(updated.first, updated.second))
                }
            }
        }
        send(SearchEvent.Finished(System.currentTimeMillis() - startedAt))
    }

    /**
     * 换源候选：按片名再搜一轮，返回其他站点上的同名条目。
     * 只做一次有界等待，超时直接返回已拿到的结果。
     */
    suspend fun candidates(sites: List<SiteConfig>, title: String, excludeKey: String): List<MediaItem> {
        val target = title.trim()
        if (target.isBlank()) return emptyList()
        var latest: List<AggregatedHit> = emptyList()
        withTimeoutOrNull(CANDIDATE_TIMEOUT_MS) {
            // 换源候选只做轻量搜索（quick），明显快于全量详情检索
            search(sites, target, quick = true).collect { event ->
                if (event is SearchEvent.Update) latest = event.hits
            }
        }
        val normalized = normalizeName(target)
        val matched = latest
            .filter { normalizeName(it.name) == normalized }
            .ifEmpty { latest.filter { normalizeName(it.name).contains(normalized) } }
        return matched
            .flatMap { it.hits }
            .filter { hit ->
                hit.siteKey != excludeKey &&
                    sites.firstOrNull { it.key == hit.siteKey }?.changeable != false
            }
            .map { it.item }
            .distinctBy { it.siteKey + it.id }
    }

    /** 豆瓣热门搜索，按天缓存；失败时返回上次结果。 */
    suspend fun hotTitles(): List<String> {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        if (hotCacheDay == today && hotCache.isNotEmpty()) return hotCache
        val text = withTimeoutOrNull(HOT_TIMEOUT_MS) {
            api.fetchText(
                DOUBAN_HOT_URL,
                mapOf("Referer" to DOUBAN_REFERER, "User-Agent" to BROWSER_UA),
            ).getOrNull()
        } ?: return hotCache
        val titles = runCatching {
            val root = json.parseToJsonElement(text).jsonObject
            val array = root["subject_collection_items"]?.jsonArray
                ?: root["data"]?.jsonArray.orEmpty()
            array.mapNotNull { element ->
                val value = (element as? JsonObject)?.get("title")?.jsonPrimitive?.content
                value?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            }.take(HOT_LIMIT)
        }.getOrDefault(emptyList())
        if (titles.isNotEmpty()) {
            hotCache = titles
            hotCacheDay = today
        }
        return titles
    }

    /** 输入联想：爱奇艺搜索建议，短超时，失败静默返回空。 */
    suspend fun suggestions(keyword: String): List<String> {
        val query = keyword.trim()
        if (query.isEmpty()) return emptyList()
        val text = withTimeoutOrNull(SUGGEST_TIMEOUT_MS) {
            api.fetchText(SUGGEST_URL + URLEncoder.encode(query, "UTF-8").replace("+", "%20"))
                .getOrNull()
        } ?: return emptyList()
        return runCatching {
            json.parseToJsonElement(text).jsonObject["data"]?.jsonArray.orEmpty()
                .mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
                    name.ifEmpty { title }
                        .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                }
                .distinct()
                .take(SUGGEST_LIMIT)
        }.getOrDefault(emptyList())
    }

    private class AggregateBuilder(
        private val key: String,
        private val name: String,
        private val year: String?,
    ) {
        private val hits = mutableListOf<SourceHit>()

        fun add(site: SiteConfig, item: MediaItem) {
            if (hits.none { it.siteKey == site.key && it.item.id == item.id }) {
                hits += SourceHit(site.key, site.name, item)
            }
        }

        fun build(ranks: Map<String, Double>): AggregatedHit = AggregatedHit(
            key = key,
            name = name,
            year = year,
            hits = hits.sortedWith(
                compareByDescending<SourceHit> { ranks[it.siteKey] ?: 0.0 }
                    .thenBy { it.siteName },
            ),
        )
    }

    private companion object {
        // 对齐 FongMi/AVBox 的全量并发：一次尽量把所有站点都发出去，窄带宽设备受影响也有限
        const val CONCURRENCY = 12
        const val SITE_TIMEOUT_MS = 8_000L
        const val CANDIDATE_TIMEOUT_MS = 9_000L
        const val HOT_TIMEOUT_MS = 5_000L
        const val SUGGEST_TIMEOUT_MS = 2_000L
        const val HOT_LIMIT = 20
        const val SUGGEST_LIMIT = 10
        const val DOUBAN_HOT_URL =
            "https://frodo.douban.com/api/v2/subject_collection/subject_real_time_hotest/items" +
                "?apikey=0ac44ae016490db2204ce0a042db2916"
        const val DOUBAN_REFERER =
            "https://servicewechat.com/wx2f9b06c1de1ccfca/84/page-frame.html"
        const val SUGGEST_URL = "https://suggest.video.iqiyi.com/?if=mobile&key="
        const val BROWSER_UA =
            "Mozilla/5.0 (Windows NT 6.1; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/53.0.2785.143 Safari/537.36 MicroMessenger/7.0.9.501 " +
                "NetType/WIFI MiniProgramEnv/Windows WindowsWechat"
        val PUNCTUATION = Regex("[\\s\\p{Punct}·，。！？：；、“”‘’（）【】《》]+")

        fun aggregateKey(name: String, year: String?): String =
            normalizeName(name) + "|" + year.orEmpty()

        fun normalizeName(raw: String): String =
            raw.lowercase().replace(PUNCTUATION, "")
    }
}
