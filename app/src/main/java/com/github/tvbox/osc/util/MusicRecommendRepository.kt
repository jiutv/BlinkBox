package com.github.tvbox.osc.util

import org.json.JSONObject
import java.net.URLEncoder

/**
 * 在线推荐歌单 / 排行榜（网易云公开接口）。
 * 说明：LX 的 JS 音源脚本规范只有 musicUrl / lyric / pic（社区脚本另带 search），本身不提供歌单；
 * 歌单与排行榜由这里拉取，播放歌曲时再走导入的 JS 音源按「歌名 + 歌手」搜索取流。
 */
object MusicRecommendRepository {

    private const val UA = "Mozilla/5.0 (Linux; Android 10) BlinkBox"

    data class RecPlaylist(
        val id: Long,
        val name: String,
        val cover: String,
        val subtitle: String,
        /** 榜单 / 歌单说明，排行榜逐条展示时作为补充信息 */
        val description: String = "",
        /** 榜单歌曲数量 */
        val trackCount: Int = 0,
        /** 榜单更新频率（如「每周四更新」） */
        val updateFrequency: String = ""
    )

    data class RecSong(
        val name: String,
        val artist: String,
        val album: String,
        val pic: String,
        val durationMs: Long,
        /** 网易云歌曲 id，供落雪音源 wy 源取流 */
        val id: Long = 0L
    )

    /** 搜索缓存：多音源循环搜索时避免重复请求网易云 */
    private val searchCache = HashMap<String, Pair<Long, List<RecSong>>>()

    private fun get(url: String): String? {
        return try {
            val request = okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Referer", "https://music.163.com/")
                .get()
                .build()
            OkGoHelper.getDefaultClient()?.newCall(request)?.execute()?.use { response ->
                if (response.isSuccessful) response.body()?.string() else null
            }
        } catch (th: Throwable) {
            null
        }
    }

