package com.github.tvbox.osc.util

import com.github.tvbox.osc.base.App

/** 音乐收藏：按「歌名|歌手」保存喜欢的歌曲，供音乐播放页与列表展示。 */
object MusicFavoriteStore {
    private const val PREFS = "blink_music"
    private const val KEY_FAVORITES = "favorites"

    private fun key(title: String, subtitle: String): String =
        title.trim() + "|" + subtitle.trim()

    private fun prefs() = App.getInstance().getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    fun isFavorite(title: String, subtitle: String): Boolean =
        prefs().getStringSet(KEY_FAVORITES, emptySet()).orEmpty().contains(key(title, subtitle))

    fun toggle(title: String, subtitle: String): Boolean {
        val k = key(title, subtitle)
        val current = prefs().getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toMutableSet()
        val added = if (current.contains(k)) {
            current.remove(k)
            false
        } else {
            current.add(k)
            true
        }
        prefs().edit().putStringSet(KEY_FAVORITES, current).apply()
        return added
    }
}
