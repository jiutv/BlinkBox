package com.github.tvbox.osc.util

import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONObject

/**
 * 红果短剧观看记录：记住最近观看的短剧与集数，
 * 用于短剧页「继续观看」、列表卡片进度与选集弹窗的续播。
 */
object DramaHistoryStore {

    private const val KEY = "hongguo_drama_history_v1"
    private const val MAX_ENTRIES = 20

    data class Entry(
        val seriesId: String,
        val title: String,
        val cover: String,
        val episodeIndex: Int,
        val episodeName: String,
        val updatedAt: Long,
        val episodeCount: Int = 0,
        val positionMs: Long = 0,
        val durationMs: Long = 0
    ) {
        /** 集数展示文案，如「第3集」 */
        fun episodeLabel(): String = episodeName.ifBlank { "第${episodeIndex + 1}集" }

        /** 当前集观看进度百分比（0~100） */
        fun progressPercent(): Int {
            if (durationMs <= 0L) return 0
            return ((positionMs.coerceIn(0L, durationMs) * 100L) / durationMs).toInt()
        }
    }

    private fun load(): MutableList<Entry> {
        val raw: String = Hawk.get(KEY, "")
        val list = ArrayList<Entry>()
        if (raw.isEmpty()) return list
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isEmpty()) continue
                list.add(
                    Entry(
                        seriesId = id,
                        title = obj.optString("title"),
                        cover = obj.optString("cover"),
                        episodeIndex = obj.optInt("index", 0).coerceAtLeast(0),
                        episodeName = obj.optString("name"),
                        updatedAt = obj.optLong("time", 0L),
                        episodeCount = obj.optInt("count", 0).coerceAtLeast(0),
                        positionMs = obj.optLong("pos", 0L).coerceAtLeast(0L),
                        durationMs = obj.optLong("dur", 0L).coerceAtLeast(0L)
                    )
                )
            }
        } catch (_: Throwable) {
        }
        return list
    }

    private fun save(list: List<Entry>) {
        try {
            val arr = JSONArray()
            list.forEach { e ->
                arr.put(JSONObject().apply {
                    put("id", e.seriesId)
                    put("title", e.title)
                    put("cover", e.cover)
                    put("index", e.episodeIndex)
                    put("name", e.episodeName)
                    put("time", e.updatedAt)
                    put("count", e.episodeCount)
                    put("pos", e.positionMs)
                    put("dur", e.durationMs)
                })
            }
            Hawk.put(KEY, arr.toString())
        } catch (_: Throwable) {
        }
    }

    /** 记录某部短剧看到第几集，最新观看排在最前。 */
    @Synchronized
    fun record(
        seriesId: String,
        title: String,
        cover: String,
        episodeIndex: Int,
        episodeName: String,
        episodeCount: Int = 0,
        positionMs: Long = 0L,
        durationMs: Long = 0L
    ) {
        val id = seriesId.trim()
        if (id.isEmpty()) return
        val list = load()
        val old = list.firstOrNull { it.seriesId == id }
        val sameEpisode = old != null && old.episodeIndex == episodeIndex.coerceAtLeast(0)
        list.removeAll { it.seriesId == id }
        list.add(
            0,
            Entry(
                seriesId = id,
                title = title.trim().ifEmpty { old?.title ?: "未命名短剧" },
                cover = cover.trim().ifEmpty { old?.cover ?: "" },
                episodeIndex = episodeIndex.coerceAtLeast(0),
                episodeName = episodeName.trim().ifEmpty { old?.episodeName ?: "" },
                updatedAt = System.currentTimeMillis(),
                episodeCount = episodeCount.takeIf { it > 0 }
                    ?: old?.episodeCount?.takeIf { it > 0 } ?: 0,
                positionMs = if (durationMs <= 0L && sameEpisode) old?.positionMs ?: 0L else positionMs,
                durationMs = if (durationMs <= 0L && sameEpisode) old?.durationMs ?: 0L else durationMs
            )
        )
        while (list.size > MAX_ENTRIES) list.removeAt(list.size - 1)
        save(list)
    }

    /** 最近观看的短剧（按时间倒序） */
    @Synchronized
    fun recent(limit: Int = 10): List<Entry> = load().take(limit.coerceAtLeast(0))

    @Synchronized
    fun entry(seriesId: String): Entry? = load().firstOrNull { it.seriesId == seriesId }

    @Synchronized
    fun remove(seriesId: String) {
        val id = seriesId.trim()
        if (id.isEmpty()) return
        val list = load()
        if (list.removeAll { it.seriesId == id }) save(list)
    }

    @Synchronized
    fun clear() {
        Hawk.delete(KEY)
    }
}
