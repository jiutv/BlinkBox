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
        val subtitle: String
    )

    data class RecSong(
        val name: String,
        val artist: String,
        val album: String,
        val pic: String,
        val durationMs: Long
    )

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

    /** 排行榜列表 */
    fun toplists(): List<RecPlaylist> {
        val raw = get("https://music.163.com/api/toplist") ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        try {
            val arr = JSONObject(raw).optJSONArray("list") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optLong("id")
                val name = item.optString("name")
                if (id <= 0L || name.isEmpty()) continue
                list.add(
                    RecPlaylist(
                        id = id,
                        name = name,
                        cover = item.optString("coverImgUrl"),
                        subtitle = item.optString("updateFrequency")
                    )
                )
            }
        } catch (ignored: Throwable) {
        }
        return list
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
                            durationMs = item.optLong("duration")
                        )
                    )
                }
            } catch (ignored: Throwable) {
            }
        }
        return songs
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
