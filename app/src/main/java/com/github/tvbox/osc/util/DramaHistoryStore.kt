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
        val updatedAt: Long
    ) {
        /** 集数展示文案，如「第3集」 */
        fun episodeLabel(): String = episodeName.ifBlank { "第${episodeIndex + 1}集" }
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
                        updatedAt = obj.optLong("time", 0L)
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
        episodeName: String
    ) {
        val id = seriesId.trim()
        if (id.isEmpty()) return
        val list = load()
        val old = list.firstOrNull { it.seriesId == id }
        list.removeAll { it.seriesId == id }
        list.add(
            0,
            Entry(
                seriesId = id,
                title = title.trim().ifEmpty { old?.title ?: "未命名短剧" },
                cover = cover.trim().ifEmpty { old?.cover ?: "" },
                episodeIndex = episodeIndex.coerceAtLeast(0),
                episodeName = episodeName.trim().ifEmpty { old?.episodeName ?: "" },
                updatedAt = System.currentTimeMillis()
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
