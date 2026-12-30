package com.github.tvbox.osc.util

import com.github.tvbox.osc.bean.VodInfo
import com.orhanobut.hawk.Hawk
import org.json.JSONObject

/**
 * 播放队列持久化：记录音乐模式下的整条队列、当前曲目与循环模式，
 * 应用被杀后可恢复继续播放。
 */
object MusicQueueStore {

    private const val KEY = "music_queue_v1"

    data class Snapshot(
        val vodId: String,
        val queueName: String,
        val artwork: String,
        val playFlag: String,
        val songs: List<MusicLibraryStore.Song>,
        val index: Int,
        val repeatMode: Int = 1,
        val shuffle: Boolean = false,
        val updatedAt: Long = 0L
    ) {
        val playableCount: Int get() = songs.size
    }

    /** 从歌曲列表构造播放快照（歌单 / 收藏起播） */
    fun snapshotFor(
        vodId: String,
        queueName: String,
        artwork: String,
        songs: List<MusicLibraryStore.Song>,
        startIndex: Int,
        repeatMode: Int = 1,
        shuffle: Boolean = false
    ): Snapshot {
        val safeIndex = startIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
        return Snapshot(
            vodId = vodId,
            queueName = queueName,
            artwork = artwork,
            playFlag = "音乐",
            songs = songs,
            index = safeIndex,
            repeatMode = repeatMode,
            shuffle = shuffle,
            updatedAt = System.currentTimeMillis()
        )
    }

    /** 由快照构造可交给 PlayFragment 的 VodInfo */
    fun buildVodInfo(snapshot: Snapshot): VodInfo {
        val songs = snapshot.songs
        val info = VodInfo()
        info.id = snapshot.vodId.ifEmpty { "music_" + snapshot.queueName.hashCode().toString(16) }
        info.name = snapshot.queueName.ifBlank { "音乐播放" }
        info.pic = snapshot.artwork
        // 播放源跟随当前歌曲（整队可能混着多个站点），拿不到再用第一首兜底
        info.sourceKey = songs.getOrNull(snapshot.index.coerceIn(0, (songs.size - 1).coerceAtLeast(0)))
            ?.sourceKey?.takeIf { it.isNotEmpty() }
            ?: songs.firstOrNull()?.sourceKey?.takeIf { it.isNotEmpty() }
            ?: "push_fallback"
        info.playFlag = snapshot.playFlag.ifEmpty { "音乐" }
        val series = songs.mapIndexed { i, song ->
            // 已下载的歌曲优先用本地文件播放，离线可听
            val local = MusicDownloader.localPath(song.id)
            val playUrl = local ?: song.url
            VodInfo.VodSeries(song.title.ifBlank { "第 ${i + 1} 首" }, playUrl)
        }
        val flag = info.playFlag
        info.seriesFlags = ArrayList<VodInfo.VodSeriesFlag>().apply {
            add(VodInfo.VodSeriesFlag(flag).apply { selected = true })
        }
        info.seriesMap = LinkedHashMap<String, MutableList<VodInfo.VodSeries>>().apply {
            put(flag, ArrayList(series))
        }
        info.playIndex = snapshot.index.coerceIn(0, (series.size - 1).coerceAtLeast(0))
        info.playNote = series.getOrNull(info.playIndex)?.name ?: ""
        return info
    }

    @Synchronized
    fun save(snapshot: Snapshot) {
        try {
            Hawk.put(KEY, encode(snapshot))
        } catch (ignored: Throwable) {
        }
    }

    @Synchronized
    fun load(): Snapshot? {
        val raw: String = Hawk.get(KEY, "")
        if (raw.isEmpty()) return null
        return decode(raw)
    }

    @Synchronized
    fun clear() {
        Hawk.delete(KEY)
    }

    fun encode(snapshot: Snapshot): String {
        val root = JSONObject()
        root.put("vodId", snapshot.vodId)
        root.put("queueName", snapshot.queueName)
        root.put("artwork", snapshot.artwork)
        root.put("playFlag", snapshot.playFlag)
        root.put("index", snapshot.index)
        root.put("repeatMode", snapshot.repeatMode)
        root.put("shuffle", snapshot.shuffle)
        root.put("updatedAt", snapshot.updatedAt)
        root.put("songs", MusicLibraryStore.encodeSongs(snapshot.songs))
        return root.toString()
    }

    fun decode(raw: String): Snapshot? {
        return try {
            val root = JSONObject(raw)
            // 在线榜单队列里允许存在待解析的空地址歌曲，这里只丢掉完全空的条目
            val songs = MusicLibraryStore.decodeSongs(root.optJSONArray("songs"))
                .filter { it.title.isNotBlank() || it.url.isNotBlank() }
            if (songs.isEmpty()) return null
            val index = root.optInt("index", 0).coerceIn(0, songs.lastIndex)
            Snapshot(
                vodId = root.optString("vodId").ifEmpty { "music_" + root.optString("queueName").hashCode().toString(16) },
                queueName = root.optString("queueName").ifBlank { "音乐播放" },
                artwork = root.optString("artwork"),
                playFlag = root.optString("playFlag").ifBlank { "音乐" },
                songs = songs,
                index = index,
                repeatMode = root.optInt("repeatMode", 1).coerceIn(0, 2),
                shuffle = root.optBoolean("shuffle", false),
                updatedAt = root.optLong("updatedAt", 0L)
            )
        } catch (ignored: Throwable) {
            null
        }
    }
}
