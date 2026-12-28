package com.github.tvbox.osc.util

import com.github.tvbox.osc.player.music.MusicJsEngine

/**
 * 在线歌曲取流：把在线榜单 / 歌单里的歌曲换成可播放的 [MusicLibraryStore.Song]。
 * 优先用网易云歌曲 id 走落雪音源的 wy 源，失败再按「歌名 + 歌手」在已导入音源里搜索匹配，
 * 最后用网易云外链兜底。与落雪一致，播放时才取真实地址。
 */
object MusicStreamResolver {

    /** 在线榜单歌曲（来自 MusicRecommendRepository）转成播放队列占位，url 为空表示待解析 */
    fun placeholder(
        source: String,
        name: String,
        artist: String,
        artwork: String,
        neteaseId: Long = 0L
    ): MusicLibraryStore.Song {
        return MusicLibraryStore.Song(
            id = MusicLibraryStore.songId(source, name, artist, ""),
            title = name,
            artist = artist,
            url = "",
            artwork = artwork,
            sourceKey = source,
            neteaseId = neteaseId
        )
    }

    /** 队列里待解析的歌曲：有网易云 id 就直接取流，没有才按「歌名 + 歌手」搜索匹配 */
    fun resolveSong(song: MusicLibraryStore.Song): MusicLibraryStore.Song? {
        if (song.neteaseId > 0L) {
            val track = MusicJsEngine.Track(
                id = song.neteaseId.toString(),
                name = song.title,
                artist = song.artist,
                album = "",
                pic = song.artwork,
                durationMs = 0L,
                sourceName = "网易云",
                neteaseId = song.neteaseId
            )
            resolveTrack(track)?.let { return it }
        }
        return resolveByName(song.title, song.artist)
    }

    /** 按名字解析（后台预取 / 播放兜底用）：没有网易云 id 时先搜网易云拿到 id 再取流 */
    fun resolveByName(title: String, artist: String): MusicLibraryStore.Song? {
        val word = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (word.isEmpty()) return null
        val found = MusicRecommendRepository.searchSongs(word, 1, 5)
        val hit = found.firstOrNull { it.id > 0L && normalizeName(it.name) == normalizeName(title) }
            ?: found.firstOrNull { it.id > 0L }
        if (hit != null) {
            val track = MusicJsEngine.Track(
                id = hit.id.toString(),
                name = hit.name,
                artist = hit.artist,
                album = hit.album,
                pic = hit.pic,
                durationMs = hit.durationMs,
                sourceName = "网易云",
                neteaseId = hit.id
            )
            resolveTrack(track)?.let { return it }
        }
        // 再用已导入音源按歌名匹配
        val matched = findTrackByName(title, artist) ?: return null
        return resolveTrack(matched)
    }

    /** 按音源回退取播放地址：优先用结果标注的音源，失败依次尝试其他音源，最后网易云外链兜底 */
    fun resolveTrack(track: MusicJsEngine.Track): MusicLibraryStore.Song? {
        val qualities = MusicSourceStore.qualityFallback()
        val ordered = MusicSourceStore.sources().sortedByDescending { it.name == track.sourceName }
        for (source in ordered) {
            var engine: MusicJsEngine? = null
            try {
                engine = MusicJsEngine(source.code)
                val url = engine.songUrl(track, qualities)
                if (url.isNotEmpty()) {
                    return MusicLibraryStore.Song(
                        id = MusicLibraryStore.songId("lx", track.name, track.artist, url),
                        title = track.name,
                        artist = track.artist,
                        url = url,
                        artwork = track.pic,
                        sourceKey = "lx",
                        neteaseId = track.neteaseId
                    )
                }
            } catch (th: Throwable) {
                // 单源失败继续下一个
            } finally {
                engine?.destroy()
            }
        }
        if (track.neteaseId > 0L) {
            val fallback = MusicRecommendRepository.outerUrl(track.neteaseId)
            if (fallback.isNotEmpty()) {
                return MusicLibraryStore.Song(
                    id = MusicLibraryStore.songId("wy", track.name, track.artist, fallback),
                    title = track.name,
                    artist = track.artist,
                    url = fallback,
                    artwork = track.pic,
                    sourceKey = "wy",
                    neteaseId = track.neteaseId
                )
            }
        }
        return null
    }

    /** 在已导入的 JS 音源里按「歌名 + 歌手」找最匹配的一首 */
    fun findTrackByName(name: String, artist: String): MusicJsEngine.Track? {
        val targetName = normalizeName(name)
        val targetArtist = normalizeName(artist)
        val firstArtist = artist.split("/", "、", ",", "&", "，")
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() } ?: ""
        val queries = listOf(name, "$name $firstArtist".trim(), "$name $artist".trim())
            .filter { it.isNotBlank() }
            .distinct()
        var best: MusicJsEngine.Track? = null
        var bestScore = 0
        for (source in MusicSourceStore.sources()) {
            var engine: MusicJsEngine? = null
            try {
                engine = MusicJsEngine(source.code)
                for (q in queries) {
                    val found = engine.search(q, 1, 10)
                    for (track in found) {
                        val tName = normalizeName(track.name)
                        val tArtist = normalizeName(track.artist)
                        var score = 0
                        if (tName.isNotEmpty() && tName == targetName) {
                            score += 4
                        } else if (tName.isNotEmpty() && targetName.isNotEmpty() &&
                            (tName.contains(targetName) || targetName.contains(tName))
                        ) {
                            score += 2
                        }
                        if (targetArtist.isNotEmpty() && tArtist.isNotEmpty() &&
                            (tArtist.contains(targetArtist) || targetArtist.contains(tArtist))
                        ) {
                            score += 2
                        }
                        if (score > bestScore) {
                            bestScore = score
                            best = track.copy(sourceName = source.name)
                        }
                        if (bestScore >= 6) return best
                    }
                    if (bestScore >= 4) return best
                }
            } catch (th: Throwable) {
            } finally {
                engine?.destroy()
            }
        }
        return best
    }

    private fun normalizeName(raw: String): String {
        return raw.lowercase().replace(Regex("[\\s\\-_/()（）·.,，、'\"!！?？]"), "")
    }
}
