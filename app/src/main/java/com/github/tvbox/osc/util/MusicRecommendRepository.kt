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
        val source: String = "wy",
        /** 是否为排行榜（否则是推荐歌单） */
        val isBoard: Boolean = false
    )

    data class RecSong(
        val name: String,
        val artist: String,
        val album: String,
        val pic: String,
        val durationMs: Long,
        /** 网易云歌曲 id，供落雪音源 wy 源取流 */
        val id: Long = 0L,
        /** 来源站点：wy / kg / tx / kw / mg */
        val source: String = "wy",
        /** 该站点的歌曲 id（取流时作为 musicInfo.songmid）：kg=hash，tx=mid，kw=rid，mg=copyrightId */
        val songmid: String = "",
        /** 音质标签：24bit / SQ / HQ */
        val quality: String = ""
    )

    /** 搜索缓存：多音源循环搜索时避免重复请求网易云；只缓存有结果的数据，避免失败后被空结果挡住重试 */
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

    private fun postForm(url: String, form: Map<String, String>, referer: String = "https://music.163.com/"): String? {
        return try {
            val builder = okhttp3.FormBody.Builder()
            for ((k, v) in form) builder.add(k, v)
            val request = okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Referer", referer)
                .post(builder.build())
                .build()
            OkGoHelper.getDefaultClient()?.newCall(request)?.execute()?.use { response ->
                if (response.isSuccessful) response.body()?.string() else null
            }
        } catch (th: Throwable) {
            null
        }
    }

    /**
     * 推荐歌单（按站点）。与落雪一致：每个站点都有自己的推荐歌单广场。
     */
    fun recommendPlaylists(source: String = "wy", limit: Int = 30): List<RecPlaylist> {
        val key = "$source|$limit"
        synchronized(recCache) {
            recCache[key]?.let { return it }
        }
        val list = try {
            when (source) {
                "kg" -> kgRecommends(limit)
                "tx" -> txRecommends(limit)
                "kw" -> kwRecommends(limit)
                "mg" -> mgRecommends(limit)
                else -> wyRecommends(limit)
            }
        } catch (th: Throwable) {
            emptyList()
        }
        if (list.isNotEmpty()) {
            synchronized(recCache) { recCache[key] = list }
        }
        return list
    }

    /** 推荐歌单里的歌曲（按站点分发，带缓存） */
    fun recommendSongs(source: String, id: Long, limit: Int = 100): List<RecSong> {
        val key = "rec|$source|$id|$limit"
        synchronized(detailCache) {
            detailCache[key]?.let { return it }
        }
        val songs = try {
            when (source) {
                "kg" -> kgRecommendSongs(id, limit)
                "tx" -> txRecommendSongs(id, limit)
                "kw" -> kwRecommendSongs(id, limit)
                "mg" -> mgRecommendSongs(id, limit)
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

    private val recCache = HashMap<String, List<RecPlaylist>>()

    private fun wyRecommends(limit: Int): List<RecPlaylist> {
        val raw = get("https://music.163.com/api/personalized/playlist?limit=$limit&offset=0") ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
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
                    subtitle = formatPlayCount(item.optLong("playCount")),
                    source = "wy"
                )
            )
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
            }.map { it.copy(isBoard = true) }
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
                            id = item.optLong("id"),
                            source = "wy",
                            songmid = item.optString("id")
                        )
                    )
                }
            } catch (ignored: Throwable) {
            }
        }
        return songs
    }

    // ===== 各站点推荐歌单 =====

    /** 酷狗：热门歌单（special_db 列表） */
    private fun kgRecommends(limit: Int): List<RecPlaylist> {
        val raw = get(
            "http://www2.kugou.kugou.com/yueku/v9/special/getSpecial?is_ajax=1&cdn=cdn&t=5&c=&p=1",
            referer = "https://www.kugou.com/"
        ) ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        val arr = JSONObject(raw).optJSONArray("special_db") ?: return emptyList()
        for (i in 0 until arr.length()) {
            if (list.size >= limit) break
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optLong("specialid")
            val name = item.optString("specialname")
            if (id <= 0L || name.isEmpty()) continue
            val songCount = item.optInt("song_count")
            list.add(
                RecPlaylist(
                    id = id,
                    name = name,
                    cover = item.optString("img"),
                    subtitle = joinSubtitle(
                        formatPlayCount(item.optLong("total_play_count").takeIf { it > 0L } ?: item.optLong("play_count")),
                        if (songCount > 0) "$songCount 首" else ""
                    ),
                    description = item.optString("intro"),
                    trackCount = songCount,
                    source = "kg"
                )
            )
        }
        return list
    }

    private fun kgRecommendSongs(id: Long, limit: Int): List<RecSong> {
        val raw = get(
            "http://mobilecdn.kugou.com/api/v3/special/song?specialid=$id&page=1&pagesize=$limit" +
                "&version=9108&plat=0&area_code=1&with_res_tag=0",
            referer = "https://www.kugou.com/"
        ) ?: return emptyList()
        val list = ArrayList<RecSong>()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val filename = item.optString("filename")
            val name = item.optString("songname").ifEmpty { filename.substringAfter(" - ").trim() }
            if (name.isEmpty()) continue
            val artist = item.optString("songname").ifEmpty {
                filename.substringBefore(" - ").trim().takeIf { it != filename } ?: ""
            }
            val albumId = item.optString("album_id")
            list.add(
                RecSong(
                    name = name,
                    artist = artist,
                    album = item.optString("album_name"),
                    pic = if (albumId.isNotEmpty() && albumId != "0") {
                        "http://imge.kugou.com/stdmusic/240/$albumId.jpg"
                    } else {
                        ""
                    },
                    durationMs = item.optLong("duration") * 1000L,
                    id = 0L,
                    source = "kg",
                    songmid = item.optString("hash")
                )
            )
        }
        return list
    }

    /** QQ：按分类取热门歌单 */
    private fun txRecommends(limit: Int): List<RecPlaylist> {
        val raw = get(
            "https://c.y.qq.com/splcloud/fcgi-bin/fcg_get_diss_by_tag.fcg?inCharset=utf8&outCharset=utf-8" +
                "&categoryId=10000000&sortId=5&sin=0&ein=${(limit - 1).coerceAtLeast(0)}&format=json",
            referer = "https://y.qq.com/"
        ) ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("list") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("dissid").toLongOrNull() ?: 0L
            val name = item.optString("dissname")
            if (id <= 0L || name.isEmpty()) continue
            list.add(
                RecPlaylist(
                    id = id,
                    name = name,
                    cover = item.optString("imgurl"),
                    subtitle = formatPlayCount(item.optLong("listennum")),
                    source = "tx"
                )
            )
        }
        return list
    }

    private fun txRecommendSongs(id: Long, limit: Int): List<RecSong> {
        val raw = get(
            "https://c.y.qq.com/v8/fcg-bin/fcg_v8_playlist_cp.fcg?id=$id&format=json&newsong=1" +
                "&song_begin=0&song_num=$limit&platform=yqq",
            referer = "https://y.qq.com/"
        ) ?: return emptyList()
        val list = ArrayList<RecSong>()
        val cd = JSONObject(raw).optJSONObject("data")?.optJSONArray("cdlist")?.optJSONObject(0) ?: return emptyList()
        val arr = cd.optJSONArray("songlist") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("songname").ifEmpty { item.optString("name") }
            if (name.isEmpty()) continue
            val artists = ArrayList<String>()
            val singer = item.optJSONArray("singer")
            if (singer != null) {
                for (j in 0 until singer.length()) {
                    val n = singer.optJSONObject(j)?.optString("name") ?: ""
                    if (n.isNotEmpty()) artists.add(n)
                }
            }
            val albumMid = item.optString("albummid")
                .ifEmpty { item.optJSONObject("album")?.optString("mid") ?: "" }
            list.add(
                RecSong(
                    name = name,
                    artist = artists.joinToString("/"),
                    album = item.optString("albumname")
                        .ifEmpty { item.optJSONObject("album")?.optString("name") ?: "" },
                    pic = if (albumMid.isNotEmpty() && albumMid != "0") {
                        "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg"
                    } else {
                        ""
                    },
                    durationMs = item.optLong("interval") * 1000L,
                    id = item.optLong("songid"),
                    source = "tx",
                    songmid = item.optString("songmid").ifEmpty { item.optString("mid") }
                )
            )
        }
        return list
    }

    /** 酷我：热门推荐歌单 */
    private fun kwRecommends(limit: Int): List<RecPlaylist> {
        val raw = get(
            "http://wapi.kuwo.cn/api/pc/classify/playlist/getRcmPlayList?loginUid=0&loginSid=0" +
                "&appUid=76039576&pn=1&rn=$limit&order=hot",
            referer = "http://www.kuwo.cn/"
        ) ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("data") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id").toLongOrNull() ?: 0L
            val name = item.optString("name")
            if (id <= 0L || name.isEmpty()) continue
            list.add(
                RecPlaylist(
                    id = id,
                    name = name,
                    cover = item.optString("img"),
                    subtitle = joinSubtitle(
                        formatPlayCount(item.optLong("listencnt")),
                        item.optString("total").takeIf { it.isNotEmpty() }?.let { "$it 首" } ?: ""
                    ),
                    description = item.optString("info"),
                    source = "kw"
                )
            )
        }
        return list
    }

    private fun kwRecommendSongs(id: Long, limit: Int): List<RecSong> {
        val raw = get(
            "http://nplserver.kuwo.cn/pl.svc?op=getlistinfo&pid=$id&pn=0&rn=$limit&encode=utf8" +
                "&keyset=pl2012&identity=kuwo&pcmp4=1&vipver=MUSIC_9.0.5.0_W1&newver=1",
            referer = "http://www.kuwo.cn/"
        ) ?: return emptyList()
        if (JSONObject(raw).optString("result") != "ok") return emptyList()
        val list = ArrayList<RecSong>()
        val arr = JSONObject(raw).optJSONArray("musiclist") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            if (name.isEmpty()) continue
            list.add(
                RecSong(
                    name = name,
                    artist = item.optString("artist"),
                    album = item.optString("album"),
                    pic = item.optString("albumpic"),
                    durationMs = (item.optString("duration").toLongOrNull() ?: 0L) * 1000L,
                    id = item.optString("id").toLongOrNull() ?: 0L,
                    source = "kw",
                    songmid = item.optString("rid").ifEmpty { item.optString("id") }
                )
            )
        }
        return list
    }

    /** 咪咕：按首个标签（网络热歌）取歌单广场 */
    private fun mgRecommends(limit: Int): List<RecPlaylist> {
        val referer = "https://m.music.migu.cn/"
        val tagRaw = get("https://app.c.nf.migu.cn/pc/v1.0/template/musiclistplaza-taglist/release", referer) ?: return emptyList()
        var tagId = ""
        try {
            val groups = JSONObject(tagRaw).optJSONArray("data")
            if (groups != null && groups.length() > 0) {
                val content = groups.optJSONObject(0)?.optJSONArray("content")
                if (content != null && content.length() > 0) {
                    val texts = content.optJSONObject(0)?.optJSONArray("texts")
                    if (texts != null && texts.length() > 1) tagId = texts.optString(1)
                }
            }
        } catch (ignored: Throwable) {
        }
        if (tagId.isEmpty()) return emptyList()
        val raw = get(
            "https://app.c.nf.migu.cn/pc/v1.0/template/musiclistplaza-listbytag/release" +
                "?pageNumber=1&templateVersion=2&tagId=$tagId",
            referer
        ) ?: return emptyList()
        val list = ArrayList<RecPlaylist>()
        val items = JSONObject(raw).optJSONObject("data")?.optJSONArray("contentItemList") ?: return emptyList()
        for (i in 0 until items.length()) {
            if (list.size >= limit) break
            val item = items.optJSONObject(i) ?: continue
            val cells = item.optJSONArray("itemList") ?: continue
            for (j in 0 until cells.length()) {
                if (list.size >= limit) break
                val cell = cells.optJSONObject(j) ?: continue
                val actionUrl = cell.optString("actionUrl")
                val id = Regex("id=(\\d+)").find(actionUrl)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val name = cell.optString("title")
                if (id <= 0L || name.isEmpty()) continue
                val playDesc = cell.optJSONArray("barList")?.optJSONObject(0)?.optString("title") ?: ""
                list.add(
                    RecPlaylist(
                        id = id,
                        name = name,
                        cover = cell.optString("imageUrl"),
                        subtitle = playDesc,
                        source = "mg"
                    )
                )
            }
        }
        return list
    }

    private fun mgRecommendSongs(id: Long, limit: Int): List<RecSong> {
        val raw = get(
            "https://app.c.nf.migu.cn/MIGUM3.0/resource/playlist/song/v2.0?pageNo=1&pageSize=$limit&playlistId=$id",
            referer = "https://m.music.migu.cn/"
        ) ?: return emptyList()
        val list = ArrayList<RecSong>()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("songList") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("songName")
            if (name.isEmpty()) continue
            val artists = ArrayList<String>()
            val singerArr = item.optJSONArray("singerList")
            if (singerArr != null) {
                for (j in 0 until singerArr.length()) {
                    val n = singerArr.optJSONObject(j)?.optString("name") ?: ""
                    if (n.isNotEmpty()) artists.add(n)
                }
            }
            val pic = item.optString("img2").ifEmpty { item.optString("img1") }
                .ifEmpty { item.optString("img3") }
            list.add(
                RecSong(
                    name = name,
                    artist = artists.joinToString("/"),
                    album = item.optString("album"),
                    pic = pic,
                    durationMs = parseKwDuration(item.optString("duration")),
                    id = item.optString("songId").toLongOrNull() ?: 0L,
                    source = "mg",
                    songmid = item.optString("copyrightId").ifEmpty { item.optString("songId") }
                )
            )
        }
        return list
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

    /** 网易云搜索歌曲（落雪 JS 自定义源没有 search 接口，搜索统一走这里） */
    fun searchSongs(keyword: String, page: Int = 1, limit: Int = 30): List<RecSong> {
        val word = keyword.trim()
        if (word.isEmpty()) return emptyList()
        val cacheKey = "$word|$page|$limit"
        synchronized(searchCache) {
            val cached = searchCache[cacheKey]
            if (cached != null && System.currentTimeMillis() - cached.first < 60_000L) return cached.second
        }
        val offset = (page - 1).coerceAtLeast(0) * limit
        // 两个公开搜索接口依次尝试：cloudsearch 结果更全，失败再退回老的 search/get/web
        var raw = postForm(
            "https://music.163.com/api/cloudsearch/pc",
            mapOf("s" to word, "type" to "1", "limit" to limit.toString(), "offset" to offset.toString())
        )
        if (raw.isNullOrBlank() || !raw.contains("\"songs\"")) {
            val q = try {
                URLEncoder.encode(word, "UTF-8")
            } catch (th: Throwable) {
                word
            }
            raw = get("https://music.163.com/api/search/get/web?s=$q&type=1&limit=$limit&offset=$offset")
        }
        if (raw.isNullOrBlank()) {
            LOG.i("echo-music-search netease empty response: $word")
            return emptyList()
        }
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
                // cloudsearch 的时长字段是 dt，老接口是 duration
                val duration = item.optLong("duration").takeIf { it > 0L } ?: item.optLong("dt")
                val maxBr = item.optJSONObject("privilege")?.optString("maxBrLevel") ?: ""
                list.add(
                    RecSong(
                        name = name,
                        artist = artists.joinToString("/"),
                        album = album?.optString("name") ?: "",
                        pic = album?.optString("picUrl") ?: "",
                        durationMs = duration,
                        id = id,
                        source = "wy",
                        songmid = id.toString(),
                        quality = when (maxBr) {
                            "hires" -> "24bit"
                            "lossless" -> "SQ"
                            "exhigh" -> "HQ"
                            else -> ""
                        }
                    )
                )
            }
        } catch (th: Throwable) {
            LOG.i("echo-music-search parse error: " + th.message)
        }
        if (list.isNotEmpty()) {
            synchronized(searchCache) {
                searchCache[cacheKey] = System.currentTimeMillis() to list
            }
        } else {
            LOG.i("echo-music-search no song for: $word")
        }
        return list
    }

    // ===== 多站点搜索（对齐落雪：五个站点 + 聚合大会） =====

    /** 搜索页站点顺序，聚合结果按这个顺序拼接 */
    val searchStations = listOf(
        BoardSource("wy", "网易云"),
        BoardSource("kg", "酷狗"),
        BoardSource("tx", "QQ"),
        BoardSource("kw", "酷我"),
        BoardSource("mg", "咪咕")
    )

    fun searchStationName(key: String): String =
        searchStations.firstOrNull { it.key == key }?.name ?: key

    private val stationSearchCache = HashMap<String, Pair<Long, List<RecSong>>>()

    private fun enc(value: String): String = try {
        URLEncoder.encode(value, "UTF-8")
    } catch (th: Throwable) {
        value
    }

    /** 单站点搜索：和落雪一样每个站点各自搜，单站失败只影响自己 */
    fun searchStation(source: String, keyword: String, page: Int = 1, limit: Int = 30): List<RecSong> {
        val word = keyword.trim()
        if (word.isEmpty()) return emptyList()
        val key = "$source|$word|$page|$limit"
        synchronized(stationSearchCache) {
            val cached = stationSearchCache[key]
            if (cached != null && System.currentTimeMillis() - cached.first < 60_000L) return cached.second
        }
        val list = try {
            when (source) {
                "kg" -> kgSearch(word, page, limit)
                "tx" -> txSearch(word, page, limit)
                "kw" -> kwSearch(word, page, limit)
                "mg" -> mgSearch(word, page, limit)
                else -> searchSongs(word, page, limit)
            }
        } catch (th: Throwable) {
            LOG.i("echo-music-search $source error: " + th.message)
            emptyList()
        }
        if (list.isNotEmpty()) {
            synchronized(stationSearchCache) {
                stationSearchCache[key] = System.currentTimeMillis() to list
            }
        }
        LOG.i("echo-music-search $source got " + list.size + " for " + word)
        return list
    }

    /** 聚合搜索：五个站点并发搜索后按站点顺序拼接，不去重（与落雪的聚合结果一致） */
    fun searchAllStations(keyword: String, page: Int = 1, limit: Int = 30): List<RecSong> {
        val word = keyword.trim()
        if (word.isEmpty()) return emptyList()
        val buckets = arrayOfNulls<List<RecSong>>(searchStations.size)
        val threads = ArrayList<Thread>()
        searchStations.forEachIndexed { index, station ->
            val thread = Thread {
                buckets[index] = searchStation(station.key, word, page, limit)
            }
            thread.isDaemon = true
            threads.add(thread)
            thread.start()
        }
        for (thread in threads) {
            try {
                thread.join(8000L)
            } catch (ignored: InterruptedException) {
            }
        }
        val out = ArrayList<RecSong>()
        buckets.forEach { if (it != null) out.addAll(it) }
        return out
    }

    /** 酷狗搜索：song_search_v2，FileHash 作为取流 songmid */
    private fun kgSearch(word: String, page: Int, limit: Int): List<RecSong> {
        val raw = get(
            "https://songsearch.kugou.com/song_search_v2?keyword=" + enc(word) +
                "&page=$page&pagesize=$limit&platform=WebFilter&userid=-1&clientver=2000" +
                "&iscorrection=1&privilege_filter=0&filter=10",
            referer = "https://www.kugou.com/"
        ) ?: return emptyList()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("lists") ?: return emptyList()
        val list = ArrayList<RecSong>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val hash = item.optString("FileHash")
            val name = item.optString("SongName")
            if (hash.isEmpty() || name.isEmpty()) continue
            val quality = when {
                item.optString("SQFileHash").isNotEmpty() -> "SQ"
                item.optString("HQFileHash").isNotEmpty() -> "HQ"
                else -> ""
            }
            list.add(
                RecSong(
                    name = name,
                    artist = item.optString("SingerName"),
                    album = item.optString("AlbumName"),
                    pic = item.optString("Image").replace("{size}", "400"),
                    durationMs = item.optLong("Duration") * 1000L,
                    id = 0L,
                    source = "kg",
                    songmid = hash,
                    quality = quality
                )
            )
        }
        return list
    }

    /** QQ 搜索：client_search_cp，mid 作为取流 songmid */
    private fun txSearch(word: String, page: Int, limit: Int): List<RecSong> {
        val raw = get(
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=$page&n=$limit&w=" + enc(word) +
                "&format=json&cr=1&new_json=1&t=0",
            referer = "https://y.qq.com/"
        ) ?: return emptyList()
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list")
            ?: return emptyList()
        val list = ArrayList<RecSong>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name").ifEmpty { item.optString("songname") }
            val mid = item.optString("mid").ifEmpty { item.optString("songmid") }
            if (name.isEmpty() || mid.isEmpty()) continue
            val artists = ArrayList<String>()
            val singerArr = item.optJSONArray("singer")
            if (singerArr != null) {
                for (j in 0 until singerArr.length()) {
                    val n = singerArr.optJSONObject(j)?.optString("name") ?: ""
                    if (n.isNotEmpty()) artists.add(n)
                }
            }
            val albumObj = item.optJSONObject("album")
            val albumMid = albumObj?.optString("mid") ?: item.optString("albummid")
            val file = item.optJSONObject("file")
            val quality = when {
                (file?.optLong("size_hires") ?: 0L) > 0L -> "24bit"
                (file?.optLong("size_flac") ?: 0L) > 0L -> "SQ"
                (file?.optLong("size_320") ?: 0L) > 0L -> "HQ"
                else -> ""
            }
            list.add(
                RecSong(
                    name = name,
                    artist = artists.joinToString("/"),
                    album = albumObj?.optString("name") ?: item.optString("albumname"),
                    pic = if (albumMid.isNotEmpty() && albumMid != "0") {
                        "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg"
                    } else {
                        ""
                    },
                    durationMs = item.optLong("interval") * 1000L,
                    id = 0L,
                    source = "tx",
                    songmid = mid,
                    quality = quality
                )
            )
        }
        return list
    }

    /** 酷我搜索：r.s 返回的是单引号 JSON，需要先转成标准 JSON；MUSICRID 去掉前缀作为 songmid */
    private fun kwSearch(word: String, page: Int, limit: Int): List<RecSong> {
        val raw = get(
            "https://search.kuwo.cn/r.s?all=" + enc(word) + "&ft=music&itemset=web_2013&client=kt" +
                "&pn=${(page - 1).coerceAtLeast(0)}&rn=$limit&rformat=json&encoding=utf8",
            referer = "https://www.kuwo.cn/"
        ) ?: return emptyList()
        val arr = try {
            JSONObject(raw.replace('\'', '"')).optJSONArray("abslist")
        } catch (th: Throwable) {
            null
        } ?: return emptyList()
        val list = ArrayList<RecSong>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("SONGNAME").ifEmpty { item.optString("NAME") }
            val rid = item.optString("MUSICRID").removePrefix("MUSIC_").ifEmpty {
                item.optString("DC_TARGETID")
            }
            if (name.isEmpty() || rid.isEmpty()) continue
            val formats = item.optString("FORMATS")
            val minfo = item.optString("MINFO")
            val quality = when {
                formats.contains("FLAC") -> "SQ"
                minfo.contains("bitrate:320") -> "HQ"
                else -> ""
            }
            val picPath = item.optString("web_albumpic_short")
            list.add(
                RecSong(
                    name = name,
                    artist = item.optString("ARTIST"),
                    album = item.optString("ALBUM"),
                    pic = when {
                        picPath.isEmpty() -> ""
                        picPath.startsWith("http") -> picPath
                        else -> "https://img2.kuwo.cn/star/albumcover/500/" + picPath.removePrefix("/")
                    },
                    durationMs = item.optLong("DURATION") * 1000L,
                    id = 0L,
                    source = "kw",
                    songmid = rid,
                    quality = quality
                )
            )
        }
        return list
    }

    /** 咪咕搜索：MIGUM3.0 搜索接口，copyrightId 作为取流 songmid */
    private fun mgSearch(word: String, page: Int, limit: Int): List<RecSong> {
        val raw = get(
            "https://app.c.nf.migu.cn/MIGUM3.0/v1.0/content/search_all.do?text=" + enc(word) +
                "&pageNo=$page&pageSize=$limit&isCorrect=1&companyId=9999&sort=1" +
                "&searchSwitch=%7B%22song%22%3A1%2C%22album%22%3A0%2C%22singer%22%3A0%2C%22tagSong%22%3A1%7D",
            referer = "https://m.music.migu.cn/"
        ) ?: return emptyList()
        val arr = JSONObject(raw).optJSONObject("songResultData")?.optJSONArray("result") ?: return emptyList()
        val list = ArrayList<RecSong>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            val copyrightId = item.optString("copyrightId")
            if (name.isEmpty() || copyrightId.isEmpty()) continue
            val artists = ArrayList<String>()
            val singerArr = item.optJSONArray("singers")
            if (singerArr != null) {
                for (j in 0 until singerArr.length()) {
                    val n = singerArr.optJSONObject(j)?.optString("name") ?: ""
                    if (n.isNotEmpty()) artists.add(n)
                }
            }
            var pic = ""
            val imgItems = item.optJSONArray("imgItems")
            if (imgItems != null) {
                for (j in 0 until imgItems.length()) {
                    val img = imgItems.optJSONObject(j) ?: continue
                    val url = img.optString("img")
                    if (url.isEmpty()) continue
                    if (pic.isEmpty()) pic = url
                    if (img.optString("imgSizeType") == "03") {
                        pic = url
                        break
                    }
                }
            }
            val rawDuration = item.optLong("duration")
            list.add(
                RecSong(
                    name = name,
                    artist = artists.joinToString("/"),
                    album = item.optJSONArray("albums")?.optJSONObject(0)?.optString("name") ?: "",
                    pic = pic,
                    durationMs = if (rawDuration in 1..3600L) rawDuration * 1000L else rawDuration,
                    id = 0L,
                    source = "mg",
                    songmid = copyrightId
                )
            )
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
