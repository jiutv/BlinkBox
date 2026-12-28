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

data class LyricsLine(
    val timeMs: Long,
    val text: String,
    /** 翻译歌词，没有时为空 */
    val translation: String = "",
    /** 罗马音，没有时为空 */
    val romaji: String = ""
)

/**
 * 在线歌词获取：按歌名 + 歌手依次尝试网易云、QQ 音乐、酷狗，最后回退 LRCLIB 公开歌词库，本地缓存结果。
 */
object LyricsRepository {
    private val cache = ConcurrentHashMap<String, List<LyricsLine>>()

    suspend fun fetch(title: String, artist: String, durationMs: Long = 0L): List<LyricsLine> = withContext(Dispatchers.IO) {
        val cleanTitle = cleanName(title)
        if (cleanTitle.isEmpty()) return@withContext emptyList()
        val cleanArtist = cleanName(artist).takeIf { !it.startsWith("音乐") && !it.startsWith("Bli") }.orEmpty()
        val beforeDash = cleanTitle.substringBefore(" - ").trim()
        val afterDash = cleanTitle.substringAfter(" - ", "").trim()
        // 先查完整曲名，再查去歌手前缀 / 带歌手的变体：避免第一轮带上专辑名之类的脏词命中错误版本
        val queries = buildList {
            add(cleanTitle)
            if (afterDash.isNotBlank() && afterDash != cleanTitle) add(afterDash)
            if (cleanArtist.isNotBlank()) add("$cleanTitle $cleanArtist")
            if (afterDash.isNotBlank() && cleanArtist.isNotBlank()) add("$afterDash $cleanArtist")
            if (afterDash.isNotBlank() && beforeDash.isNotBlank() && beforeDash != cleanTitle) {
                add("$afterDash $beforeDash")
            }
        }.distinct()
        for (query in queries) {
            val cached = cache[query]
            if (cached != null) {
                if (cached.isNotEmpty()) return@withContext cached
                continue
            }
            val result = searchAllSources(query, cleanTitle, cleanArtist, durationMs)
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

    /**
     * 候选打分：曲名精确 > 包含 > 歌手命中 > 时长接近。
     * 用来在同名翻唱 / 现场版 / DJ 版里挑出最可能是当前音轨的那条歌词。
     */
    private fun scoreCandidate(
        targetTitle: String,
        targetArtist: String,
        durationMs: Long,
        name: String,
        artist: String,
        candidateDurationMs: Long
    ): Int {
        val target = normalizeForMatch(targetTitle)
        val candidate = normalizeForMatch(name)
        if (candidate.isEmpty()) return Int.MIN_VALUE
        var score = 0
        if (target.isNotEmpty()) {
            score += when {
                target == candidate -> 4
                target.contains(candidate) || candidate.contains(target) -> 2
                else -> 0
            }
        }
        val targetSinger = normalizeForMatch(targetArtist)
        val candidateSinger = normalizeForMatch(artist)
        if (targetSinger.isNotEmpty() && candidateSinger.isNotEmpty() &&
            (targetSinger.contains(candidateSinger) || candidateSinger.contains(targetSinger))
        ) {
            score += 3
        }
        if (durationMs > 0L && candidateDurationMs > 0L) {
            val diff = kotlin.math.abs(durationMs - candidateDurationMs)
            score += when {
                diff <= 3_000L -> 2
                diff <= 8_000L -> 1
                else -> 0
            }
        }
        return score
    }

    private fun normalizeForMatch(raw: String): String {
        return raw.lowercase().filter { it.isLetterOrDigit() }
    }

    private fun joinArtists(array: JSONArray?): String {
        if (array == null) return ""
        val names = ArrayList<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("name")
            if (name.isNotBlank()) names.add(name)
        }
        return names.joinToString("/")
    }

    private data class Candidate(val score: Int, val id: String, val durationMs: Long, val keyword: String = "")

    /** 依次尝试网易云 → QQ 音乐 → 酷狗 */
    private fun searchAllSources(
        query: String,
        targetTitle: String,
        targetArtist: String,
        durationMs: Long
    ): List<LyricsLine> {
        searchNetEase(query, targetTitle, targetArtist, durationMs).takeIf { it.isNotEmpty() }?.let { return it }
        searchQQ(query, targetTitle, targetArtist, durationMs).takeIf { it.isNotEmpty() }?.let { return it }
        searchKuGou(query, targetTitle, targetArtist, durationMs).takeIf { it.isNotEmpty() }?.let { return it }
        return emptyList()
    }

    private fun searchNetEase(
        query: String,
        targetTitle: String,
        targetArtist: String,
        durationMs: Long
    ): List<LyricsLine> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl =
                "https://music.163.com/api/search/get/web?csrf_token=&s=$encoded&type=1&offset=0&total=true&limit=8"
            val searchBody = httpGet(searchUrl) ?: return emptyList()
            val songs = JSONObject(searchBody).optJSONObject("result")?.optJSONArray("songs")
                ?: return emptyList()
            val candidates = ArrayList<Candidate>()
            for (i in 0 until songs.length()) {
                val song = songs.optJSONObject(i) ?: continue
                val id = song.optLong("id")
                if (id <= 0L) continue
                val artists = joinArtists(song.optJSONArray("artists") ?: song.optJSONArray("ar"))
                val score = scoreCandidate(
                    targetTitle, targetArtist, durationMs,
                    song.optString("name"), artists, song.optLong("duration", 0L)
                )
                if (score == Int.MIN_VALUE) continue
                candidates.add(Candidate(score, id.toString(), 0L))
            }
            for (candidate in candidates.sortedByDescending { it.score }.take(3)) {
                val lyricUrl = "https://music.163.com/api/song/lyric?id=${candidate.id}&lv=-1&kv=-1&tv=-1&rv=-1"
                val lyricBody = httpGet(lyricUrl) ?: continue
                val json = JSONObject(lyricBody)
                val lrc = json.optJSONObject("lrc")?.optString("lyric").orEmpty()
                val parsed = parseLrc(lrc)
                if (parsed.isNotEmpty()) {
                    // 翻译（tlyric）与罗马音（romalrc）按时间戳合到主歌词上
                    val translation = parseLrc(json.optJSONObject("tlyric")?.optString("lyric").orEmpty())
                    val romaji = parseLrc(json.optJSONObject("romalrc")?.optString("lyric").orEmpty())
                    return mergeExtra(mergeExtra(parsed, translation, false), romaji, true)
                }
            }
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** 把翻译 / 罗马音按时间合并进主歌词 */
    private fun mergeExtra(
        base: List<LyricsLine>,
        extra: List<LyricsLine>,
        asRomaji: Boolean
    ): List<LyricsLine> {
        if (base.isEmpty() || extra.isEmpty()) return base
        val map = HashMap<Long, String>(extra.size)
        extra.forEach { line -> if (line.text.isNotBlank()) map[line.timeMs] = line.text }
        if (map.isEmpty()) return base
        return base.map { line ->
            val text = map[line.timeMs]
            when {
                text.isNullOrBlank() -> line
                asRomaji -> line.copy(romaji = text)
                else -> line.copy(translation = text)
            }
        }
    }

    /** QQ 音乐：搜索取 songmid，再拉取歌词接口 */
    private fun searchQQ(
        query: String,
        targetTitle: String,
        targetArtist: String,
        durationMs: Long
    ): List<LyricsLine> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl =
                "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?w=$encoded&format=json&p=1&n=8&cr=1&new_json=1"
            val searchBody = httpGet(searchUrl, referer = "https://y.qq.com/") ?: return emptyList()
            val list = JSONObject(stripJsonp(searchBody))
                .optJSONObject("data")
                ?.optJSONObject("song")
                ?.optJSONArray("list")
                ?: return emptyList()
            val candidates = ArrayList<Candidate>()
            for (i in 0 until list.length()) {
                val song = list.optJSONObject(i) ?: continue
                val mid = song.optString("mid").ifEmpty { song.optString("songmid") }
                if (mid.isEmpty()) continue
                val name = song.optString("name")
                    .ifEmpty { song.optString("songname") }
                    .ifEmpty { song.optString("title") }
                val singers = joinArtists(song.optJSONArray("singer"))
                val interval = song.optLong("interval", 0L) * 1000L
                val score = scoreCandidate(targetTitle, targetArtist, durationMs, name, singers, interval)
                if (score == Int.MIN_VALUE) continue
                candidates.add(Candidate(score, mid, interval))
            }
            for (candidate in candidates.sortedByDescending { it.score }.take(3)) {
                val lyricUrl =
                    "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${candidate.id}&format=json&nobase64=1&g_tk=5381"
                val lyricBody = httpGet(lyricUrl, referer = "https://y.qq.com/portal/player.html") ?: continue
                val json = JSONObject(stripJsonp(lyricBody))
                val lrc = unescapeHtml(json.optString("lyric"))
                val parsed = parseLrc(lrc)
                if (parsed.isNotEmpty()) {
                    val translation = parseLrc(unescapeHtml(json.optString("trans")))
                    return mergeExtra(parsed, translation, false)
                }
            }
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** 酷狗音乐：搜索取 hash，再查歌词候选并下载 lrc（base64） */
    private fun searchKuGou(
        query: String,
        targetTitle: String,
        targetArtist: String,
        durationMs: Long
    ): List<LyricsLine> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchUrl =
                "https://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=$encoded&page=1&pagesize=8&showtype=1"
            val searchBody = httpGet(searchUrl, referer = "https://m.kugou.com/") ?: return emptyList()
            val info = JSONObject(searchBody).optJSONObject("data")?.optJSONArray("info")
                ?: return emptyList()
            val candidates = ArrayList<Candidate>()
            for (i in 0 until info.length()) {
                val song = info.optJSONObject(i) ?: continue
                val hash = song.optString("hash")
                if (hash.isEmpty()) continue
                val songDuration = song.optLong("duration", 0L) * 1000L
                val keyword = song.optString("filename").ifEmpty { query }
                val name = song.optString("songname").ifEmpty { keyword }
                val singer = song.optString("singername")
                val score = scoreCandidate(targetTitle, targetArtist, durationMs, name, singer, songDuration)
                if (score == Int.MIN_VALUE) continue
                candidates.add(Candidate(score, hash, songDuration, keyword))
            }
            for (candidate in candidates.sortedByDescending { it.score }.take(3)) {
                val keyword = candidate.keyword.ifEmpty { query }
                val candidateUrl = "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi" +
                    "&keyword=${URLEncoder.encode(keyword, "UTF-8")}" +
                    "&duration=${candidate.durationMs}&hash=${candidate.id}"
                val candidateBody = httpGet(candidateUrl, referer = "https://m.kugou.com/") ?: continue
                val lyricCandidate = JSONObject(candidateBody).optJSONArray("candidates")?.optJSONObject(0)
                    ?: continue
                val id = lyricCandidate.optString("id")
                val accessKey = lyricCandidate.optString("accesskey")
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
        // 部分歌词带整体偏移标签（[offset:±ms]），不处理会让整首歌词固定错位
        val offsetTag = Regex("\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE)
        var offsetMs = 0L
        val map = LinkedHashMap<Long, String>()
        lrc.lineSequence().forEach { rawLine ->
            offsetTag.find(rawLine)?.let { match ->
                offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
            }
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
        if (map.isEmpty()) return emptyList()
        return map.entries
            .sortedBy { it.key }
            .map { LyricsLine((it.key + offsetMs).coerceAtLeast(0L), it.value) }
    }
}
