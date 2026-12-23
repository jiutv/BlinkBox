package com.github.tvbox.osc.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class LyricsLine(val timeMs: Long, val text: String)

/**
 * 在线歌词获取：按歌名 + 歌手搜索网易云音乐并取 LRC 歌词，本地缓存结果。
 */
object LyricsRepository {
    private val cache = ConcurrentHashMap<String, List<LyricsLine>>()

    suspend fun fetch(title: String, artist: String): List<LyricsLine> = withContext(Dispatchers.IO) {
        val cleanTitle = cleanName(title)
        if (cleanTitle.isEmpty()) return@withContext emptyList()
        val cleanArtist = cleanName(artist).takeIf { !it.startsWith("音乐") && !it.startsWith("Bli") }.orEmpty()
        val queries = buildList {
            if (cleanArtist.isNotBlank()) add("$cleanTitle $cleanArtist")
            add(cleanTitle)
            val withoutDash = cleanTitle.substringBefore(" - ")
            if (withoutDash.isNotBlank() && withoutDash != cleanTitle) add(withoutDash)
            val afterDash = cleanTitle.substringAfter(" - ", "")
            if (afterDash.isNotBlank() && afterDash != cleanTitle) add("$afterDash $cleanArtist".trim())
        }.distinct()
        for (query in queries) {
            val cached = cache[query]
            if (cached != null) {
                if (cached.isNotEmpty()) return@withContext cached
                continue
            }
            val result = searchAndFetch(query)
            cache[query] = result
            if (result.isNotEmpty()) return@withContext result
        }
        // 网易云无结果时，回退到 LRCLIB 公开歌词库
        val fallbackKey = "lrclib:$cleanTitle|$cleanArtist"
        cache[fallbackKey]?.let { return@withContext it }
        val fallback = searchLrcLib(cleanTitle, cleanArtist)
        cache[fallbackKey] = fallback
        fallback
    }

    private fun cleanName(raw: String): String {
        var value = raw.trim()
        value = Regex("\\.(mp3|m4a|flac|wav|ogg|aac|ape)$", RegexOption.IGNORE_CASE).replace(value, "")
        value = Regex("\\s*[（(\\[【].*?[)）\\]】]").replace(value, "")
        value = Regex("\\s+").replace(value, " ")
        return value.trim()
    }

    private fun searchAndFetch(query: String): List<LyricsLine> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl =
                "https://music.163.com/api/search/get/web?csrf_token=&s=$encoded&type=1&offset=0&total=true&limit=5"
            val searchBody = httpGet(searchUrl) ?: return emptyList()
            val songs = JSONObject(searchBody).optJSONObject("result")?.optJSONArray("songs")
                ?: return emptyList()
            for (i in 0 until songs.length()) {
                val song = songs.optJSONObject(i) ?: continue
                val id = song.optLong("id")
                if (id <= 0L) continue
                val lyricUrl = "https://music.163.com/api/song/lyric?id=$id&lv=-1&kv=-1&tv=-1"
                val lyricBody = httpGet(lyricUrl) ?: continue
                val lrc = JSONObject(lyricBody).optJSONObject("lrc")?.optString("lyric").orEmpty()
                val parsed = parseLrc(lrc)
                if (parsed.isNotEmpty()) return parsed
            }
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun searchLrcLib(title: String, artist: String): List<LyricsLine> {
        val pairs = buildList {
            if (artist.isNotBlank()) add(title to artist)
            add(title to "")
        }
        for ((name, singer) in pairs) {
            try {
                val encodedName = URLEncoder.encode(name, "UTF-8")
                val url = buildString {
                    append("https://lrclib.net/api/search?track_name=")
                    append(encodedName)
                    if (singer.isNotBlank()) {
                        append("&artist_name=")
                        append(URLEncoder.encode(singer, "UTF-8"))
                    }
                }
                val body = httpGet(url, referer = null) ?: continue
                val array = org.json.JSONArray(body)
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val synced = item.optString("syncedLyrics")
                    val parsed = parseLrc(synced)
                    if (parsed.isNotEmpty()) return parsed
                }
            } catch (_: Throwable) {
                continue
            }
        }
        return emptyList()
    }

    private fun httpGet(url: String, referer: String? = "https://music.163.com/"): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "BlinkBox/Android (https://github.com/jiutv/BlinkBox)")
                if (referer != null) setRequestProperty("Referer", referer)
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    fun parseLrc(lrc: String): List<LyricsLine> {
        if (lrc.isBlank()) return emptyList()
        val timeTag = Regex("\\[(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
        val map = LinkedHashMap<Long, String>()
        lrc.lineSequence().forEach { rawLine ->
            val matches = timeTag.findAll(rawLine).toList()
            if (matches.isEmpty()) return@forEach
            val text = rawLine.substring(matches.last().range.last + 1).trim()
            if (text.isEmpty()) return@forEach
            matches.forEach { match ->
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val frac = when (fracRaw.length) {
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    else -> 0L
                }
                val timeMs = min * 60_000L + sec * 1000L + frac
                map[timeMs] = text
            }
        }
        return map.entries.sortedBy { it.key }.map { LyricsLine(it.key, it.value) }
    }
}
