package com.github.tvbox.osc.util

import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONObject

/**
 * 不喜欢列表：参考落雪的三类规则——歌名、歌手、歌名 + 歌手。
 * 命中后自动跳过；播放列表里长按歌曲即可加入。
 */
object MusicDislikeStore {

    private const val KEY = "music_dislike_rules_v1"
    private const val SEPARATOR = " - "

    data class Rule(val title: String, val artist: String) {
        val text: String get() = if (artist.isBlank()) title else title + SEPARATOR + artist
    }

    @Synchronized
    fun rules(): List<Rule> {
        return try {
            val raw: String = Hawk.get(KEY, "")
            if (raw.isEmpty()) return emptyList()
            val arr = JSONArray(raw)
            val list = ArrayList<Rule>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val artist = obj.optString("artist").trim()
                if (title.isEmpty() && artist.isEmpty()) continue
                list.add(Rule(title, artist))
            }
            list
        } catch (ignored: Throwable) {
            emptyList()
        }
    }

    @Synchronized
    fun add(title: String, artist: String) {
        val t = title.trim()
        val a = artist.trim()
        if (t.isEmpty() && a.isEmpty()) return
        val list = rules().toMutableList()
        if (list.any { it.title == t && it.artist == a }) return
        list.add(0, Rule(t, a))
        save(list)
    }

    @Synchronized
    fun remove(rule: Rule) {
        save(rules().filterNot { it.title == rule.title && it.artist == rule.artist })
    }

    @Synchronized
    fun clear() {
        Hawk.put(KEY, "")
    }

    /** 歌名匹配、歌手匹配，或「歌名 + 歌手」完全匹配都算命中 */
    @Synchronized
    fun isDisliked(title: String, artist: String): Boolean {
        val t = title.trim().lowercase()
        val a = artist.trim().lowercase()
        if (t.isEmpty() && a.isEmpty()) return false
        return rules().any { rule ->
            val rt = rule.title.trim().lowercase()
            val ra = rule.artist.trim().lowercase()
            when {
                rt.isEmpty() && ra.isEmpty() -> false
                rt.isEmpty() -> ra == a
                ra.isEmpty() -> rt == t
                else -> rt == t && ra == a
            }
        }
    }

    private fun save(list: List<Rule>) {
        try {
            val arr = JSONArray()
            list.forEach { rule ->
                arr.put(JSONObject().apply {
                    put("title", rule.title)
                    put("artist", rule.artist)
                })
            }
            Hawk.put(KEY, arr.toString())
        } catch (ignored: Throwable) {
        }
    }
}
