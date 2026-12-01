package com.blinkbox.tv.model

import kotlinx.serialization.Serializable

/** 站点在搜索过程中的阶段，用于增量展示每个源的状态。 */
enum class SourcePhase {
    Pending,
    Running,
    Done,
    Failed,
}

/** 单个站点在一次搜索中的可观察状态。 */
data class SourceState(
    val siteKey: String,
    val siteName: String,
    val phase: SourcePhase = SourcePhase.Pending,
    val count: Int = 0,
    val costMs: Long = 0L,
    val message: String? = null,
)

/** 某一条结果来自哪个站点。 */
data class SourceHit(
    val siteKey: String,
    val siteName: String,
    val item: MediaItem,
)

/** 按片名聚合后的搜索结果，允许一个条目对应多个站点。 */
data class AggregatedHit(
    val key: String,
    val name: String,
    val year: String?,
    val hits: List<SourceHit>,
) {
    val best: MediaItem
        get() = hits.firstOrNull { !it.item.poster.isNullOrBlank() }?.item ?: hits.first().item

    val sourceCount: Int get() = hits.size

    val siteNames: String get() = hits.joinToString(" / ") { it.siteName }
}

/** 聚合搜索对外发出的事件。 */
sealed interface SearchEvent {
    data class Started(val sources: List<SourceState>) : SearchEvent
    data class Update(val sources: List<SourceState>, val hits: List<AggregatedHit>) : SearchEvent
    data class Finished(val elapsedMs: Long) : SearchEvent
}

/**
 * 站点健康度。只记录聚合指标，不保存任何内容信息。
 *
 * 分数由搜索、详情、播放三类成功率加权，再扣除耗时和连续播放失败惩罚。
 */
@Serializable
data class SiteHealth(
    val searchOk: Int = 0,
    val searchFail: Int = 0,
    val detailOk: Int = 0,
    val detailFail: Int = 0,
    val playOk: Int = 0,
    val playFail: Int = 0,
    val homeOk: Int = 0,
    val homeFail: Int = 0,
    val lastLatencyMs: Long = 0L,
    val consecutivePlayFailures: Int = 0,
    val consecutiveHomeFailures: Int = 0,
    val lastFailureAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val score: Double
        get() {
            val total = searchOk + searchFail + detailOk + detailFail + playOk + playFail + homeOk + homeFail
            if (total <= 0) return 0.0
            val playRate = ratio(playOk, playFail)
            val searchRate = ratio(searchOk, searchFail)
            val detailRate = ratio(detailOk, detailFail)
            val homeRate = ratio(homeOk, homeFail)
            val latencyPenalty = (lastLatencyMs / 2000.0).coerceIn(0.0, 1.5) * 0.6
            val playPenalty = consecutivePlayFailures.coerceAtMost(3) * 1.2
            val homePenalty = consecutiveHomeFailures.coerceAtMost(3) * 0.8
            val cooling = if (isCoolingDown(System.currentTimeMillis())) 6.0 else 0.0
            return (homeRate * 0.25 + playRate * 0.35 + searchRate * 0.2 + detailRate * 0.2) * 10.0 -
                latencyPenalty - playPenalty - homePenalty - cooling
        }

    fun isCoolingDown(now: Long): Boolean =
        (consecutivePlayFailures >= 3 || consecutiveHomeFailures >= 3) &&
            lastFailureAt > 0L &&
            now - lastFailureAt < COOLDOWN_MS

    private fun ratio(ok: Int, fail: Int): Double {
        val all = ok + fail
        return if (all <= 0) 0.5 else ok.toDouble() / all
    }

    private companion object {
        const val COOLDOWN_MS = 30 * 60 * 1000L
    }
}
