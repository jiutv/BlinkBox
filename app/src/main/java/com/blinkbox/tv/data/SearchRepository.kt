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

    fun search(sites: List<SiteConfig>, keyword: String): Flow<SearchEvent> = channelFlow {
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
                                spider.search(site, target)
                            } else {
                                api.search(site, target)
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
            search(sites, target).collect { event ->
                if (event is SearchEvent.Update) latest = event.hits
            }
        }
        val normalized = normalizeName(target)
        val matched = latest
            .filter { normalizeName(it.name) == normalized }
            .ifEmpty { latest.filter { normalizeName(it.name).contains(normalized) } }
        return matched
            .flatMap { it.hits }
            .map { it.item }
            .filter { it.siteKey != excludeKey }
            .distinctBy { it.siteKey + it.id }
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
        const val CONCURRENCY = 4
        const val SITE_TIMEOUT_MS = 8_000L
        const val CANDIDATE_TIMEOUT_MS = 9_000L
        val PUNCTUATION = Regex("[\\s\\p{Punct}·，。！？：；、“”‘’（）【】《》]+")

        fun aggregateKey(name: String, year: String?): String =
            normalizeName(name) + "|" + year.orEmpty()

        fun normalizeName(raw: String): String =
            raw.lowercase().replace(PUNCTUATION, "")
    }
}
