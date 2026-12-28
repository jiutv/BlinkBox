package com.github.tvbox.osc.util

import org.json.JSONObject
import java.net.URLEncoder

/**
 * 在线推荐歌单 / 排行榜（公开接口）。
 * 说明：LX 的 JS 音源脚本规范只有 musicUrl / lyric / pic（社区脚本另带 search），本身不提供歌单；
 * 歌单与排行榜由这里按站点拉取，播放歌曲时再走导入的 JS 音源按「歌名 + 歌手」搜索取流。
 * 排行榜对齐落雪的五站点：网易云 / 酷狗 / QQ / 酷我 / 咪咕。
 */
object MusicRecommendRepository {

    private const val UA = "Mozilla/5.0 (Linux; Android 10) BlinkBox"

    /** 榜单站点（与落雪一致，一个站点一组榜单） */
    data class BoardSource(val key: String, val name: String)

    val boardSources = listOf(
        BoardSource("wy", "网易云音乐"),
        BoardSource("kg", "酷狗音乐"),
        BoardSource("tx", "QQ音乐"),
        BoardSource("kw", "酷我音乐"),
        BoardSource("mg", "咪咕音乐")
    )

    fun boardSourceName(key: String): String =
        boardSources.firstOrNull { it.key == key }?.name ?: "在线榜单"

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
        val updateFrequency: String = "",
        /** 所属站点：wy / kg / tx / kw / mg */
        val source: String = "wy"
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

    private fun get(url: String, referer: String = "https://music.163.com/"): String? {
        return try {
            val request = okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Referer", referer)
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
     * 排行榜列表（按站点）。与落雪一致：一个站点一组榜单，每个榜单独立成条，
     * 带封面、更新频率、歌曲数与说明。
     */
    fun boards(source: String): List<RecPlaylist> {
        synchronized(boardCache) {
            boardCache[source]?.let { return it }
        }
        val list = try {
            when (source) {
                "kg" -> kgBoards()
                "tx" -> txBoards()
                "kw" -> kwBoards()
                "mg" -> mgBoards()
                else -> wyBoards()
            }
        } catch (th: Throwable) {
            emptyList()
        }
        if (list.isNotEmpty()) {
            synchronized(boardCache) { boardCache[source] = list }
        }
        return list
    }

    /** 榜单歌曲（按站点分发，带缓存） */
    fun boardSongs(source: String, id: Long, limit: Int = 100): List<RecSong> {
        val key = "$source|$id|$limit"
        synchronized(detailCache) {
            detailCache[key]?.let { return it }
        }
        val songs = try {
            when (source) {
                "kg" -> kgSongs(id, limit)
                "tx" -> txSongs(id, limit)
                "kw" -> kwSongs(id, limit)
                "mg" -> mgSongs(id, limit)
                else -> playlistSongs(id, limit)
            }
        } catch (th: Throwable) {
            emptyList()
        }
        if (songs.isNotEmpty()) {
            synchronized(detailCache) { detailCache[key] = songs }
        }
        return songs
    }

    private val boardCache = HashMap<String, List<RecPlaylist>>()
    /** 榜单 / 歌单歌曲缓存：同一榜单切进切出不重复请求 */
    private val detailCache = HashMap<String, List<RecSong>>()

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

    // ===== 各站点榜单实现（对齐落雪的五站点） =====

    /** 网易云：toplist/detail 字段最全，失败回退 toplist */
    private fun wyBoards(): List<RecPlaylist> {
        val raw = get("https://music.163.com/api/toplist/detail")
            ?: get("https://music.163.com/api/toplist")
            ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        val arr = JSONObject(raw).optJSONArray("list") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optLong("id")
            val name = item.optString("name")
            if (id <= 0L || name.isEmpty()) continue
            val freq = item.optString("updateFrequency")
            val trackCount = item.optInt("trackCount")
            list.add(
                RecPlaylist(
                    id = id,
                    name = name,
                    cover = item.optString("coverImgUrl"),
                    subtitle = joinSubtitle(freq, if (trackCount > 0) "$trackCount 首" else ""),
                    description = item.optString("description"),
                    trackCount = trackCount,
                    updateFrequency = freq,
                    source = "wy"
                )
            )
        }
        return list
    }

    /** 酷狗：官方榜单列表接口（rankid / rankname / 封面 / 播放量） */
    private fun kgBoards(): List<RecPlaylist> {
        val raw = get(
            "http://mobilecdnbj.kugou.com/api/v5/rank/list?version=9108&plat=0&showtype=2&parentid=0&apiver=6&area_code=1&withsong=0",
            referer = "https://www.kugou.com/"
        ) ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optLong("rankid")
            val name = item.optString("rankname")
            if (id <= 0L || name.isEmpty()) continue
            val cover = item.optString("album_img_9").ifEmpty { item.optString("img_9") }
                .ifEmpty { item.optString("banner_9") }
                .replace("{size}", "240")
            list.add(
                RecPlaylist(
                    id = id,
                    name = name,
                    cover = cover,
                    subtitle = joinSubtitle(item.optString("update_frequency"), formatPlayCount(item.optLong("play_times"))),
                    description = item.optString("intro"),
                    source = "kg"
                )
            )
        }
        return list
    }

