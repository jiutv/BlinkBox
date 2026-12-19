package com.github.tvbox.osc.util

import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONObject

/**
 * 红果短剧收藏：在短剧列表/选集弹窗收藏后保存，
 * 用于短剧页收藏状态展示与记录页「短剧收藏」。
 */
object DramaCollectStore {

    private const val KEY = "hongguo_drama_collect_v1"
    private const val MAX_ENTRIES = 100

    data class Entry(
        val seriesId: String,
        val title: String,
        val cover: String,
        val category: String,
        val note: String,
        val updatedAt: Long
    )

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
                        category = obj.optString("category"),
                        note = obj.optString("note"),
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
                    put("category", e.category)
                    put("note", e.note)
                    put("time", e.updatedAt)
                })
            }
            Hawk.put(KEY, arr.toString())
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun add(
        seriesId: String,
        title: String,
        cover: String,
        category: String = "",
        note: String = ""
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
                category = category.trim().ifEmpty { old?.category ?: "" },
                note = note.trim().ifEmpty { old?.note ?: "" },
                updatedAt = System.currentTimeMillis()
            )
        )
        while (list.size > MAX_ENTRIES) list.removeAt(list.size - 1)
        save(list)
    }

    @Synchronized
    fun remove(seriesId: String) {
        val id = seriesId.trim()
        if (id.isEmpty()) return
        val list = load()
        if (list.removeAll { it.seriesId == id }) save(list)
    }

    @Synchronized
    fun contains(seriesId: String): Boolean = load().any { it.seriesId == seriesId }

    @Synchronized
    fun all(): List<Entry> = load()

    @Synchronized
    fun ids(): Set<String> = load().map { it.seriesId }.toHashSet()

    @Synchronized
    fun clear() {
        Hawk.delete(KEY)
    }
}
