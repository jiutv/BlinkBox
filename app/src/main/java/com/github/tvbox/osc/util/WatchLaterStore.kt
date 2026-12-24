package com.github.tvbox.osc.util

import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONObject

/**
 * 待看清单：独立于收藏/历史，只保存基础展示信息，不涉及 Room 表结构变更。
 */
object WatchLaterStore {

    private const val KEY = "watch_later_v1"
    private const val MAX_ENTRIES = 200

    data class Entry(
        val id: String,
        val sourceKey: String,
        val title: String,
        val pic: String,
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
                        id = id,
                        sourceKey = obj.optString("sourceKey"),
                        title = obj.optString("title"),
                        pic = obj.optString("pic"),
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
                    put("id", e.id)
                    put("sourceKey", e.sourceKey)
                    put("title", e.title)
                    put("pic", e.pic)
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
        sourceKey: String?,
        id: String?,
        title: String?,
        pic: String?,
        note: String? = null
    ) {
        val vodId = id.orEmpty().trim()
        if (vodId.isEmpty()) return
        val key = sourceKey.orEmpty()
        val list = load()
        val old = list.firstOrNull { it.id == vodId && it.sourceKey == key }
        list.removeAll { it.id == vodId && it.sourceKey == key }
        list.add(
            0,
            Entry(
                id = vodId,
                sourceKey = key,
                title = title.orEmpty().trim().ifEmpty { old?.title ?: "未命名影片" },
                pic = pic.orEmpty().trim().ifEmpty { old?.pic ?: "" },
                note = note.orEmpty().trim().ifEmpty { old?.note ?: "" },
                updatedAt = System.currentTimeMillis()
            )
        )
        while (list.size > MAX_ENTRIES) list.removeAt(list.size - 1)
        save(list)
    }

    @Synchronized
    fun remove(sourceKey: String?, id: String?) {
        val vodId = id.orEmpty().trim()
        if (vodId.isEmpty()) return
        val key = sourceKey.orEmpty()
        val list = load()
        if (list.removeAll { it.id == vodId && it.sourceKey == key }) save(list)
    }

    /** 切换待看状态，返回 true 表示已加入，false 表示已移出 */
    @Synchronized
    fun toggle(
        sourceKey: String?,
        id: String?,
        title: String?,
        pic: String?,
        note: String? = null
    ): Boolean {
        if (contains(sourceKey, id)) {
            remove(sourceKey, id)
            return false
        }
        add(sourceKey, id, title, pic, note)
        return true
    }

    @Synchronized
    fun contains(sourceKey: String?, id: String?): Boolean {
        val vodId = id.orEmpty().trim()
        if (vodId.isEmpty()) return false
        val key = sourceKey.orEmpty()
        return load().any { it.id == vodId && it.sourceKey == key }
    }

    @Synchronized
    fun all(): List<Entry> = load()

    @Synchronized
    fun clear() {
        Hawk.delete(KEY)
    }
}
