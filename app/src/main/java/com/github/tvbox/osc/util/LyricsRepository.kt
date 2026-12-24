package com.github.tvbox.osc.util

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class LyricsLine(val timeMs: Long, val text: String)

/**
 * 在线歌词获取：按歌名 + 歌手依次尝试网易云、QQ 音乐、酷狗，最后回退 LRCLIB 公开歌词库，本地缓存结果。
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
            val result = searchAllSources(query)
            cache[query] = result
            if (result.isNotEmpty()) return@withContext result
        }
        // 多源均无结果时，回退到 LRCLIB 公开歌词库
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

    /** 依次尝试网易云 → QQ 音乐 → 酷狗 */
    private fun searchAllSources(query: String): List<LyricsLine> {
        searchNetEase(query).takeIf { it.isNotEmpty() }?.let { return it }
        searchQQ(query).takeIf { it.isNotEmpty() }?.let { return it }
        searchKuGou(query).takeIf { it.isNotEmpty() }?.let { return it }
        return emptyList()
    }

    private fun searchNetEase(query: String): List<LyricsLine> {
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

    /** QQ 音乐：搜索取 songmid，再拉取歌词接口 */
    private fun searchQQ(query: String): List<LyricsLine> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl =
                "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?w=$encoded&format=json&p=1&n=5&cr=1&new_json=1"
            val searchBody = httpGet(searchUrl, referer = "https://y.qq.com/") ?: return emptyList()
            val list = JSONObject(stripJsonp(searchBody))
                .optJSONObject("data")
                ?.optJSONObject("song")
                ?.optJSONArray("list")
                ?: return emptyList()
            for (i in 0 until list.length()) {
                val song = list.optJSONObject(i) ?: continue
                val mid = song.optString("mid").ifEmpty { song.optString("songmid") }
                if (mid.isEmpty()) continue
                val lyricUrl =
                    "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&format=json&nobase64=1&g_tk=5381"
                val lyricBody = httpGet(lyricUrl, referer = "https://y.qq.com/portal/player.html") ?: continue
                val lrc = unescapeHtml(JSONObject(stripJsonp(lyricBody)).optString("lyric"))
                val parsed = parseLrc(lrc)
                if (parsed.isNotEmpty()) return parsed
            }
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** 酷狗音乐：搜索取 hash，再查歌词候选并下载 lrc（base64） */
    private fun searchKuGou(query: String): List<LyricsLine> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl =
                "https://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=$encoded&page=1&pagesize=5&showtype=1"
            val searchBody = httpGet(searchUrl, referer = "https://m.kugou.com/") ?: return emptyList()
            val info = JSONObject(searchBody).optJSONObject("data")?.optJSONArray("info")
                ?: return emptyList()
            for (i in 0 until info.length()) {
                val song = info.optJSONObject(i) ?: continue
                val hash = song.optString("hash")
                val duration = song.optLong("duration", 0L) * 1000L
                val keyword = song.optString("filename").ifEmpty { query }
                val candidateUrl = "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi" +
                    "&keyword=${URLEncoder.encode(keyword, "UTF-8")}&duration=$duration&hash=$hash"
                val candidateBody = httpGet(candidateUrl, referer = "https://m.kugou.com/") ?: continue
                val candidate = JSONObject(candidateBody).optJSONArray("candidates")?.optJSONObject(0)
                    ?: continue
                val id = candidate.optString("id")
                val accessKey = candidate.optString("accesskey")
                if (id.isEmpty() || accessKey.isEmpty()) continue
                val downloadUrl =
                    "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$accessKey&fmt=lrc&charset=utf8"
                val downloadBody = httpGet(downloadUrl, referer = "https://m.kugou.com/") ?: continue
                val content = JSONObject(downloadBody).optString("content")
                if (content.isEmpty()) continue
                val lrc = try {
                    String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8)
                } catch (_: Throwable) {
                    ""
                }
                val parsed = parseLrc(lrc)
                if (parsed.isNotEmpty()) return parsed
            }
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun stripJsonp(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) return trimmed
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
    }

    private fun unescapeHtml(text: String): String {
        if (text.isEmpty()) return text
        return text.replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&#10;", "\n")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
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
                val array = JSONArray(body)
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
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) BlinkBox/Android")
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
