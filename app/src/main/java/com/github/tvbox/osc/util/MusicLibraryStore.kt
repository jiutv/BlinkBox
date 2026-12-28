package com.github.tvbox.osc.util

import android.content.Context
import com.github.tvbox.osc.base.App
import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONObject

/**
 * 音乐库：收藏歌曲与自建歌单，JSON 持久化在 Hawk 中。
 * 每首歌同时记录来源与原始播放地址，便于跨进程重新解析播放。
 */
object MusicLibraryStore {

    private const val KEY = "music_library_v1"
    private const val KEY_RECENT = "music_recent_played_v1"
    private const val MAX_RECENT = 100
    private const val MIGRATED_KEY = "music_library_migrated_v1"
    private const val OLD_PREFS = "blink_music"
    private const val OLD_FAVORITES = "favorites"
    private const val MAX_PLAYLIST_NAME = 24
    private const val MAX_PLAYLISTS = 50

    data class Song(
        val id: String,
        val title: String,
        val artist: String,
        val url: String,
        val artwork: String,
        val sourceKey: String,
        val addedAt: Long = 0L,
        /** 网易云歌曲 id：榜单 / 歌单里还没取流的歌曲靠它直接取流，不用再按歌名搜索 */
        val neteaseId: Long = 0L,
        /** 所属站点的歌曲 id（kg=hash，tx=mid，kw=rid，mg=copyrightId），取流时直接用它 */
        val songmid: String = ""
    ) {
        val displayTitle: String get() = title.ifBlank { "未知歌曲" }
    }

    data class Playlist(
        val id: String,
        val name: String,
        val songs: List<Song>,
        val createdAt: Long = 0L
    )

    /** 歌曲唯一标识：来源 + 歌名 + 原始地址（不含歌单名，保证跨队列一致） */
    @Suppress("UNUSED_PARAMETER")
    fun songId(sourceKey: String?, title: String?, artist: String?, url: String?): String {
        return sourceKey.orEmpty() + "|" + title.orEmpty().trim() + "|" + url.orEmpty().trim()
    }

    @Synchronized
    fun favorites(): List<Song> = loadLibrary().first

    @Synchronized
    fun playlists(): List<Playlist> = loadLibrary().second

    @Synchronized
    fun playlist(id: String): Playlist? = loadLibrary().second.firstOrNull { it.id == id }

    @Synchronized
    fun isFavorite(songId: String): Boolean = loadLibrary().first.any { it.id == songId }

    /** 切换收藏状态，返回 true 表示已收藏 */
    @Synchronized
    fun toggleFavorite(song: Song): Boolean {
        val lib = loadLibrary()
        val favorites = lib.first.toMutableList()
        val exists = favorites.any { it.id == song.id }
        if (exists) {
            favorites.removeAll { it.id == song.id }
        } else {
            favorites.add(0, song.copy(addedAt = System.currentTimeMillis()))
        }
        saveLibrary(favorites, lib.second)
        return !exists
    }

    @Synchronized
    fun removeFavorite(songId: String) {
        val lib = loadLibrary()
        val favorites = lib.first.filterNot { it.id == songId }
        if (favorites.size != lib.first.size) saveLibrary(favorites, lib.second)
    }

    @Synchronized
    fun createPlaylist(rawName: String): Playlist? {
        val name = rawName.trim().take(MAX_PLAYLIST_NAME)
        if (name.isEmpty()) return null
        val lib = loadLibrary()
        if (lib.second.size >= MAX_PLAYLISTS) return null
        val now = System.currentTimeMillis()
        val playlist = Playlist(
            id = now.toString(36) + "_" + kotlin.random.Random.nextInt(1000, 9999),
            name = name,
            songs = emptyList(),
            createdAt = now
        )
        saveLibrary(lib.first, listOf(playlist) + lib.second)
        return playlist
    }

    @Synchronized
    fun renamePlaylist(id: String, rawName: String): Boolean {
        val name = rawName.trim().take(MAX_PLAYLIST_NAME)
        if (name.isEmpty()) return false
        val lib = loadLibrary()
        var changed = false
        val updated = lib.second.map {
            if (it.id == id) {
                changed = true
                it.copy(name = name)
            } else {
                it
            }
        }
        if (changed) saveLibrary(lib.first, updated)
        return changed
    }

    @Synchronized
    fun deletePlaylist(id: String) {
        val lib = loadLibrary()
        val updated = lib.second.filterNot { it.id == id }
        if (updated.size != lib.second.size) saveLibrary(lib.first, updated)
    }

    /** 添加歌曲到歌单，已存在时返回 false */
    @Synchronized
    fun addToPlaylist(playlistId: String, song: Song): Boolean {
        val lib = loadLibrary()
        var added = false
        val updated = lib.second.map { playlist ->
            if (playlist.id != playlistId) return@map playlist
            if (playlist.songs.any { it.id == song.id }) return@map playlist
            added = true
            playlist.copy(songs = playlist.songs + song.copy(addedAt = System.currentTimeMillis()))
        }
        if (added) saveLibrary(lib.first, updated)
        return added
    }

    @Synchronized
    fun removeFromPlaylist(playlistId: String, songId: String) {
        val lib = loadLibrary()
        var changed = false
        val updated = lib.second.map { playlist ->
            if (playlist.id != playlistId) return@map playlist
            val filtered = playlist.songs.filterNot { it.id == songId }
            if (filtered.size != playlist.songs.size) {
                changed = true
                playlist.copy(songs = filtered)
            } else {
                playlist
            }
        }
        if (changed) saveLibrary(lib.first, updated)
    }

    @Synchronized
    fun playlistContains(playlistId: String, songId: String): Boolean {
        return playlist(playlistId)?.songs?.any { it.id == songId } == true
    }

