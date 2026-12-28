package com.github.tvbox.osc.util

import com.github.tvbox.osc.base.App
import com.orhanobut.hawk.Hawk
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 音乐下载：把在线歌曲下载到 files/music_downloads/，按歌曲 id 命名。
 * 下载完成后 url 替换为本地文件，离线可播；已下载的直接命中本地文件不重复下。
 */
object MusicDownloader {

    private const val KEY_DOWNLOADED = "music_downloaded_v1"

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
