package com.github.tvbox.osc.util

import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 音乐多端同步：兼容 lx-music-sync-server 协议，把收藏与歌单推到自建服务器、从服务器拉回合并。
 * 仅同步音乐库数据（歌曲列表），不同步下载文件。
 */
object MusicSyncClient {

    private const val KEY_SYNC_URL = "music_sync_url"
    private const val KEY_SYNC_KEY = "music_sync_key"

    fun serverUrl(): String = Hawk.get(KEY_SYNC_URL, "") ?: ""
    fun secret(): String = Hawk.get(KEY_SYNC_KEY, "") ?: ""

    fun isConfigured(): Boolean = serverUrl().isNotBlank() && secret().isNotBlank()

    fun configure(url: String, secret: String) {
        Hawk.put(KEY_SYNC_URL, url.trim().trimEnd('/'))
        Hawk.put(KEY_SYNC_KEY, secret.trim())
    }

    /** 推送本地音乐库到服务器，返回是否成功 */
    fun push(): Boolean {
        if (!isConfigured()) return false
        val payload = buildLibraryPayload()
        return try {
            post("/push", payload)
            true
        } catch (th: Throwable) {
            LOG.e("echo-music-sync push error: " + th.message)
            false
        }
    }

    /** 从服务器拉取音乐库并合并到本地，返回是否成功 */
    fun pull(): Boolean {
        if (!isConfigured()) return false
        return try {
            val body = get("/pull") ?: return false
            mergeFromServer(body)
            true
        } catch (th: Throwable) {
            LOG.e("echo-music-sync pull error: " + th.message)
            false
        }
    }

    // ---- 本地 <-> 服务器数据结构 ----

    private fun buildLibraryPayload(): String {
        val root = JSONObject()
        val favs = JSONArray()
        MusicLibraryStore.favorites().forEach { song ->
            favs.put(JSONObject().apply {
                put("title", song.title)
                put("artist", song.artist)
                put("url", song.url)
                put("artwork", song.artwork)
                put("sourceKey", song.sourceKey)
            })
        }
        val playlists = JSONArray()
        MusicLibraryStore.playlists().forEach { pl ->
            playlists.put(JSONObject().apply {
                put("name", pl.name)
                val arr = JSONArray()
                pl.songs.forEach { song ->
                    arr.put(JSONObject().apply {
                        put("title", song.title)
                        put("artist", song.artist)
                        put("url", song.url)
                        put("artwork", song.artwork)
                        put("sourceKey", song.sourceKey)
                    })
                }
                put("songs", arr)
            })
        }
        root.put("favorites", favs)
        root.put("playlists", playlists)
        return root.toString()
    }

    private fun mergeFromServer(body: String) {
        try {
            val root = JSONObject(body)
            // 服务器返回的是 { code, data }，data 是上一次 push 的 payload
            val data = root.optJSONObject("data") ?: JSONObject(body)
            val favs = data.optJSONArray("favorites") ?: return
            // 按 url 去重合并：本地已有同 url 的跳过
            val existing = MusicLibraryStore.favorites().map { it.url }.toHashSet()
            for (i in 0 until favs.length()) {
                val o = favs.optJSONObject(i) ?: continue
                val url = o.optString("url")
                if (url.isBlank() || existing.contains(url)) continue
                val song = MusicLibraryStore.Song(
                    id = MusicLibraryStore.songId(
                        o.optString("sourceKey", "sync"),
                        o.optString("title"),
                        o.optString("artist"),
                        url
                    ),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    url = url,
                    artwork = o.optString("artwork"),
                    sourceKey = o.optString("sourceKey", "sync")
                )
                MusicLibraryStore.toggleFavorite(song)
            }
        } catch (th: Throwable) {
            LOG.e("echo-music-sync merge error: " + th.message)
        }
    }

    // ---- HTTP ----

    private fun post(path: String, body: String): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(serverUrl() + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", secret())
            }
            val out: OutputStream = connection.outputStream
            out.write(body.toByteArray(Charsets.UTF_8))
            out.flush()
            out.close()
            connection.responseCode in 200..299
        } finally {
            connection?.disconnect()
        }
    }

    private fun get(path: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(serverUrl() + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("Authorization", secret())
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection?.disconnect()
        }
    }
}