    // ===== 最近播放 =====

    /** 最近播放：按播放时间倒序，同一首歌只保留一条，最多 100 首 */
    @Synchronized
    fun recent(): List<Song> {
        return try {
            val raw: String = Hawk.get(KEY_RECENT, "")
            if (raw.isEmpty()) emptyList() else decodeSongs(JSONArray(raw))
        } catch (ignored: Throwable) {
            emptyList()
        }
    }

    @Synchronized
    fun addRecent(song: Song) {
        val title = song.title.trim()
        if (title.isEmpty()) return
        try {
            val list = recent().toMutableList()
            list.removeAll { it.id == song.id }
            list.add(0, song.copy(title = title, addedAt = System.currentTimeMillis()))
            while (list.size > MAX_RECENT) list.removeAt(list.size - 1)
            Hawk.put(KEY_RECENT, encodeSongs(list).toString())
        } catch (ignored: Throwable) {
        }
    }

    @Synchronized
    fun removeRecent(songId: String) {
        try {
            val list = recent().filterNot { it.id == songId }
            Hawk.put(KEY_RECENT, encodeSongs(list).toString())
        } catch (ignored: Throwable) {
        }
    }

    @Synchronized
    fun clearRecent() {
        Hawk.put(KEY_RECENT, "")
    }

    // ===== 序列化工具（播放队列快照复用） =====

    fun encodeSong(song: Song): JSONObject = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("url", song.url)
        put("artwork", song.artwork)
        put("sourceKey", song.sourceKey)
        put("addedAt", song.addedAt)
        put("neteaseId", song.neteaseId)
        put("songmid", song.songmid)
    }

    fun decodeSong(obj: JSONObject?): Song? {
        if (obj == null) return null
        val title = obj.optString("title")
        val url = obj.optString("url")
        val artist = obj.optString("artist")
        val sourceKey = obj.optString("sourceKey")
        val id = obj.optString("id").ifEmpty { songId(sourceKey, title, artist, url) }
        if (title.isEmpty() && url.isEmpty()) return null
        return Song(
            id = id,
            title = title,
            artist = artist,
            url = url,
            artwork = obj.optString("artwork"),
            sourceKey = sourceKey,
            addedAt = obj.optLong("addedAt", 0L),
            neteaseId = obj.optLong("neteaseId", 0L),
            songmid = obj.optString("songmid")
        )
    }

    fun encodeSongs(list: List<Song>): JSONArray {
        val arr = JSONArray()
        list.forEach { arr.put(encodeSong(it)) }
        return arr
    }

    fun decodeSongs(arr: JSONArray?): List<Song> {
        val list = ArrayList<Song>()
        if (arr == null) return list
        for (i in 0 until arr.length()) {
            decodeSong(arr.optJSONObject(i))?.let { list.add(it) }
        }
        return list
    }

    private fun parseLibrary(raw: String): Pair<MutableList<Song>, MutableList<Playlist>> {
        val favorites = ArrayList<Song>()
        val playlists = ArrayList<Playlist>()
        if (raw.isEmpty()) return favorites to playlists
        try {
            val root = JSONObject(raw)
            favorites.addAll(decodeSongs(root.optJSONArray("favorites")))
            val arr = root.optJSONArray("playlists")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    if (id.isEmpty() || name.isEmpty()) continue
                    playlists.add(
                        Playlist(
                            id = id,
                            name = name,
                            songs = decodeSongs(obj.optJSONArray("songs")),
                            createdAt = obj.optLong("createdAt", 0L)
                        )
                    )
                }
            }
        } catch (ignored: Throwable) {
        }
        return favorites to playlists
    }

    private fun loadLibrary(): Pair<List<Song>, List<Playlist>> {
        migrateLegacy()
        val raw: String = Hawk.get(KEY, "")
        return parseLibrary(raw)
    }

    private fun saveLibrary(favorites: List<Song>, playlists: List<Playlist>) {
        try {
            val root = JSONObject()
            root.put("favorites", encodeSongs(favorites))
            val arr = JSONArray()
            playlists.forEach { playlist ->
                arr.put(JSONObject().apply {
                    put("id", playlist.id)
                    put("name", playlist.name)
                    put("createdAt", playlist.createdAt)
                    put("songs", encodeSongs(playlist.songs))
                })
            }
            root.put("playlists", arr)
            Hawk.put(KEY, root.toString())
        } catch (ignored: Throwable) {
        }
    }

    /** 将旧版 SharedPreferences 里的「歌名|歌手」收藏迁移为歌曲条目（无播放地址，仅保留展示） */
    private fun migrateLegacy() {
        if (Hawk.get(MIGRATED_KEY, false)) return
        try {
            val prefs = App.getInstance().getSharedPreferences(OLD_PREFS, Context.MODE_PRIVATE)
            val old = prefs.getStringSet(OLD_FAVORITES, emptySet()).orEmpty()
            val raw: String = Hawk.get(KEY, "")
            val parsed = parseLibrary(raw)
            val favorites = parsed.first
            val playlists = parsed.second
            var changed = false
            old.forEach { key ->
                val title = key.substringBefore("|").trim()
                val artist = key.substringAfter("|", "").trim()
                if (title.isEmpty()) return@forEach
                val id = songId("", title, artist, "")
                if (favorites.none { it.id == id }) {
                    favorites.add(Song(id, title, artist, "", "", "", System.currentTimeMillis()))
                    changed = true
                }
            }
            if (changed) saveLibrary(favorites, playlists)
            Hawk.put(MIGRATED_KEY, true)
        } catch (ignored: Throwable) {
        }
    }
}
