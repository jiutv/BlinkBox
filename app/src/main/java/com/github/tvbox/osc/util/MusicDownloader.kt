package com.github.tvbox.osc.util

import com.github.tvbox.osc.base.App
import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 音乐下载：把在线歌曲下载到 files/music_downloads/，按歌曲 id 命名。
 * 下载完成后 url 替换为本地文件，离线可播；已下载的直接命中本地文件不重复下。
 * 同时记录已下载歌曲的元数据（歌名/歌手/封面），供下载管理列表展示与删除。
 */
object MusicDownloader {

    private const val KEY_DOWNLOADED = "music_downloaded_v1"
    private const val KEY_META = "music_downloaded_meta_v1"

    private val executor = Executors.newSingleThreadExecutor()

    private fun dir(): File {
        val dir = File(App.getInstance().filesDir, "music_downloads")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** 已下载歌曲 id 集合 */
    fun downloadedIds(): Set<String> = Hawk.get(KEY_DOWNLOADED, emptySet()) ?: emptySet()

    fun isDownloaded(songId: String): Boolean = downloadedIds().contains(songId)

    /** 返回本地文件路径；未下载返回 null */
    fun localPath(songId: String): String? {
        if (!isDownloaded(songId)) return null
        val file = File(dir(), fileName(songId))
        return if (file.exists() && file.length() > 0) file.absolutePath else null
    }

    private fun fileName(songId: String): String {
        // id 里可能含 | / : 等非法文件名字符，统一转成 md5 风格安全名
        val safe = songId.replace(Regex("[^A-Za-z0-9]"), "_")
        return "$safe.mp3"
    }

    /** 已下载歌曲列表（带元数据，过滤文件已丢失的条目） */
    fun downloadedSongs(): List<MusicLibraryStore.Song> {
        return decodeMeta().filter { localPath(it.id) != null }
    }

    private fun decodeMeta(): List<MusicLibraryStore.Song> {
        val raw: String = Hawk.get(KEY_META, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return try {
            MusicLibraryStore.decodeSongs(JSONArray(raw))
        } catch (th: Throwable) {
            emptyList()
        }
    }

    private fun saveMeta(list: List<MusicLibraryStore.Song>) {
        try {
            Hawk.put(KEY_META, MusicLibraryStore.encodeSongs(list).toString())
        } catch (ignored: Throwable) {
        }
    }

    private fun recordMeta(song: MusicLibraryStore.Song) {
        val list = decodeMeta().filterNot { it.id == song.id }
        saveMeta(list + song)
    }

    /** 下载歌曲（带元数据），完成后回调本地路径 */
    fun download(song: MusicLibraryStore.Song, onDone: (String) -> Unit) {
        download(song.id, song.url) { path ->
            if (path.isNotEmpty()) recordMeta(song)
            onDone(path)
        }
    }

    /** 删除单首下载：删文件 + 移除记录 */
    fun delete(songId: String) {
        try {
            File(dir(), fileName(songId)).delete()
            File(dir(), fileName(songId) + ".tmp").delete()
        } catch (ignored: Throwable) {
        }
        val set = downloadedIds().toMutableSet()
        set.remove(songId)
        Hawk.put(KEY_DOWNLOADED, set)
        saveMeta(decodeMeta().filterNot { it.id == songId })
    }

    /** 清空全部下载：删所有文件与记录 */
    fun clearAll() {
        try {
            dir().listFiles()?.forEach { it.delete() }
        } catch (ignored: Throwable) {
        }
        Hawk.put(KEY_DOWNLOADED, emptySet<String>())
        Hawk.put(KEY_META, "[]")
    }

    /** 异步下载：成功回调本地路径，失败回调空串 */
    fun download(songId: String, url: String, onDone: (String) -> Unit) {
        executor.execute {
            val existing = localPath(songId)
            if (existing != null) {
                onDone(existing)
                return@execute
            }
            if (!url.startsWith("http")) {
                // 本地文件无需下载
                onDone(if (url.startsWith("file://")) url else "")
                return@execute
            }
            var connection: HttpURLConnection? = null
            val target = File(dir(), fileName(songId))
            val tmp = File(dir(), fileName(songId) + ".tmp")
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 15000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) BlinkBox")
                }
                if (connection.responseCode !in 200..299) {
                    onDone("")
                    return@execute
                }
                val input = connection.inputStream
                val output = tmp.outputStream()
                output.use { out ->
                    input.use { inp ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = inp.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                        }
                    }
                }
                tmp.renameTo(target)
                val set = downloadedIds().toMutableSet()
                set.add(songId)
                Hawk.put(KEY_DOWNLOADED, set)
                LOG.i("echo-music-download ok: " + target.absolutePath)
                onDone(target.absolutePath)
            } catch (th: Throwable) {
                LOG.e("echo-music-download error: " + th.message)
                tmp.delete()
                onDone("")
            } finally {
                connection?.disconnect()
            }
        }
    }
}