    private fun kgSongs(id: Long, limit: Int): List<RecSong> {
        val raw = get(
            "http://mobilecdnbj.kugou.com/api/v3/rank/song?version=9108&ranktype=1&plat=0&pagesize=$limit" +
                "&area_code=1&page=1&rankid=$id&with_res_tag=0&show_portrait_mv=1",
            referer = "https://www.kugou.com/"
        ) ?: return emptyList()
        val list = ArrayList<RecSong>()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("songname")
            if (name.isEmpty()) continue
            val artists = ArrayList<String>()
            val authors = item.optJSONArray("authors")
            if (authors != null) {
                for (j in 0 until authors.length()) {
                    val n = authors.optJSONObject(j)?.optString("author_name") ?: ""
                    if (n.isNotEmpty()) artists.add(n)
                }
            }
            if (artists.isEmpty()) {
                // 兜底："歌手 - 歌名" 形式的 filename
                val file = item.optString("filename")
                val guess = file.substringBefore(" - ").trim()
                if (guess.isNotEmpty() && guess != file) artists.add(guess)
            }
            val albumId = item.optString("album_id")
            list.add(
                RecSong(
                    name = name,
                    artist = artists.joinToString("/"),
                    album = item.optString("album_name"),
                    pic = if (albumId.isNotEmpty() && albumId != "0") {
                        "http://imge.kugou.com/stdmusic/240/$albumId.jpg"
                    } else {
                        ""
                    },
                    durationMs = item.optLong("duration") * 1000L,
                    id = item.optLong("album_audio_id")
                )
            )
        }
        return list
    }

    /** QQ：官方榜单列表（topTitle / picUrl / 播放量） */
    private fun txBoards(): List<RecPlaylist> {
        val raw = get(
            "https://c.y.qq.com/v8/fcg-bin/fcg_myqq_toplist.fcg?g_tk=1928093487&inCharset=utf-8" +
                "&outCharset=utf-8&notice=0&format=json&uin=0&needNewCode=1&platform=h5",
            referer = "https://y.qq.com/"
        ) ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("topList") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optLong("id")
            val name = item.optString("topTitle")
            if (id <= 0L || name.isEmpty()) continue
            list.add(
                RecPlaylist(
                    id = id,
                    name = name,
                    cover = item.optString("picUrl"),
                    subtitle = formatPlayCount(item.optLong("listenCount")),
                    source = "tx"
                )
            )
        }
        return list
    }

    private fun txSongs(id: Long, limit: Int): List<RecSong> {
        val raw = get(
            "https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg?topid=$id&song_begin=0&song_num=$limit" +
                "&format=json&inCharset=utf8&outCharset=utf-8",
            referer = "https://y.qq.com/"
        ) ?: return emptyList()
        val list = ArrayList<RecSong>()
        val arr = JSONObject(raw).optJSONArray("songlist") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val data = arr.optJSONObject(i)?.optJSONObject("data") ?: continue
            val name = data.optString("songname")
            if (name.isEmpty()) continue
            val artists = ArrayList<String>()
            val singer = data.optJSONArray("singer")
            if (singer != null) {
                for (j in 0 until singer.length()) {
                    val n = singer.optJSONObject(j)?.optString("name") ?: ""
                    if (n.isNotEmpty()) artists.add(n)
                }
            }
            val albumMid = data.optString("albummid")
            list.add(
                RecSong(
                    name = name,
                    artist = artists.joinToString("/"),
                    album = data.optString("albumname"),
                    pic = if (albumMid.isNotEmpty() && albumMid != "0") {
                        "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg"
                    } else {
                        ""
                    },
                    durationMs = data.optLong("interval") * 1000L,
                    id = data.optLong("songid")
                )
            )
        }
        return list
    }

    /** 酷我：公开接口只认固定榜单 id，与落雪内置榜单保持一致 */
    private val KW_BOARDS = listOf(
        93L to "飙升榜", 17L to "新歌榜", 16L to "热歌榜", 158L to "抖音热歌榜",
        292L to "铃声榜", 284L to "热评榜", 290L to "ACG新歌榜", 242L to "电音榜",
        104L to "华语榜", 182L to "粤语榜", 22L to "欧美榜", 184L to "韩语榜",
        183L to "日语榜", 145L to "会员畅听榜", 153L to "网红新歌榜", 26L to "经典怀旧榜",
        185L to "最强翻唱榜", 186L to "ACG神曲榜", 187L to "流行趋势榜", 204L to "现场音乐榜",
        278L to "古风音乐榜", 280L to "家务进行曲榜", 282L to "熬夜修仙榜", 283L to "枕边轻音乐榜"
    )

    private fun kwBoards(): List<RecPlaylist> = KW_BOARDS.map { (id, name) ->
        RecPlaylist(
            id = id,
            name = name,
            cover = "",
            subtitle = "",
            description = "",
            source = "kw"
        )
    }

    private fun kwSongs(id: Long, limit: Int): List<RecSong> {
        val raw = get(
            "http://kbangserver.kuwo.cn/ksong.s?from=pc&fmt=json&pn=0&rn=$limit&type=bang&data=content" +
                "&id=$id&show_copyright_off=0&pcmp4=1&isbang=1",
            referer = "http://www.kuwo.cn/"
        ) ?: return emptyList()
        val list = ArrayList<RecSong>()
        val arr = JSONObject(raw).optJSONArray("musiclist") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            if (name.isEmpty()) continue
            val albumId = item.optString("albumid")
            list.add(
                RecSong(
                    name = name,
                    artist = item.optString("artist"),
                    album = item.optString("album"),
                    pic = if (albumId.isNotEmpty() && albumId != "0") {
                        "http://img4.kuwo.cn/star/albumcover/240/$albumId.jpg"
                    } else {
                        ""
                    },
                    durationMs = parseKwDuration(item.optString("duration")),
                    id = item.optLong("id")
                )
            )
        }
        return list
    }

    /** 酷我：榜单首页按分组返回（咪咕特色榜 / 音乐榜 等） */
    private fun mgBoards(): List<RecPlaylist> {
        val raw = get(
            "https://app.c.nf.migu.cn/pc/bmw/rank/rank-index/v1.0",
            referer = "https://app.c.nf.migu.cn/"
        ) ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        val groups = JSONObject(raw).optJSONObject("data")?.optJSONArray("contents") ?: return emptyList()
        for (i in 0 until groups.length()) {
            val group = groups.optJSONObject(i) ?: continue
            val style = group.optString("style")
            val items = group.optJSONArray("contents") ?: continue
            for (j in 0 until items.length()) {
                val item = items.optJSONObject(j) ?: continue
                val id = item.optString("rankId").toLongOrNull() ?: 0L
                val name = item.optString("rankName")
                if (id <= 0L || name.isEmpty()) continue
                list.add(
                    RecPlaylist(
                        id = id,
                        name = name,
                        cover = item.optString("imageUrl"),
                        subtitle = style,
                        description = style,
                        source = "mg"
                    )
                )
            }
        }
        return list
    }

    private fun mgSongs(id: Long, limit: Int): List<RecSong> {
        val raw = get(
            "https://app.c.nf.migu.cn/MIGUM2.0/v1.0/content/querycontentbyId.do?columnId=$id&needAll=0",
            referer = "https://app.c.nf.migu.cn/"
        ) ?: return emptyList()
        val list = ArrayList<RecSong>()
        val arr = JSONObject(raw).optJSONObject("columnInfo")?.optJSONArray("contents") ?: return emptyList()
        for (i in 0 until arr.length()) {
            if (list.size >= limit) break
            val obj = arr.optJSONObject(i)?.optJSONObject("objectInfo") ?: continue
            val name = obj.optString("songName")
            if (name.isEmpty()) continue
            val imgs = obj.optJSONArray("albumImgs")
            val pic = imgs?.optJSONObject(0)?.optString("img") ?: ""
            list.add(
                RecSong(
                    name = name,
                    artist = obj.optString("singer"),
                    album = obj.optString("album"),
                    pic = pic,
                    durationMs = 0L,
                    id = obj.optString("songId").toLongOrNull() ?: 0L
                )
            )
        }
        return list
    }

    private fun joinSubtitle(vararg parts: String): String =
        parts.filter { it.isNotBlank() }.joinToString(" · ")

    /** 酷我 duration 可能是 "3:45"、分钟数或秒数，统一换成毫秒 */
    private fun parseKwDuration(raw: String): Long {
        val text = raw.trim()
        if (text.isEmpty()) return 0L
        return try {
            if (text.contains(":")) {
                val parts = text.split(":")
                var total = 0L
                parts.forEach { p -> total = total * 60L + (p.toLongOrNull() ?: 0L) }
                total * 1000L
            } else {
                val v = text.toLongOrNull() ?: return 0L
                when {
                    v <= 0L -> 0L
                    v < 60L -> v * 60_000L
                    v < 3600L -> v * 1000L
                    else -> 0L
                }
            }
        } catch (th: Throwable) {
            0L
        }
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