    /** 推荐歌单 */
    fun recommendPlaylists(limit: Int = 30): List<RecPlaylist> {
        val raw = get("https://music.163.com/api/personalized/playlist?limit=$limit&offset=0") ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        try {
            val arr = JSONObject(raw).optJSONArray("result") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optLong("id")
                val name = item.optString("name")
                if (id <= 0L || name.isEmpty()) continue
                list.add(
                    RecPlaylist(
                        id = id,
                        name = name,
                        cover = item.optString("picUrl"),
                        subtitle = formatPlayCount(item.optLong("playCount"))
                    )
                )
            }
        } catch (ignored: Throwable) {
        }
        return list
    }

    /**
     * 排行榜列表（按站点分组，目前网易云公开接口可用）。
     * 与落雪一致：每个榜单独立成条，带封面、更新频率、歌曲数与说明；
     * 接口优先用 toplist/detail（字段完整），失败再回退 toplist。
     */
    fun toplists(): List<RecPlaylist> {
        val raw = get("https://music.163.com/api/toplist/detail")
            ?: get("https://music.163.com/api/toplist")
            ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        try {
            val arr = JSONObject(raw).optJSONArray("list") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optLong("id")
                val name = item.optString("name")
                if (id <= 0L || name.isEmpty()) continue
                val freq = item.optString("updateFrequency")
                val trackCount = item.optInt("trackCount")
                val subtitle = ArrayList<String>()
                if (freq.isNotEmpty()) subtitle.add(freq)
                if (trackCount > 0) subtitle.add("$trackCount 首")
                list.add(
                    RecPlaylist(
                        id = id,
                        name = name,
                        cover = item.optString("coverImgUrl"),
                        subtitle = subtitle.joinToString(" · "),
                        description = item.optString("description"),
                        trackCount = trackCount,
                        updateFrequency = freq
                    )
                )
            }
        } catch (ignored: Throwable) {
        }
        return list
    }

    /** 排行榜 / 歌单歌曲缓存：同一榜单切进切出不重复请求 */
    private val detailCache = HashMap<Long, List<RecSong>>()

    /** 带缓存的榜单详情（排行榜页面用） */
    fun cachedPlaylistSongs(id: Long, limit: Int = 100): List<RecSong> {
        synchronized(detailCache) {
            detailCache[id]?.let { return it }
        }
        val songs = playlistSongs(id, limit)
        if (songs.isNotEmpty()) {
            synchronized(detailCache) { detailCache[id] = songs }
        }
        return songs
    }

    /** 歌单 / 榜单详情歌曲列表（先取 trackIds，再批量取歌曲详情） */
    fun playlistSongs(id: Long, limit: Int = 100): List<RecSong> {
        val detailRaw = get("https://music.163.com/api/v6/playlist/detail?id=$id&n=1") ?: return emptyList()
        val ids = ArrayList<Long>()
        try {
            val pl = JSONObject(detailRaw).optJSONObject("playlist") ?: return emptyList()
            val arr = pl.optJSONArray("trackIds")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    if (ids.size >= limit) break
                    val tid = arr.optJSONObject(i)?.optLong("id") ?: 0L
                    if (tid > 0L) ids.add(tid)
                }
            }
            // 兜底：trackIds 缺失时用 tracks 里的 id
            if (ids.isEmpty()) {
                val tracks = pl.optJSONArray("tracks")
                if (tracks != null) {
                    for (i in 0 until tracks.length()) {
                        if (ids.size >= limit) break
                        val tid = tracks.optJSONObject(i)?.optLong("id") ?: 0L
                        if (tid > 0L) ids.add(tid)
                    }
                }
            }
        } catch (ignored: Throwable) {
        }
        if (ids.isEmpty()) return emptyList()
        val songs = ArrayList<RecSong>()
        // 每批 100 首取详情
        ids.chunked(100).forEach { batch ->
            val idsParam = batch.joinToString(",", "[", "]")
            val encoded = URLEncoder.encode(idsParam, "UTF-8")
            val raw = get("https://music.163.com/api/song/detail?ids=$encoded") ?: return@forEach
            try {
                val arr = JSONObject(raw).optJSONArray("songs") ?: return@forEach
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val name = item.optString("name")
                    if (name.isEmpty()) continue
                    val artists = ArrayList<String>()
                    val artistArr = item.optJSONArray("artists")
                    if (artistArr != null) {
                        for (j in 0 until artistArr.length()) {
                            val n = artistArr.optJSONObject(j)?.optString("name") ?: ""
                            if (n.isNotEmpty()) artists.add(n)
                        }
                    }
                    val album = item.optJSONObject("album")
                    songs.add(
                        RecSong(
                            name = name,
                            artist = artists.joinToString("/"),
                            album = album?.optString("name") ?: "",
                            pic = album?.optString("picUrl") ?: "",
                            durationMs = item.optLong("duration"),
                            id = item.optLong("id")
                        )
                    )
                }
            } catch (ignored: Throwable) {
            }
        }
        return songs
    }

    /** 网易云搜索歌曲（供落雪 JS 音源脚本没有 search 能力时使用） */
    fun searchSongs(keyword: String, page: Int = 1, limit: Int = 30): List<RecSong> {
        val word = keyword.trim()
        if (word.isEmpty()) return emptyList()
        val cacheKey = "$word|$page|$limit"
        synchronized(searchCache) {
            val cached = searchCache[cacheKey]
            if (cached != null && System.currentTimeMillis() - cached.first < 60_000L) return cached.second
        }
        val q = try {
            URLEncoder.encode(word, "UTF-8")
        } catch (th: Throwable) {
            word
        }
        val offset = (page - 1).coerceAtLeast(0) * limit
        val raw = get("https://music.163.com/api/search/get/web?s=$q&type=1&limit=$limit&offset=$offset") ?: return emptyList()
        val list = ArrayList<RecSong>()
        try {
            val root = JSONObject(raw)
            val result = root.optJSONObject("result") ?: return emptyList()
            val songs = result.optJSONArray("songs") ?: return emptyList()
            for (i in 0 until songs.length()) {
                val item = songs.optJSONObject(i) ?: continue
                val id = item.optLong("id")
                val name = item.optString("name")
                if (id <= 0L || name.isEmpty()) continue
                val artists = ArrayList<String>()
                val artistArr = item.optJSONArray("artists") ?: item.optJSONArray("ar")
                if (artistArr != null) {
                    for (j in 0 until artistArr.length()) {
                        val n = artistArr.optJSONObject(j)?.optString("name") ?: ""
                        if (n.isNotEmpty()) artists.add(n)
                    }
                }
                val album = item.optJSONObject("album") ?: item.optJSONObject("al")
                list.add(
                    RecSong(
                        name = name,
                        artist = artists.joinToString("/"),
                        album = album?.optString("name") ?: "",
                        pic = album?.optString("picUrl") ?: "",
                        durationMs = item.optLong("duration"),
                        id = id
                    )
                )
            }
        } catch (ignored: Throwable) {
        }
        synchronized(searchCache) {
            searchCache[cacheKey] = System.currentTimeMillis() to list
        }
        return list
    }

    /** 网易云外链播放地址兜底：跟随 302 取最终音频地址；VIP/无版权会返回空 */
    fun outerUrl(songId: Long): String {
        if (songId <= 0L) return ""
        return try {
            val request = okhttp3.Request.Builder()
                .url("https://music.163.com/song/media/outer/url?id=$songId.mp3")
                .header("User-Agent", UA)
                .header("Referer", "https://music.163.com/")
                .get()
                .build()
            OkGoHelper.getDefaultClient()?.newCall(request)?.execute()?.use { response ->
                val finalUrl = response.request().url().toString()
                val type = response.header("Content-Type") ?: ""
                val audio = finalUrl != request.url().toString() || type.startsWith("audio", ignoreCase = true)
                if (response.isSuccessful && audio && !type.contains("json", ignoreCase = true)) finalUrl else ""
            } ?: ""
        } catch (th: Throwable) {
            ""
        }
    }

    private fun formatPlayCount(count: Long): String {
        return when {
            count >= 100_000_000L -> "%.1f亿".format(count / 100_000_000.0)
            count >= 10_000L -> "%.1f万".format(count / 10_000.0)
            count > 0 -> count.toString()
            else -> ""
        }
    }
}
