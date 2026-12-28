package com.github.tvbox.osc.util

import org.json.JSONArray
import org.json.JSONObject

/**
 * 音乐数据备份：收藏、我的歌单、最近播放、不喜欢列表统一导出为 JSON，
 * 换机 / 重装后可直接导入（参考落雪设置里的「备份」）。
 */
object MusicBackupStore {

    private const val VERSION = 1

    fun exportJson(): String {
        val root = JSONObject()
        root.put("version", VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("favorites", MusicLibraryStore.encodeSongs(MusicLibraryStore.favorites()))
        val playlists = JSONArray()
        MusicLibraryStore.playlists().forEach { playlist ->
            playlists.put(JSONObject().apply {
                put("name", playlist.name)
                put("songs", MusicLibraryStore.encodeSongs(playlist.songs))
            })
        }
        root.put("playlists", playlists)
        root.put("recent", MusicLibraryStore.encodeSongs(MusicLibraryStore.recent()))
        val rules = JSONArray()
        MusicDislikeStore.rules().forEach { rule ->
            rules.put(JSONObject().apply {
                put("title", rule.title)
                put("artist", rule.artist)
            })
        }
        root.put("dislike", rules)
        return root.toString(2)
    }

    /** 导入备份，返回一句话结果说明 */
    fun importJson(text: String): String {
        val root = JSONObject(text.trim())
        if (!root.has("favorites") && !root.has("playlists") && !root.has("recent") && !root.has("dislike")) {
            return "不是有效的音乐备份文件"
        }
        var favoriteCount = 0
        MusicLibraryStore.decodeSongs(root.optJSONArray("favorites")).forEach { song ->
            if (!MusicLibraryStore.isFavorite(song.id)) {
                MusicLibraryStore.toggleFavorite(song)
                favoriteCount++
            }
        }
        var playlistCount = 0
        var playlistSongCount = 0
        val playlistArr = root.optJSONArray("playlists")
        if (playlistArr != null) {
            for (i in 0 until playlistArr.length()) {
                val obj = playlistArr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isEmpty()) continue
                val existing = MusicLibraryStore.playlists().firstOrNull { it.name == name }
                val playlist = if (existing != null) {
                    existing
                } else {
                    MusicLibraryStore.createPlaylist(name)
                }
                if (playlist == null) continue
                if (existing == null) playlistCount++
                MusicLibraryStore.decodeSongs(obj.optJSONArray("songs")).forEach { song ->
                    if (MusicLibraryStore.addToPlaylist(playlist.id, song)) playlistSongCount++
                }
            }
        }
        var recentCount = 0
        val recentSongs = MusicLibraryStore.decodeSongs(root.optJSONArray("recent"))
        // 倒序写入，保证最新播放的仍排在最前
        recentSongs.asReversed().forEach { song ->
            MusicLibraryStore.addRecent(song)
            recentCount++
        }
        var ruleCount = 0
        val ruleArr = root.optJSONArray("dislike")
        if (ruleArr != null) {
            for (i in 0 until ruleArr.length()) {
                val obj = ruleArr.optJSONObject(i) ?: continue
                MusicDislikeStore.add(obj.optString("title"), obj.optString("artist"))
                ruleCount++
            }
        }
        return "导入完成：收藏 +$favoriteCount 首，歌单 +$playlistCount 个（$playlistSongCount 首），" +
            "最近播放 $recentCount 首，不喜欢 $ruleCount 条"
    }
}
