package com.github.tvbox.osc.util

import com.orhanobut.hawk.Hawk
import org.json.JSONArray

/** 短剧搜索历史：本地保存最近搜索过的关键词，最新的排在最前 */
object SearchHistoryStore {

    private const val KEY = "hongguo_search_history_v1"
    private const val MAX_ENTRIES = 20

    @Synchronized
    fun recent(limit: Int = MAX_ENTRIES): List<String> {
        val out = ArrayList<String>()
        val raw: String = Hawk.get(KEY, "")
        if (raw.isEmpty()) return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val word = arr.optString(i).trim()
                if (word.isNotEmpty() && !out.contains(word)) out.add(word)
                if (out.size >= limit) break
            }
        } catch (_: Throwable) {
        }
        return out
    }

    @Synchronized
    fun add(keyword: String) {
        val word = keyword.trim()
        if (word.isEmpty()) return
        val list = recent(MAX_ENTRIES).toMutableList()
        list.remove(word)
        list.add(0, word)
        while (list.size > MAX_ENTRIES) list.removeAt(list.size - 1)
        save(list)
    }

    @Synchronized
    fun remove(keyword: String) {
        val word = keyword.trim()
        if (word.isEmpty()) return
        val list = recent(MAX_ENTRIES).toMutableList()
        if (list.remove(word)) save(list)
    }

    @Synchronized
    fun clear() {
        try {
            Hawk.delete(KEY)
        } catch (_: Throwable) {
        }
    }

    private fun save(list: List<String>) {
        try {
            val arr = JSONArray()
            list.forEach { arr.put(it) }
            Hawk.put(KEY, arr.toString())
        } catch (_: Throwable) {
        }
    }
}
